package com.abisheik.den.ui.home

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.Disposable
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.abisheik.den.R
import com.abisheik.den.media.ResumeItem
import com.abisheik.den.ui.posters.AppLogos
import com.abisheik.den.ui.posters.PosterRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/** When the hero is expanded. Pure, so it is JVM-tested. */
object HeroRules {
    /** Where focus is, as the hero sees it. */
    enum class Focus {
        /** A card of the Continue watching row. */
        RESUME_ROW,

        /** A pill in the top bar. */
        BAR,

        /** A tile or card of any row below Continue watching. */
        OTHER_ROW,

        /** Nowhere Home owns (a refresh in progress, a panel): keep the hero as it is. */
        NONE,
    }

    fun expanded(focus: Focus, current: Boolean): Boolean = when (focus) {
        Focus.RESUME_ROW, Focus.BAR -> true
        Focus.OTHER_ROW -> false
        Focus.NONE -> current
    }
}

/**
 * The hero above the rows: the focused Continue watching item's picture, title, episode line or time left, app logo
 * and a Resume chip. It lives in Home's `heroContainer`, which is only [R.dimen.den_hero_band_h] tall: the full hero
 * draws past it, and while it is expanded the rows below are moved down by translation. So expanding and collapsing is
 * a render-thread animation that never lays anything out and never touches focus.
 */
