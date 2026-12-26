package app.lumicare

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalTest {
    private val date = LocalDate.of(2026, 12, 31)
    private val goals = Goals(low = 1800, high = 2200, habits = listOf("Растяжка", "Чтение"))
    private val start = Day(goals)

    @Test fun incompleteDiaryOrMissingRangeNeverWarns() {
        for (day in listOf(
            start, start.addMeal(100), start.withImport(2600),
            start.copy(confirmed = true), start.withImport(0).copy(confirmed = true),
            Day().addMeal(100).copy(confirmed = true)
        )) {
            assertFalse(day.below)
            assertFalse(day.above)
            assertTrue(day.guidance.isEmpty())
        }
        assertEquals(Mood.CALM, start.mood)
    }

    @Test fun confirmedRangeIncludesBothEndpoints() {
        fun confirmed(kcal: Int) = start.addMeal(kcal).copy(confirmed = true)
        for (kcal in listOf(1800, 2000, 2200)) {
            val day = confirmed(kcal)
            assertEquals(Mood.BRIGHT, day.mood)
            assertTrue(day.guidance.isEmpty())
        }
        val low = confirmed(1799)
        val high = confirmed(2201)
        assertTrue(low.below && !low.above)
        assertTrue(high.above && !high.below)
        assertEquals(Mood.QUIET, low.mood)
        assertEquals(Mood.FULL, high.mood)
        assertTrue(low.guidance.single().contains("меньше"))
        assertTrue(high.guidance.single().contains("больше"))
        for (day in listOf(low, high)) {
            assertTrue(day.guidance.single().contains("специалист"))
            assertEquals(day.mood, day.exercise(30).mood)
            assertFalse(day.addMeal(50).confirmed)
        }
    }

    @Test fun importReplacesManualCaloriesAndUpdatesEstimatedWaterOnce() {
        val manual = start.drink(250).addMeal(400).addMeal(600).copy(confirmed = true)
        assertEquals(550.0, manual.water, 0.001)
        val imported = manual.withImport(2000)
        assertFalse(imported.confirmed)
        assertEquals(2000, imported.kcal)
        assertEquals(600.0, imported.foodWater, 0.001)
        assertEquals(850.0, imported.water, 0.001)
        assertEquals(250.0, imported.withGoals(goals.copy(estimateFood = false)).water, 0.001)
        assertThrows(IllegalArgumentException::class.java) { imported.addMeal(100) }
        val checked = imported.copy(confirmed = true)
        assertEquals(checked, checked.withImport(2000))
        assertFalse(checked.withImport(1900).confirmed)
        assertEquals(manual.copy(confirmed = false), checked.withImport(null))
    }

    @Test fun nextDayStartsFreshAndUnlinkOnlyRestoresCurrentManualMeals() {
        val tomorrow = date.plusDays(1)
        val journal = Journal(goals = goals, linked = true)
            .update(date) { it.withImport(2000).exercise(20).toggle("Чтение") }
        assertEquals(start, journal.day(tomorrow))
        val next = journal.update(tomorrow) { it.addMeal(500).withImport(1000) }
            .unlink(tomorrow)
        assertFalse(next.linked)
        assertNull(next.day(tomorrow).imported)
        assertEquals(500, next.day(tomorrow).kcal)
        assertEquals(journal.day(date), next.day(date))
    }

    @Test fun goalEditKeepsExistingHabitsAndOnlyReopensChangedCalorieRange() {
        val day = start.addMeal(2100).copy(confirmed = true).toggle("Чтение")
        assertEquals(Mood.BRIGHT, start.toggle("Чтение").mood)
        assertEquals(start, start.toggle("Чтение").toggle("Чтение"))
        val updated = day.withGoals(goals.copy(minutes = 10, habits = listOf("Чтение", "Музыка")))
        assertEquals(setOf("Чтение"), updated.done)
        assertTrue(updated.confirmed)
        assertTrue(updated.withGoals(goals.copy(habits = emptyList())).done.isEmpty())
        assertFalse(updated.withGoals(goals.copy(low = 1700)).confirmed)
        assertFalse(updated.withGoals(goals.copy(high = 2300)).confirmed)
    }

    @Test fun activityAndRestRespectSymptomsAndMultipleReasonsForHelp() {
        val resting = start.copy(rest = true)
        assertEquals(Mood.REST, resting.mood)
        val active = resting.exercise(5).exercise(15)
        assertFalse(active.rest)
        assertEquals(Mood.PLAY, active.mood)
        val stress = active.copy(symptoms = setOf(Symptom.STRESS))
        assertEquals(Mood.SAD, stress.mood)
        assertTrue(stress.guidance.single().contains("психиатр"))
        val sick = stress.copy(symptoms = stress.symptoms + Symptom.SICK)
        assertEquals(Mood.SICK, sick.mood)
        assertTrue(sick.guidance.any { "терапевт" in it })
        val pain = sick.addMeal(1700).copy(
            symptoms = sick.symptoms + Symptom.PERIOD, confirmed = true, rest = true
        )
        assertEquals(Mood.HURT, pain.mood)
        assertEquals(4, pain.guidance.size)
        assertTrue(pain.guidance.any { "гинеколог" in it && "экстренн" in it })
        assertTrue(pain.guidance.containsAll(sick.guidance))
    }

    @Test fun drinksUseGlassesAndDoNotRequireCalorieEntries() {
        assertEquals("0", glasses(0.0))
        assertEquals("< 0,1", glasses(1.0))
        assertEquals("0,5", glasses(125.0))
        assertEquals("1", glasses(250.0))
        val day = start.drink(125).drink(250)
        assertEquals("1,5", glasses(day.water))
        assertEquals(0, day.kcal)
        assertEquals(Mood.BRIGHT, day.mood)
    }

    @Test fun invalidAmountsAndInconsistentGoalsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { start.addMeal(0) }
        assertThrows(IllegalArgumentException::class.java) { start.withImport(-1) }
        assertThrows(IllegalArgumentException::class.java) { start.drink(-1) }
        assertThrows(IllegalArgumentException::class.java) { start.drink(5001) }
        assertThrows(IllegalArgumentException::class.java) { start.exercise(0) }
        assertThrows(IllegalArgumentException::class.java) { start.exercise(1440).exercise(1) }
        assertThrows(IllegalArgumentException::class.java) { start.toggle("Нет такой цели") }
        assertThrows(IllegalArgumentException::class.java) { goals.copy(low = null) }
        assertThrows(IllegalArgumentException::class.java) { goals.copy(high = 1700) }
        assertThrows(IllegalArgumentException::class.java) { goals.copy(habits = listOf(" ")) }
        assertThrows(IllegalArgumentException::class.java) { goals.copy(habits = listOf("A", "A")) }
    }
}
