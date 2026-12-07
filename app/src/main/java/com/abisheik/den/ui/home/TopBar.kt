package com.abisheik.den.ui.home

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import com.abisheik.den.R
import com.abisheik.den.home.Greeting
import com.abisheik.den.system.NetworkWatcher
import com.abisheik.den.system.Shortcuts
import com.abisheik.den.ui.FocusAnim
import com.abisheik.den.ui.panels.InputsPanel
import com.abisheik.den.ui.panels.QuickPanel
import com.abisheik.den.ui.search.SearchActivity
import com.abisheik.den.ui.settings.LauncherSettingsActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Home's top bar: greeting, clock and date, and the pills. The clock follows the system's time broadcasts and the
 * Wi-Fi pill follows [NetworkWatcher], only between [start] and [stop].
 */
class TopBar(private val activity: Activity, root: View) {
    private val greeting: TextView = root.findViewById(R.id.greeting)
    private val clock: TextView = root.findViewById(R.id.clock)
    private val date: TextView = root.findViewById(R.id.date)
    private val wifi: TextView = root.findViewById(R.id.pillWifi)

    /** The pills, left to right. */
    val pills: List<View> = listOf(
        root.findViewById(R.id.pillSearch),
        root.findViewById(R.id.pillInputs),
        wifi,
        root.findViewById(R.id.pillBluetooth),
        root.findViewById(R.id.pillSettings),
    )

    private var name: String? = null
    private var clockFormat: SimpleDateFormat? = null
    private var dateFormat: SimpleDateFormat? = null
    private var started = false
    private val network = NetworkWatcher(activity) { label -> if (wifi.text != label) wifi.text = label }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // A new zone or a new 12/24 h setting (TIME_CHANGED covers it) needs new formats.
            if (intent.action != Intent.ACTION_TIME_TICK) resetFormats()
            updateTime()
        }
    }

    init {
        val (search, inputs, wifiPill, bluetooth, settings) = pills
        search.setOnClickListener { activity.startActivity(Intent(activity, SearchActivity::class.java)) }
        inputs.setOnClickListener { InputsPanel(activity).show() }
        // OK: the Wi-Fi picker (switch networks). Hold OK: the full network settings page.
        wifiPill.setOnClickListener { Shortcuts.wifiPicker(activity) }
        wifiPill.setOnLongClickListener { Shortcuts.wifi(activity); true }
        bluetooth.setOnClickListener { Shortcuts.bluetooth(activity) }
        settings.setOnClickListener { QuickPanel(activity) { openLauncherSettings() }.show() }
        settings.setOnLongClickListener { openLauncherSettings(); true }
        for (pill in pills) {
            pill.setOnFocusChangeListener { v, focused -> FocusAnim.scale(v, focused, FocusAnim.PILL_SCALE) }
        }
    }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        activity.registerReceiver(timeReceiver, filter)
        resetFormats()
        updateTime()
        network.start()
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { activity.unregisterReceiver(timeReceiver) }
        network.stop()
    }

    /** The name in the greeting, from the store. */
    fun setName(value: String) {
        if (value == name) return
        name = value
        updateTime()
    }

    private fun resetFormats() {
        val locale = Locale.getDefault()
        clockFormat = SimpleDateFormat(if (DateFormat.is24HourFormat(activity)) "HH:mm" else "h:mm", locale)
        dateFormat = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale)
    }

    private fun updateTime() {
        val now = Date()
        clockFormat?.let { setIfChanged(clock, it.format(now)) }
        dateFormat?.let { setIfChanged(date, it.format(now)) }
        val n = name ?: return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        setIfChanged(greeting, Greeting.line(hour, n))
    }

    private fun setIfChanged(view: TextView, text: String) {
        if (view.text.toString() != text) view.text = text
    }

    private fun openLauncherSettings() {
        activity.startActivity(Intent(activity, LauncherSettingsActivity::class.java))
    }
}
