package com.abisheik.den.dream

import com.abisheik.den.R

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The configured city's current weather (res/values/den_config.xml) from Open-Meteo (no key, no account), with the last good result cached in
 * SharedPreferences. Only the screensaver calls it: at dream start and every 30 minutes while dreaming.
 */
class WeatherClient(context: Context) {
    private val app = context.applicationContext
    /** The place from res/values/den_config.xml. */
    private val url = forecastUrl(
        app.getString(R.string.den_weather_latitude),
        app.getString(R.string.den_weather_longitude),
    )
    private val prefs by lazy { app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    /** The cached reading, fresh or not (the caller applies [WeatherRules.isFresh]). */
    suspend fun cached(): Weather? = withContext(Dispatchers.IO) {
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L || !prefs.contains(KEY_TEMP)) {
            null
        } else {
            Weather(prefs.getFloat(KEY_TEMP, 0f).toDouble(), prefs.getInt(KEY_CODE, -1), at, prefs.getBoolean(KEY_DAY, true))
        }
    }

    /** Fetches, caches and returns the current reading; null on any failure. */
    suspend fun fetch(): Weather? = withContext(Dispatchers.IO) {
        val body = get() ?: return@withContext null
        val weather = WeatherParser.parse(body, System.currentTimeMillis()) ?: return@withContext null
        prefs.edit()
            .putFloat(KEY_TEMP, weather.temperatureC.toFloat())
            .putInt(KEY_CODE, weather.code)
            .putBoolean(KEY_DAY, weather.isDay)
            .putLong(KEY_AT, weather.fetchedAt)
            .apply()
        weather
    }

    private fun get(): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Den")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { input ->
                val bytes = input.readBytes()
                if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
            }
        } catch (e: IOException) {
            null
        } catch (e: RuntimeException) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        /** Open-Meteo's current weather for a place (decimal degrees). */
        fun forecastUrl(latitude: String, longitude: String): String =
            "https://api.open-meteo.com/v1/forecast?latitude=${latitude.trim()}&longitude=${longitude.trim()}" +
                "&current=temperature_2m,weather_code,is_day&timezone=auto"
        private const val TIMEOUT_MS = 10_000
        private const val MAX_BYTES = 64 * 1024
        private const val PREFS = "dream_weather"
        private const val KEY_DAY = "is_day"
        private const val KEY_TEMP = "temp_c"
        private const val KEY_CODE = "code"
        private const val KEY_AT = "fetched_at"
    }
}
