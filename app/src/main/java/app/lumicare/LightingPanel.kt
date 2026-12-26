package app.lumicare

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*

private const val GPS_DENIED = "Для GPS нужен точный доступ к местоположению во время работы приложения. Можно ввести координаты вручную."
private const val SAVE_ERROR = "Не удалось сохранить координаты. Проверь доступ к хранилищу телефона."

private fun gpsEnabled(context: Context): Boolean = try {
    context.getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true
} catch (_: RuntimeException) {
    false
}

// Одно измерение спутниковым приемником. Не используем сеть, историю или геокодирование.
private suspend fun gpsPoint(app: Context): LightPoint? = withContext(Dispatchers.IO) {
    val locations = app.getSystemService(LocationManager::class.java) ?: return@withContext null
    if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
        throw SecurityException()
    }
    val result = CompletableDeferred<LightPoint?>()
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (location.provider == LocationManager.GPS_PROVIDER) {
                result.complete(LightPoint.from(location.latitude, location.longitude))
            }
        }
        override fun onProviderDisabled(provider: String) { result.complete(null) }
        override fun onProviderEnabled(provider: String) = Unit
        @Deprecated("Для совместимости с Android 9")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }
    try {
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
        result.await()
    } finally {
        locations.removeUpdates(listener)
    }
}

@Composable
fun LightingPanel() {
    val app = LocalContext.current.applicationContext
    val point by LightStorage.point.collectAsStateWithLifecycle()
    val zone by LightStorage.systemZone.collectAsStateWithLifecycle()
    val unreadable by LightStorage.error.collectAsStateWithLifecycle()
    val id by LightStorage.resetId.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember(id) { mutableStateOf(false) }
    var searching by remember(id) { mutableStateOf(false) }
    var searchJob by remember(id) { mutableStateOf<Job?>(null) }
    var requested by remember(id) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val access = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (requested) {
            requested = false
            if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) searching = true
            else feedback = GPS_DENIED
        }
    }
    LifecycleStartEffect(id) {
        onStopOrDispose {
            searchJob?.cancel()
            searching = false
        }
    }
    LaunchedEffect(searching, id) {
        if (!searching) return@LaunchedEffect
        val requestId = id
        val job = currentCoroutineContext()[Job]
        searchJob = job
        try {
            val measured = withTimeoutOrNull(30_000) { gpsPoint(app) }
            if (measured == null) {
                feedback = "GPS не нашел спутники. Попробуй под открытым небом или введи координаты вручную."
            } else if (LightStorage.save(app, measured, requestId)) {
                feedback = "Сохранена округленная точка. Поиск GPS завершен."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            feedback = GPS_DENIED
        } catch (_: Exception) {
            feedback = "Не удалось получить или сохранить точку. Можно ввести координаты вручную."
        } finally {
            if (searchJob === job) {
                searchJob = null
                searching = false
            }
        }
    }

    fun update(value: LightPoint?) {
        val expected = id
        saving = true
        scope.launch {
            try {
                if (value == null) {
                    Lighting.reset(app)
                    feedback = "Координаты удалены. Свет меняется по часовому поясу."
                } else if (LightStorage.save(app, value, expected)) {
                    feedback = "Координаты сохранены на телефоне."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = if (value == null) "Удалить координаты не удалось. Повтори попытку." else SAVE_ERROR
            } finally {
                saving = false
            }
        }
    }

    if (editing) ManualLocation(point, close = { editing = false }) { value ->
        editing = false
        update(value)
    }
    val current = point
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Color.White) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.WbSunny, null, tint = MaterialTheme.colorScheme.primary)
                Text("Свет в мире Люми", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(when {
                current != null -> "По сохраненной точке · ${degrees(current.lat10)}°, ${degrees(current.lon10)}°"
                zone.id in lightZones -> "По часовому поясу · ${zone.id.replace('_', ' ')}"
                else -> "По смещению UTC · ${zone.id}"
            }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(when {
                current != null -> "Рассвет и закат рассчитываются для этой точки. После поездки обнови ее вручную или удали, чтобы снова использовать часовой пояс."
                zone.id in lightZones -> "Освещение меняется по времени телефона и положению солнца в опорном городе часового пояса. Для большей точности укажи свое место."
                else -> "Для этой зоны доступна только приблизительная долгота. Свет рассчитан для экватора. Укажи свое место, чтобы учесть сезон и широту."
            }, style = MaterialTheme.typography.bodySmall)
            Text("GPS включается только по кнопке на срок до 30 секунд. Приложение округляет координаты до 0,1°, хранит их в зашифрованном виде на телефоне и никуда не передает.",
                style = MaterialTheme.typography.bodySmall)
            if (unreadable) Text("Сохраненную точку не удалось прочитать. Можно удалить ее и задать новую.",
                color = MaterialTheme.colorScheme.error)
            if (searching) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Ищем спутники…")
                TextButton(onClick = { searchJob?.cancel(); searching = false }) { Text("Отменить поиск") }
            } else {
                feedback?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                val enabled = !requested && !saving
                OutlinedButton(onClick = {
                    feedback = null
                    when {
                        !gpsEnabled(app) -> feedback = "GPS выключен или недоступен. Проверь настройки телефона или укажи координаты вручную."
                        app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ->
                            searching = true
                        else -> {
                            requested = true
                            access.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = enabled) { Text("Определить один раз по GPS") }
                TextButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                    Text("Ввести координаты")
                }
                if (current != null || unreadable) {
                    TextButton(onClick = { update(null) }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                        Text("Удалить координаты")
                    }
                }
            }
        }
    }
}

private fun degrees(tenths: Int) = (tenths / 10.0).toString().replace('.', ',')

@Composable
private fun ManualLocation(point: LightPoint?, close: () -> Unit, save: (LightPoint) -> Unit) {
    // Указанные вручную координаты не сохраняются в Bundle или журнале приложения.
    var lat by remember { mutableStateOf(point?.lat10?.let(::degrees).orEmpty()) }
    var lon by remember { mutableStateOf(point?.lon10?.let(::degrees).orEmpty()) }
    val parsed = LightPoint.from(lat.decimal(), lon.decimal())
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Координаты") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Достаточно координат города. Для южной широты и западной долготы укажи минус.")
                DegreeInput("Широта", lat, 90) { lat = it }
                DegreeInput("Долгота", lon, 180) { lon = it }
            }
        },
        confirmButton = { TextButton(enabled = parsed != null, onClick = { parsed?.let(save) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = close) { Text("Отмена") } }
    )
}

private fun String.decimal() = replace(',', '.').toDoubleOrNull() ?: Double.NaN

@Composable
private fun DegreeInput(name: String, value: String, limit: Int, change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.matches(Regex("""-?[0-9]{0,3}([.,][0-9]{0,7})?"""))) change(it) },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(name) }, supportingText = { Text("От -$limit° до $limit°") },
        isError = value.isNotBlank() && value != "-" && value.decimal() !in -limit.toDouble()..limit.toDouble(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, autoCorrectEnabled = false),
        trailingIcon = {
            TextButton(onClick = { change(if (value.startsWith("-")) value.drop(1) else "-$value") }) { Text("±") }
        }
    )
}
