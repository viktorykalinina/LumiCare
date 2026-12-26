package app.lumicare

import android.net.Uri
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Journal.fromReport(date: LocalDate, kcal: Int): Journal {
    require(kcal in 1..99999 && profile?.gentle != true)
    return copy(linked = false).update(date) { it.withImport(kcal) }
}

@Composable
internal fun ReportPanel(model: CareModel, journal: Journal, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val target = remember { model.date }
    var fragment by remember { mutableStateOf("") }
    var screenshot by remember { mutableStateOf<Bitmap?>(null) }
    var pdf by remember { mutableStateOf<Uri?>(null) }
    var pages by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var options by remember { mutableStateOf(emptyList<ReportOption>()) }
    var selected by remember { mutableStateOf<ReportOption?>(null) }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    fun read(source: suspend () -> String?) {
        busy = true
        issue = null
        selected = null
        options = emptyList()
        scope.launch {
            try {
                val text = source()
                if (text.isNullOrBlank()) {
                    issue = "Не удалось прочитать текст. Выбери доступный на телефоне PDF без пароля или вставь строку отчета."
                } else {
                    options = withContext(Dispatchers.Default) { reportOptions(text) }
                    if (options.isEmpty()) issue = "Суммы не найдены. Вставь число съеденных калорий или выбери скриншот."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                issue = "Не удалось открыть отчет. Можно вставить текст."
            } finally { busy = false }
        }
    }
    fun openPdf(uri: Uri, page: Int = -1) {
        busy = true
        issue = null
        options = emptyList()
        screenshot = null
        selected = null
        pdf = uri
        scope.launch {
            try {
                val report = checkNotNull(readReport(context,uri,page))
                pages = report.pages
                pageIndex = report.index
                val candidates = withContext(Dispatchers.Default) { reportOptions(report.text) }
                if (candidates.isNotEmpty()) options = candidates
                else screenshot = checkNotNull(report.image ?: readReport(context,uri,0)?.image)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                issue = "Не удалось открыть PDF. Проверь, что файл доступен без пароля, до 32 МБ и 100 страниц. Можно выбрать скриншот или вставить число."
                pdf = null
            } finally { busy=false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPdf(uri)
    }
    val picture = screenshotPicker({ busy = it }, { issue = it }) { screenshot = it }

    Popup("Перенос калорий", close) {
        val choice = selected
        val image = screenshot
        if (journal.profile?.gentle == true || target != model.date) {
            Text("Настройки или дата изменились. Открой дневник заново.")
            return@Popup
        }
        Text("Сегодня · " + target.format(formatted), fontWeight = FontWeight.Bold)
        if (choice != null) {
            Text(choice.excerpt)
            Text("Это сумма съеденного за сегодня?", fontWeight = FontWeight.Bold)
            Small("Проверь дату и столбец. Цель, остаток, среднее за неделю и расход не подходят. Норма останется из анкеты LumiCare.")
            Small("Этот итог заменит текущий подсчет. Ручные записи останутся отдельно. Включи в отчет все напитки.")
            if (journal.linked) Small("Автоимпорт питания из Health Connect отключится. Его можно подключить снова.")
            Primary("Взять ${choice.kcal} ккал за сегодня") {
                if (target == LocalDate.now()) {
                    model.stopRefresh()
                    model.save { it.fromReport(target, choice.kcal) }
                    model.status(Sync.OFF)
                    close()
                } else model.rollover()
            }
            TextButton({ selected = null }) { Text("Выбрать другую сумму") }
        } else if (image != null) {
            pdf?.let { uri ->
                if(pages>1) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton({openPdf(uri,pageIndex-1)},enabled=pageIndex>0) {Text("Назад")}
                    Text("${pageIndex+1} / $pages", Modifier.padding(top=12.dp))
                    TextButton({openPdf(uri,pageIndex+1)},enabled=pageIndex+1<pages) {Text("Далее")}
                }
            }
            ScreenshotNumber(image, cancel = { screenshot = null; pdf = null }) {
                selected = ReportOption(it, if(pdf==null) "Со скриншота · $it ккал" else "Из PDF · $it ккал")
            }
        } else if (options.isNotEmpty()) {
            Small("Найди итог съеденного за сегодня. Дата и назначение чисел автоматически не проверяются.")
            pdf?.let { uri -> OutlinedButton({ openPdf(uri,0) }) { Text("Выбрать число на странице PDF") } }
            TextButton({ options = emptyList(); pdf=null }) { Text("Другой отчет") }
            for (item in options) {
                Surface(onClick = { selected = item }, color = sage, shape = round, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.excerpt)
                        Text("${item.kcal} ккал", fontWeight = FontWeight.Bold, color = forest)
                    }
                }
            }
        } else if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Ищем калории на телефоне…")
        } else {
            Small("Сделай снимок экрана со съеденными калориями в «Худеем вместе». В дневник попадет только сумма за сегодня. Картинка остается на телефоне.")
            Primary("Выбрать скриншот", onClick = picture)
            OutlinedButton(onClick = {
                    try { picker.launch(arrayOf("application/pdf")) }
                    catch (_: RuntimeException) { issue = "Не удалось открыть выбор файла. Можно вставить текст." }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Выбрать PDF на телефоне") }
            Small("В PDF можно выделить число на странице. На Android 15 и новее также ищем суммы в тексте.")
            OutlinedTextField(fragment, { fragment = it.take(8000) }, Modifier.fillMaxWidth(),
                label = { Text("Вставь число или текст отчета") }, minLines = 2, maxLines = 5)
            OutlinedButton({ read { fragment } }, enabled = fragment.isNotBlank()) { Text("Найти суммы") }
            issue?.let { Text(it) }
        }
    }
}
