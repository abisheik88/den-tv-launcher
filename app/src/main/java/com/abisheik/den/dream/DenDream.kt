package com.abisheik.den.dream

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.abisheik.den.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Den's screensaver: the user's pictures in a slow shuffled slideshow (1.5 s crossfade, 1.0→1.06 zoom), with
 * the date and time bottom-left and the configured city's weather top-right. Both overlays mirror to the other side with
 * every picture, against burn-in.
 *
 * Memory: at most two decoded pictures (RGB_565, screen size) exist at once: the one showing and the next.
 * Network: only the Open-Meteo request, at dream start and every 30 minutes while dreaming.
 */
class DenDream : DreamService() {
    private var attached = false
    private var scope: CoroutineScope? = null

    private lateinit var pictureA: ImageView
    private lateinit var pictureB: ImageView
    private lateinit var clock: LinearLayout
    private lateinit var date: TextView
    private lateinit var time: TextView
    private lateinit var clockScrim: View
    private lateinit var weatherRow: LinearLayout
    private lateinit var weatherScrim: View
    private lateinit var temp: TextView
    private lateinit var weatherIcon: ImageView
    private lateinit var weatherText: TextView
    private lateinit var scrims: Map<Int, Drawable>

    /** The picture view on top (fading in or fully shown); null before the first picture. */
    private var front: ImageView? = null
    private val shown = HashMap<ImageView, Bitmap>(2)
    private val zooms = HashMap<ImageView, Animator>(2)
    private var fade: Animator? = null
    /** Decoded, waiting for its turn. Counts toward the two-picture limit together with [shown]. */
    private var pending: Bitmap? = null

    private var overlaysAtEnd = false
    private var weather: Weather? = null
    private val client by lazy { WeatherClient(this) }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateClock()
            renderWeather() // hides it once it turns stale, even if the network stays down
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        setContentView(R.layout.dream_den)

        pictureA = findViewById(R.id.dream_picture_a)
        pictureB = findViewById(R.id.dream_picture_b)
        clock = findViewById(R.id.dream_clock)
        date = findViewById(R.id.dream_date)
        time = findViewById(R.id.dream_time)
        clockScrim = findViewById(R.id.dream_scrim_clock)
        weatherRow = findViewById(R.id.dream_weather)
        weatherScrim = findViewById(R.id.dream_scrim_weather)
        temp = findViewById(R.id.dream_temp)
        weatherIcon = findViewById(R.id.dream_weather_icon)
        weatherText = findViewById(R.id.dream_weather_text)
        scrims = listOf(
            R.drawable.dream_scrim_bottom_start, R.drawable.dream_scrim_bottom_end,
            R.drawable.dream_scrim_top_start, R.drawable.dream_scrim_top_end,
        ).associateWith { ContextCompat.getDrawable(this, it)!! }
        attached = true

        updateClock()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, timeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        if (!attached || scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch { runSlideshow() }
        s.launch { runWeather() }
    }

    override fun onDreamingStopped() {
        stopWork()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        stopWork()
        if (attached) {
            attached = false
            unregisterReceiver(timeReceiver)
            releasePictures()
        }
        super.onDetachedFromWindow()
    }

    /** Stops every timer, coroutine and animation, and frees the picture not yet shown. Idempotent. */
    private fun stopWork() {
        scope?.cancel()
        scope = null
        pending?.recycle()
        pending = null
        if (!attached) return
        fade?.cancel()
        fade = null
        zooms.values.forEach { it.cancel() }
        zooms.clear()
        listOf(clock, clockScrim, weatherRow, weatherScrim).forEach { it.animate().cancel() }
    }

    /** Frees the pictures on screen. Done on detach, so waking doesn't flash black before the window goes. */
    private fun releasePictures() {
        for (view in listOf(pictureA, pictureB)) {
            view.setImageDrawable(null)
            shown.remove(view)?.recycle()
        }
        front = null
    }

    // Slideshow

