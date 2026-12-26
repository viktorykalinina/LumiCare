package app.lumicare

import android.app.TimePickerDialog
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun duration(minutes: Int) = "${minutes / 60} ч ${minutes % 60} мин"
private val hours = DateTimeFormatter.ofPattern("HH:mm")
private fun SleepInterval.times(zone: ZoneId) =
    "${clockTime(start, zone).format(hours)} - ${clockTime(end, zone).format(hours)}"

private class SleepEdit(val original: SleepInterval?, val source: SleepInterval?, val nap: Boolean)

@Composable
fun SleepScreen(model: CareModel, onClose: () -> Unit) {
    val journal = model.journal ?: return
    val date = model.date
    val day = journal.day(date)
    val zone = ZoneId.systemDefault()
    var edit by remember(date) { mutableStateOf<SleepEdit?>(null) }
    var removing by remember(date) { mutableStateOf<SleepInterval?>(null) }
    var target by remember(date) { mutableStateOf(false) }
    BackHandler { onClose() }
    Box(Modifier.fillMaxSize().background(Color(0xFFF8F8F0)).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Сон", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть") }
            }
            Surface(color = Color(0xFF343759), contentColor = Color.White, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Rounded.Bedtime, null, tint = Color(0xFFFFDF9E))
                    Text("Подъем сегодня · ${date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}")
                    Text(if (day.sleep.isEmpty()) "Пока нет записей" else duration(day.slept),
                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                    LinearProgressIndicator(progress = { (day.slept.toFloat() / day.goals.sleepTarget).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(), color = Color(0xFFF6D497), trackColor = Color(0xFF575D87))
                    TextButton(onClick = { target = true }) {
                        Text("Цель · ${duration(day.goals.sleepTarget)}", color = Color.White)
                        Spacer(Modifier.width(9.dp))
                        Icon(Icons.Rounded.Edit, "Изменить цель", Modifier.size(16.dp), tint = Color.White)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { edit = SleepEdit(null, null, false) }, modifier = Modifier.weight(1f)) { Text("Записать сон") }
                OutlinedButton(onClick = { edit = SleepEdit(null, null, true) }, modifier = Modifier.weight(1f)) { Text("Дремота") }
            }
            for (entry in day.sleep) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.times(zone), style = MaterialTheme.typography.titleMedium)
                        val kind = if (entry.nap) "Дремота" else "Сон"
                        Text("$kind · ${duration(sleepMinutes(listOf(entry)))}")
                        if (entry.gaps.isNotEmpty()) Text("Перерывы исключены", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { edit = SleepEdit(entry, entry, entry.nap) }) {
                        Icon(Icons.Rounded.Edit, "Изменить сон ${entry.times(zone)}")
                    }
                    IconButton(onClick = { removing = entry }) { Icon(Icons.Rounded.DeleteOutline, "Удалить сон ${entry.times(zone)}") }
                }
            }
            Text("Время сна относится к дате подъема. При пересечении записей каждая минута учитывается один раз.",
                style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            Text("Предложения Somna", style = MaterialTheme.typography.titleLarge)
            Text("Проверь время перед сохранением. Пауза в работе телефона не всегда означает сон.")
            key(date) { SleepSuggestions(date, day, zone) { edit = SleepEdit(null, it, it.nap) } }
            Text("Если от цели отличается хотя бы два часа, Люми может клевать носом или жаловаться на головную боль. Это игровая реакция. Если сон регулярно беспокоит, обсуди его с врачом.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
    edit?.let { draft ->
        SleepDialog(draft, date, zone, onClose = { edit = null }) { entry ->
            model.today { it.replaceSleep(draft.original, entry) }
            edit = null
        }
    }
    removing?.let { entry ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text("Удалить запись сна?") }, text = { Text(entry.times(zone)) },
            confirmButton = {
                TextButton(onClick = {
                    model.today { it.replaceSleep(entry, null) }
                    removing = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } })
    }
    if (target) {
        var value by remember { mutableIntStateOf(day.goals.sleepTarget) }
        AlertDialog(onDismissRequest = { target = false },
            title = { Text("Личная цель сна") },
            text = {
                Column {
                    Text(duration(value), style = MaterialTheme.typography.titleLarge)
                    Slider(value = value.toFloat(), onValueChange = { value = ((it + 2.5f).toInt() / 5 * 5).coerceIn(5, 1440) },
                        valueRange = 5f..1440f)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        OutlinedButton(onClick = { value = maxOf(1, value - 5) }, enabled = value > 1) { Text("-5 мин") }
                        OutlinedButton(onClick = { value = minOf(1440, value + 5) }, enabled = value < 1440) { Text("+5 мин") }
                    }
                    Text("Новая цель действует с сегодняшнего дня.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val minutes = value
                    model.save { it.configure(date, it.goals.copy(sleepTarget = minutes)) }
                    target = false
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { target = false }) { Text("Отмена") } })
    }
}

