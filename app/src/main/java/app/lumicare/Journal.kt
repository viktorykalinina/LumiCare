package app.lumicare

import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.Serializable

@Serializable
data class Goals(
    val sleepTarget: Int = 480,
    val glasses: Int = 6,
    val minutes: Int = 20,
    val low: Int? = null,
    val high: Int? = null,
    val habits: List<String> = emptyList(),
    val estimateFood: Boolean = true,
    val steps: Int = 6000,
    val habitIcons: Map<String, String> = emptyMap()
) {
    init {
        require(steps in 1..999999)
        require(sleepTarget in 1..1440)
        require(glasses in 1..30 && minutes in 1..1440)
        require((low == null && high == null) ||
            (low != null && high != null && low in 1..99999 && high in low..99999))
        require(habits.all { it.isNotBlank() && it.length <= 40 } && habits.distinct() == habits)
    }

    val rangeText get() = if (low == null) "Без диапазона" else "$low-$high ккал"
}

@Serializable
enum class Symptom(val label: String) {
    SICK("Плохо физически"), STRESS("Тяжело на душе"), PERIOD("Болезненные месячные")
}

enum class Mood(val caption: String) {
    SLEEPY("Люми клюет носом"), HEADACHE("У Люми побаливает голова"),
    DELIGHT("Люми в восторге!"), DUSTY("Люми рядом"),
    DIZZY("У Люми кружится голова"), RECOVERY("Люми восстанавливается"),
    TOO_MUCH("Люми нехорошо"),
    CALM("Люми рядом"), BRIGHT("Люми радуется"), PLAY("Люми полон сил"),
    REST("Люми отдыхает"), HURT("У Люми болит живот"),
    SICK("Люми приболел"), SAD("Люми хочет обняться"), QUIET("У Люми мало сил"),
    FULL("Люми некомфортно"),
    SPARKLE("Улыбка Люми сияет"), FRESH("Люми освежился"), WALK("Люми на прогулке"),
    PROUD("Люми гордится тобой"), HUG("Люми тихонько обнимает"), LISTEN("Люми слушает тебя"),
    EAGER("У Люми море энергии"), COZY("Люми хочет укутаться"), CARED("Люми чувствует заботу"),
    DREAM("Люми мечтает"), WINK("Люми подмигивает"), GLEE("Люми смеется"),
    PEACE("Люми дышит спокойно"), THOUGHT("Люми задумался"), TASTY("Люми доволен обедом")
}

const val GLASS_ML = 250
fun glasses(ml: Double): String {
    val value = ml / GLASS_ML
    return if (value > 0 && value < 0.05) "< 0,1"
        else String.format(Locale.ROOT, "%.1f", value).removeSuffix(".0").replace('.', ',')
}

