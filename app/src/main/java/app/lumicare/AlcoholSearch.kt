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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal object AlcoholSearch {
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS).build()
    }
    private var previous: Long? = null

    // Лимит поиска Open Food Facts составляет 10 запросов в минуту.
    @Synchronized private fun reserve(): Boolean {
        val now = System.nanoTime()
        if (previous?.let { now - it < 6_100_000_000L } == true) return false
        previous = now
        return true
    }

    fun valid(name: String) = name.length in 2..80 && name.any(Char::isLetter) &&
        Regex("""[\p{L}0-9 .'’%,-]+""").matches(name)

    // В API v2 нет полнотекстового поиска. Запрос запускается только по явному подтверждению.
    internal fun url(name: String) = "https://world.openfoodfacts.org/cgi/search.pl".toHttpUrl()
        .newBuilder().apply {
            require(valid(name))
            addQueryParameter("search_terms", name)
            addQueryParameter("action", "process")
            addQueryParameter("search_simple", "1")
            addQueryParameter("json", "1")
            addQueryParameter("page_size", "20")
            addQueryParameter("fields", "product_name,product_name_ru,brands,nutriments,ingredients_text_ru")
        }.build()

    suspend fun find(name: String): List<DrinkInfo>? = withContext(Dispatchers.IO) {
        if (!reserve()) return@withContext null
        val request = Request.Builder().url(url(name))
            .header("User-Agent", "LumiCare/1.0 (Android; https://github.com/viktorykalinina/LumiCare)")
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body ?: throw IOException()
            if (!response.isSuccessful || body.source().request(1_000_001L)) throw IOException()
            parse(body.string())
        }
    }

    private fun JsonObject.text(field: String): String? =
        (this[field] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }

    internal fun parse(content: String): List<DrinkInfo> {
        val products = Json.parseToJsonElement(content).jsonObject["products"] as? JsonArray
            ?: throw IOException()
        return products.mapNotNull { record ->
            val product = record as? JsonObject ?: return@mapNotNull null
            val data = product["nutriments"] as? JsonObject ?: return@mapNotNull null
            val name = product.text("product_name_ru") ?: product.text("product_name") ?: return@mapNotNull null
            val abv = data.text("alcohol_100g")?.toDoubleOrNull() ?: return@mapNotNull null
            if (data.text("alcohol_unit") !in listOf("% vol", "% vol.", "%vol", "%")) return@mapNotNull null
            if (!(abv > 0 && abv <= 100)) return@mapNotNull null
            // Для напитков _100g используется как приближение к 100 мл, сверяемое с этикеткой.
            val energy = data.text("energy-kcal_100g")?.toDoubleOrNull()
                ?.takeIf { it in (abv * 5)..1000.0 }
            val title = listOfNotNull(name, product.text("brands")).joinToString(" · ").take(80)
            val composition = product.text("ingredients_text_ru")?.take(240) ?: "Состав уточни на этикетке."
            DrinkInfo(title, abv, energy, composition)
        }.distinctBy { it.title to it.abv }.take(5)
    }
}
