package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun Double.shortText() = toString().removeSuffix(".0").replace('.', ',')
private fun String.number() = replace(',', '.').toDoubleOrNull()

internal class AlcoholSession : ViewModel() {
    var name by mutableStateOf("")
    var info by mutableStateOf<DrinkInfo?>(null)
    var web by mutableStateOf(false)
    var strength by mutableStateOf("")
    var energy by mutableStateOf("")
    var volume by mutableStateOf("")
    var photo by mutableStateOf(false)

    fun select(text: String, item: DrinkInfo? = AlcoholGuide.lookup(text), online: Boolean = false) {
        name = text
        web = online
        info = item
        strength = item?.abv?.shortText().orEmpty()
        energy = item?.energy?.shortText().orEmpty()
    }

    fun clear() {
        select("")
        volume = ""
        photo = false
    }
}

@Composable
fun AlcoholScreen(model: CareModel, onClose: () -> Unit) {
    val journal = model.journal ?: return
    val day = journal.day(model.date)
    val draft: AlcoholSession = viewModel()
    val gentle = journal.profile?.gentle == true
    val focus = LocalFocusManager.current
    fun close() {
        draft.clear()
        onClose()
    }
    if (draft.photo) {
        PhotoDrink(
            initialWidth = journal.handWidth,
            onCalibrate = { width -> model.save { it.copy(handWidth = width) } },
            onSave = { draft.volume = it.toString(); draft.photo = false },
            onClose = { draft.photo = false }
        )
        return
    }
    BackHandler { close() }
    val ml = draft.volume.toIntOrNull() ?: 0
    val abv = draft.strength.number() ?: 0.0
    val energy = if (gentle) draft.info?.takeIf { it.abv == abv }?.energy else draft.energy.number()
    val record = if (!gentle && draft.energy.isNotBlank() && energy == null) null
        else AlcoholGuide.record(draft.name, ml, abv, energy)
    Box(Modifier.fillMaxSize().background(Color(0xFFF8F8F0)).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Алкоголь", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold)
                IconButton(onClick = ::close) { Icon(Icons.Rounded.Close, "Закрыть") }
            }
            Text("Укажи, что уже выпито. Объем можно оценить по фото стакана в руке.")
            OutlinedTextField(draft.name, { if (it.length <= 80) draft.select(it) }, Modifier.fillMaxWidth(),
                label = { Text("Название напитка") }, singleLine = true)
            val matches = AlcoholGuide.entries.filter {
                it.title.contains(draft.name.trim(), true) || it.aliases.any { a -> a.contains(draft.name.trim(), true) }
            }
            if (matches.isNotEmpty() && draft.info == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    matches.forEach { item ->
                        SuggestionChip(onClick = { draft.select(item.title, item); focus.clearFocus() },
                            label = { Text(item.title) })
                    }
                }
            }
            if (draft.name.isNotBlank()) {
                draft.info?.let { info ->
                    val source = if (draft.web) "Open Food Facts · ODbL" else "Средний состав"
                    Text("$source. ${info.composition} Сверь значения с этикеткой или рецептом.")
                } ?: Text("Уточни крепость по этикетке или найди напиток в базе.")
                key(draft.name) { ProductLookup(draft.name.trim()) { draft.select(it.title, it, true) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DrinkNumber("Крепость, %", draft.strength, Modifier.weight(1f)) { draft.strength = it }
                if (!gentle) DrinkNumber("Ккал на 100 мл", draft.energy, Modifier.weight(1f)) { draft.energy = it }
            }
            if (!gentle && draft.energy.isBlank()) {
                Text("Без данных о составе учтем только энергию этанола. Итог может быть выше.",
                    style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { focus.clearFocus(); draft.photo = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Icon(Icons.Rounded.PhotoCamera, null)
                Spacer(Modifier.width(8.dp))
                Text("Оценить объем по фото")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(50, 125, 150, 250, 330, 500).forEach { size ->
                    FilterChip(selected = ml == size, onClick = { draft.volume = size.toString(); focus.clearFocus() },
                        label = { Text("$size мл") })
                }
            }
            OutlinedTextField(draft.volume, { if (it.length <= 4 && it.all(Char::isDigit)) draft.volume = it },
                Modifier.fillMaxWidth(), label = { Text("Выпито, мл") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            if (record != null) {
                val grams = String.format(Locale.ROOT, "%.1f", record.grams).replace('.', ',')
                val calories = if (gentle) "" else " · ${record.kcal} ккал"
                Text("Примерно $grams г этанола$calories", fontWeight = FontWeight.SemiBold)
                if (day.imported != null && !gentle) {
                    Text("Для калорий за день используем только итог «Худеем вместе». Внеси напиток там, если его еще нет в дневнике.")
                }
            } else if (draft.name.isNotBlank() && draft.volume.isNotBlank()) {
                Text("Проверь объем от 1 до 5000 мл, крепость от 0 до 100% без нуля и состав напитка.",
                    color = Color(0xFF8A392A))
            }
            Button(enabled = record != null, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                if (record != null && draft.name.isNotBlank()) {
                    val entry = record.copy(time = System.currentTimeMillis())
                    model.today(showHelp = true) {
                        it.copy(alcohol = it.alcohol + entry, confirmed = it.confirmed && it.imported != null)
                    }
                    close()
                }
            }) { Text("Сохранить запись") }
            if (day.alcohol.isNotEmpty()) {
                Text("Сегодня", style = MaterialTheme.typography.titleMedium)
                day.alcohol.asReversed().forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.name} · ${item.ml} мл · ${item.abv.shortText()}%", Modifier.weight(1f))
                        IconButton(onClick = {
                            model.today {
                                it.copy(alcohol = it.alcohol - item, confirmed = it.confirmed && it.imported != null)
                            }
                        }) { Icon(Icons.AutoMirrored.Rounded.Undo, "Снять отметку ${item.name}") }
                    }
                }
            }
            Text("Как это влияет на самочувствие", style = MaterialTheme.typography.titleMedium)
            Text(AlcoholGuide.RISK)
            Text(AlcoholGuide.PRECAUTIONS)
            Text(ALCOHOL_URGENT, color = Color(0xFF8A392A), fontWeight = FontWeight.Medium)
            Text("Оценки по данным NHS, MedlinePlus и Drinkaware. Поиск по названию использует Open Food Facts (ODbL).",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DrinkNumber(title: String, value: String, modifier: Modifier, update: (String) -> Unit) {
    OutlinedTextField(value, { if (it.matches(Regex("[0-9]{0,4}([.,][0-9]{0,4})?"))) update(it) },
        modifier, singleLine = true, label = { Text(title) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable
private fun ProductLookup(name: String, select: (DrinkInfo) -> Unit) {
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<DrinkInfo>()) }
    val scope = rememberCoroutineScope()
    TextButton(onClick = { consent = true }, enabled = !busy && AlcoholSearch.valid(name)) {
        Text(if (busy) "Ищем в Open Food Facts…" else "Найти в Open Food Facts")
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Поиск по названию") },
        text = { Text("В Open Food Facts уйдет запрос «$name». Сервис увидит IP-адрес. Фото, анкета и записи дневника не отправляются. Убедись, что в названии нет личных данных.") },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Отмена") } },
        confirmButton = {
            Button(onClick = {
                consent = false
                status = ""
                options = emptyList()
                busy = true
                scope.launch {
                    try {
                        val list = AlcoholSearch.find(name)
                        options = list.orEmpty()
                        status = when {
                            list == null -> "Слишком частые запросы. Подожди несколько секунд."
                            list.isEmpty() -> "В результатах нет напитка с указанной крепостью. Заполни ее по этикетке."
                            else -> "Выбери свой напиток. Данные участников могут содержать ошибки."
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { status = "Поиск недоступен. Можно ввести данные с этикетки." }
                    finally { busy = false }
                }
            }) { Text("Искать") }
        }
    )
    if (status.isNotEmpty()) Text(status)
    options.forEach {
        OutlinedButton(onClick = { select(it) }, modifier = Modifier.fillMaxWidth()) {
            Text("${it.title} · ${it.abv.shortText()}%")
        }
    }
}