@Serializable
data class Day(
    val goals: Goals = Goals(),
    val drinks: List<Int> = emptyList(),
    val meals: List<Int> = emptyList(),
    val intakes: List<Intake> = emptyList(),
    val alcohol: List<Alcohol> = emptyList(),
    val sleep: List<SleepInterval> = emptyList(),
    val brushes: Set<Brushing> = emptySet(),
    val washedAt: Long? = null,
    val tidiedAt: Long? = null,
    val imported: Int? = null,
    val confirmed: Boolean = false,
    val workouts: List<Int> = emptyList(),
    val rest: Boolean = false,
    val symptoms: Set<Symptom> = emptySet(),
    val ate: Boolean = false,
    val checkedIn: Boolean = false,
    val done: Set<String> = emptySet(),
    val steps: Int? = null,
    val spirits: Int? = null,
    val energy: Int? = null
) {
    init {
        require(steps == null || steps >= 0)
        require(spirits == null || spirits in 1..5)
        require(energy == null || energy in 1..5)
    }
    val kcal get() = imported ?: (meals.sum() + alcohol.sumOf { it.kcal })
    val minutes get() = workouts.sum()
    // Грубая оценка по среднему составу смешанного рациона, см. README.
    val foodWater get() = if (goals.estimateFood) (kcal - alcohol.sumOf { it.kcal }).coerceAtLeast(0) * 0.3 else 0.0
    val water get() = drinks.sum() + foodWater
    val below get() = confirmed && kcal > 0 && goals.low?.let { kcal < it } == true
    val above get() = confirmed && goals.high?.let { kcal > it } == true

    val mood: Mood get() = when {
        Symptom.PERIOD in symptoms -> Mood.HURT
        Symptom.SICK in symptoms -> Mood.SICK
        Symptom.STRESS in symptoms -> Mood.SAD
        below -> Mood.QUIET
        above -> Mood.FULL
        rest -> Mood.REST
        minutes >= goals.minutes -> Mood.PLAY
        brushes.isNotEmpty() || water > 0 || minutes > 0 || done.isNotEmpty() || checkedIn || ate || confirmed -> Mood.BRIGHT
        else -> Mood.CALM
    }

    fun withGoals(next: Goals) = copy(
        goals = next, done = done.intersect(next.habits.toSet()),
        confirmed = confirmed && goals.low == next.low && goals.high == next.high
    )

    // Импорт заменяет сумму дня. При отключении остается ручной дневник.
    fun withImport(value: Int?): Day {
        require(value == null || value >= 0)
        return if (value == imported) this else copy(imported = value, confirmed = false)
    }

    fun addMeal(value: Int): Day {
        require(value in 1..99999 && imported == null)
        return copy(meals = meals + value, confirmed = false)
    }

    fun drink(value: Int): Day {
        require(value in 1..5000)
        return copy(drinks = drinks + value)
    }

    fun exercise(value: Int): Day {
        require(value in 1..1440 && value <= 1440 - minutes)
        return copy(workouts = workouts + value, rest = false)
    }

    fun brush(time:Brushing) = copy(brushes=if(time in brushes) brushes-time else brushes+time)

    fun toggle(name: String): Day {
        require(name in goals.habits)
        return copy(done = if (name in done) done - name else done + name)
    }

    val guidance: List<String> get() = buildList {
        if (Symptom.PERIOD in symptoms) add(
            "Обратись к гинекологу, особенно если боль мешает обычным делам. " +
            "При сильной или нарастающей боли внизу живота, обмороке или обильном кровотечении с болью вызови экстренную помощь."
        )
        if (Symptom.SICK in symptoms) add(
            "Свяжись с терапевтом и расскажи о симптомах. Если состояние резко ухудшается или трудно дышать, вызови экстренную помощь."
        )
        if (spirits == 1 && Symptom.STRESS !in symptoms) add(
            "Похоже, сегодня очень непросто. Если можешь, побудь рядом с тем, кому доверяешь. Можно поговорить с врачом или психологом."
        )
        if (Symptom.STRESS in symptoms) add(
            "Поговори с психологом, психиатром или терапевтом. При мыслях о самоубийстве или желании навредить себе обратись за срочной помощью прямо сейчас."
        )
        if (below || above) {
            val direction = if (below) "меньше" else "больше"
            add("В дневнике $direction калорий, чем в твоем диапазоне. Один день не дает полной картины. " +
                "Если это повторяется или еда вызывает тревогу, обратись к терапевту или специалисту по расстройствам пищевого поведения.")
        }
    }
}

@Serializable
data class Journal(
    val goals: Goals = Goals(),
    val profile: Profile? = null,
    val handWidth: Double? = null,
    val linked: Boolean = false,
    val plans: List<IntakePlan> = emptyList(),
    val look: Look = Look(),
    val revisions: Map<String, Long> = emptyMap(),
    val days: Map<String, Day> = emptyMap(),
    val stepsLinked: Boolean = false,
    val notes: Map<String, List<Memo>> = emptyMap(),
    val quit: Quit? = null
) {
    fun day(date: LocalDate) = days[date.toString()] ?: Day(goals)
    fun update(date: LocalDate, edit: (Day) -> Day): Journal {
        val current = day(date)
        val next = edit(current)
        return if (current == next) this else copy(days = days + (date.toString() to next))
    }

    fun configure(date: LocalDate, next: Goals) =
        copy(goals = next).update(date) { it.withGoals(next) }

    fun unlink(date: LocalDate) = copy(linked = false).update(date) { it.withImport(null) }
}
