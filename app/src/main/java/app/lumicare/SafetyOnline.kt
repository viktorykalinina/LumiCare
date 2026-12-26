package app.lumicare

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal enum class Verification(val message: String) {
    MATCH("Верхний уровень в справке NIH совпадает со встроенным. Это не подтверждает безопасность приема."),
    CHANGED("Сведения NIH расходятся со справочником. Не используй встроенный предел для решения о приеме. Обратись к врачу или фармацевту."),
    UNKNOWN("Сверить предел по странице NIH не удалось. Открой источник и обсуди дозу с врачом или фармацевтом.")
}

internal data class SafetyResult(val message: String, val url: String? = null)

internal object SafetyOnline {
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()
    }

    // В онлайн-слой попадает только ключ справочника или явно подтвержденное название.
    private fun get(url: HttpUrl): String? {
        val request = Request.Builder().url(url).header("User-Agent", "LumiCare/1.0 (Android)").build()
        return client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException()
            val body = response.body ?: throw IOException()
            if (body.source().request(2_000_001L)) throw IOException()
            body.string()
        }
    }

    suspend fun checkOds(code: String): SafetyResult = withContext(Dispatchers.IO) {
        val entry = Safety.nutrients.getValue(code)
        val content = get(entry.url.toHttpUrl())
        val status = if (content == null) Verification.UNKNOWN else verify(entry, content)
        SafetyResult(status.message)
    }

    private fun text(html: String) = html.lowercase()
        .replace(Regex("<[^>]{1,500}>"), " ")
        .replace(Regex("&(?:nbsp|#160);|\u00a0"), " ")
        .replace(Regex("&(?:ndash|#8211);|–"), "-")
        .replace(Regex("&micro;g|μg|µg"), "mcg")
        .replace(Regex("\\s+"), " ").trim()

    // Ищем именно строку взрослых в таблице UL. Числа из рекомендаций и детских строк не подходят.
    internal fun verify(entry: Nutrient, html: String): Verification {
        if (entry.usLimit == null) return Verification.UNKNOWN
        val unit = if (entry.unit == "мг") "mg" else "mcg"
        // Витамин E. На странице NIH предел для взрослых приведен в тексте.
        if (entry.page == "VitaminE") {
            val level = Regex("""\bupper limit for adults is ([0-9]{1,3}(?:,[0-9]{3})*|[0-9]+) (\w+)/day for supplements\b""")
                .findAll(text(html)).singleOrNull() ?: return Verification.UNKNOWN
            val value = level.groupValues[1].replace(",", "").toIntOrNull() ?: return Verification.UNKNOWN
            return if (value == entry.usLimit && level.groupValues[2] == unit) Verification.MATCH else Verification.CHANGED
        }
        val values = mutableMapOf<Int, Int>()
        for (block in html.lowercase().split(Regex("<table\\b")).drop(1)) {
            if ("</table>" !in block) continue
            val table = block.substringBefore("</table>")
            if ("upper limit" !in text(table)) continue
            for (row in table.split("</tr>")) {
                val cells = row.split(Regex("(?=<(?:td|th)\\b)")).drop(1).map { text(it) }
                if (cells.size != 2) continue
                val group = when (cells.first().trimEnd(':')) {
                    "adults", "adults 19+ years", "adults 19 years and older" -> 19
                    "adults 19-50 years" -> if (entry.after50 != null) 19 else continue
                    "adults 51 years and older" -> if (entry.after50 != null) 51 else continue
                    else -> continue
                }
                val match = Regex("""^([0-9]{1,3}(?:,[0-9]{3})*|[0-9]+)\s+(\w+)(?:\s+\(.*\))?$""")
                    .matchEntire(cells.last()) ?: return Verification.UNKNOWN
                if (match.groupValues[2] != unit) return Verification.CHANGED
                val number = match.groupValues[1].replace(",", "").toIntOrNull() ?: return Verification.UNKNOWN
                if (values.put(group, number) != null) return Verification.UNKNOWN
            }
        }
        if (values[19] == null || (entry.after50 != null && values[51] == null)) return Verification.UNKNOWN
        if (values[19] != entry.usLimit || values[51] != entry.after50) return Verification.CHANGED
        if (entry.efsa != null) {
            val note = Regex("""european food safety authority.{0,120}?\b([0-9]+) $unit\b""")
                .find(text(html)) ?: return Verification.UNKNOWN
            if (note.groupValues[1].toIntOrNull() != entry.efsa) return Verification.CHANGED
        }
        return Verification.MATCH
    }

    internal fun validName(name: String) = name.length in 2..70 &&
        name.matches(Regex("[a-zA-Z]+(?:[ -][a-zA-Z]+)*"))

    internal fun labelUrl(confirmedName: String): HttpUrl {
        require(validName(confirmedName))
        return "https://api.fda.gov/drug/label.json".toHttpUrl().newBuilder()
            .addQueryParameter("search", "openfda.generic_name:\"$confirmedName\" openfda.brand_name:\"$confirmedName\"")
            .addQueryParameter("sort", "effective_time:desc")
            .addQueryParameter("limit", "3").build()
    }

    suspend fun label(confirmedName: String): SafetyResult = withContext(Dispatchers.IO) {
        val body = get(labelUrl(confirmedName))
        body?.let { parseLabel(confirmedName, it) } ?: SafetyResult(
            "Точного совпадения среди полученных инструкций США нет. Доза и курс не проверены. Покажи упаковку фармацевту."
        )
    }

    private fun JsonObject.strings(key: String) =
        (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    internal fun parseLabel(name: String, json: String): SafetyResult? {
        val results = Json.parseToJsonElement(json).jsonObject["results"] as? JsonArray ?: return null
        for (result in results) {
            val doc = result as? JsonObject ?: continue
            val info = doc["openfda"] as? JsonObject ?: continue
            val names = info.strings("generic_name") + info.strings("brand_name")
            if (names.none { it.equals(name, ignoreCase = true) }) continue
            val id = (doc["set_id"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (!id.matches(Regex("(?i)[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}"))) continue
            val producer = info.strings("manufacturer_name").firstOrNull()?.take(100)
            val text = buildString {
                append("В openFDA найдено совпадение по названию «$name». ")
                if (producer != null) append("Производитель - $producer. ")
                if (doc.strings("boxed_warning").isNotEmpty()) append("Есть особо важное предупреждение. ")
                if (doc.strings("overdosage").isNotEmpty()) append("Есть раздел о передозировке. ")
                append("Сверь состав, форму и концентрацию. Найденная инструкция США может относиться к другому препарату. Доза и срок не проверены.")
            }
            return SafetyResult(text, "https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=$id")
        }
        return null
    }
}
