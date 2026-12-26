package app.lumicare

import java.time.LocalDate

internal sealed interface VoiceAction {
    val summary: String

    data class Open(val page: Page, override val summary: String) : VoiceAction
    data class Form(val dialog: DialogId, override val summary: String) : VoiceAction

    enum class Kind { WATER, FOOD, ACTIVITY, REST, BATH, TIDY, WELL, SICK, STRESS, PERIOD }

    data class Record(val kind: Kind, val amount: Int = 0) : VoiceAction {
        val feeling get() = kind in listOf(Kind.WELL, Kind.SICK, Kind.STRESS, Kind.PERIOD)
        override val summary: String get() = when (kind) {
            Kind.WATER -> "Добавить воду. Стаканов · ${glasses(amount.toDouble())}"
            Kind.FOOD -> "Добавить еду · $amount ккал"
            Kind.ACTIVITY -> "Добавить движение · $amount мин"
            Kind.REST -> "Отметить день отдыха"
            Kind.BATH -> "Отметить душ сейчас"
            Kind.TIDY -> "Отметить уборку сейчас"
            Kind.WELL -> "Отметить хорошее самочувствие и снять все отметки о недомогании за сегодня"
            Kind.SICK -> "Отметить физическое недомогание"
            Kind.STRESS -> "Отметить, что тяжело на душе"
            Kind.PERIOD -> "Отметить болезненные месячные"
        }

        fun blocked(journal: Journal, date: LocalDate): String? {
            val day = journal.day(date)
            return when {
                kind == Kind.FOOD && journal.profile?.gentle == true ->
                    "В бережном режиме открой питание и отметь еду без цифр."
                kind == Kind.FOOD && (journal.linked || day.imported != null) ->
                    "Включен импорт. Запиши еду в приложении, из которого поступают данные."
                kind == Kind.ACTIVITY && day.minutes + amount > 1440 ->
                    "С этой записью получится больше 24 часов движения за день. Проверь число минут."
                else -> null
            }
        }

        fun applyTo(day: Day, now: Long): Day = when (kind) {
            Kind.WATER -> day.drink(amount)
            Kind.FOOD -> day.addMeal(amount)
            Kind.ACTIVITY -> day.exercise(amount)
            Kind.REST -> day.copy(rest = true)
            Kind.BATH -> day.copy(washedAt = now)
            Kind.TIDY -> day.copy(tidiedAt = now)
            Kind.WELL -> day.copy(checkedIn = true, symptoms = emptySet())
            Kind.SICK -> day.copy(checkedIn = true, symptoms = day.symptoms + Symptom.SICK)
            Kind.STRESS -> day.copy(checkedIn = true, symptoms = day.symptoms + Symptom.STRESS)
            Kind.PERIOD -> day.copy(checkedIn = true, symptoms = day.symptoms + Symptom.PERIOD)
        }
    }
}

// Только полное совпадение одной команды. Не угадываем действие по слову внутри фразы.
internal object VoiceCommands {
    private val numbers = mapOf(
        "один" to 1, "одна" to 1, "одну" to 1, "два" to 2, "две" to 2, "три" to 3,
        "четыре" to 4, "пять" to 5, "шесть" to 6, "семь" to 7, "восемь" to 8, "девять" to 9,
        "десять" to 10, "одиннадцать" to 11, "двенадцать" to 12, "тринадцать" to 13,
        "четырнадцать" to 14, "пятнадцать" to 15, "шестнадцать" to 16, "семнадцать" to 17,
        "восемнадцать" to 18, "девятнадцать" to 19, "двадцать" to 20, "тридцать" to 30,
        "сорок" to 40, "пятьдесят" to 50, "шестьдесят" to 60, "семьдесят" to 70,
        "восемьдесят" to 80, "девяносто" to 90, "сто" to 100, "двести" to 200,
        "триста" to 300, "четыреста" to 400, "пятьсот" to 500, "шестьсот" to 600,
        "семьсот" to 700, "восемьсот" to 800, "девятьсот" to 900, "тысяча" to 1000,
        "тысячу" to 1000
    )

    private fun number(raw: String): Int? {
        if (raw.matches(Regex("[0-9]{1,5}"))) return raw.toInt()
        var total = 0
        var limit = 1001
        for (part in raw.split(' ')) {
            val v = numbers[part] ?: return null
            if (v >= limit) return null
            total += v
            limit = when {
                v == 1000 -> 1000
                v >= 100 -> 100
                v >= 20 -> 10
                else -> 0
            }
        }
        return total
    }

    private val water = Regex("(?:(?:вода|воды|выпил|выпила|попил|попила) )?(.+?) стакан(?:а|ов|ы)?(?: воды| чая| кофе)?")
    private val calories = Regex("(?:еда |еды |съел |съела |питание )?(.+?) (?:ккал|калори(?:я|ю|и|й)|килокалори(?:я|ю|и|й))")
    private val minutes = Regex("(?:(?:движение|активность|прогулка|тренировка|ходьба|спорт) )?(.+?) (?:мин|минут[аыу]?)(?: ходьбы| прогулки| движения| тренировки| активности| спорта)?")
    private val spaces = Regex("[\\s\\u00a0]+")
    private val action = Regex("^(?:(?:добавь|добавить|запиши|записать|отметь|отметить|я) )?")