class Hero(
    private val container: FrameLayout,
    /** The view holding the rows list: moved down while the hero is expanded. */
    private val rowsFrame: View,
    private val loader: ImageLoader,
    private val logos: AppLogos,
) {
    private val res = container.resources
    private val root: View = LayoutInflater.from(container.context).inflate(R.layout.home_hero, container, false)
    private val full: View = root.findViewById(R.id.heroFull)
    private val art: HeroArt = root.findViewById(R.id.heroArt)
    private val text: View = root.findViewById(R.id.heroText)
    private val logo: ImageView = root.findViewById(R.id.heroLogo)
    private val title: TextView = root.findViewById(R.id.heroTitle)
    private val detail: TextView = root.findViewById(R.id.heroDetail)
    private val band: TextView = root.findViewById(R.id.heroBand)

    private val handler = Handler(Looper.getMainLooper())
    private val ease = DecelerateInterpolator(1.6f)
    private val bandH = res.getDimensionPixelSize(R.dimen.den_hero_band_h)
    /** How far the rows move down while expanded. */
    private val shift = (res.getDimensionPixelSize(R.dimen.den_hero_h) - bandH).toFloat()
    private val imageW = res.getDimensionPixelSize(R.dimen.home_hero_image_w).coerceAtMost(MAX_W)
    private val imageH = res.getDimensionPixelSize(R.dimen.den_hero_h).coerceAtMost(MAX_H)
    private val logoH = res.getDimensionPixelSize(R.dimen.home_hero_logo_h)
    private val focusMs = res.getInteger(R.integer.den_motion_focus).toLong()
    private val moveMs = res.getInteger(R.integer.den_motion_move).toLong()

    /** True while there is a Continue watching row (else the hero is gone). */
    var present = false
        private set
    var expanded = true
        private set

    private var shown: ResumeItem? = null
    private var pending: ResumeItem? = null
    private var imageUri: String? = null
    private var imageDone = false
    private var request: Disposable? = null
    private var logoJob: Job? = null
    private var started = false

    private val showPending = Runnable { pending?.let { show(it, fade = true) } }

    init {
        container.addView(root)
        container.clipChildren = false
        container.clipToPadding = false
        (container.parent as? ViewGroup)?.clipChildren = false
        container.isFocusable = false
        container.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        container.layoutParams = container.layoutParams.apply { height = bandH }
        container.visibility = View.GONE
    }

    fun start() {
        if (started) return
        started = true
        // A picture that was still loading when Home stopped loads now.
        if (imageUri != null && !imageDone) loadImage(imageUri, force = true)
    }

    /** Home stopped: no timers, no requests. */
    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(showPending)
        pending = null
        if (!imageDone) {
            request?.dispose()
            request = null
        }
        art.finishAnimations()
    }

    fun destroy() {
        stop()
        request?.dispose()
        logoJob?.cancel()
    }

    /**
     * Home's rows changed. [items] is the Continue watching row (empty: no hero); [focusedKey] is the key of the item
     * focus is on, if any. A refresh that keeps the shown item only updates its text, so nothing flickers.
     */
    fun bind(items: List<ResumeItem>, focusedKey: String?, animate: Boolean) {
        if (items.isEmpty()) {
            if (present) setPresent(false, animate)
            return
        }
        if (!present) setPresent(true, animate)
        val focused = focusedKey?.let { k -> items.firstOrNull { it.key == k } }
        val current = shown?.let { s -> items.firstOrNull { it.key == s.key } }
        pending = pending?.let { p -> items.firstOrNull { it.key == p.key } }
        when {
            focused != null && focused.key != shown?.key -> show(focused, fade = shown != null)
            current == null -> show(focused ?: items.first(), fade = shown != null)
            current != shown -> show(current, fade = false)
        }
    }

    /** Focus settled on [item]: show it in [R.integer.den_motion_focus] ms, unless focus moves on first. */
    fun focusOn(item: ResumeItem) {
        handler.removeCallbacks(showPending)
        if (item.key == shown?.key) {
            pending = null
            if (item != shown) show(item, fade = false)
            return
        }
        pending = item
        handler.postDelayed(showPending, focusMs)
    }

    fun setExpanded(value: Boolean, animate: Boolean) {
        if (value == expanded) return
        expanded = value
        if (!present) return
        rowsFrame.animate().cancel()
        val target = if (value) shift else 0f
        if (animate) {
            rowsFrame.animate().translationY(target).setDuration(moveMs).setInterpolator(ease).start()
        } else {
            rowsFrame.translationY = target
        }
        applyLook(animate)
    }

    private fun setPresent(value: Boolean, animate: Boolean) {
        present = value
        rowsFrame.animate().cancel()
        if (value) {
            container.visibility = View.VISIBLE
            applyLook(animate = false)
            val target = if (expanded) shift else 0f
            if (animate) {
                // The band now takes room above the rows: start where they are on screen, then move into place.
                rowsFrame.translationY -= bandH
                rowsFrame.animate().translationY(target).setDuration(moveMs).setInterpolator(ease).start()
            } else {
                rowsFrame.translationY = target
            }
        } else {
            handler.removeCallbacks(showPending)
            pending = null
            shown = null
            request?.dispose()
            request = null
            imageUri = null
            imageDone = false
            art.set(null, animate = false)
            logoJob?.cancel()
            container.visibility = View.GONE
            if (animate) {
                rowsFrame.translationY += bandH
                rowsFrame.animate().translationY(0f).setDuration(moveMs).setInterpolator(ease).start()
            } else {
                rowsFrame.translationY = 0f
            }
        }
    }

    /** The full hero or the band, as [expanded] says. */
    private fun applyLook(animate: Boolean) {
        full.animate().cancel()
        band.animate().cancel()
        val fullTo = if (expanded) 1f else 0f
        // The collapsed band shows no title: while focus is on the app rows, a show's name up there only confuses.
        val bandTo = 0f
        if (expanded) full.visibility = View.VISIBLE
        if (!animate) {
            full.alpha = fullTo
            band.alpha = bandTo
            settleVisibility()
            return
        }
        // Quicker than the rows' move, so the old content is gone before the rows pass over it.
        full.animate().alpha(fullTo).setDuration(focusMs).withEndAction { settleVisibility() }.start()
        band.animate().alpha(bandTo).setDuration(focusMs).start()
    }

    private fun settleVisibility() {
        full.visibility = if (expanded) View.VISIBLE else View.INVISIBLE
        band.visibility = View.INVISIBLE
    }

    private fun show(item: ResumeItem, fade: Boolean) {
        handler.removeCallbacks(showPending)
        pending = null
        val sameItem = item.key == shown?.key
        shown = item
        band.text = item.title
        text.animate().cancel()
        if (fade && !sameItem) {
            // Out, swap, in: the text never changes while visible.
            text.animate().alpha(0f).setDuration(TEXT_OUT_MS).withEndAction {
                shown?.let { setTexts(it) }
                text.animate().alpha(1f).setDuration(focusMs).start()
            }.start()
        } else {
            text.alpha = 1f
            setTexts(item)
        }
        loadImage(item.heroUri, force = false)
    }

    private fun setTexts(item: ResumeItem) {
        if (title.text.toString() != item.title) title.text = item.title
        val line = PosterRules.detail(item)
        if (line == null) {
            detail.visibility = View.GONE
        } else {
            if (detail.text.toString() != line) detail.text = line
            detail.visibility = View.VISIBLE
        }
        if (logo.getTag(R.id.home_tag_logo) != item.packageName || logo.drawable == null) {
            logoJob?.cancel()
            logoJob = logos.bind(logo, item.packageName, logoH)
        }
    }

    private fun loadImage(uri: String?, force: Boolean) {
        if (!force && uri == imageUri) return
        request?.dispose()
        request = null
        imageUri = uri
        imageDone = false
        if (uri.isNullOrBlank()) {
            imageDone = true
            art.set(null, animate = true)
            return
        }
        if (!started) return
        val req = ImageRequest.Builder(container.context)
            .data(uri)
            .size(imageW, imageH)
            .precision(Precision.EXACT)
            .scale(Scale.FILL)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(false)
            .target(
                onSuccess = { drawable ->
                    if (imageUri == uri) {
                        imageDone = true
                        art.set((drawable as? BitmapDrawable)?.bitmap, animate = true)
                    }
                },
                onError = {
                    if (imageUri == uri) {
                        imageDone = true
                        art.set(null, animate = true)
                    }
                },
            )
            .build()
        request = loader.enqueue(req)
        // Not in memory: let the old picture dissolve while the new one loads, so it never sits under the new title.
        if (!imageDone) art.dim()
    }

    private companion object {
        const val MAX_W = 1280
        const val MAX_H = 720
        const val TEXT_OUT_MS = 90L
    }
}

