package app.lumicare

import java.math.BigDecimal

internal data class DurationNote(
    val text: String,
    val source: String,
    val confirmForm: String? = null
)

private const val IBUPROFEN = "https://www.nhs.uk/medicines/ibuprofen-for-adults/"
private const val PARACETAMOL = "https://www.nhs.uk/medicines/paracetamol-for-adults/"
private const val VITAMIN_B = "https://www.nhs.uk/conditions/vitamins-and-minerals/vitamin-b/"
private const val FOLIC_ACID = "https://www.nhs.uk/medicines/folic-acid/"

// Срок в планах отсчитывается от первого дня курса. Он не показывает длительность
// фактического приема и не позволяет установить, назначил ли врач такой курс.
internal fun durationNote(
    plan: IntakePlan, profile: Profile?, confirmedForm: Boolean = false
): DurationNote? {
    if (plan.stopped != null) return null
    if (plan.substance == "COC") return DurationNote(
        "Схемы приема КОК различаются. Проверь порядок активных таблеток, плацебо и перерывов по инструкции к своей упаковке. Если пропустила таблетку или перепутала дни, как можно скорее свяжись с врачом или фармацевтом. Дневник не оценивает контрацептивную защиту.",
        "https://www.nhs.uk/contraception/methods-of-contraception/combined-pill/how-to-take-it/"
    )
    if (plan.substance == "B9" && profile?.pregnant == true) {
        return DurationNote(
            "Для профилактики NHS выделяет первые 12 недель беременности. Дата начала курса не показывает срок беременности. " +
                "Когда продолжать или завершать прием фолиевой кислоты, уточни у акушера-гинеколога.",
            FOLIC_ACID
        )
    }
    if (plan.substance == "B6") {
        if (profile == null || profile.age < 19 || profile.pregnant || profile.nursing || plan.weekly || plan.cyclic) return null
        val daily = Safety.amount(plan)?.multiply(BigDecimal(plan.times)) ?: return null
        if (daily <= BigDecimal.TEN || daily >= BigDecimal(200)) return null
        return DurationNote(
            "Для такой суточной дозы витамина B6 из добавок безопасная длительность приема не установлена. " +
                "Если врач не назначал этот курс, обсуди с ним дозу и срок.",
            VITAMIN_B
        )
    }
    if (plan.substance.isNotEmpty()) return null
    // Применяем правила только к точному названию единственного вещества.
    val ibuprofen = when (plan.name.trim().lowercase()) {
        "ибупрофен", "ibuprofen" -> true
        "парацетамол", "paracetamol" -> false
        else -> return null
    }
    val source = if (ibuprofen) IBUPROFEN else PARACETAMOL
    if (profile == null) return DurationNote(
        "Для проверки срока нужен возраст. Взрослые рекомендации по длительности не подходят детям.", source
    )
    if (profile.age < 18) return DurationNote(
        "До 18 лет срок приема лучше уточнить у педиатра. Здесь доступны рекомендации только для взрослых.", source
    )
    if (profile.pregnant) return DurationNote(
        if (ibuprofen) "При беременности NHS советует избегать ибупрофена без рекомендации врача или фармацевта. Обсуди с ними свой план."
        else "Во время беременности обсуди подходящую дозу и длительность приема парацетамола с врачом или фармацевтом.",
        source
    )
    if (profile.nursing) return DurationNote(
        "При грудном вскармливании обсуди препарат, дозу и срок с врачом или фармацевтом.", source
    )
    val limit = if (ibuprofen) 10 else 3
    if (plan.days != null && plan.days <= limit) return null
    // По массе нельзя отличить таблетки от геля, раствора или другой формы.
    if (plan.unit !in setOf("табл.", "капс.")) {
        val clarification = when {
            plan.unit in setOf("мг", "г", "мкг") -> "Это таблетки или капсулы"
            !ibuprofen && plan.unit == "мл" -> "Это суспензия для приема внутрь"
            else -> return null
        }
        if (!confirmedForm) return DurationNote(
            "Для проверки срока уточни форму препарата. По единице измерения ее определить нельзя.",
            source, clarification
        )
    }
    val status = when {
        plan.days == null -> "Дата окончания не указана."
        plan.flexibleWeek -> "В недельном расписании дни приема неизвестны."
        plan.weekly || plan.cyclic -> "Общий срок включает промежутки между приемами."
        else -> "Указан длительный курс."
    }
    val guidance = if (ibuprofen) "принимать ибупрофен в таблетках или капсулах дольше 10 дней"
        else "принимать парацетамол дольше 3 дней"
    return DurationNote(
        "$status Без назначения врача NHS не рекомендует взрослым $guidance. " +
            "Если врач назначил другой срок, следуй его рекомендациям. При сомнениях уточни срок у врача.",
        source
    )
}
