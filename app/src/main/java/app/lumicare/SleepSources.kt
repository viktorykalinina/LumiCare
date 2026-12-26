package app.lumicare

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object SleepSources {
    val readPermission by lazy { setOf(HealthPermission.getReadPermission(SleepSessionRecord::class)) }

    @Suppress("DEPRECATION")
    fun phoneAllowed(context: Context): Boolean =
        context.getSystemService(AppOpsManager::class.java)?.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        ) == AppOpsManager.MODE_ALLOWED

    @Suppress("DEPRECATION")
    suspend fun phone(context: Context, date: LocalDate): List<SleepInterval> = withContext(Dispatchers.IO) {
        if (!phoneAllowed(context)) throw SecurityException()
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val until = minOf(now, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        var from = date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // На Android 9 отсутствуют события перезапуска. Не соединяем паузы через перезагрузку.
        if (Build.VERSION.SDK_INT < 29) from = maxOf(from, now - SystemClock.elapsedRealtime())
        val manager = checkNotNull(context.getSystemService(UsageStatsManager::class.java))
        val event = UsageEvents.Event()
        val events = mutableListOf<ScreenEvent>()
        while (from < until) {
            ensureActive()
            val end = minOf(from + 6 * 60 * SLEEP_MINUTE, until)
            val stream = if (Build.VERSION.SDK_INT >= 35) manager.queryEvents(
                UsageEventsQuery.Builder(from, end).setEventTypes(
                    UsageEvents.Event.SCREEN_INTERACTIVE, UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                    UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP
                ).build()
            ) else manager.queryEvents(from, end)
            checkNotNull(stream)
            while (stream.hasNextEvent()) {
                ensureActive()
                check(stream.getNextEvent(event))
                if (event.timeStamp !in from until end) continue
                // Названия пакетов и содержимое других событий не читаем.
                val active = when (event.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> true
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> false
                    UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> null
                    else -> continue
                }
                events += ScreenEvent(event.timeStamp, active)
            }
            from = end
        }
        if (!phoneAllowed(context)) throw SecurityException()
        screenSleep(events, date, zone)
    }

    suspend fun watch(context: Context, date: LocalDate): List<SleepInterval> = withContext(Dispatchers.IO) {
        val client = HealthConnectClient.getOrCreate(context)
        suspend fun checkAccess() {
            if (!client.permissionController.getGrantedPermissions().containsAll(readPermission)) throw SecurityException()
        }
        checkAccess()
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val range = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(zone).toInstant(), now)
        val result = mutableSetOf<SleepInterval>()
        val seen = mutableSetOf<String>()
        var token: String? = null
        do {
            ensureActive()
            val page = client.readRecords(ReadRecordsRequest(
                recordType = SleepSessionRecord::class, timeRangeFilter = range, pageToken = token
            ))
            for (session in page.records) {
                if (session.endTime > now || session.endTime.atZone(zone).toLocalDate() != date) continue
                val metadata = session.metadata
                if (metadata.recordingMethod == Metadata.RECORDING_METHOD_MANUAL_ENTRY) continue
                when (metadata.device?.type) {
                    null, Device.TYPE_WATCH, Device.TYPE_FITNESS_BAND, Device.TYPE_UNKNOWN -> Unit
                    else -> continue
                }
                val parts = session.stages.takeIf { it.isNotEmpty() }?.mapNotNull { stage ->
                    when (stage.stage) {
                        SleepSessionRecord.STAGE_TYPE_SLEEPING, SleepSessionRecord.STAGE_TYPE_LIGHT,
                        SleepSessionRecord.STAGE_TYPE_DEEP, SleepSessionRecord.STAGE_TYPE_REM -> {
                            val a = stage.startTime.toEpochMilli()
                            val b = stage.endTime.toEpochMilli()
                            if (a < b) SleepGap(a, b) else null
                        }
                        else -> null
                    }
                }
                watchSleep(session.startTime.toEpochMilli(), session.endTime.toEpochMilli(), parts)
                    ?.let(result::add)
            }
            token = page.pageToken?.takeIf { it.isNotEmpty() }
            check(token == null || seen.add(token))
        } while (token != null)
        checkAccess()
        result.sortedByDescending { it.end - it.start }
    }
}
