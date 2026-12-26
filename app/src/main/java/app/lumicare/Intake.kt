package app.lumicare

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class IntakePlan(
    val id: String,
    val name: String,
    val substance: String,
    val dose: Double,
    val unit: String,
    val times: Int = 1,
    val weekly: Boolean = false,
    val start: String = LocalDate.now().toString(),
    val days: Int? = null,
    val stopped: String? = null
) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= 80)
        require(substance in Safety.substances && unit in Safety.units(substance))
        require(dose.isFinite() && dose > 0 && dose <= 1_000_000)
        require(BigDecimal.valueOf(dose).stripTrailingZeros().scale() <= 6)
        require(times in 1..700 && (days == null || days in 1..36500))
        require(LocalDate.parse(start).year in 1900..2100)
        if (stopped != null) LocalDate.parse(stopped)
    }

    val first: LocalDate get() = LocalDate.parse(start)
    val last: LocalDate? get() = days?.let { first.plusDays(it - 1L) }

    fun active(date: LocalDate): Boolean = date >= first &&
        last?.let { date <= it } != false && stopped?.let { date < LocalDate.parse(it) } != false

    // Семь дней от начала курса. Последняя неделя может быть неполной.
    fun periodStart(date: LocalDate): LocalDate {
        require(date >= first)
        return if (weekly) date.minusDays(ChronoUnit.DAYS.between(first, date) % 7) else date
    }

    fun periodEnd(date: LocalDate): LocalDate {
        val end = if (weekly) periodStart(date).plusDays(6) else date
        return minOf(end, last ?: end)
    }
}

/** Снимок плана и фактической дозы. Последующие правки не меняют дневник. */
@Serializable
data class Intake(
    val plan: IntakePlan,
    val id: String = UUID.randomUUID().toString(),
    val time: String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
    val scheduledDose: Double = plan.dose
) {
    init {
        require(id.isNotBlank() && scheduledDose.isFinite() && scheduledDose > 0)
    }
}

internal fun Double.asDose() = BigDecimal.valueOf(this).stripTrailingZeros().toPlainString().replace('.', ',')
private val dosePattern = Regex("[0-9]{1,7}([.,][0-9]{1,6})?")
internal fun String.parseDose(): Double? = trim().takeIf { dosePattern.matches(it) }
    ?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 && it <= 1_000_000 }

internal fun Journal.countIntakes(plan: IntakePlan, date: LocalDate): Int {
    if (date < plan.first) return 0
    val first = plan.periodStart(date)
    return (0L..ChronoUnit.DAYS.between(first, date)).sumOf { offset ->
        days[first.plusDays(offset).toString()]?.intakes?.count { it.plan.id == plan.id } ?: 0
    }
}

internal const val EXTRA_INTAKE = "Если в записи ошибка, можно снять отметку. " + Safety.URGENT

fun Journal.scheduleWarnings(date: LocalDate): List<String> {
    // Остановка курса не должна скрывать возможную лишнюю дозу за сегодня.
    val current = plans.filter { it.active(date) }
    val recorded = day(date).intakes
    val aboveDose = recorded.filter { it.plan.dose > it.scheduledDose }.map { it.plan.id }.toSet()
    return (current + recorded.map { it.plan }).distinctBy { it.id }.mapNotNull { plan ->
        val count = countIntakes(plan, date)
        val warnings = buildList {
            if (plan.id in aboveDose) add("Доза за один прием больше указанной в твоем плане.")
            if (count > plan.times) {
                val period = if (plan.weekly) "за неделю курса" else "за день"
                add("Отметок $period больше, чем в твоем плане ($count из ${plan.times}).")
            }
        }
        if (warnings.isEmpty()) null else "«${plan.name}». ${warnings.joinToString(" ")} $EXTRA_INTAKE"
    }
}

internal fun Day.recordIntake(date: LocalDate, intake: Intake): Day {
    require(intake.plan.active(date))
    return if (intakes.any { it.id == intake.id }) this else copy(intakes = intakes + intake)
}

internal fun Day.undoIntake(id: String) = copy(intakes = intakes.filterNot { it.id == id })

internal fun Journal.duplicateCourse(plan: IntakePlan) = plans.any {
    it.id != plan.id && it.name.equals(plan.name, ignoreCase = true) && it.stopped == null &&
        it.first <= (plan.last ?: LocalDate.MAX) && plan.first <= (it.last ?: LocalDate.MAX)
}

internal fun Journal.replacePlan(original: IntakePlan?, updated: IntakePlan): Journal {
    val current = plans.firstOrNull { it.id == updated.id }
    require(current == original)
    require(updated.stopped != null || !duplicateCourse(updated))
    if (original != null && (original.substance != updated.substance || original.start != updated.start)) {
        require(days.values.none { day -> day.intakes.any { it.plan.id == updated.id } })
    }
    if (original == null) return copy(plans = plans + updated)
    return copy(plans = plans.map { if (it.id == updated.id) updated else it })
}
