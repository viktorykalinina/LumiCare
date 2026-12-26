package app.lumicare

import kotlin.math.roundToInt

internal data class ReportOption(val kcal: Int, val excerpt: String)

private const val REPORT_SIZE = 80_000
private const val REPORT_OPTIONS = 40
private val spaces = Regex("[\\s\\p{Z}]+")
private val dates = Regex(
    """(?<!\d)(?:\d{4}[-./]\d{1,2}[-./]\d{1,2}|\d{1,2}[-./]\d{1,2}[-./]\d{2,4}|""" +
        """\d{1,2}:\d{2}(?::\d{2})?|\d{1,2} (?:янв|фев|мар|апр|ма[йя]|июн|июл|авг|сен|окт|ноя|дек)[а-я]*\.?\s*(?:20\d\d)?)(?!\d)"""
)
private val shortDate = Regex("""^(?:сегодня[:,]? |[а-я]{2},? )?\d{1,2}[./]\d{2}(?=\s+\d|$)""")
private val number = Regex("""[0-9]+(?:[.,][0-9]+){0,2}""")
private val grouped = Regex("""[1-9]\d?[.,]\d{3}(?:[.,]\d{1,2})?""")
private val kcal = Regex("""(?:к\s*кал|k\s*cal)s?\b""")
private val otherUnit = Regex("""^\s*(?:%|(?:мкг|кг|мг|г|гр|грамм[а-я]*|мл|л|кдж|года?|лет|мин|шаг[а-я]*|mg|g|kg|ml|kj)\b)""")
private val rejected = Regex(
    """\b(?:цел[а-я]*|план[а-я]*|норм[а-я]*|рекоменд[а-я]*|лимит[а-я]*|остал[а-я]*|остат[а-я]*|остает[а-я]*|""" +
    """израсход[а-я]*|расход[а-я]*|сж[а-я]*|сожж[а-я]*|сгор[а-я]*|потра[а-я]*|потер[а-я]*|активн[а-я]*|трениров[а-я]*|упражнен[а-я]*|""" +
    """спорт[а-я]*|шаг[а-я]*|ходьб[а-я]*|бег|затра[а-я]*|дефицит[а-я]*|избыт[а-я]*|баланс[а-я]*|разниц[а-я]*|доступно|базов[а-я]*|""" +
        """средн[а-я]*|вчера|недел[а-я]*|месяц[а-я]*|завтрак[а-я]*|обед[а-я]*|ужин[а-я]*|перекус[а-я]*|""" +
        """goal|target|plan|burned|burnt|exercise|activity|remaining|left|average|breakfast|lunch|dinner|snack)\b"""
)
private val consumed = Regex("""\b(?:съеден[а-я]*|потреблен[а-я]*|получен[а-я]*|употреблен[а-я]*|факт[а-я]*|eaten|intake|consumed)\b""")
private val aggregate = Regex("""\b(?:итог[а-я]*|всего|сумм[а-я]*|за день|за сутки|сегодня|total|today)\b""")
private val energy = Regex("""\b(?:калори[а-я]*|энерги[а-я]*|кбжу|calories|energy)\b""")
private val macros = Regex("""\b(?:бел[а-я]*|жир[а-я]*|углевод[а-я]*|сахар[а-я]*|клетчатк[а-я]*|вес|вода|масса|protein|carbs|fat|бжу|б|ж|у)\b""")
private val unitAtStart = Regex("""^\s*(?:к\s*кал|k\s*cal)s?\b""")
private val ratio = Regex("""^\s*(?:/|из\b|от\b|of\b)""")

private enum class Column { CONSUMED, ENERGY, EXCLUDED, MACRO, TOTAL }
private data class Field(val at: Int, val type: Column)

private fun fields(line: String): List<Field> {
    val result = mutableListOf<Field>()
    fun add(key: Regex, type: Column) {
        for (match in key.findAll(line)) result += Field(match.range.first, type)
    }
    add(consumed, Column.CONSUMED)
    add(rejected, Column.EXCLUDED)
    add(aggregate, Column.TOTAL)
    add(macros, Column.MACRO)
    add(kcal, Column.ENERGY)
    add(energy, Column.ENERGY)
    return result.sortedBy { it.at }
}

private data class Table(val header: String, val count: Int, val column: Int)
private fun table(header: String): Table? {
    val columns = mutableListOf<Column>()
    for ((_, type) in fields(header.lowercase())) {
        // Единица в заголовке «Цель (ккал)» не образует дополнительный столбец.
        if (type == Column.ENERGY && columns.lastOrNull() in
            listOf(Column.EXCLUDED, Column.ENERGY, Column.CONSUMED)) continue
        if (type == Column.TOTAL) continue
        columns += type
    }
    val index = columns.indexOf(Column.CONSUMED).takeIf { it >= 0 } ?: columns.indexOf(Column.ENERGY)
    return if (index >= 0 && columns.size >= 2) Table(header, columns.size, index) else null
}

