package com.abisheik.den.dream

import androidx.annotation.DrawableRes
import com.abisheik.den.R
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.roundToInt

/** One weather reading. [code] is the WMO weather code, or -1 when the response had none. [isDay]: daylight at the place. */
data class Weather(val temperatureC: Double, val code: Int, val fetchedAt: Long, val isDay: Boolean = true)

/** Parses Open-Meteo's `current=temperature_2m,weather_code,is_day` response. Pure. */
object WeatherParser {
    fun parse(json: String, fetchedAt: Long): Weather? = try {
        val current = JSONObject(json).optJSONObject("current")
        val temp = current?.optDouble("temperature_2m", Double.NaN) ?: Double.NaN
        if (current == null || temp.isNaN() || temp.isInfinite()) {
            null
        } else {
            val code = if (current.has("weather_code")) current.optInt("weather_code", -1) else -1
            // No is_day in the response (older cache, other servers): assume daytime, as before.
            val isDay = !current.has("is_day") || current.optInt("is_day", 1) != 0
            Weather(temp, code, fetchedAt, isDay)
        }
    } catch (e: JSONException) {
        null
    }
}

/** Material weather icons (`dream_ic_*`). */
enum class WeatherIcon(@DrawableRes val drawable: Int) {
    SUNNY(R.drawable.dream_ic_sunny),
    PARTLY_CLOUDY(R.drawable.dream_ic_partly_cloudy),
    CLOUD(R.drawable.dream_ic_cloud),
    FOG(R.drawable.dream_ic_fog),
    RAIN(R.drawable.dream_ic_rain),
    THUNDERSTORM(R.drawable.dream_ic_thunderstorm),
    SNOW(R.drawable.dream_ic_snow),
    CLEAR_NIGHT(R.drawable.dream_ic_clear_night),
    PARTLY_CLOUDY_NIGHT(R.drawable.dream_ic_partly_cloudy_night),
}

data class WeatherKind(val summary: String, val icon: WeatherIcon)

/**
 * WMO weather code (0–99) to a short summary and an icon. Pure. Open-Meteo sends a subset (0–3, 45, 48,
 * 51–57, 61–67, 71–77, 80–86, 95–99); the rest of the WMO table is mapped too, coarsely.
 */
object WeatherCodes {
    /** As [of], with the moon instead of the sun at night. */
    fun of(code: Int, isDay: Boolean): WeatherKind? = of(code)?.let { kind ->
        if (isDay) kind else when (kind.icon) {
            WeatherIcon.SUNNY -> kind.copy(icon = WeatherIcon.CLEAR_NIGHT)
            WeatherIcon.PARTLY_CLOUDY -> kind.copy(icon = WeatherIcon.PARTLY_CLOUDY_NIGHT)
            else -> kind
        }
    }

    fun of(code: Int): WeatherKind? = when (code) {
        0 -> WeatherKind("Clear", WeatherIcon.SUNNY)
        1 -> WeatherKind("Mainly clear", WeatherIcon.SUNNY)
        2 -> WeatherKind("Partly cloudy", WeatherIcon.PARTLY_CLOUDY)
        3 -> WeatherKind("Overcast", WeatherIcon.CLOUD)
        4 -> WeatherKind("Smoke", WeatherIcon.FOG)
        5 -> WeatherKind("Haze", WeatherIcon.FOG)
        in 6..9 -> WeatherKind("Dust", WeatherIcon.FOG)
        10 -> WeatherKind("Mist", WeatherIcon.FOG)
        11, 12, in 40..49 -> WeatherKind("Fog", WeatherIcon.FOG)
        17, 29, in 91..99 -> WeatherKind("Thunderstorm", WeatherIcon.THUNDERSTORM)
        56, 57 -> WeatherKind("Freezing drizzle", WeatherIcon.RAIN)
        in 50..59 -> WeatherKind("Drizzle", WeatherIcon.RAIN)
        65 -> WeatherKind("Heavy rain", WeatherIcon.RAIN)
        66, 67 -> WeatherKind("Freezing rain", WeatherIcon.RAIN)
        in 60..69 -> WeatherKind("Rain", WeatherIcon.RAIN)
        in 70..79 -> WeatherKind("Snow", WeatherIcon.SNOW)
        80, 81 -> WeatherKind("Showers", WeatherIcon.RAIN)
        82 -> WeatherKind("Heavy rain", WeatherIcon.RAIN)
        in 83..90 -> WeatherKind("Snow showers", WeatherIcon.SNOW)
        in 13..39 -> WeatherKind("Cloudy", WeatherIcon.CLOUD)
        else -> null
    }
}

/** When the weather is fresh enough to show, and how it reads. Pure. */
object WeatherRules {
    const val MAX_AGE_MS = 3 * 60 * 60 * 1000L
    const val REFRESH_MS = 30 * 60 * 1000L

    /** Fresh when fetched at most 3 hours ago. A fetch time in the future (clock moved back) is not fresh. */
    fun isFresh(fetchedAt: Long, now: Long): Boolean {
        val age = now - fetchedAt
        return fetchedAt > 0 && age in 0..MAX_AGE_MS
    }

    /** "30°". Never "-0°". */
    fun temperature(celsius: Double): String = "${celsius.roundToInt()}°"
}
