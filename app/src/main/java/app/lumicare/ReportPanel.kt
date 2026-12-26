package app.lumicare

import android.os.Build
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
                    if (options.isEmpty()) issue = "Суммы не найдены. Скопируй из отчета строку, где видно съеденные калории."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                issue = "Не удалось открыть отчет. Можно вставить текст."
            } finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && Build.VERSION.SDK_INT >= 35) read { readReport(context, uri) }
    }

    Popup("Итог из отчета", close) {
        val choice = selected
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
        } else if (options.isNotEmpty()) {
            Small("Найди итог съеденного за сегодня. Дата и назначение чисел автоматически не проверяются.")
            TextButton({ options = emptyList() }) { Text("Другой отчет") }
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
            Small("Открой отчет «Худеем вместе» за неделю или месяц. В дневник попадет только выбранный итог за сегодня.")
            if (Build.VERSION.SDK_INT >= 35) {
                Primary("Выбрать PDF на телефоне") {
                    try { picker.launch(arrayOf("application/pdf")) }
                    catch (_: RuntimeException) { issue = "Не удалось открыть выбор файла. Можно вставить текст." }
                }
                Small("Подходит PDF с текстом до 16 МБ и 36 страниц. Картинки не распознаются.")
            }
            OutlinedTextField(fragment, { fragment = it.take(8000) }, Modifier.fillMaxWidth(),
                label = { Text("Вставь текст из отчета") }, minLines = 2, maxLines = 5)
            OutlinedButton({ read { fragment } }, enabled = fragment.isNotBlank()) { Text("Найти суммы") }
            issue?.let { Text(it) }
        }
    }
}
