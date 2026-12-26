package app.lumicare

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class LightingTest {
    private val noon = Instant.parse("2026-03-21T12:07:00Z")

    @Test fun roundsOnlyValidCoordinatesAndKeepsThemOutOfTextLogs() {
        assertEquals(LightPoint(108, 1067), LightPoint.from(10.779, 106.699))
        assertEquals(LightPoint(-339, -706), LightPoint.from(-33.9, -70.6))
        assertEquals(LightPoint(900, 1800), LightPoint.from(90.0, 180.0))
        assertNull(LightPoint.from(Double.NaN, 0.0))
        assertNull(LightPoint.from(0.0, Double.POSITIVE_INFINITY))
        assertNull(LightPoint.from(-90.001, 0.0))
        assertNull(LightPoint.from(0.0, 180.001))
        assertEquals("LightPoint", LightPoint(108, 1067).toString())
    }

    @Test fun automaticModeUsesOfflineCityIncludingLegacyNames() {
        assertTrue(lightZones.size >= 418)
        assertEquals(LightPoint(108, 1067), systemLightPoint(ZoneId.of("Asia/Ho_Chi_Minh"), noon))
        assertEquals(lightZones["Asia/Ho_Chi_Minh"], lightZones["Asia/Saigon"])
        assertEquals(LightPoint(558, 376), systemLightPoint(ZoneId.of("Europe/Moscow"), noon))
        assertEquals(LightPoint(0, 825), systemLightPoint(ZoneOffset.ofHoursMinutes(5, 30), noon))
        assertEquals(LightPoint(0, -1500), systemLightPoint(ZoneOffset.ofHours(14), noon))
    }

    @Test fun oppositeLongitudesHaveOppositeLightAtEquinox() {
        val equator = LightPoint(0, 0)
        assertTrue(solarElevation(noon, equator) > 88)
        assertTrue(solarElevation(noon, LightPoint(0, 1800)) < -88)
        assertEquals(solarElevation(noon, LightPoint(0, 1800)), solarElevation(noon, LightPoint(0, -1800)), 1e-8)
    }

    @Test fun eastSeesSunriseBeforeGreenwich() {
        val time = Instant.parse("2026-03-21T00:06:00Z")
        assertTrue(solarElevation(time, LightPoint(0, 0)) < -88)
        assertTrue(lightFromElevation(solarElevation(time, LightPoint(0, 900))).twilight > 0.95f)
    }

    @Test fun bothPolesHaveContinuousDayAndNightInOppositeSeasons() {
        for (hour in 0L..23L) {
            val june = Instant.parse("2026-06-21T00:00:00Z").plusSeconds(hour * 3600)
            val december = Instant.parse("2026-12-21T00:00:00Z").plusSeconds(hour * 3600)
            for (pole in listOf(-900, 900)) {
                val point = LightPoint(pole, 0)
                val sign = if (pole > 0) 1 else -1
                assertEquals(sign * 23.44, solarElevation(june, point), 0.25)
                assertEquals(-sign * 23.44, solarElevation(december, point), 0.25)
            }
        }
    }

    @Test fun lightIsSmoothAndBoundedWithWarmHorizon() {
        assertEquals(Lighting(0f, 0f), lightFromElevation(-20.0))
        assertEquals(Lighting(1f, 0f), lightFromElevation(20.0))
        assertEquals(1f, lightFromElevation(-0.833).twilight, .0001f)
        var previous = 0f
        for (i in -900..900) {
            val current = lightFromElevation(i / 10.0)
            assertTrue(current.daylight in previous..1f)
            assertTrue(current.daylight - previous < .01f)
            assertTrue(current.twilight in 0f..1f)
            previous = current.daylight
        }
    }

    @Test fun leapDayAndDateChangeHaveNoAbruptLightJump() {
        val before = Instant.parse("2028-02-29T23:59:59Z")
        val after = before.plusSeconds(1)
        val point = LightPoint(550, 900)
        assertEquals(solarElevation(before, point), solarElevation(after, point), .01)
    }
}
