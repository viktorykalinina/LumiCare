package app.lumicare

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import kotlinx.serialization.Serializable

object Kids {
    @Volatile internal var generation = 0L
        private set

    private fun mode(context: Context) = context.getSharedPreferences("mode", Context.MODE_PRIVATE)

    fun active(context: Context): Boolean = mode(context).getBoolean("kids", false)

    @Synchronized fun enter(context: Context) {
        generation++
        mode(context).edit(commit = true) { putBoolean("kids", true) }
        Reminders.silence(context.applicationContext)
    }

    @Synchronized fun exit(context: Context) {
        generation++
        mode(context).edit(commit = true) { putBoolean("kids", false) }
        Reminders.resume(context)
    }
}

internal enum class KidTask(val label: String) {
    SLEEP("Сон"), FOOD("Еда"), DRINK("Напитки"), TEETH("Чистка зубов"), HELP("Помощь"), PLAY("Игры")
}

@Serializable
internal data class KidsDay(
    val sleep: Int? = null,
    val meals: List<String> = emptyList(),
    val drinks: List<String> = emptyList(),
    val checked: Set<String> = emptySet(),
    val stars: Set<String> = emptySet(),
    val completedGames: Set<String> = emptySet()
) {
    init {
        require(sleep == null || sleep in 0..1440)
        require((meals + drinks).all { it.isNotBlank() && it.length <= 50 })
    }

    // Награждаем за саму отметку. Количество еды и длительность сна не меняют награду.
    fun markSleep() = copy(checked = checked + KidTask.SLEEP.name, stars = stars + KidTask.SLEEP.name)
    fun slept(minutes: Int?): KidsDay = if (minutes == null)
        copy(sleep = null, checked = checked - KidTask.SLEEP.name)
    else markSleep().copy(sleep = minutes)

    fun add(task: KidTask, title: String): KidsDay {
        val name = title.trim()
        require(name.length in 1..50)
        return when (task) {
            KidTask.FOOD -> copy(meals = meals + name, stars = stars + task.name)
            KidTask.DRINK -> copy(drinks = drinks + name, stars = stars + task.name)
            else -> throw IllegalArgumentException()
        }
    }

    fun remove(task: KidTask, index: Int): KidsDay {
        fun omit(list: List<String>) = list.filterIndexed { i, _ -> i != index }
        return when (task) {
            KidTask.FOOD -> copy(meals = omit(meals))
            KidTask.DRINK -> copy(drinks = omit(drinks))
            else -> throw IllegalArgumentException()
        }
    }

    val brushes get() = Brushing.entries.filter { it.starKey in checked }.toSet()
    fun brush(time: Brushing) = toggle(time.starKey)

    // У всех мини-игр одна общая звездочка. Ее можно получить и за игру вне экрана.
    fun finishGame(game: KidsGame): KidsDay = copy(
        completedGames = completedGames + game.name,
        checked = checked + KidTask.PLAY.name,
        stars = stars + KidTask.PLAY.name
    )

    fun toggle(id: String) = copy(
        checked = if (id in checked) checked - id else checked + id, stars = stars + id
    )
}

internal fun taskId(title: String) = "task/" + title.trim().lowercase()
internal fun kidTaskKey(title: String, picture: String) = title.trim().ifEmpty { picture }

@Serializable
internal data class KidsBook(
    val look: Look = Look(),
    val tasks: List<String> = emptyList(),
    val taskPictures:Map<String,String> = emptyMap(),
    val days: Map<String, KidsDay> = emptyMap()
) {
    fun day(date: LocalDate) = days[date.toString()] ?: KidsDay()

    fun change(date: LocalDate, edit: (KidsDay) -> KidsDay): KidsBook {
        val old = day(date)
        val next = edit(old)
        return if (next == old) this else copy(days = days + (date.toString() to next))
    }

    fun withTask(title: String, picture: String = ""): KidsBook {
        require(picture.isEmpty() || picture in goalIcons)
        // Для задания без текста используем сам рисунок как уникальное имя.
        // У старых заданий имена и ключи истории остаются прежними.
        val name = kidTaskKey(title, picture)
        require(name.length in 1..40 && tasks.none { taskId(it) == taskId(name) })
        return copy(tasks = tasks + name, taskPictures = taskPictures + (taskId(name) to picture.ifEmpty { "🎨" }))
    }
}