/**
 * The hero picture: a bitmap drawn centre-cropped and faded out over its left half, top and bottom by an alpha mask
 * in the same shader (no offscreen layer), so it melts into the black background and the glow. A new picture fades in
 * over the old one, which is then dropped.
 */
class HeroArt @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private class Layer(val bitmap: Bitmap) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var alpha = 0f
    }

    private var front: Layer? = null
    private var back: Layer? = null
    private var mask: Shader? = null
    private var animator: ValueAnimator? = null
    private val fadeMs = resources.getInteger(R.integer.den_motion_fade).toLong()

    /** Shows [bitmap] (null: nothing), fading it in over what is there. */
    fun set(bitmap: Bitmap?, animate: Boolean) {
        animator?.cancel()
        if (bitmap == null) {
            fadeOut(animate, toAlpha = 0f)
            return
        }
        if (front?.bitmap === bitmap) {
            fadeIn(front!!, animate)
            return
        }
        // Keep whichever of the two current layers shows most as the one underneath.
        val f = front
        val b = back
        back = if (f != null && (b == null || f.alpha >= b.alpha)) f else b
        val layer = Layer(bitmap)
        shade(layer)
        front = layer
        fadeIn(layer, animate)
    }

    /** The picture is changing and the new one isn't here yet: let the old one dissolve towards nothing. */
    fun dim() {
        animator?.cancel()
        fadeOut(animate = true, toAlpha = 0f)
    }

    fun finishAnimations() {
        animator?.end()
    }

    private fun fadeIn(layer: Layer, animate: Boolean) {
        if (!animate) {
            layer.alpha = 1f
            back = null
            invalidate()
            return
        }
        val from = layer.alpha
        animator = ValueAnimator.ofFloat(from, 1f).apply {
            duration = (fadeMs * (1f - from)).toLong().coerceAtLeast(1)
            addUpdateListener {
                layer.alpha = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (front === layer && layer.alpha >= 1f) {
                        back = null
                        invalidate()
                    }
                }
            })
            start()
        }
    }

    private fun fadeOut(animate: Boolean, toAlpha: Float) {
        // One layer left to fade: whichever shows most.
        val f = front
        val b = back
        val layer = if (f != null && (b == null || f.alpha >= b.alpha)) f else b
        front = layer
        back = null
        if (layer == null) return
        if (!animate) {
            front = null
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(layer.alpha, toAlpha).apply {
            duration = fadeMs
            addUpdateListener {
                layer.alpha = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (front === layer && layer.alpha <= 0f) {
                        front = null
                        invalidate()
                    }
                }
            })
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        mask = null
        front?.let { shade(it) }
        back?.let { shade(it) }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        back?.let { draw(canvas, it, w, h) }
        front?.let { draw(canvas, it, w, h) }
    }

    private fun draw(canvas: Canvas, layer: Layer, w: Float, h: Float) {
        if (layer.alpha <= 0f || layer.paint.shader == null) return
        layer.paint.alpha = (layer.alpha * 255).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, w, h, layer.paint)
    }

    /** Builds the layer's shader for the current size: the bitmap, centre-cropped, times the edge mask. */
    private fun shade(layer: Layer) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val bitmap = layer.bitmap
        val scale = max(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - bitmap.width * scale) / 2f, (h - bitmap.height * scale) / 2f)
        }
        val image = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
        layer.paint.shader = ComposeShader(image, edgeMask(w, h), PorterDuff.Mode.DST_IN)
    }

    private fun edgeMask(w: Int, h: Int): Shader = mask ?: run {
        // Eased ramps (no visible band where the fade ends): in over the left half, and at the top and bottom.
        val across = LinearGradient(
            0f, 0f, w.toFloat(), 0f,
            intArrayOf(0x00000000, 0x33000000, 0xB3000000.toInt(), 0xFF000000.toInt()),
            floatArrayOf(0f, 0.18f, 0.36f, 0.5f),
            Shader.TileMode.CLAMP,
        )
        val down = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(0x00000000, 0xFF000000.toInt(), 0xFF000000.toInt(), 0x80000000.toInt(), 0x00000000),
            floatArrayOf(0f, 0.16f, 0.55f, 0.8f, 1f),
            Shader.TileMode.CLAMP,
        )
        ComposeShader(across, down, PorterDuff.Mode.DST_IN).also { mask = it }
    }
}

