package com.abisheik.den.dream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherParserTest {
    // A real Open-Meteo response shape for the request in WeatherClient.URL_CHENNAI.
    private val fixture = """
        {"latitude":13.125,"longitude":80.25,"generationtime_ms":0.03,"utc_offset_seconds":19800,
         "timezone":"Asia/Kolkata","timezone_abbreviation":"GMT+5:30","elevation":9.0,
         "current_units":{"time":"iso8601","interval":"seconds","temperature_2m":"°C","weather_code":"wmo code"},
         "current":{"time":"2026-12-05T14:45","interval":900,"temperature_2m":29.6,"weather_code":3}}
    """.trimIndent()

    @Test fun parsesCurrentTemperatureAndCode() {
        assertEquals(Weather(29.6, 3, 1234L), WeatherParser.parse(fixture, 1234L))
    }

    @Test fun integerTemperature() {
        val w = WeatherParser.parse("""{"current":{"temperature_2m":30,"weather_code":0}}""", 1L)
        assertEquals(Weather(30.0, 0, 1L), w)
    }

    @Test fun missingCodeKeepsTemperature() {
        assertEquals(Weather(28.0, -1, 5L), WeatherParser.parse("""{"current":{"temperature_2m":28.0}}""", 5L))
    }

    @Test fun badInputIsNull() {
        assertNull(WeatherParser.parse("", 1L))
        assertNull(WeatherParser.parse("not json", 1L))
        assertNull(WeatherParser.parse("""{"error":true,"reason":"bad"}""", 1L))
        assertNull(WeatherParser.parse("""{"current":{"weather_code":3}}""", 1L))
        assertNull(WeatherParser.parse("""{"current":{"temperature_2m":null,"weather_code":3}}""", 1L))
        assertNull(WeatherParser.parse("""{"current":{"temperature_2m":"warm","weather_code":3}}""", 1L))
        assertNull(WeatherParser.parse("""{"current":[]}""", 1L))
    }
}

class WeatherCodesTest {
    private fun summary(code: Int) = WeatherCodes.of(code)?.summary
    private fun icon(code: Int) = WeatherCodes.of(code)?.icon

    @Test fun clearAndClouds() {
        assertEquals("Clear", summary(0)); assertEquals(WeatherIcon.SUNNY, icon(0))
        assertEquals("Mainly clear", summary(1)); assertEquals(WeatherIcon.SUNNY, icon(1))
        assertEquals("Partly cloudy", summary(2)); assertEquals(WeatherIcon.PARTLY_CLOUDY, icon(2))
        assertEquals("Overcast", summary(3)); assertEquals(WeatherIcon.CLOUD, icon(3))
    }

    @Test fun hazeMistAndFog() {
        assertEquals("Haze", summary(5)); assertEquals(WeatherIcon.FOG, icon(5))
        assertEquals("Smoke", summary(4))
        assertEquals("Mist", summary(10))
        for (c in listOf(45, 48)) {
            assertEquals("Fog", summary(c)); assertEquals(WeatherIcon.FOG, icon(c))
        }
    }

    @Test fun drizzle() {
        for (c in listOf(51, 53, 55)) {
            assertEquals("Drizzle", summary(c)); assertEquals(WeatherIcon.RAIN, icon(c))
        }
        assertEquals("Freezing drizzle", summary(56)); assertEquals("Freezing drizzle", summary(57))
    }

    @Test fun rainAndShowers() {
        assertEquals("Rain", summary(61)); assertEquals("Rain", summary(63))
        assertEquals("Heavy rain", summary(65))
        assertEquals("Freezing rain", summary(66)); assertEquals("Freezing rain", summary(67))
        assertEquals("Showers", summary(80)); assertEquals("Showers", summary(81))
        assertEquals("Heavy rain", summary(82))
        for (c in listOf(61, 63, 65, 66, 67, 80, 81, 82)) assertEquals(WeatherIcon.RAIN, icon(c))
    }

    @Test fun snow() {
        for (c in listOf(71, 73, 75, 77)) {
            assertEquals("Snow", summary(c)); assertEquals(WeatherIcon.SNOW, icon(c))
        }
        for (c in listOf(85, 86)) {
            assertEquals("Snow showers", summary(c)); assertEquals(WeatherIcon.SNOW, icon(c))
        }
    }

    @Test fun thunderstorm() {
        for (c in listOf(95, 96, 99)) {
            assertEquals("Thunderstorm", summary(c)); assertEquals(WeatherIcon.THUNDERSTORM, icon(c))
        }
    }

    @Test fun everyWmoCodeMapsAndUnknownIsNull() {
        for (c in 0..99) assertTrue("code $c", WeatherCodes.of(c) != null)
        assertNull(WeatherCodes.of(-1))
        assertNull(WeatherCodes.of(100))
    }
}

class WeatherRulesTest {
    private val hour = 60 * 60 * 1000L
    private val now = 1_800_000_000_000L

    @Test fun freshUpToThreeHours() {
        assertTrue(WeatherRules.isFresh(now, now))
        assertTrue(WeatherRules.isFresh(now - 30 * 60 * 1000L, now))
        assertTrue(WeatherRules.isFresh(now - 3 * hour, now))
    }

    @Test fun staleAfterThreeHours() {
        assertFalse(WeatherRules.isFresh(now - 3 * hour - 1, now))
        assertFalse(WeatherRules.isFresh(now - 24 * hour, now))
    }

    @Test fun noDataOrFutureFetchIsNotFresh() {
        assertFalse(WeatherRules.isFresh(0L, now))
        assertFalse(WeatherRules.isFresh(now + hour, now))
    }

    @Test fun temperatureRoundsAndNeverShowsMinusZero() {
        assertEquals("30°", WeatherRules.temperature(29.6))
        assertEquals("29°", WeatherRules.temperature(29.4))
        assertEquals("0°", WeatherRules.temperature(-0.4))
        assertEquals("-3°", WeatherRules.temperature(-2.6))
    }

    @Test fun nightIsReadFromIsDay() {
        val night = WeatherParser.parse("""{"current":{"temperature_2m":27.4,"weather_code":0,"is_day":0}}""", 1L)
        org.junit.Assert.assertEquals(false, night?.isDay)
        val noFlag = WeatherParser.parse("""{"current":{"temperature_2m":27.4,"weather_code":0}}""", 1L)
        org.junit.Assert.assertEquals(true, noFlag?.isDay)
    }

    @Test fun moonAtNightForClearAndPartlyCloudy() {
        org.junit.Assert.assertEquals(WeatherIcon.CLEAR_NIGHT, WeatherCodes.of(0, isDay = false)?.icon)
        org.junit.Assert.assertEquals(WeatherIcon.CLEAR_NIGHT, WeatherCodes.of(1, isDay = false)?.icon)
        org.junit.Assert.assertEquals(WeatherIcon.PARTLY_CLOUDY_NIGHT, WeatherCodes.of(2, isDay = false)?.icon)
        org.junit.Assert.assertEquals(WeatherIcon.CLOUD, WeatherCodes.of(3, isDay = false)?.icon)
        org.junit.Assert.assertEquals(WeatherIcon.SUNNY, WeatherCodes.of(0, isDay = true)?.icon)
    }
}
