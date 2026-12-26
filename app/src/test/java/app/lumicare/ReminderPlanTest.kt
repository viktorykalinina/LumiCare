package app.lumicare

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ReminderPlanTest {
    private val evening = ZonedDateTime.parse("2026-12-26T19:15:00+07:00[Asia/Ho_Chi_Minh]")

    @Test fun notificationsAreOptInAndBadTimesAreRejected() {
        assertFalse(ReminderPlan().tips)
        assertFalse(ReminderPlan().daily)
        assertThrows(IllegalArgumentException::class.java) { ReminderPlan(minute = -1) }
        assertThrows(IllegalArgumentException::class.java) { ReminderPlan(minute = 1440) }
    }

    @Test fun enablingAfterSelectedMinuteStartsTomorrow() {
        val plan = ReminderPlan().changeTime(evening, true, 19 * 60 + 14)
        assertEquals(evening.plusDays(1).minusMinutes(1), plan.next(evening))
        val immediate = plan.changeTime(evening.plusSeconds(45), true, 19 * 60 + 15)
        assertEquals(evening, immediate.next(evening))
    }

    @Test fun restartAndLaterTimeChangeCannotDoubleNotify() {
        val plan = ReminderPlan().changeTime(evening, true).record(DAILY_ID, evening.withHour(20))
        val data = Json.encodeToString(ReminderPlan.serializer(), plan)
        val restored = Json.decodeFromString(ReminderPlan.serializer(), data)
        val changed = restored.changeTime(evening.withHour(21), true, 22 * 60)
        assertEquals(evening.plusDays(1).withHour(22).withMinute(0), changed.next(evening))
    }

    @Test fun delayedWorkerSkipsPreviousDates() {
        val plan = ReminderPlan().changeTime(evening, true)
        val delayed = evening.plusDays(3)
        assertEquals(delayed.withHour(20).withMinute(0), plan.next(delayed))
    }

    @Test fun remindersFollowLocalTimeAfterTravel() {
        val plan = ReminderPlan().changeTime(evening, true)
        val local = evening.withZoneSameInstant(ZoneId.of("Europe/Paris"))
        assertEquals(local.withHour(20).withMinute(0), plan.next(local))
    }

    @Test fun missingHourMovesForwardAndRepeatedHourIsDeduplicated() {
        val spring = ZonedDateTime.parse("2026-03-29T00:00+01:00[Europe/Paris]")
        val plan = ReminderPlan().changeTime(spring, true, 150)
        assertEquals(3, plan.next(spring).hour)
        assertEquals(30, plan.next(spring).minute)
        val autumn = ZonedDateTime.parse("2026-10-25T00:00+02:00[Europe/Paris]")
        val first = plan.next(autumn)
        val next = plan.record(DAILY_ID, first).next(first.withLaterOffsetAtOverlap())
        assertEquals(autumn.toLocalDate().plusDays(1), next.toLocalDate())
    }

    @Test fun dismissedTipsStayDismissedUntilNextDay() {
        for (reason in listOf("alcohol", "overdose", "recovery", "health")) {
            assertEquals(TipAction.POST, tipAction(reason, 12, null, false))
            assertEquals(TipAction.SKIP, tipAction(reason, 12, 12, false))
            assertEquals(TipAction.REFRESH, tipAction(reason, 12, 12, true))
            assertEquals(TipAction.SKIP, tipAction(reason, 11, 12, false))
            assertEquals(TipAction.POST, tipAction(reason, 13, 12, false))
        }
        assertEquals(TipAction.SKIP, tipAction("unknown", 12, null, false))
    }

    @Test fun foodWaitsSevenLocalDatesAndDoesNotAffectOtherReasons() {
        assertEquals(TipAction.SKIP, tipAction("food", 18, 12, false))
        assertEquals(TipAction.REFRESH, tipAction("food", 18, 12, true))
        assertEquals(TipAction.POST, tipAction("food", 19, 12, false))
        val plan = ReminderPlan().record(tipIds.getValue("food"), evening)
        assertNull(plan.sent[tipIds.getValue("alcohol")])
    }
}
