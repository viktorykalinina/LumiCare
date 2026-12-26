package app.lumicare

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class SleepTest {
    private val date = LocalDate.of(2026, 3, 29)
    private val midnight = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun at(minute: Int) = midnight + minute * SLEEP_MINUTE
    private fun interval(start: Int, end: Int, nap: Boolean = false) = SleepInterval(at(start), at(end), nap)
    private fun recorded(vararg intervals: SleepInterval) = Day(sleep = intervals.toList())

    @Test fun overlapAndNapAreCountedExactlyOnce() {
        val night = interval(-120, 360)
        val day = recorded(interval(300, 390), night, night, interval(800, 830, true))
        assertEquals(540, day.slept)
        assertEquals(510, day.replaceSleep(day.sleep.last(), null).slept)
        assertEquals(480, recorded(night).replaceSleep(null, night).slept)
        assertThrows(IllegalArgumentException::class.java) { day.replaceSleep(interval(0, 120), null) }
    }

    @Test fun missingOrNapOnlyDoesNotTriggerSleepDebt() {
        assertNull(Day().sleepMood())
        assertNull(recorded(interval(100, 120, true)).sleepMood())
        assertEquals(Mood.SLEEPY, recorded(interval(0, 360)).sleepMood())
        assertNull(recorded(interval(0, 361)).sleepMood())
        assertNull(recorded(interval(0, 599)).sleepMood())
        assertEquals(Mood.HEADACHE, recorded(interval(0, 600)).sleepMood())
        val custom = recorded(interval(0, 600)).withGoals(Goals(sleepTarget = 550))
        assertNull(custom.sleepMood())
    }

    @Test fun wakeDateAndElapsedDurationFollowClockChanges() {
        val zone = ZoneId.of("Europe/Berlin")
        fun entry(a: String, b: String) =
            sleepEntry(date, LocalTime.parse(a), LocalTime.parse(b), false, zone, at(720))
        val result = entry("23:00", "07:00")!!
        assertEquals(420, recorded(result).slept)
        assertEquals(date, Instant.ofEpochMilli(result.end).atZone(zone).toLocalDate())
        assertEquals(date.minusDays(1), Instant.ofEpochMilli(result.start).atZone(zone).toLocalDate())
        assertNull(entry("02:20", "06:00"))
        assertNull(entry("03:00", "16:00"))
        assertNull(entry("08:00", "08:00"))
    }

    @Test fun phoneMergesShortInterruptionsAndRemovesOnsetDelayOnce() {
        fun events(second: Int) = listOf(
            ScreenEvent(at(-150), false), ScreenEvent(at(-30), true),
            ScreenEvent(at(second), false), ScreenEvent(at(350), true),
            ScreenEvent(at(600), false), ScreenEvent(at(612), true),
            ScreenEvent(at(700), false)
        )
        assertEquals(listOf(interval(-140, 350)), screenSleep(events(-29), date, ZoneOffset.UTC))
        assertEquals(listOf(interval(-18, 350)), screenSleep(events(-28), date, ZoneOffset.UTC))
    }

    @Test fun phoneDoesNotGuessAcrossShutdownOrAmbiguousTransitions() {
        val base = listOf(ScreenEvent(at(-30), false), ScreenEvent(at(60), true))
        for (gap in listOf(ScreenEvent(at(0), null), ScreenEvent(at(-30), true))) {
            assertTrue(screenSleep(base + gap, date, ZoneOffset.UTC).isEmpty())
        }
        val repeated = base + ScreenEvent(at(0), false)
        assertEquals(listOf(interval(10, 60)), screenSleep(repeated, date, ZoneOffset.UTC))
    }

    @Test fun watchKeepsOnlyKnownSleepStagesAndEditsClipInterruptions() {
        val parts = listOf(SleepGap(at(-120), at(0)), SleepGap(at(-10), at(10)), SleepGap(at(40), at(320)))
        val watch = watchSleep(at(-60), at(300), parts)!!
        assertEquals(listOf(SleepGap(at(10), at(40))), watch.gaps)
        assertEquals(330, recorded(watch).slept)
        assertEquals(360, recorded(watch, interval(10, 40)).slept)
        assertNull(watchSleep(at(-60), at(300), emptyList()))
        assertEquals(360, recorded(watchSleep(at(-60), at(300), null)!!).slept)
        val trimmed = sleepEntry(date, LocalTime.of(0, 20), LocalTime.of(3, 0), false, ZoneOffset.UTC,
            at(400), watch)!!
        assertEquals(140, recorded(trimmed).slept)
    }
}
