package app.lumicare

import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
data class Alcohol(
    val name: String,
    val ml: Int,
    val kcal: Int,
    val abv: Double,
    val time: Long = System.currentTimeMillis()
) {
    init {
        require(name.isNotBlank() && name.length <= 80 && ml in 1..5000)
        require(abv > 0 && abv <= 100 && kcal in 0..50000)
    }

    // Округление NHS для этанола, 10 мл соответствуют примерно 8 г.
    val grams get() = ml * abv / 100.0 * 0.8
}

// Час анимации не связан со скоростью выведения этанола.
internal fun Alcohol.recentAt(now: Long): Boolean = time in (now - 3_600_000L + 1)..now
fun Alcohol.recent(): Boolean = recentAt(System.currentTimeMillis())

// Игровое событие по объему за календарный день. Индивидуальный риск так не вычислить.
private const val RECOVERY_EVENT_GRAMS = 4 * 14
fun Journal.hangover(date: LocalDate): Boolean =
    day(date.minusDays(1)).alcohol.sumOf { it.grams } >= RECOVERY_EVENT_GRAMS

const val RECOVERY_TIP = "Люми отдыхает. Проверь самочувствие, дай себе время на восстановление."
internal const val ALCOHOL_URGENT = "При подозрении на отравление, потере сознания, судорогах, редком или неровном дыхании сразу вызови экстренную помощь. Не оставляй человека одного."
private const val PREGNANCY = "При беременности безопасное количество алкоголя неизвестно. Воздержись от него и обсуди ситуацию с акушером-гинекологом."
private const val INTERACTIONS = "Алкоголь с некоторыми лекарствами может вызвать сильную сонливость или угнетение дыхания. Уточни совместимость у врача или фармацевта."

fun recoveryAdvice(): List<String> = listOf(
    "После вчерашних записей у Люми похмелье. Это игровая реакция. По количеству выпитого нельзя предсказать твое самочувствие.",
    "Для восстановления нужно время. Отдохни. Если ты в сознании и можешь нормально глотать, пей воду небольшими глотками. Не опохмеляйся. Кофе и душ не ускоряют восстановление.",
    "Внимание и реакция могут оставаться сниженными. Не садись за руль при недомогании. Если тебе плохо, обратись к врачу.",
    ALCOHOL_URGENT
)

fun Journal.alcoholWarnings(date: LocalDate): List<String> = buildList {
    val day = day(date)
    if (day.alcohol.isEmpty()) return@buildList
    if (day.alcohol.sumOf { it.grams } >= RECOVERY_EVENT_GRAMS) {
        add("Сегодня отмечено много алкоголя. Возможны отравление и плохое самочувствие завтра. По записям нельзя оценить степень опьянения.")
    }
    if (profile?.pregnant == true) add(PREGNANCY)
    if (profile?.nursing == true) add("При грудном вскармливании безопаснее воздержаться от алкоголя. Обсуди кормление с врачом.")
    if (day.intakes.isNotEmpty() || plans.any { it.active(date) }) add(INTERACTIONS)
    if (isNotEmpty()) add(ALCOHOL_URGENT)
}

internal data class DrinkInfo(
    val title: String, val abv: Double, val energy: Double?, val composition: String,
    val aliases: List<String> = emptyList()
)

internal object AlcoholGuide {
    const val RISK = "Алкоголь может нарушать координацию, ухудшать сон и замедлять реакцию. Он повышает риск ряда видов рака. После употребления не садись за руль. По состоянию Люми нельзя судить о трезвости."
    const val PRECAUTIONS = "$PREGNANCY\n\n$INTERACTIONS"

    // Типичные варианты, значения на 100 мл по справкам NHS, MedlinePlus и Drinkaware.
    // Состав и крепость коктейлей зависят от рецепта и разбавления.
    val entries = listOf(
        DrinkInfo("Пиво", 5.0, 42.5, "Солод, хмель и дрожжи. Крепость сортов различается.", listOf("лагер", "эль", "beer", "светлое пиво", "темное пиво")),
        DrinkInfo("Красное вино", 12.0, 83.3, "Ферментированный виноград. Сахар зависит от сорта.", listOf("вино красное", "мерло", "каберне", "пино нуар", "red wine")),
        DrinkInfo("Белое вино", 12.0, 80.7, "Ферментированный виноград. Сахар зависит от сорта.", listOf("вино белое", "шардоне", "рислинг", "white wine")),
        DrinkInfo("Сидр", 4.5, 43.1, "Обычно сброженный яблочный сок. Возможен добавленный сахар.", listOf("cider")),
        DrinkInfo("Игристое вино", 12.0, 86.4, "Виноградное вино с углекислым газом.", listOf("шампанское", "просекко", "брют", "prosecco", "champagne")),
        DrinkInfo("Вино", 12.0, 82.0, "Виноград, продукты брожения. Для сладких вин сверь этикетку.", listOf("розовое вино", "wine")),
        DrinkInfo("Портвейн", 17.5, 136.0, "Крепленое вино, содержание сахара различается.", listOf("крепленое вино")),
        DrinkInfo("Сливочный ликер", 17.0, 306.0, "Спирт, сливки и сахар. Содержит молоко.", listOf("бейлис", "бейлиз", "baileys")),
        DrinkInfo("Мохито", 10.0, 79.4, "Обычно ром, лайм, мята, сахар и газированная вода.", listOf("mojito")),
        DrinkInfo("Маргарита", 20.0, 140.0, "Обычно текила, апельсиновый ликер и лайм.", listOf("margarita")),
        DrinkInfo("Пина колада", 12.0, 181.0, "Обычно ром, кокосовые сливки и ананасовый сок.", listOf("pina colada", "пинаколада")),
        DrinkInfo("Ром с колой", 8.0, 77.1, "Ром и кола. Содержание сахара зависит от миксера.", listOf("куба либре", "ром кола")),
        DrinkInfo("Джин-тоник", 8.0, 61.2, "Джин и тоник. Для готового напитка уточни крепость на банке.", listOf("джин тоник", "gin tonic")),
        DrinkInfo("Кровавая Мэри", 12.0, 88.9, "Обычно водка, томатный сок, лимон и специи.", listOf("bloody mary"))
    ) + mapOf(
        "Водка" to "vodka", "Виски" to "whiskey", "Ром" to "rum", "Джин" to "gin",
        "Коньяк" to "cognac", "Текила" to "tequila", "Бренди" to "brandy", "Бурбон" to "bourbon"
    ).map { (name, alias) ->
        DrinkInfo(name, 40.0, 215.6, "Крепкий дистиллят без миксеров. Соки и сиропы меняют состав.", listOf(alias))
    }

    private fun normalize(value: String) = value.trim().lowercase()
        .replace('\u0451', 'е').replace(Regex("[-\\s]+"), " ")

    fun lookup(query: String): DrinkInfo? {
        val term = normalize(query)
        return entries.firstOrNull { drink ->
            normalize(drink.title) == term || term in drink.aliases
        }
    }

    fun record(name: String, ml: Int, abv: Double, energy: Double?): Alcohol? {
        if (name.isBlank() || name.length > 80 || ml !in 1..5000 || !(abv > 0 && abv <= 100)) return null
        // При неизвестном составе учитываем энергию только этанола (7 ккал/г).
        val per100 = energy ?: (abv * 0.8 * 7)
        if (!per100.isFinite() || per100 < abv * 5 || per100 > 1000) return null
        return Alcohol(name.trim(), ml, (ml * per100 / 100).roundToInt(), abv)
    }
}