@Composable
private fun SleepDialog(
    draft: SleepEdit, date: LocalDate, zone: ZoneId,
    onClose: () -> Unit, save: (SleepInterval) -> Unit
) {
    val context = LocalContext.current
    var nap by remember { mutableStateOf(draft.nap) }
    val start = draft.source
    var until by remember {
        mutableStateOf(start?.let { clockTime(it.end, zone) } ?: LocalTime.now(zone).withSecond(0).withNano(0))
    }
    var from by remember {
        mutableStateOf(start?.let { clockTime(it.start, zone) } ?: until.minusMinutes(if (nap) 25L else 480L))
    }
    val entry = sleepEntry(date, from, until, nap, zone, System.currentTimeMillis(), start)
    fun pick(initial: LocalTime, set: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, h, m -> set(LocalTime.of(h, m)) }, initial.hour, initial.minute, true).show()
    }
    AlertDialog(onDismissRequest = onClose, title = { Text("Время сна") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val label = if (from > until) "вчера" else "сегодня"
                OutlinedButton(onClick = { pick(from) { from = it } }, modifier = Modifier.fillMaxWidth()) {
                    Text("Засыпание $label · ${from.format(hours)}")
                }
                OutlinedButton(onClick = { pick(until) { until = it } }, modifier = Modifier.fillMaxWidth()) {
                    Text("Подъем сегодня · ${until.format(hours)}")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Дремота", Modifier.weight(1f))
                    Switch(nap, onCheckedChange = { nap = it })
                }
                if (entry == null) Text("Укажи завершенный сон с подъемом сегодня. Проверь время и длительность.",
                    color = MaterialTheme.colorScheme.error)
                else {
                    Text("Итого · ${duration(sleepMinutes(listOf(entry)))}")
                    if (entry.gaps.isNotEmpty()) Text("Время бодрствования и неизвестные фазы на часах исключены.")
                }
            }
        },
        confirmButton = { Button(onClick = { entry?.let(save) }, enabled = entry != null) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } })
}

@Composable
private fun SleepSuggestions(date: LocalDate, day: Day, zone: ZoneId, review: (SleepInterval) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Boolean?>(null) }
    var status by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf(emptyList<SleepInterval>()) }
    fun read(phone: Boolean) {
        busy = true
        candidates = emptyList()
        scope.launch {
            try {
                val result = if (phone) SleepSources.phone(context, date) else SleepSources.watch(context, date)
                candidates = result
                status = when {
                    result.isEmpty() -> "Завершенных периодов с подъемом сегодня не найдено."
                    phone -> "Экран выключен от 15 минут. На засыпание вычтено 10 минут. Уточни время, если нужно."
                    else -> "Сеансы Health Connect. При наличии фаз учитываем только сон. Для записей без фаз проверь весь интервал."
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: SecurityException) { status = "Нет доступа. Сон можно записать вручную." }
            catch (_: Exception) { status = "История недоступна. Повтори позже или добавь сон вручную." }
            finally { busy = false }
        }
    }
    val phoneAccess = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { read(true) }
    val watchAccess = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.containsAll(SleepSources.readPermission)) read(false)
        else status = "Чтение сна не разрешено. Ручной ввод доступен."
    }
    OutlinedButton(onClick = { pending = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.PhoneAndroid, null)
        Spacer(Modifier.width(6.dp))
        Text("По выключениям экрана")
    }
    OutlinedButton(onClick = { pending = false }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Watch, null)
        Spacer(Modifier.width(6.dp))
        Text("С часов через Health Connect")
    }
    pending?.let { phone ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(if (phone) "История экрана" else "Сон в Health Connect") },
            text = {
                Text(if (phone) "Android дает широкий доступ к истории использования. LumiCare читает только время включения и выключения экрана и перезапуски за вчера и сегодня. Данные о приложениях не сохраняются и не отправляются. Разреши доступ для LumiCare в настройках."
                    else "Запросим чтение сна с часов и браслетов, включая сеансы без указанного устройства, за вчера и сегодня. В дневник попадут только записи, которые ты подтвердишь.")
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Отмена") } },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    candidates = emptyList()
                    status = ""
                    try {
                        if (phone) {
                            if (SleepSources.phoneAllowed(context)) read(true)
                            else phoneAccess.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        } else if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
                            watchAccess.launch(SleepSources.readPermission)
                        } else status = "Health Connect недоступен. Проверь установку и обновления."
                    } catch (_: RuntimeException) { status = "Не удалось открыть настройки доступа." }
                }) { Text("Продолжить") }
            })
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotEmpty()) Text(status)
    for (entry in candidates.filterNot { it in day.sleep }) {
        OutlinedButton(onClick = { review(entry) }, modifier = Modifier.fillMaxWidth()) {
            Text("${entry.times(zone)} · ${duration(sleepMinutes(listOf(entry)))}")
        }
    }
}
