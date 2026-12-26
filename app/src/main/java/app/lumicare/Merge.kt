package app.lumicare

// Для каждого раздела дня и настроек фиксируется последняя локальная правка.
// Равные отметки разрешаются детерминированно, независимо от порядка копий.
private val sections = listOf("water", "food", "movement", "state", "habits", "pills", "alcohol", "goals", "sleep", "bath", "tidy", "teethAM", "teethPM", "spirits", "energy")

private fun Day.part(id: String): Any? = when (id) {
    "water" -> drinks
    "food" -> listOf(meals, imported, confirmed, ate)
    "movement" -> workouts to rest
    "spirits" -> spirits
    "energy" -> energy
    "state" -> symptoms to checkedIn
    "habits" -> done
    "pills" -> intakes
    "alcohol" -> alcohol
    "sleep" -> sleep
    "teethAM" -> Brushing.MORNING in brushes
    "teethPM" -> Brushing.EVENING in brushes
    "bath" -> washedAt
    "tidy" -> tidiedAt
    else -> goals
}

private fun Day.take(id: String, b: Day): Day = when (id) {
    "water" -> copy(drinks = b.drinks)
    "food" -> copy(meals = b.meals, imported = b.imported, confirmed = b.confirmed, ate = b.ate)
    "movement" -> copy(workouts = b.workouts, rest = b.rest)
    "spirits" -> copy(spirits = b.spirits)
    "energy" -> copy(energy = b.energy)
    "state" -> copy(symptoms = b.symptoms, checkedIn = b.checkedIn)
    "habits" -> copy(done = b.done)
    "pills" -> copy(intakes = b.intakes)
    "alcohol" -> copy(alcohol = b.alcohol)
    "sleep" -> copy(sleep = b.sleep)
    "teethAM", "teethPM" -> if (part(id) == b.part(id)) this
        else brush(if (id=="teethAM") Brushing.MORNING else Brushing.EVENING)
    "bath" -> copy(washedAt = b.washedAt)
    "tidy" -> copy(tidiedAt = b.tidiedAt)
    else -> copy(goals = b.goals)
}

// Разрешение на чтение шагов не является разрешением передавать их на Диск.
internal fun Journal.forCloud() = copy(
    linked = false, stepsLinked = false, notes = emptyMap(), quit = null,
    days = days.mapValues { it.value.copy(steps = null) }.toSortedMap(),
    revisions = revisions.toSortedMap()
)

internal fun Journal.markChanges(old: Journal, now: Long = System.currentTimeMillis()): Journal {
    if (old == this) return this
    val times = old.revisions.toMutableMap()
    fun stamp(key:String) {
        times[key] = maxOf(now, (times[key] ?: 0L) + 1)
    }
    if (goals != old.goals || profile != old.profile) stamp("settings")
    if (look != old.look) stamp("look")
    if (handWidth != old.handWidth) stamp("hand")
    if (plans != old.plans) stamp("plans")
    for (key in old.days.keys + days.keys) {
        val a = old.days[key]
        val b = days[key]
        if (a == b) continue
        for (section in sections) {
            val prior = a ?: Day(old.goals)
            if (b == null || prior.part(section) != b.part(section) || (a == null && section == "goals")) {
                stamp("$key/$section")
            }
        }
    }
    return copy(revisions = times)
}

internal fun Journal.merge(remote: Journal): Journal {
    val times = (revisions.keys + remote.revisions.keys).associateWith { key ->
        maxOf(revisions[key] ?: 0, remote.revisions[key] ?: 0)
    }
    fun newer(key: String, a: Any?, b: Any?): Boolean {
        val local = revisions[key] ?: 0
        val other = remote.revisions[key] ?: 0
        return other > local || (other == local && b != null && (a == null || b.toString() > a.toString()))
    }
    val settings = if (newer("settings", profile to goals, remote.profile to remote.goals)) remote else this
    val combined = mutableMapOf<String, Day>()
    for (key in (days.keys + remote.days.keys).sorted()) {
        val local = days[key]
        val other = remote.days[key]
        var joined = local ?: Day(settings.goals)
        var exists = false
        for (section in sections) {
            val useOther = newer("$key/$section", local?.part(section), other?.part(section))
            val source = if (useOther) other else local
            if (source != null) exists = true
            if (useOther) joined = joined.take(section, source ?: Day(settings.goals))
        }
        if (exists || local?.steps != null) {
            val consistent = if (joined.imported == null && joined.alcohol.isNotEmpty() &&
                (times["$key/alcohol"] ?: 0) > (times["$key/food"] ?: 0))
                joined.copy(confirmed=false) else joined
            combined[key] = consistent.copy(done=consistent.done.intersect(consistent.goals.habits.toSet()))
        }
    }
    return copy(
        goals = settings.goals, profile = settings.profile, revisions = times, days = combined,
        plans = if (newer("plans", plans, remote.plans)) remote.plans else plans,
        look = if (newer("look", look, remote.look)) remote.look else look,
        handWidth = if (newer("hand", handWidth, remote.handWidth)) remote.handWidth else handWidth
    )
}