    fun parse(raw: String): VoiceAction? {
        if (raw.length > 160) return null
        val text = raw.lowercase().replace('\u0451', 'е').trim().trimEnd('.', '!', ',')
            .replace(spaces, " ").trim()
        val target = text.removePrefix("открой ").removePrefix("открыть ")
        when (target) {
            "сон", "дневник сна" -> return VoiceAction.Open(Page.SLEEP, "Открыть сон")
            "витамины", "лекарства", "витамины и лекарства" -> return VoiceAction.Open(Page.COURSES, "Открыть витамины и лекарства")
            "анкету", "анкета", "профиль" -> return VoiceAction.Open(Page.PROFILE, "Открыть анкету")
            "гардероб", "питомец", "внешность" -> return VoiceAction.Open(Page.CLOSET, "Открыть гардероб")
            "алкоголь" -> return VoiceAction.Open(Page.ALCOHOL, "Открыть алкоголь")
            "напиток по фото", "фото" -> return VoiceAction.Open(Page.PHOTO, "Открыть оценку напитка по фото")
            "дневник", "историю", "история" -> return VoiceAction.Open(Page.HISTORY, "Открыть дневник")
            "настройки" -> return VoiceAction.Open(Page.OPTIONS, "Открыть настройки")
            "новая заметка", "заметку", "заметка", "запись в дневнике" -> return VoiceAction.Form(DialogId.NOTE, "Добавить заметку")
            "шаги", "шагомер" -> return VoiceAction.Form(DialogId.STEPS,"Открыть шаги")
            "курение", "бросить курить", "вейп" -> return VoiceAction.Form(DialogId.QUIT,"Открыть цель без курения")
            "настроение", "уровень сил", "самочувствие" -> return VoiceAction.Form(DialogId.FEEL, "Открыть самочувствие")
            "вода", "воду", "напитки" -> return VoiceAction.Form(DialogId.WATER, "Открыть воду и напитки")
            "еда", "еду", "питание" -> return VoiceAction.Form(DialogId.MEAL, "Открыть питание")
            "движение", "спорт", "активность" -> return VoiceAction.Form(DialogId.MOVE, "Открыть движение")
            "цели" -> return VoiceAction.Form(DialogId.GOALS, "Открыть цели")
        }
        val command = text.replaceFirst(action, "")
        when (command) {
            "душ", "помылся", "помылась", "принял душ", "приняла душ", "искупался", "искупалась" ->
                return VoiceAction.Record(VoiceAction.Kind.BATH)
            "уборка", "уборку", "убрался", "убралась", "прибрался", "прибралась" ->
                return VoiceAction.Record(VoiceAction.Kind.TIDY)
            "день отдыха", "отдых", "сегодня отдыхаю" -> return VoiceAction.Record(VoiceAction.Kind.REST)
            "все хорошо", "мне хорошо", "хорошее самочувствие" -> return VoiceAction.Record(VoiceAction.Kind.WELL)
            "мне плохо", "плохо физически", "болею", "мне физически плохо" -> return VoiceAction.Record(VoiceAction.Kind.SICK)
            "тяжело на душе", "мне грустно", "мне тревожно", "стресс" -> return VoiceAction.Record(VoiceAction.Kind.STRESS)
            "боль при месячных", "болезненные месячные" -> return VoiceAction.Record(VoiceAction.Kind.PERIOD)
            "стакан", "стакан воды", "выпил стакан воды", "выпила стакан воды" -> return VoiceAction.Record(VoiceAction.Kind.WATER, GLASS_ML)
            "полстакана", "полстакана воды", "пол стакана воды" -> return VoiceAction.Record(VoiceAction.Kind.WATER, GLASS_ML / 2)
        }
        val glasses = water.matchEntire(command)?.groupValues?.get(1) ?: command.dropPrefixOrNull("вода ")
        if (glasses != null) {
            val ml = when (glasses) {
                "0,5", "0.5", "пол" -> GLASS_ML / 2
                "1,5", "1.5", "полтора" -> 3 * GLASS_ML / 2
                else -> (number(glasses) ?: return null) * GLASS_ML
            }
            return if (ml in 1..5000) VoiceAction.Record(VoiceAction.Kind.WATER, ml) else null
        }
        val kcal = calories.matchEntire(command)?.groupValues?.get(1) ?: command.dropPrefixOrNull("еда ")
        if (kcal != null) {
            val value = number(kcal) ?: return null
            return if (value in 1..99999) VoiceAction.Record(VoiceAction.Kind.FOOD, value) else null
        }
        val activity = minutes.matchEntire(command)?.groupValues?.get(1) ?: command.dropPrefixOrNull("движение ")
        val value = activity?.let(::number) ?: return null
        return if (value in 1..1440) VoiceAction.Record(VoiceAction.Kind.ACTIVITY, value) else null
    }

    private fun String.dropPrefixOrNull(prefix: String) = takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
}
