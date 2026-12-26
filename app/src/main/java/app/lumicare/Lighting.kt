package app.lumicare

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.math.*

val LocalLight = compositionLocalOf { Lighting(1f, 0f) }

data class Lighting(val daylight: Float, val twilight: Float) {
    companion object {
        suspend fun reset(context: Context) = LightStorage.reset(context.applicationContext)
    }
}

// Целые десятые градуса. Исходные координаты GPS не попадают на диск.
@Serializable
internal data class LightPoint(val lat10: Int, val lon10: Int) {
    init {
        require(lat10 in -900..900 && lon10 in -1800..1800)
    }

    override fun toString() = "LightPoint"

    companion object {
        fun from(latitude: Double, longitude: Double): LightPoint? {
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            return LightPoint((latitude * 10).roundToInt(), (longitude * 10).roundToInt())
        }
    }
}

internal fun systemLightPoint(zone: ZoneId, now: Instant): LightPoint {
    lightZones[zone.id]?.let { return it }
    // Фиксированное смещение UTC не определяет широту. Для него используем экватор.
    val meridian = zone.rules.getStandardOffset(now).totalSeconds / 240.0
    val longitude = (meridian + 540.0) % 360.0 - 180.0
    return LightPoint(0, (longitude * 10).roundToInt())
}

// NOAA General Solar Position Calculations, https://gml.noaa.gov/grad/solcalc/solareqns.PDF
// Расчет в UTC. Высота определена и за полярным кругом в дни без восхода или заката.
internal fun solarElevation(now: Instant, point: LightPoint): Double {
    val utc = now.atZone(ZoneOffset.UTC)
    val minutes = utc.toLocalTime().toSecondOfDay() / 60.0
    val year = 2 * PI / utc.toLocalDate().lengthOfYear() * (utc.dayOfYear - 1 + (minutes - 720.0) / 1440)
    val correction = 229.18 * (0.000075 + 0.001868 * cos(year) - 0.032077 * sin(year)
        - 0.014615 * cos(2 * year) - 0.040849 * sin(2 * year))
    val declination = (0.006918 - 0.399912 * cos(year) + 0.070257 * sin(year)
        - 0.006758 * cos(2 * year) + 0.000907 * sin(2 * year)
        - 0.002697 * cos(3 * year) + 0.00148 * sin(3 * year))
    val angle = Math.toRadians((minutes + correction) / 4.0 + point.lon10 / 10.0 - 180)
    val latitude = Math.toRadians(point.lat10 / 10.0)
    val sine = sin(latitude) * sin(declination) + cos(latitude) * cos(declination) * cos(angle)
    return Math.toDegrees(asin(sine.coerceIn(-1.0, 1.0)))
}

internal fun lightFromElevation(elevation: Double): Lighting {
    fun smooth(input: Double): Float {
        val x = input.coerceIn(0.0, 1.0)
        return (x * x * (3 - 2 * x)).toFloat()
    }
    // Художественный переход от сумерек к полному свету, пик теплого оттенка на горизонте.
    return Lighting(smooth((elevation + 9) / 18), smooth(1.0 - abs(elevation + 0.833) / 9.0))
}

@Serializable
internal data class LightSetting(val point: LightPoint? = null)

internal object LightStorage {
    private val lock = Mutex()
    val point = MutableStateFlow<LightPoint?>(null)
    val systemZone = MutableStateFlow(ZoneId.systemDefault())
    val resetId = MutableStateFlow(0L)
    val error = MutableStateFlow(false)

    private fun storage(app: Context) = PrivateFile(app, "lighting", LightSetting.serializer()) { LightSetting() }

    suspend fun refresh(app: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                point.value = storage(app).read().point
                error.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                point.value = null
                error.value = true
            }
        }
    }

    suspend fun save(app: Context, value: LightPoint, id: Long): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (id != resetId.value) return@withLock false
            storage(app).update { LightSetting(value) }
            point.value = value
            error.value = false
            true
        }
    }

    suspend fun reset(app: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            // Смена идентификатора отменяет активный поиск и блокирует опоздавший результат.
            resetId.value++
            Files.deleteIfExists(app.noBackupFilesDir.resolve("lighting.bin.tmp").toPath())
            Files.deleteIfExists(app.noBackupFilesDir.resolve("lighting.bin").toPath())
            point.value = null
            error.value = false
        }
    }
}

@Composable
fun rememberLighting(): Lighting {
    val app = LocalContext.current.applicationContext
    val saved by LightStorage.point.collectAsStateWithLifecycle()
    var time by remember { mutableStateOf(Instant.now()) }
    val zone by LightStorage.systemZone.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(app) {
        fun tick() {
            time = Instant.now()
            LightStorage.systemZone.value = ZoneId.systemDefault()
        }
        tick()
        val load = scope.launch { LightStorage.refresh(app) }
        val events = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = tick()
        }
        ContextCompat.registerReceiver(app, listener, events, ContextCompat.RECEIVER_NOT_EXPORTED)
        onPauseOrDispose {
            load.cancel()
            app.unregisterReceiver(listener)
        }
    }
    return remember(time, zone, saved) {
        lightFromElevation(solarElevation(time, saved ?: systemLightPoint(zone, time)))
    }
}
