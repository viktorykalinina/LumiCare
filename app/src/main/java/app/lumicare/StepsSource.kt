package app.lumicare

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class StepStatus(val text: String) {
    OFF("Автоимпорт выключен"),
    BUSY("Читаем шаги за сегодня…"),
    READY("Шаги за сегодня обновлены"),
    EMPTY("За сегодня шагов пока нет в Health Connect. Сохраненный итог остается без изменений."),
    MISSING("Health Connect недоступен. На Android 9-13 его можно установить из Google Play. На Android 14 и новее проверь системные обновления."),
    DENIED("Нет доступа к шагам. Разреши их чтение в Health Connect."),
    FAILED("Не удалось обновить шаги. Сохраненный итог остается без изменений.")
}

internal object StepsSource {
    val permissions by lazy { setOf(HealthPermission.getReadPermission(StepsRecord::class)) }

    fun available(context: Context) = HvNutrition.available(context)

    suspend fun permitted(context: Context): Boolean =
        available(context) && HealthConnectClient.getOrCreate(context).permissionController
            .getGrantedPermissions().containsAll(permissions)

    suspend fun read(context: Context, date: LocalDate): Int? {
        val client = HealthConnectClient.getOrCreate(context)
        val total = totalForDay(date, ZoneId.systemDefault()) { start, end ->
            // Без фильтра по приложениям. Системный агрегатор учитывает приоритет источников.
            client.aggregate(AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end)
            ))[StepsRecord.COUNT_TOTAL]
        }
        if (!client.permissionController.getGrantedPermissions().containsAll(permissions)) {
            throw SecurityException("Доступ к шагам отозван")
        }
        return total
    }

    internal suspend fun totalForDay(
        date: LocalDate, zone: ZoneId, aggregate: suspend (Instant, Instant) -> Long?
    ): Int? {
        val count = aggregate(date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant())
            ?: return null
        check(count in 0..Int.MAX_VALUE.toLong())
        return count.toInt()
    }
}

// При ручной правке автозагрузка приостанавливается, чтобы новая сумма сохранилась.
internal fun Journal.manualSteps(date: LocalDate, count: Int?): Journal {
    require(count == null || count in 0..999999)
    return copy(stepsLinked = false).update(date) { it.copy(steps = count) }
}