private data class Figure(val raw: String, val start: Int, val end: Int) {
    fun value(): Int? {
        if (raw.length > 12) return null
        val decimal = if (grouped.matches(raw)) {
            val split = raw.indexOfFirst { !it.isDigit() }
            raw.removeRange(split, split + 1)
        } else raw
        return decimal.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.0..99999.0 }?.roundToInt()
    }
}

private fun figures(line: String, table: Table?): List<Figure> {
    val parts = number.findAll(line).map { Figure(it.value, it.range.first, it.range.last + 1) }.toList()
    if (table != null && parts.size == table.count) return parts
    val values = mutableListOf<Figure>()
    for (part in parts) {
        val previous = values.lastOrNull()
        if (previous != null && part.start == previous.end + 1 && line[previous.end] == ' ' &&
            previous.raw.length <= 2 && previous.raw.first() != '0' && previous.raw.all(Char::isDigit) &&
            part.raw.takeWhile(Char::isDigit).length == 3 &&
            (previous.raw.length == 1 || values.lastIndex == table?.column || parts.size == 2)) {
            values[values.lastIndex] = Figure(previous.raw + part.raw, previous.start, part.end)
        } else values += part
    }
    return values
}

private fun excerpt(header: String, line: String, index: Int): String {
    val context = if (header.isBlank()) "" else header.take(46) + " · "
    val left = maxOf(0, index - 45)
    val right = minOf(line.length, left + 104)
    return context + (if (left > 0) "…" else "") + line.substring(left, right) +
        (if (right < line.length) "…" else "")
}

/** Локальные варианты для ручного выбора. Дату и съеденную сумму подтверждает владелец. */
internal fun reportOptions(text: String): List<ReportOption> {
    // Выделенная в источнике ячейка без заголовка. Только целое, без дат и форматов с точкой.
    val cell = text.take(REPORT_SIZE).replace(spaces, " ").trim()
    if (text.length <= REPORT_SIZE && cell.matches(Regex("""(?:[1-9]\d{0,4}|[1-9]\d? \d{3})"""))) {
        return listOf(ReportOption(cell.replace(" ", "").toInt(), "Скопированное число · $cell"))
    }
    val options = linkedSetOf<ReportOption>()
    var previous = ""
    var header: Table? = null
    val lines = text.take(REPORT_SIZE).lineSequence().flatMap { it.chunked(1800).asSequence() }
        .map { it.replace(spaces, " ").trim() }.filter { it.isNotEmpty() }.toList()
    for ((row, original) in lines.withIndex()) {
        val lower = original.lowercase().replace('\u0451', 'е')
        val line = lower.replace(dates) { " ".repeat(it.value.length) }
            .replace(shortDate) { " ".repeat(it.value.length) }
        if (!number.containsMatchIn(line)) {
            header = table(original)
            previous = original
            continue
        }
        val values = figures(line, header)
        val inherited = previous.lowercase().replace('\u0451', 'е')
        val active = header?.takeIf { it.count == values.size && !rejected.containsMatchIn(line) }
        val nextUnit = lines.getOrNull(row + 1)?.takeIf { kcal.matches(it.lowercase()) }
        for ((i, value) in values.withIndex()) {
            val amount = value.value() ?: continue
            val left = line.substring(values.getOrNull(i - 1)?.end ?: 0, value.start).takeLast(110)
            val right = line.substring(value.end, values.getOrNull(i + 1)?.start ?: line.length).take(110)
            val key = if (i > 0) left.replaceFirst(unitAtStart, "") else left
            if (otherUnit.containsMatchIn(right) || ratio.containsMatchIn(key) ||
                left.lastOrNull() in listOf('-', '−', '+')) continue
            val wrappedUnit = nextUnit != null && values.size == 1 && right.isBlank()
            val explicit = unitAtStart.containsMatchIn(right) || wrappedUnit
            val label = if (i == 0 && key.none(Char::isLetter) && header == null) inherited else key
            val kinds = fields(label).map { it.type }
            val direction = kinds.lastOrNull { it != Column.ENERGY && it != Column.TOTAL }
            if (direction == Column.EXCLUDED || direction == Column.MACRO) continue
            if (i == values.lastIndex && rejected.containsMatchIn(right)) continue
            if (active != null && i != active.column) continue
            if (active == null && !explicit && kinds.none {
                    it == Column.CONSUMED || it == Column.TOTAL || it == Column.ENERGY
                }) continue
            if (active == null && !explicit && values.size > 1 && i > 0 && key.isBlank()) continue
            val source = active?.header ?: previous.takeIf { label == inherited }.orEmpty()
            val shown = if (wrappedUnit) "$original $nextUnit" else original
            options.add(ReportOption(amount, excerpt(source, shown, value.start)))
            if (options.size == REPORT_OPTIONS) return options.toList()
        }
        previous = ""
    }
    return options.toList()
}
