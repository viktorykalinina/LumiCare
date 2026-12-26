package app.lumicare

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.serialization.Serializable

internal const val DAILY_ID = 520
internal val tipIds = mapOf(
    "alcohol" to 521, "overdose" to 522, "food" to 523, "recovery" to 524, "health" to 525,
    "support" to 526
)

internal enum class TipAction { POST, REFRESH, SKIP }

internal fun tipAction(kind: String, day: Long, previous: Long?, visible: Boolean): TipAction {
    if (kind !in tipIds) return TipAction.SKIP
    val days = if (kind == "food" || kind == "support") 7 else 1
    return when {
        previous == null || day >= previous + days -> TipAction.POST
        visible -> TipAction.REFRESH
        else -> TipAction.SKIP
    }
}

@Serializable
internal data class ReminderPlan(
    val daily: Boolean = false,
    val tips: Boolean = false,
    val minute: Int = 20 * 60,
    val firstDay: Long = 0,
    val sent: Map<Int, Long> = emptyMap(),
    val morningChecked: Long? = null
) {
    init { require(minute in 0 until 1440) }

    fun changeTime(now: ZonedDateTime, enabled: Boolean, at: Int = minute): ReminderPlan {
        // При первом включении после выбранного времени начинаем со следующего дня.
        val start = now.toLocalDate().toEpochDay() + if (now.hour * 60 + now.minute > at) 1 else 0
        return copy(daily = enabled, minute = at, firstDay = start)
    }

    fun next(now: ZonedDateTime): ZonedDateTime {
        val day = maxOf(now.toLocalDate().toEpochDay(), firstDay, (sent[DAILY_ID] ?: -1) + 1)
        // На переходе к летнему времени несуществующий час сдвинется вперед.
        // При обратном переходе выбирается первое вхождение, повтор блокируется датой.
        return LocalDate.ofEpochDay(day).atTime(LocalTime.of(minute / 60, minute % 60)).atZone(now.zone)
    }

    fun record(id: Int, now: ZonedDateTime) = copy(sent = sent + (id to now.toLocalDate().toEpochDay()))

    fun morning(now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        val next = if (morningChecked == today.toEpochDay() || now.hour >= 12) today.plusDays(1) else today
        return next.atTime(9, 0).atZone(now.zone)
    }
}