    private suspend fun runSlideshow() {
        val metrics = resources.displayMetrics
        val w = maxOf(metrics.widthPixels, metrics.heightPixels)
        val h = minOf(metrics.widthPixels, metrics.heightPixels)
        val files = withContext(Dispatchers.IO) { Pictures.list(getExternalFilesDir(PICTURES_DIR)) }
        val order = Slideshow(files)

        var next = decodeNext(order, w, h)
        while (next != null) {
            val started = SystemClock.uptimeMillis()
            show(next, w, h)
            delay(FADE_MS)
            releaseHidden()
            // Only now, with one picture in memory, decode the following one.
            pending = decodeNext(order, w, h)
            delay((DISPLAY_MS - (SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
            next = pending
            pending = null
        }
        // No pictures (or none decodable): black background; the overlays still move now and then.
        while (true) {
            delay(EMPTY_SWAP_MS)
            swapOverlays()
        }
    }

    /** The next decodable picture in the shuffled order, trying each file at most once. */
    private suspend fun decodeNext(order: Slideshow<File>, w: Int, h: Int): Bitmap? {
        repeat(order.size) {
            val file = order.next() ?: return null
            decodeOffMain(file, w, h)?.let { return it }
        }
        return null
    }

    /** Decodes on Dispatchers.IO. If the dream stops mid-decode, the finished bitmap is recycled, not leaked. */
    private suspend fun decodeOffMain(file: File, w: Int, h: Int): Bitmap? {
        val box = AtomicReference<Bitmap?>()
        try {
            withContext(Dispatchers.IO) { box.set(Pictures.decode(file, w, h)) }
        } catch (e: CancellationException) {
            box.getAndSet(null)?.recycle()
            throw e
        }
        return box.getAndSet(null)
    }

    private fun show(bitmap: Bitmap, w: Int, h: Int) {
        val first = front == null
        val incoming = if (front === pictureA) pictureB else pictureA
        zooms.remove(incoming)?.cancel()
        shown.remove(incoming)?.recycle() // normally already released after the last crossfade

        incoming.setImageBitmap(bitmap)
        shown[incoming] = bitmap
        incoming.alpha = 0f
        incoming.scaleX = 1f
        incoming.scaleY = 1f
        // Vary where the slow zoom heads, so consecutive pictures don't all push into the centre.
        incoming.pivotX = w * PIVOTS[Random.nextInt(PIVOTS.size)]
        incoming.pivotY = h * PIVOTS[Random.nextInt(PIVOTS.size)]
        incoming.bringToFront()
        front = incoming

        zooms[incoming] = ObjectAnimator.ofPropertyValuesHolder(
            incoming,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, ZOOM),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, ZOOM),
        ).apply {
            duration = DISPLAY_MS + FADE_MS // keeps moving through the next crossfade: no stop before the cut
            interpolator = LinearInterpolator()
            start()
        }
        fade?.cancel()
        fade = ObjectAnimator.ofFloat(incoming, View.ALPHA, 0f, 1f).apply {
            duration = FADE_MS
            start()
        }
        if (!first) swapOverlays()
    }

    /** After a crossfade: the picture underneath is fully covered, so free it. */
    private fun releaseHidden() {
        val hidden = if (front === pictureA) pictureB else pictureA
        zooms.remove(hidden)?.cancel()
        hidden.setImageDrawable(null)
        hidden.alpha = 0f
        shown.remove(hidden)?.recycle()
    }

    // Overlays

    private fun swapOverlays() {
        overlaysAtEnd = !overlaysAtEnd
        val views = listOf(clock, clockScrim, weatherRow, weatherScrim)
        val outMs = resources.getInteger(R.integer.den_motion_fade).toLong() + 200L
        views.forEach { v ->
            v.animate().cancel()
            v.animate().alpha(0f).setDuration(outMs).apply {
                if (v === clock) {
                    withEndAction {
                        applyOverlaySide()
                        views.forEach { it.animate().alpha(1f).setDuration(outMs + 200L).start() }
                    }
                }
            }.start()
        }
    }

    private fun applyOverlaySide() {
        val end = overlaysAtEnd
        val side = if (end) Gravity.END else Gravity.START
        val other = if (end) Gravity.START else Gravity.END

        (clock.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.BOTTOM or side
        clock.gravity = side
        clock.requestLayout()
        (clockScrim.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.BOTTOM or side
        clockScrim.background =
            scrims[if (end) R.drawable.dream_scrim_bottom_end else R.drawable.dream_scrim_bottom_start]
        clockScrim.requestLayout()

        (weatherRow.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or other
        weatherRow.requestLayout()
        (weatherScrim.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or other
        weatherScrim.background =
            scrims[if (end) R.drawable.dream_scrim_top_start else R.drawable.dream_scrim_top_end]
        weatherScrim.requestLayout()
    }

    private fun updateClock() {
        if (!attached) return
        val now = LocalDateTime.now()
        time.text = DreamClock.time(now, DateFormat.is24HourFormat(this))
        date.text = DreamClock.date(now)
    }

    // Weather

    private suspend fun runWeather() {
        weather = client.cached()
        renderWeather()
        while (true) {
            client.fetch()?.let { weather = it }
            renderWeather()
            delay(WeatherRules.REFRESH_MS)
        }
    }

    /** Shows the last reading if it is under 3 hours old; otherwise hides the weather (the clock stays). */
    private fun renderWeather() {
        if (!attached) return
        val w = weather?.takeIf { WeatherRules.isFresh(it.fetchedAt, System.currentTimeMillis()) }
        val visibility = if (w != null) View.VISIBLE else View.INVISIBLE
        weatherRow.visibility = visibility
        weatherScrim.visibility = visibility
        if (w == null) return

        val kind = WeatherCodes.of(w.code, w.isDay)
        val place = getString(R.string.den_weather_city)
        temp.text = WeatherRules.temperature(w.temperatureC)
        if (kind != null) {
            weatherIcon.setImageResource(kind.icon.drawable)
            weatherIcon.visibility = View.VISIBLE
            weatherText.text = getString(R.string.dream_weather_line, kind.summary, place)
        } else {
            weatherIcon.visibility = View.GONE
            weatherText.text = place
        }
    }

    private companion object {
        const val PICTURES_DIR = "screensaver"
        const val DISPLAY_MS = 20_000L
        const val FADE_MS = 1_500L
        const val ZOOM = 1.06f
        const val EMPTY_SWAP_MS = 60_000L
        val PIVOTS = floatArrayOf(0.3f, 0.5f, 0.7f)
    }
}
