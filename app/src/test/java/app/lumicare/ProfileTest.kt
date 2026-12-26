package app.lumicare

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    private val date = LocalDate.of(2026, 12, 26)
    private val standard = Profile(
        age = 31, sex = Sex.FEMALE, height = 167, weight = 62.4, desired = null,
        aim = Aim.MAINTAIN, lifestyle = Lifestyle.SEDENTARY, workouts = 2, walks = 30,
        diet = ""
    )

    @Test fun estimatesMaintenanceForEachActivityLevel() {
        // Контрольные значения EER по таблице Health Canada для взрослых.
        val expected = mapOf(
            Lifestyle.SEDENTARY to (2054 to 2383),
            Lifestyle.LIGHT to (2218 to 2564),
            Lifestyle.ACTIVE to (2355 to 2751),
            Lifestyle.INTENSE to (2593 to 2946)
        )
        for ((level, pair) in expected) {
            val profile = standard.copy(lifestyle = level)
            assertEquals(pair.first, profile.maintenance)
            assertEquals(pair.second, profile.copy(sex = Sex.MALE).maintenance)
        }
    }

    @Test fun weightAimsAndExerciseDetailsDoNotChangeMaintenanceOrDoubleCountActivity() {
        for (aim in listOf(Aim.LOSE, Aim.GAIN, Aim.MUSCLE, Aim.WELLBEING)) {
            val profile = standard.copy(aim = aim, desired = 59.0, walks = 100, workouts = 6)
            assertEquals(standard.maintenance, profile.maintenance)
            assertTrue(profile.notes.any { "нагрузк" in it })
        }
    }

    @Test fun lowCurrentOrDesiredWeightTriggersSupportBeforeRoundingBmi() {
        val boundary = standard.copy(height = 200, weight = 74.0, desired = 74.0)
        assertFalse(boundary.lowTarget)
        assertFalse(boundary.gentle)
        val target = boundary.copy(desired = 73.99)
        assertTrue(target.lowTarget)
        assertTrue(target.gentle)
        assertNull(target.maintenance)
        assertTrue(target.notes.any { "врач" in it })
        val current = boundary.copy(weight = 73.99)
        assertFalse(current.lowTarget)
        assertTrue(current.gentle)
        assertNull(current.maintenance)
    }

    @Test fun concernAloneIsEnoughToOfferSupportRegardlessOfWeight() {
        val concerned = standard.copy(weight = 90.0, worried = true)
        assertTrue(concerned.gentle)
        assertNull(concerned.maintenance)
        assertTrue(concerned.notes.any { "психолог" in it && "врач" in it })
        assertTrue(standard.copy(age = 17).gentle)
        assertTrue(standard.copy(hideNumbers = true).gentle)
    }

    @Test fun pregnancyAndVeganDietGiveCombinedGuidanceWithPlantOptions() {
        val profile = standard.copy(pregnant = true, vegan = true, desired = 46.0)
        assertFalse(profile.lowTarget)
        assertTrue(profile.individual)
        assertNull(profile.maintenance)
        val text = profile.notes.joinToString(" ").lowercase()
        assertTrue("бобов" in text && "белок" in text && "холин" in text)
        assertTrue("b12" in text && "гинеколог" in text && "диетолог" in text)
        assertFalse(standard.copy(vegan = true).notes.any { "беременн" in it })
    }

    @Test fun newSpecialCircumstancesClearExistingComparisonButKeepHistoryAndMeals() {
        val yesterday = date.minusDays(1)
        val baseline = Journal().withProfile(yesterday, standard)
            .update(yesterday) { it.addMeal(2000).copy(confirmed = true) }
            .update(date) { it.withImport(1500).copy(confirmed = true) }
        assertEquals(1746, baseline.goals.low)
        assertEquals(2362, baseline.goals.high)
        assertTrue(baseline.day(date).below)
        for (profile in listOf(
            standard.copy(pregnant = true), standard.copy(nursing = true),
            standard.copy(worried = true), standard.copy(hideNumbers = true),
            standard.copy(competing = true), standard.copy(model = true),
            standard.copy(aim = Aim.CUT), standard.copy(age = 17),
            standard.copy(sex = Sex.UNSPECIFIED), standard.copy(desired = 45.0), null
        )) {
            val changed = baseline.withProfile(date, profile)
            val today = changed.day(date)
            assertNull(changed.goals.low)
            assertNull(changed.goals.high)
            assertEquals(changed.goals, today.goals)
            assertFalse(today.confirmed)
            assertFalse(today.below)
            assertEquals(1500, today.imported)
            assertEquals(baseline.day(yesterday), changed.day(yesterday))
        }
    }

    @Test fun rejectsInvalidNumbersAndImpossibleDurations() {
        for (kg in listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0)) {
            assertThrows(IllegalArgumentException::class.java) { standard.copy(weight = kg) }
            assertThrows(IllegalArgumentException::class.java) { standard.copy(desired = kg) }
        }
        assertThrows(IllegalArgumentException::class.java) { standard.copy(age = 0) }
        assertThrows(IllegalArgumentException::class.java) { standard.copy(height = 0) }
        assertThrows(IllegalArgumentException::class.java) { standard.copy(workouts = -1) }
        assertThrows(IllegalArgumentException::class.java) { standard.copy(walks = 1441) }
    }
}
