package app.lumicare

import java.time.LocalDate

internal fun Journal.medicationAlerts(date: LocalDate) =
    (scheduleWarnings(date) + Safety.warnings(day(date),profile)).distinct()

internal fun Journal.lastBath(date: LocalDate): String? =
    days.keys.filter { it <= date.toString() && days[it]?.washedAt != null }.maxOrNull()

internal fun Journal.mood(date: LocalDate, now: Long = System.currentTimeMillis()): Mood {
    val day = day(date)
    val lastCare = listOfNotNull(day.washedAt, day.tidiedAt).maxOrNull()
    val bath = lastBath(date)
    return when {
        medicationAlerts(date).isNotEmpty() -> Mood.TOO_MUCH
        lastCare != null && now-lastCare in 0L..60_000L -> Mood.DELIGHT
        day.symptoms.isNotEmpty() -> day.mood
        day.alcohol.any { it.recentAt(now) } -> Mood.DIZZY
        hangover(date) -> Mood.RECOVERY
        day.below || day.above -> day.mood
        day.sleepMood() != null -> day.sleepMood()!!
        day.spirits == 1 -> Mood.HUG
        day.energy == 1 -> Mood.QUIET
        day.spirits == 2 -> Mood.SAD
        day.energy == 2 -> Mood.COZY
        quit?.held(now) != null -> Mood.THOUGHT
        lastCare != null -> Mood.DELIGHT
        bath != null && bath <= date.minusDays(4).toString() && day.mood == Mood.CALM -> Mood.DUSTY
        else -> reactions(date,now).firstOrNull()?.mood ?: day.mood
    }
}

internal const val OVERDOSE_TIP = "Проверь запись. При возможной передозировке срочно обратись за медицинской помощью, не жди симптомов."
internal const val DRINK_TIP = "Если человека трудно разбудить, дыхание редкое или неровное, немедленно вызови экстренную помощь."
internal const val FOOD_TIP = "Давай позаботимся о себе без резких перемен. Обсудить питание можно с врачом."

internal fun Journal.foodAdvice(date: LocalDate): List<String> = buildList {
    val d = day(date)
    if (d.above) {
        add("Позволь себе отдохнуть и вернись к привычному ритму питания. Не нужно пропускать еду или отрабатывать ее тренировкой.")
        val p = profile
        if (p != null && !p.gentle && !p.individual &&
            p.weight * 10000 >= 40.0 * p.height * p.height && d.kcal > (p.maintenance ?: return@buildList) * 1.3) {
            add("Тебе не нужно менять все сразу. Обсуди с врачом, стоит ли постепенно уменьшать калорийность и какой небольшой шаг будет комфортным.")
        }
    }
    if (d.below && (1L..6L).count { day(date.minusDays(it)).below } >= 2) {
        add("В последнее время еды в дневнике часто меньше ориентира. Такое бывает по разным причинам. Если с едой трудно, можно обратиться к врачу и психологу, который работает с пищевым поведением. В анкете можно скрыть цифры.")
    }
}

internal fun Journal.help(date: LocalDate): List<String> =
    (medicationAlerts(date) + day(date).guidance + foodAdvice(date) +
        alcoholWarnings(date) + if (hangover(date)) recoveryAdvice() else emptyList()).distinct()
