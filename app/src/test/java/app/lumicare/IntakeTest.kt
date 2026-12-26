package app.lumicare

import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class IntakeTest {
    private val start = LocalDate.of(2024, 2, 28)
    private val plan = IntakePlan("course", "Препарат", "", 0.25, "мг", start = start.toString())
    private fun Journal.mark(item: IntakePlan = plan, date: LocalDate = start) =
        update(date) { it.recordIntake(date, Intake(item)) }

    @Test fun finiteCourseIncludesBothEndsAndLeapDay() {
        val twoDays = plan.copy(days = 2)
        assertFalse(twoDays.active(start.minusDays(1)))
        assertTrue(twoDays.active(start))
        assertTrue(twoDays.active(LocalDate.of(2024, 2, 29)))
        assertFalse(twoDays.active(LocalDate.of(2024, 3, 1)))
        assertTrue(plan.active(start.plusYears(30)))
        assertFalse(plan.copy(stopped = start.toString()).active(start))
        assertThrows(IllegalArgumentException::class.java) {
            Day().recordIntake(start.plusDays(2), Intake(twoDays))
        }
    }

    @Test fun weekStartsOnTheFirstDayOfTheCourseAndDoesNotResetOnMonday() {
        val weekly = plan.copy(weekly = true, times = 2, days = 9)
        val monday = start.plusDays(5)
        val first = Journal(plans = listOf(weekly)).mark(weekly).mark(weekly, monday)
        assertEquals(2, first.countIntakes(weekly, monday))
        assertTrue(first.scheduleWarnings(monday).isEmpty())
        val excess = first.mark(weekly, monday)
        assertTrue(excess.scheduleWarnings(monday).single().contains("3 из 2"))
        assertTrue(excess.scheduleWarnings(start.plusDays(6)).isNotEmpty())
        val nextWeek = start.plusDays(7)
        assertEquals(nextWeek, weekly.periodStart(nextWeek))
        assertEquals(start.plusDays(8), weekly.periodEnd(nextWeek))
        assertEquals(0, excess.countIntakes(weekly, nextWeek))
        assertTrue(excess.scheduleWarnings(nextWeek).isEmpty())
    }

    @Test fun undoIsPerRecordAndRetryDoesNotDoubleCount() {
        val intake = Intake(plan)
        val once = Day().recordIntake(start, intake)
        assertEquals(once, once.recordIntake(start, intake))
        val extra = once.recordIntake(start, Intake(plan))
        val journal = Journal(plans = listOf(plan)).update(start) { extra }
        assertTrue(journal.scheduleWarnings(start).single().contains("2 из 1"))
        val corrected = journal.update(start) { it.undoIntake(intake.id) }
        assertTrue(corrected.scheduleWarnings(start).isEmpty())
        assertEquals(1, corrected.day(start).intakes.size)
        assertTrue(journal.scheduleWarnings(start.plusDays(1)).isEmpty())
    }

    @Test fun excessActualDoseIsFlaggedForUnlistedMedicationEvenAfterEditingAndStopping() {
        val actual = Intake(plan.copy(dose = 0.5), scheduledDose = plan.dose)
        val recorded = Journal(plans = listOf(plan)).update(start) { it.recordIntake(start, actual) }
        val edited = plan.copy(dose = 0.75)
        val changed = recorded.replacePlan(plan, edited)
        assertEquals(actual, changed.day(start).intakes.single())
        val stopped = changed.replacePlan(edited, edited.copy(stopped = start.toString()))
        assertTrue(stopped.scheduleWarnings(start).single().contains("Доза"))
        assertTrue(stopped.scheduleWarnings(start.plusDays(1)).isEmpty())
    }

    @Test fun schedulesDoNotShareCountsAndConflictingUpdatesAreRejected() {
        val second = plan.copy(id = "another", name = "Второй препарат")
        val both = Journal().replacePlan(null, plan).replacePlan(null, second).mark().mark(second)
        assertTrue(both.scheduleWarnings(start).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { both.replacePlan(null, plan) }
        assertThrows(IllegalArgumentException::class.java) { both.replacePlan(plan, plan.copy(start = "2024-02-01")) }
        assertThrows(IllegalArgumentException::class.java) { both.replacePlan(plan, plan.copy(substance = "C")) }
        assertThrows(IllegalArgumentException::class.java) { both.replacePlan(second, second.copy(name = plan.name)) }
        val short = Journal(plans = listOf(plan.copy(days = 1)))
        assertFalse(short.duplicateCourse(plan.copy(id = "later", start = start.plusDays(1).toString())))
    }

    @Test fun inputKeepsDecimalPrecisionAndRejectsAmbiguousNumbers() {
        assertEquals(0.000001, "0,000001".parseDose()!!, 0.0)
        assertEquals(0.25, "0.25".parseDose()!!, 0.0)
        assertEquals("0,000001", 0.000001.asDose())
        for (text in listOf("-1", "0", "1.2.3", "1e4", "0,0000001", "NaN", "1000001", "")) {
            assertNull(text.parseDose())
        }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(times = 0) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(days = -1) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(dose = Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(dose = 0.0) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(substance = "C", unit = "МЕ") }
    }

    @Test fun journalRoundTripRetainsPlanSnapshotAndOldJournalsHaveNoCourses() {
        val json = Json { encodeDefaults = true }
        val original = Journal(plans = listOf(plan)).mark()
        val encoded = json.encodeToString(Journal.serializer(), original)
        assertEquals(original, json.decodeFromString(Journal.serializer(), encoded))
        val old = json.decodeFromString(Journal.serializer(), """{"days":{"2024-02-28":{}}}""")
        assertTrue(old.plans.isEmpty())
        assertTrue(old.day(start).intakes.isEmpty())
    }
}
