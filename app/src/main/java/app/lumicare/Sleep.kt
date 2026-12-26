package app.lumicare

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.Serializable

internal const val SLEEP_MINUTE = 60_000L

/** Время хранится в миллисекундах UTC. Дата в дневнике совпадает с датой подъема. */
@Serializable
data class SleepInterval(
    val start: Long, val end: Long, val nap: Boolean = false,
    val gaps: List<SleepGap> = emptyList()
) {
    init {
        require(start >= 0 && end > start && end - start <= 26 * 60 * SLEEP_MINUTE)
        require(gaps.all { it.start >= start && it.end <= end })
        require(gaps.zipWithNext().all { (a, b) -> a.end <= b.start })
        require(end - start > gaps.sumOf { it.end - it.start })
    }

    internal val pieces: List<SleepGap> get() = buildList {
        var left = start
        for (gap in gaps) {
            if (gap.start > left) add(SleepGap(left, gap.start))
            left = gap.end
        }
        if (left < end) add(SleepGap(left, end))
    }
}

@Serializable
data class SleepGap(val start: Long, val end: Long) {
    init { require(start >= 0 && end > start) }
}

private fun List<SleepGap>.union(): List<SleepGap> {
    val result = mutableListOf<SleepGap>()
    for (part in sortedBy { it.start }) {
        val last = result.lastOrNull()
        if (last == null || part.start > last.end) result += part
        else if (part.end > last.end) result[result.lastIndex] = last.copy(end = part.end)
    }
    return result
}

internal fun sleepMinutes(intervals: List<SleepInterval>) =
    (intervals.flatMap { it.pieces }.union().sumOf { it.end - it.start } / SLEEP_MINUTE).toInt()

val Day.slept: Int get() = sleepMinutes(sleep)

fun Day.sleepMood(): Mood? {
    if (sleep.isEmpty()) return null
    val delta = slept - goals.sleepTarget
    return when {
        delta <= -120 && sleep.any { !it.nap } -> Mood.SLEEPY
        delta >= 120 -> Mood.HEADACHE
        else -> null
    }
}

internal fun clockTime(instant: Long, zone: ZoneId): LocalTime =
    Instant.ofEpochMilli(instant).atZone(zone).toLocalTime().withSecond(0).withNano(0)

internal fun sleepEntry(
    date: LocalDate, from: LocalTime, until: LocalTime, nap: Boolean, zone: ZoneId,
    now: Long, original: SleepInterval? = null
): SleepInterval? {
    if (from == until) return null
    fun at(day: LocalDate, t: LocalTime, saved: Long?): Long? {
        if (saved != null && clockTime(saved, zone) == t &&
            Instant.ofEpochMilli(saved).atZone(zone).toLocalDate() == day) return saved
        val local = day.atTime(t)
        // При переводе часов не подменяем отсутствующее местное время.
        val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: return null
        return local.toInstant(offset).toEpochMilli()
    }
    val start = at(if (from > until) date.minusDays(1) else date, from, original?.start) ?: return null
    val end = at(date, until, original?.end) ?: return null
    if (end > now || end - start !in SLEEP_MINUTE..(26 * 60 * SLEEP_MINUTE)) return null
    val gaps = original?.gaps.orEmpty().mapNotNull {
        val a = maxOf(start, it.start)
        val b = minOf(end, it.end)
        if (b > a) SleepGap(a, b) else null
    }
    if (end - start - gaps.sumOf { it.end - it.start } < SLEEP_MINUTE) return null
    return SleepInterval(start, end, nap, gaps)
}

internal fun Day.replaceSleep(old: SleepInterval?, next: SleepInterval?): Day {
    require(old == null || old in sleep)
    val kept = if (old == null) sleep else sleep - old
    val result = if (next == null || next in kept) kept else kept + next
    return copy(sleep = result.sortedBy { it.start })
}

internal data class ScreenEvent(val at: Long, val on: Boolean?)

/** Паузы Somna по завершенным событиям. Разрыв наблюдения прерывает цепочку. */
internal fun screenSleep(events: List<ScreenEvent>, date: LocalDate, zone: ZoneId): List<SleepInterval> {
    val pauses = mutableListOf<SleepGap>()
    var opened: Long? = null
    var canJoin = false
    for ((time, group) in events.groupBy { it.at }.toSortedMap()) {
        val state = group.map { it.on }.distinct().singleOrNull()
        val start = opened
        opened = null
        when (state) {
            null -> canJoin = false
            false -> opened = time
            true -> if (start != null && time - start >= 15 * SLEEP_MINUTE) {
                val previous = pauses.lastOrNull()
                if (canJoin && previous != null && start - previous.end < 2 * SLEEP_MINUTE) {
                    pauses[pauses.lastIndex] = previous.copy(end = time)
                } else pauses += SleepGap(start, time)
                canJoin = true
            }
        }
    }
    return pauses.mapNotNull {
        val wake = Instant.ofEpochMilli(it.end).atZone(zone)
        if (wake.toLocalDate() != date || it.end - it.start > 24 * 60 * SLEEP_MINUTE) return@mapNotNull null
        SleepInterval(it.start + 10 * SLEEP_MINUTE, it.end, nap = wake.hour in 11..20 && it.end - it.start < 3 * 60 * SLEEP_MINUTE)
    }.sortedByDescending { it.end - it.start }
}

/** Как в Somna, с фазами учитывается лишь явный сон. Без фаз предлагается весь сеанс. */
internal fun watchSleep(start: Long, end: Long, stages: List<SleepGap>?): SleepInterval? {
    if (start < 0 || end - start !in SLEEP_MINUTE..(24 * 60 * SLEEP_MINUTE)) return null
    if (stages == null) return SleepInterval(start, end)
    val parts = stages.mapNotNull {
        val left = maxOf(it.start, start)
        val right = minOf(it.end, end)
        if (left < right) SleepGap(left, right) else null
    }.union()
    if (parts.sumOf { it.end - it.start } < SLEEP_MINUTE) return null
    val gaps = buildList {
        var cursor = start
        for (part in parts) {
            if (part.start > cursor) add(SleepGap(cursor, part.start))
            cursor = part.end
        }
        if (cursor < end) add(SleepGap(cursor, end))
    }
    return SleepInterval(start, end, gaps = gaps)
}
