package app.lumicare

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class Sex(val label: String) {
    FEMALE("Женский"), MALE("Мужской"), UNSPECIFIED("Не указывать")
}

@Serializable
enum class Aim(val label: String) {
    MAINTAIN("Поддерживать вес"), LOSE("Снизить вес"), GAIN("Набрать вес"),
    CUT("Подсушиться"), MUSCLE("Набрать мышцы"), WELLBEING("Лучше себя чувствовать")
}

@Serializable
enum class Lifestyle(val label: String, val hint: String) {
    SEDENTARY("Обычные дела", "Большую часть дня сижу, немного хожу и занимаюсь домашними делами"),
    LIGHT("Легкая нагрузка", "Помимо обычных дел, около часа быстрой ходьбы в день или похожая нагрузка"),
    ACTIVE("Активный образ жизни", "Ежедневно около двух часов движения и спорта умеренной интенсивности"),
    INTENSE("Высокая нагрузка", "Много физической работы или длительные интенсивные тренировки почти каждый день")
}

@Serializable
data class Profile(
    val age: Int, val sex: Sex, val height: Int, val weight: Double, val desired: Double?,
    val aim: Aim, val lifestyle: Lifestyle, val workouts: Int, val walks: Int,
    val diet: String, val job: String = "", val healthGoal: String = "", val activityGoal: String = "",
    val pregnant: Boolean = false, val nursing: Boolean = false, val competing: Boolean = false,
    val model: Boolean = false, val worried: Boolean = false, val hideNumbers: Boolean = false,
    val vegan: Boolean = false
) {
    init {
        require(age in 1..120 && height in 50..260 && weight in 10.0..700.0)
        require(desired == null || desired in 10.0..700.0)
        require(workouts in 0..50 && walks in 0..1440)
    }

    private fun lowMass(kg: Double) =
        age >= 20 && !pregnant && kg * 10000 < 18.5 * height * height
    val lowTarget get() = desired?.let(::lowMass) == true
    val gentle get() = hideNumbers || worried || lowTarget || lowMass(weight) || age < 20
    val individual get() = pregnant || nursing || competing || model || aim == Aim.CUT

    // DRI EER, взрослые. Нагрузка учитывается один раз, в выбранной общей категории.
    val maintenance: Int? get() {
        if (gentle || individual || sex == Sex.UNSPECIFIED) return null
        val raw = if (sex == Sex.FEMALE) {
            val ageTerm = 7.01 * age
            when (lifestyle) {
                Lifestyle.SEDENTARY -> 584.90 - ageTerm + 5.72 * height + 11.71 * weight
                Lifestyle.LIGHT -> 575.77 - ageTerm + 6.60 * height + 12.14 * weight
                Lifestyle.ACTIVE -> 710.25 - ageTerm + 6.54 * height + 12.34 * weight
                Lifestyle.INTENSE -> 511.83 - ageTerm + 9.07 * height + 12.56 * weight
            }
        } else {
            val ageTerm = 10.83 * age
            when (lifestyle) {
                Lifestyle.SEDENTARY -> 753.07 - ageTerm + 6.50 * height + 14.10 * weight
                Lifestyle.LIGHT -> 581.47 - ageTerm + 8.30 * height + 14.94 * weight
                Lifestyle.ACTIVE -> 1004.82 - ageTerm + 6.52 * height + 15.91 * weight
                Lifestyle.INTENSE -> -517.88 - ageTerm + 15.61 * height + 19.11 * weight
            }
        }
        return raw.roundToInt().takeIf { it > 0 }
    }

    val notes: List<String> get() = buildList {
        if (age < 20) add("Пока организм растет, здесь можно заботиться о себе без подсчета калорий. Вопросы питания и роста обсуди с врачом.")
        if (lowTarget) add("Похоже, желаемый вес может быть слишком низким для твоего роста. Давай отложим эту цель и обсудим ее с врачом. Если мысли о весе тревожат, психолог может поддержать.")
        if (worried || lowMass(weight)) add("Ты заслуживаешь заботы при любом весе. Попробуй поговорить с врачом и психологом или психиатром, который работает с пищевым поведением. Можно попросить близкого человека пойти с тобой.")
        if (pregnant && vegan) add(
            "Во время беременности белок нужен для роста малыша. Если тебе подходит, полностью приготовленные яйца дают белок, холин и витамин B12. Холин важен для развития нервной системы.\n\n" +
            "Оставаться на растительном рационе тоже можно. Тофу и бобовые дают белок. Для B12 нужен надежный источник из обогащенных продуктов или добавок. Обсуди с акушером-гинекологом и диетологом B12, холин, железо, йод, кальций, витамин D и омега-3."
        )
        if (pregnant || nursing) add("В период беременности и кормления потребности меняются. Подобрать питание поможет врач. Обычное сравнение калорий выключено.")
        if (competing || aim == Aim.CUT) add("Подготовку и восстановление лучше планировать со спортивным врачом и диетологом. Здесь не будет ограничений питания или воды для сушки.")
        if (model) add("Подготовка к показу может создавать давление. Обсуди питание с врачом, а переживания о внешности можно разделить с психологом.")
        maintenance?.let {
            add("Ориентир для поддержания веса около $it ккал в сутки. Реальная потребность меняется. Люми сравнивает только подтвержденные дни, с запасом в обе стороны.")
            if (aim in setOf(Aim.LOSE, Aim.GAIN, Aim.MUSCLE)) add("Для цели «${aim.label}» обсуди изменение рациона с диетологом. Приложение не назначает дефицит или избыток.")
            if (lifestyle == Lifestyle.SEDENTARY && (walks >= 90 || workouts >= 5)) {
                add("В анкете много движения. Проверь, учитывает ли выбранная нагрузка прогулки, работу и тренировки вместе.")
            }
        }
        if (gentle) add("Включен бережный режим. Можно отмечать еду без цифр. Люми по-прежнему рядом.")
        else if (!individual && maintenance == null) add("Оценка недоступна для таких ответов. Дневником можно пользоваться без сравнения калорий.")
    }
}

fun Journal.withProfile(date: java.time.LocalDate, next: Profile?): Journal {
    val value = next?.maintenance
    val limits = goals.copy(
        low = value?.let { (it * 0.85).roundToInt() },
        high = value?.let { (it * 1.15).roundToInt() }
    )
    return copy(profile = next).configure(date, limits)
}
