package app.lumicare

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StepsSourceTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val date = LocalDate.of(2026, 10, 25)

    @Test fun usesOneAggregateAcrossAllSourcesIncludingClockChange() {
        var calls = 0
        val result = runBlocking {
            StepsSource.totalForDay(date, zone) { start, end ->
                calls++
                assertEquals(Instant.parse("2026-10-24T22:00:00Z"), start)
                assertEquals(25L, Duration.between(start, end).toHours())
                3547L
            }
        }
        assertEquals(1, calls)
        assertEquals(3547, result)
    }

    @Test fun missingCountIsDifferentFromZeroAndOutOfRange() {
        fun total(count: Long?) = runBlocking { StepsSource.totalForDay(date, zone) { _, _ -> count } }
        assertNull(total(null))
        assertEquals(0, total(0L))
        for (bad in listOf(-1L, Long.MAX_VALUE)) {
            assertThrows(IllegalStateException::class.java) { total(bad) }
        }
    }

    @Test fun manualDailyCountReplacesPreviouslyReadTotal() {
        val today = Journal(stepsLinked = true).update(date) { it.copy(steps = 5100, workouts = listOf(5)) }
        val other = today.manualSteps(date, 7200)
        assertFalse(other.stepsLinked)
        assertEquals(7200, other.day(date).steps)
        assertEquals(5, other.day(date).minutes)
        assertEquals(other, other.manualSteps(date, 7200))
        assertNull(other.day(date.plusDays(1)).steps)
        assertNull(other.manualSteps(date, null).day(date).steps)
        assertThrows(IllegalArgumentException::class.java) { today.manualSteps(date, -1) }
        assertThrows(IllegalArgumentException::class.java) { today.manualSteps(date, 1000000) }
    }
}
