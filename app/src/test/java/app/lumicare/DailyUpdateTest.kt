package app.lumicare

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DailyUpdateTest {
    private val day = LocalDate.of(2026,12,26)

    @Test fun emptyRefreshPreservesLastReadTotalUntilExplicitDisconnect() {
        val j = Journal(linked=true).update(day) { it.addMeal(220).withImport(1324).copy(confirmed=true) }
        assertEquals(j, j.refreshNutrition(day, null))
        assertEquals(220, j.unlink(day).day(day).kcal)
        assertEquals(1920, j.refreshNutrition(day,1920).day(day).kcal)
        assertEquals(220, j.unlink(day).refreshNutrition(day,1920).day(day).kcal)
    }
}
