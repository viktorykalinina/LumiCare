package app.lumicare

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class IntakeScheduleTest {
    private val start = LocalDate.of(2024, 2, 28)
    private val plan = IntakePlan("first", "Курс", "", 1.0, "табл.", start = start.toString())

    @Test fun weekdaysHonorLocalDatesDailyCeilingsAndPartialLastWeek() {
        val fixed = plan.copy(weekly = true, weekdays = setOf(1, 3), times = 2, days = 7)
        val monday = start.plusDays(5)
        assertTrue(fixed.scheduled(start))
        assertFalse(fixed.scheduled(start.plusDays(1)))
        assertTrue(fixed.active(start.plusDays(1)))
        assertEquals(monday, fixed.nextScheduled(start.plusDays(1)))
        assertNull(fixed.nextScheduled(monday.plusDays(1)))
        val journal = Journal(plans = listOf(fixed)).update(start) { day ->
            day.recordIntake(start, Intake(fixed)).recordIntake(start, Intake(fixed))
        }
        assertTrue(journal.scheduleWarnings(start).isEmpty())
        assertEquals(0, journal.countIntakes(fixed, monday))
        val excessive = journal.update(start) { it.recordIntake(start, Intake(fixed)) }
        assertTrue(excessive.scheduleWarnings(start).single().contains("3 из 2"))
        assertTrue(excessive.scheduleWarnings(monday).isEmpty())
    }

    @Test fun aBreakIsNotTheEndOfTheCourseAndAnUnscheduledRecordRemainsVisible() {
        val cyclic = plan.copy(onDays = 21, pauseDays = 7, days = 49)
        val pause = start.plusDays(21)
        assertTrue(cyclic.scheduled(start.plusDays(20)))
        assertTrue(cyclic.active(pause))
        assertFalse(cyclic.scheduled(pause))
        assertFalse(cyclic.scheduled(start.plusDays(27)))
        assertEquals(start.plusDays(28), cyclic.nextScheduled(pause))
        assertTrue(cyclic.scheduled(start.plusDays(28)))
        assertTrue(cyclic.scheduled(start.plusDays(48)))
        assertNull(cyclic.nextScheduled(start.plusDays(49)))
        assertNull(cyclic.copy(stopped = pause.toString()).nextScheduled(pause))
        val journal = Journal(plans = listOf(cyclic)).update(pause) { it.recordIntake(pause, Intake(cyclic)) }
        assertTrue(journal.scheduleWarnings(pause).single().contains("вне выбранных дней"))
        assertTrue(journal.scheduleWarnings(pause.plusDays(1)).isEmpty())
        val changed = journal.replacePlan(cyclic, plan)
        assertTrue(changed.scheduleWarnings(pause).single().contains("вне выбранных дней"))
    }

    @Test fun laterChangeOnSameDayCannotHideAnExcessInTheRecordedPlan() {
        val initial = plan.copy(times = 3)
        val before = Journal(plans = listOf(initial)).update(start) { it.recordIntake(start, Intake(initial)) }
        val revised = before.replacePlan(initial, plan).update(start) { it.recordIntake(start, Intake(plan)) }
        assertTrue(revised.scheduleWarnings(start).single().contains("2 из 1"))
        val stopped = revised.replacePlan(plan, plan.copy(stopped = start.toString()))
        assertTrue(stopped.scheduleWarnings(start).single().contains("2 из 1"))
    }

    @Test fun placeboIsLoggedOnceAndNeverCountsAsAnActivePill() {
        val pill = plan.copy(substance = "COC", onDays = 24, pauseDays = 4, placeboDays = true)
        val pause = start.plusDays(24)
        val log = Intake(pill, placebo = true)
        assertTrue(pill.placebo(pause))
        assertFalse(pill.placebo(start.plusDays(28)))
        assertEquals("Плацебо", log.doseLabel)
        assertThrows(IllegalArgumentException::class.java) { Day().recordIntake(start, log) }
        val day = Day().recordIntake(pause, log)
        assertEquals(day, day.recordIntake(pause, Intake(pill, placebo = true)))
        val journal = Journal(plans = listOf(pill)).update(pause) { day }
        assertEquals(0, journal.countIntakes(pill, pause))
        assertTrue(journal.scheduleWarnings(pause).isEmpty())
        val json = Json { encodeDefaults = true }
        assertEquals(journal, json.decodeFromString(Journal.serializer(), json.encodeToString(Journal.serializer(), journal)))
        assertTrue(day.undoIntake(log.id).intakes.isEmpty())
    }

    @Test fun oldWeeklyDataDoesNotInventWeekdaysAndNewPlansRoundTrip() {
        val old = Json.decodeFromString(IntakePlan.serializer(),
            """{"id":"a","name":"X","substance":"","dose":1,"unit":"мг","weekly":true,"times":3,"start":"2024-02-28"}""")
        assertTrue(old.flexibleWeek)
        assertEquals(start, old.periodStart(start.plusDays(6)))
        val fixed = old.copy(weekdays = setOf(2, 4))
        assertEquals(fixed, Json.decodeFromString(IntakePlan.serializer(), Json.encodeToString(IntakePlan.serializer(), fixed)))
        assertThrows(IllegalArgumentException::class.java) { fixed.copy(weekdays = setOf(8)) }
        assertThrows(IllegalArgumentException::class.java) { fixed.copy(days = 1) }
        assertThrows(IllegalArgumentException::class.java) { fixed.copy(onDays = 1, pauseDays = 3) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(onDays = 2) }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(placeboDays = true) }
        assertThrows(IllegalArgumentException::class.java) { Intake(plan, placebo = true) }
    }

    @Test fun vitaminEUsesOnlyTheSupplementLimitForAdults() {
        val item = Safety.nutrients.getValue("E")
        val sentence = "The <b>upper limit</b> for adults is 1,000 mg/day for supplements of natural vitamin E."
        assertEquals(Verification.MATCH, SafetyOnline.verify(item, sentence))
        assertEquals(Verification.UNKNOWN, SafetyOnline.verify(item, sentence.replace("adults", "teens")))
        assertEquals(Verification.CHANGED, SafetyOnline.verify(item, sentence.replace("mg", "mcg")))
        assertEquals(Verification.CHANGED, SafetyOnline.verify(item, sentence.replace("1,000", "950")))
    }

    @Test fun expandedCatalogUsesNaturalOrderingAndOnlyChecksKnownLimits() {
        assertEquals(listOf("A","B1","B2","B3","B5","B6","B7","B9","B12","C","D","E","K",
            "Fe","I","Ca","Mg","Mn","Cu","Mo","Se","Ch","Zn"), Safety.nutrients.keys.toList())
        assertEquals(17, Safety.nutrients.values.count { it.usLimit != null })
        for (code in setOf("B1", "B2", "B5", "B7", "B12", "K")) {
            assertNull(Safety.warning(code, BigDecimal(100000), null))
            assertEquals(Verification.UNKNOWN, SafetyOnline.verify(Safety.nutrients.getValue(code), ""))
        }
        val vitamin = plan.copy(substance = "B12", unit = "мг", dose = 0.5)
        assertEquals(500.0, Safety.amount(vitamin)!!.toDouble(), 0.0)
        for ((code, limit) in mapOf("E" to 1000, "Ch" to 3500, "Mn" to 11, "Mo" to 2000)) {
            assertNull(Safety.warning(code, BigDecimal(limit - 1), null))
            assertNotNull(Safety.warning(code, BigDecimal(limit), null))
        }
    }
}