/**
 * The soft glow behind Home: one radial gradient drawable (no blur) tinted with the focused poster's dominant colour,
 * from Palette on its already-decoded small bitmap (off the main thread, cached per picture). Colour changes animate
 * over [R.integer.den_motion_fade] and start once focus settles.
 */
class HeroGlow(target: View, private val scope: CoroutineScope) {
    private val drawable = GradientDrawable()
    private val handler = Handler(Looper.getMainLooper())
    private val cache = LruCache<String, Int>(CACHE_ENTRIES)
    private val evaluator = ArgbEvaluator()
    private val settleMs = target.resources.getInteger(R.integer.den_motion_focus).toLong()
    private val fadeMs = target.resources.getInteger(R.integer.den_motion_fade).toLong()
    private var color = 0
    private var animator: ValueAnimator? = null
    private var job: Job? = null

    private var wantedKey: String? = null
    private var wantedArt: Bitmap? = null
    private var wantedFallback: Int? = null
    private val settle = Runnable { resolve() }

    init {
        val metrics = target.resources.displayMetrics
        drawable.gradientType = GradientDrawable.RADIAL_GRADIENT
        drawable.setGradientCenter(CENTER_X, CENTER_Y)
        drawable.gradientRadius = max(metrics.widthPixels, metrics.heightPixels) * RADIUS
        apply(0)
        target.background = drawable
    }

