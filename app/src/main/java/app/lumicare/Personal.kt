package app.lumicare

import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class Memo(val text: String, val time: Long, val id: String = UUID.randomUUID().toString()) {
    init { require(text.isNotBlank() && text.length <= 8000 && id.isNotBlank()) }
}

internal fun Journal.appendMemo(date: LocalDate, text: String, now: Long): Journal {
    val key = date.toString()
    return copy(notes = notes + (key to (notes[key].orEmpty() + Memo(text.trim(), now))))
}

internal fun Journal.editMemo(key: String, original: Memo, text: String?): Journal {
    val list = notes[key].orEmpty()
    require(original in list)
    val next = if (text == null) list - original
        else list.map { if (it.id == original.id) it.copy(text = text.trim()) else it }
    return copy(notes = if (next.isEmpty()) notes - key else notes + (key to next))
}

@Serializable
enum class Use(val title: String) { CIGARETTE("Сигареты"), VAPE("Вейп") }

@Serializable
data class SmokingEvent(val kind: Use, val time: Long)

// Не пишем тики на диск. Достаточно сохранять только реальные события.
@Serializable
data class Quit(
    val kind: Use,
    val start: Long,
    val regular: Boolean = false,
    val events: List<SmokingEvent> = emptyList()
) {
    init { require(start >= 0L && events.all { it.time >= start }) }
    val since get() = events.lastOrNull()?.time ?: start
    val latestKind get() = events.lastOrNull()?.kind ?: kind
    fun record(value: Use, time: Long): Quit {
        require(time >= since)
        return copy(events = events + SmokingEvent(value,time))
    }
    fun undo() = copy(events = events.dropLast(1))
    fun elapsed(now: Long): String {
        val seconds = (now - since).coerceAtLeast(0) / 1000
        val days = seconds / 86400
        val stamp = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600 % 24, seconds / 60 % 60, seconds % 60)
        return if (days == 0L) stamp else "$days дн. $stamp"
    }

    fun held(now: Long): Use? {
        // Режим регулярного употребления указывает сам человек. Разовая отметка видна 15 минут.
        return if (regular || (events.isNotEmpty() && now - since in 0 until 900_000L))
            latestKind else null
    }
}

internal data class Reaction(val label: String, val mood: Mood)

internal fun Journal.reactions(date: LocalDate, now: Long = System.currentTimeMillis()): List<Reaction> {
    val d = day(date)
    return buildList {
        fun add(label:String, mood:Mood) { add(Reaction(label,mood)) }
        if (medicationAlerts(date).isNotEmpty()) add("Проверить приемы", Mood.TOO_MUCH)
        if (d.symptoms.contains(Symptom.PERIOD)) add("Болезненные месячные",Mood.HURT)
        if (d.symptoms.contains(Symptom.SICK)) add("Недомогание",Mood.SICK)
        if (d.symptoms.contains(Symptom.STRESS)) add("Тяжело на душе",Mood.SAD)
        if (d.alcohol.any { it.recentAt(now) }) add("Алкоголь",Mood.DIZZY)
        else if (d.alcohol.isNotEmpty()) add("После алкоголя",Mood.REST)
        if (hangover(date)) add("Восстановление", Mood.RECOVERY)
        if (d.below || d.above) add("Питание", if (d.below) Mood.QUIET else Mood.FULL)
        d.sleepMood()?.let { add("Сон", it) }
        d.spirits?.let {
            add("Настроение · $it/5", when(it) {
                1 -> Mood.HUG
                2 -> Mood.SAD
                3 -> Mood.THOUGHT
                4 -> Mood.WINK
                else -> Mood.GLEE
            })
        }
        d.energy?.let {
            add("Силы · $it/5", when(it) {
                1 -> Mood.QUIET
                2 -> Mood.COZY
                3 -> Mood.PEACE
                4 -> Mood.BRIGHT
                else -> Mood.EAGER
            })
        }
        if (d.washedAt != null) add("Душ", Mood.DELIGHT)
        if (d.tidiedAt != null) add("Уборка", Mood.DELIGHT)
        if (d.rest) add("Отдых",Mood.REST)
        if (d.minutes > 0) add("Движение · ${d.minutes} мин", if (d.minutes >= d.goals.minutes) Mood.PLAY else Mood.WALK)
        d.steps?.let { add("Шаги · $it",when {
            it >= d.goals.steps -> Mood.PROUD
            it > 0 -> Mood.WALK
            else -> Mood.REST
        }) }
        if (d.brushes.isNotEmpty()) add("Зубы · ${d.brushes.size}/2",if (d.brushes.size == 2) Mood.SPARKLE else Mood.WINK)
        if (d.intakes.isNotEmpty() && medicationAlerts(date).isEmpty()) add("Приемы · ${d.intakes.size}", Mood.CARED)
        if (notes[date.toString()].orEmpty().isNotEmpty()) add("Заметки · ${notes[date.toString()]?.size}",Mood.LISTEN)
        if (d.sleep.isNotEmpty() && d.sleepMood()==null) add("Сон",Mood.DREAM)
        if ((d.ate || d.meals.isNotEmpty() || d.imported != null) && !d.above && !d.below)
            add(if (d.meals.size>1 && d.imported==null && profile?.gentle!=true) "Еда · ${d.meals.size}" else "Еда",Mood.TASTY)
        if (d.water > 0) add("Вода · ${glasses(d.water)} ст.",if (d.water >= d.goals.glasses * GLASS_ML) Mood.SPARKLE else Mood.FRESH)
        d.done.forEach { add(it,Mood.PROUD) }
        if (d.checkedIn && d.symptoms.isEmpty() && d.spirits==null && d.energy==null) add("Самочувствие",Mood.BRIGHT)
        quit?.let { add("Цель без курения",if(it.held(now)==null) Mood.PEACE else Mood.THOUGHT) }
    }
}
