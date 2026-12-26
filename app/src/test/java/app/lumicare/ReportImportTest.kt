package app.lumicare

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReportImportTest {
    private val today = LocalDate.of(2026, 12, 26)

    @Test fun reportReplacesSumOnceAndRetainsPersonalSettingsAndLocalPortions() {
        val goals = Goals(low = 1900, high = 2400)
        val j = Journal(goals = goals, linked = true)
            .update(today) { it.addMeal(340).withImport(540).copy(confirmed = true) }
        val next = j.fromReport(today, 2075)
        assertEquals(goals, next.goals)
        assertFalse(next.linked)
        assertFalse(next.day(today).confirmed)
        assertEquals(2075, next.day(today).kcal)
        assertEquals(622.5, next.day(today).foodWater, 0.001)
        assertEquals(next, next.fromReport(today, 2075))
        assertEquals(340, next.unlink(today).day(today).kcal)
        assertEquals(0, next.day(today.minusDays(1)).kcal)
        assertThrows(IllegalArgumentException::class.java) { j.fromReport(today, 0) }
        assertThrows(IllegalArgumentException::class.java) { j.fromReport(today, 100000) }
    }
}