    /** Focus is on a poster: [key] names its picture, [art] is it once loaded, [fallback] the no-picture colour. */
    fun follow(key: String?, art: Bitmap?, fallback: Int?) {
        wantedKey = key
        wantedArt = art
        wantedFallback = fallback
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, settleMs)
    }

    /** Focus is on something without a picture (an app tile): the glow fades away. */
    fun clear() {
        wantedKey = null
        wantedArt = null
        wantedFallback = null
        handler.removeCallbacks(settle)
        job?.cancel()
        animateTo(color and 0x00FFFFFF)
    }

    fun stop() {
        handler.removeCallbacks(settle)
        job?.cancel()
        animator?.end()
    }

    private fun resolve() {
        val key = wantedKey ?: return
        cache.get(key)?.let {
            animateTo(tint(it))
            return
        }
        val art = wantedArt
        val fallback = wantedFallback
        when {
            art != null -> {
                job?.cancel()
                job = scope.launch {
                    val rgb = withContext(Dispatchers.Default) { dominant(art) }
                    cache.put(key, rgb)
                    if (wantedKey == key) animateTo(tint(rgb))
                }
            }
            fallback != null -> animateTo(tint(fallback))
            // Still loading: keep the current colour until its picture arrives.
        }
    }

    private fun dominant(bitmap: Bitmap): Int = runCatching {
        if (bitmap.isRecycled) 0 else Palette.from(bitmap).maximumColorCount(PALETTE_COLORS).generate().let { p ->
            // The picture's main colour when it is a real colour (Crunchyroll's orange, Prime Video's blue); when the
            // main colour is white, grey or black (YouTube's white banner), its most vivid accent instead (red).
            val main = p.dominantSwatch
            val pick = if (main != null && GlowColor.colourful(main.hsl)) main
                else p.vibrantSwatch ?: p.darkVibrantSwatch ?: p.lightVibrantSwatch ?: main
            pick?.let { GlowColor.even(it.hsl) } ?: 0
        }
    }.getOrDefault(0)

    /** The colour at the glow's centre: the hue at about 35 % alpha; no colour fades the glow away. */
    private fun tint(rgb: Int): Int = if (rgb == 0) color and 0x00FFFFFF else (rgb and 0x00FFFFFF) or (ALPHA shl 24)

    private fun animateTo(target: Int) {
        animator?.cancel()
        if (target == color) return
        val from = color
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = fadeMs
            addUpdateListener { apply(evaluator.evaluate(it.animatedFraction, from, target) as Int) }
            start()
        }
    }

    private fun apply(c: Int) {
        color = c
        val alpha = c ushr 24
        // A new array each time: GradientDrawable keeps the one it is given.
        drawable.colors = intArrayOf(c, (c and 0x00FFFFFF) or ((alpha * 2 / 5) shl 24), c and 0x00FFFFFF)
    }

    private companion object {
        /** Behind the big title and Your apps, left of centre, like the old launcher's glow. */
        const val CENTER_X = 0.3f
        const val CENTER_Y = 0.42f
        const val RADIUS = 0.6f
        const val ALPHA = 0x73 // ~45 %
        const val PALETTE_COLORS = 12
        const val CACHE_ENTRIES = 64
    }
}

/** Pure colour rules for the glow (HSL as Palette gives it: hue 0..360, saturation and lightness 0..1). */
object GlowColor {
    /** A real colour: saturated enough and neither near-white nor near-black. */
    fun colourful(hsl: FloatArray): Boolean = hsl[1] >= 0.35f && hsl[2] in 0.12f..0.88f

    /** The same hue at an even, clearly visible saturation and lightness, so every app's glow is as strong as the
     *  next (a dark navy banner would otherwise glow far fainter than YouTube's red). Grey stays grey. */
    fun even(hsl: FloatArray): Int {
        val s = if (hsl[1] < 0.12f) hsl[1] else hsl[1].coerceIn(0.6f, 0.9f)
        val l = hsl[2].coerceIn(0.42f, 0.55f)
        return androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(hsl[0], s, l))
    }
}
