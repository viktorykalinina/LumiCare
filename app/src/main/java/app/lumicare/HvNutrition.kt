package app.lumicare

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Только питание из «Худеем вместе». Не запрашиваем запись и фоновый доступ. */
internal object HvNutrition {
    const val PACKAGE_NAME = "ru.hudeem.adg"
    val permissions by lazy { setOf(HealthPermission.getReadPermission(NutritionRecord::class)) }

    // Проверяется декларация пакета источника, у LumiCare права на запись нет.
    @Suppress("DEPRECATION")
    internal fun writerSupport(context: Context): Boolean? = try {
        val info = context.packageManager.getPackageInfo(PACKAGE_NAME, PackageManager.GET_PERMISSIONS)
        "android.permission.health.WRITE_NUTRITION" in info.requestedPermissions.orEmpty()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    fun available(context: Context): Boolean = try {
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    } catch (_: RuntimeException) {
        false
    }

    suspend fun permitted(context: Context): Boolean =
        available(context) && HealthConnectClient.getOrCreate(context)
            .permissionController.getGrantedPermissions().containsAll(permissions)

    /** Снимок за сутки для замены прежнего итога. null означает отсутствие данных об энергии. */
    suspend fun read(context: Context, date: LocalDate): Int? {
        val client = HealthConnectClient.getOrCreate(context)
        val total = totalForDay(date, ZoneId.systemDefault()) { start, end, token ->
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = NutritionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    dataOriginFilter = setOf(DataOrigin(PACKAGE_NAME)),
                    pageToken = token
                )
            )
            Page(response.records.map { record ->
                Meal(
                    record.metadata.id,
                    record.metadata.dataOrigin.packageName,
                    record.startTime,
                    record.energy?.inKilocalories
                )
            }, response.pageToken)
        }
        if (!client.permissionController.getGrantedPermissions().containsAll(permissions)) {
            throw SecurityException("Доступ к данным питания отозван")
        }
        return total
    }

    internal data class Meal(val id: String, val source: String, val start: Instant, val kcal: Double?)
    internal data class Page(val meals: List<Meal>, val next: String?)

    internal suspend fun totalForDay(
        date: LocalDate,
        zone: ZoneId,
        fetch: suspend (Instant, Instant, String?) -> Page
    ): Int? {
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        val seenPages = mutableSetOf<String>()
        val amounts = mutableMapOf<String, Double>()
        var token: String? = null
        do {
            val page = fetch(start, end, token)
            for (meal in page.meals) {
                // Один прием пищи относится к дню его начала, даже если он пересек полночь.
                if (meal.source != PACKAGE_NAME || meal.start < start || meal.start >= end) continue
                val energy = meal.kcal ?: continue
                check(meal.id.isNotBlank() && energy.isFinite() && energy >= 0)
                val previous = amounts.put(meal.id, energy)
                check(previous == null || previous == energy) { "Запись изменилась во время чтения" }
            }
            token = page.next?.takeIf { it.isNotEmpty() }
            check(token == null || seenPages.add(token)) { "Повтор страницы Health Connect" }
        } while (token != null)
        if (amounts.isEmpty()) return null
        val total = amounts.values.sum()
        check(total <= Int.MAX_VALUE)
        return total.roundToInt()
    }
}

@Composable
internal fun NutritionSourceHint() {
    val app = LocalContext.current.applicationContext
    val supported by produceState<Boolean?>(null, app) {
        value = withContext(Dispatchers.IO) { HvNutrition.writerSupport(app) }
    }
    if (supported == false) {
        Small("Установленная версия «Худеем вместе» не заявляет запись питания в Health Connect. Перенеси сумму со скриншота или из отчета. Чтение шагов и калории от тренировок не дают сумму съеденного.")
    }
}
