package app.lumicare

import java.math.BigDecimal

// Верхние уровни потребления (UL) для взрослых 19+. Ссылки ведут к таблицам NIH ODS.
// UL не определяет токсичность разовой дозы или подходящую длительность курса.
internal data class Nutrient(
    val name: String,
    val page: String,
    val unit: String,
    val usLimit: Int,
    val scope: String = "С учетом еды, напитков и добавок.",
    val after50: Int? = null,
    val efsa: Int? = null
) {
    val url get() = "https://ods.od.nih.gov/factsheets/$page-Consumer/"

    fun limit(age: Int?): Int =
        if (after50 != null && (age == null || age > 50)) after50 else usLimit
}

internal object Safety {
    const val URGENT = "Если возможна передозировка, срочно обратись в токсикологический центр или вызови экстренную помощь. Не жди симптомов."

    internal val nutrients = mapOf(
        "A" to Nutrient("Витамин A · ретинол", "VitaminA", "мкг", 3000,
            "Только готовый витамин A из всех источников, в мкг RAE. Бета-каротин сюда не входит."),
        "B3" to Nutrient("Витамин B3 · ниацин", "Niacin", "мг", 35,
            "Для ниацина из добавок и обогащенных продуктов."),
        "B6" to Nutrient("Витамин B6", "VitaminB6", "мг", 100, efsa = 12),
        "B9" to Nutrient("Фолиевая кислота", "Folate", "мкг", 1000,
            "Из добавок и обогащенных продуктов. Укажи массу фолиевой кислоты. Для других форм фолата и единиц DFE сравнение не подходит."),
        "C" to Nutrient("Витамин C", "VitaminC", "мг", 2000),
        "D" to Nutrient("Витамин D2 или D3", "VitaminD", "мкг", 100,
            "Из всех источников. 1 мкг витамина D равен 40 МЕ. Для активных аналогов сравнение не подходит."),
        "Ca" to Nutrient("Кальций", "Calcium", "мг", 2500, after50 = 2000),
        "Cu" to Nutrient("Медь", "Copper", "мкг", 10000),
        "Fe" to Nutrient("Железо", "Iron", "мг", 45),
        "I" to Nutrient("Йод", "Iodine", "мкг", 1100),
        "Mg" to Nutrient("Магний", "Magnesium", "мг", 350,
            "Только из добавок и лекарств. Магний, который естественно содержится в еде и воде, исключен."),
        "Se" to Nutrient("Селен", "Selenium", "мкг", 400, efsa = 255),
        "Zn" to Nutrient("Цинк", "Zinc", "мг", 40)
    )
    val substances = mapOf("" to "Другое или лекарство") + nutrients.mapValues { it.value.name }

    fun units(code: String): List<String> = when (code) {
        "" -> listOf("мг", "мкг", "г", "мл", "МЕ", "табл.", "капс.", "капли")
        "D" -> listOf("МЕ", "мкг", "мг")
        else -> when (nutrients[code]?.unit) {
            "мг" -> listOf("мг", "мкг", "г")
            "мкг" -> listOf("мкг", "мг")
            else -> emptyList()
        }
    }

    // Сравниваем до форматирования. МЕ переводим только для явно выбранных D2/D3.
    internal fun amount(plan: IntakePlan): BigDecimal? {
        val nutrient = nutrients[plan.substance] ?: return null
        if (!plan.dose.isFinite() || plan.dose <= 0 || plan.unit !in units(plan.substance)) return null
        val dose = BigDecimal.valueOf(plan.dose)
        val mcg = when (plan.unit) {
            "мкг" -> dose
            "мг" -> dose.movePointRight(3)
            "г" -> dose.movePointRight(6)
            "МЕ" -> dose.divide(BigDecimal(40))
            else -> return null
        }
        return if (nutrient.unit == "мг") mcg.movePointLeft(3) else mcg
    }

    internal fun total(day: Day, code: String): BigDecimal? {
        if (code !in nutrients) return null
        var sum = BigDecimal.ZERO
        for (record in day.intakes) {
            if (record.plan.substance == code) sum += amount(record.plan) ?: return null
        }
        return sum
    }

    internal fun warning(code: String, amount: BigDecimal, profile: Profile?): String? {
        val item = nutrients[code] ?: return null
        val age = profile?.age
        val limit = item.efsa ?: item.limit(age)
        if (amount < BigDecimal(limit)) return null
        if (age != null && age < 19) {
            return "${item.name}. Количество достигает даже взрослого верхнего уровня. Для этого возраста взрослый справочник не подходит. Срочно обратись к врачу."
        }
        val group = when {
            item.after50 != null && (age == null || age > 50) -> "для людей от 51 года"
            else -> "для взрослых от 19 лет"
        }
        val source = if (item.efsa == null) "США" else "EFSA"
        val status = if (amount > BigDecimal(limit)) "превышен" else "достигнут"
        return "${item.name}. Уже $status верхний уровень $group ($source) - $limit ${item.unit} за сутки. " +
            "Срочно уточни дозу у врача или фармацевта. Не меняй назначение самостоятельно."
    }

    fun warnings(day: Day, profile: Profile? = null): List<String> {
        val issues = day.intakes.map { it.plan.substance }.distinct().mapNotNull { code ->
            val sum = total(day, code) ?: return@mapNotNull null
            warning(code, sum, profile)
        }
        return if (issues.isEmpty()) emptyList() else issues + URGENT
    }
}
