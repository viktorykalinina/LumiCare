package app.lumicare

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val warningColor = Color(0xFF8A392A)
private fun BigDecimal.display() = stripTrailingZeros().toPlainString().replace('.', ',')

@Composable
fun SafetyPanel(plan: IntakePlan, day: Day, profile: Profile?) {
    val item = Safety.nutrients[plan.substance]
    val age = profile?.age
    Surface(color = Color(0xFFF7F5EB), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item?.name ?: "Лекарства и другие добавки", fontWeight = FontWeight.Bold)
            if (item == null) {
                Text("Сравнения по дозе нет. Даже одинаковые названия могут скрывать разную концентрацию. Сверь препарат с назначением и инструкцией.")
            } else {
                val perDose = Safety.amount(plan)
                val sum = Safety.total(day, plan.substance)
                val planned = if (plan.flexibleWeek) perDose else perDose?.times(BigDecimal(plan.times))
                if (plan.flexibleWeek) Text("Для недельного плана учитываем одну дозу. Распределение по дням неизвестно.")
                val period = if (plan.flexibleWeek) "За прием" else "В день приема по плану"
                if (planned != null) Text("$period - ${planned.display()} ${item.unit}")
                if (sum != null) Text("В отметках за день по всем планам - ${sum.display()} ${item.unit}")
                if (planned == null || sum == null) Text("Часть единиц не распознана. Сравнение неполное.", color = warningColor)
                if (item.usLimit == null) {
                    Text("Для этого вещества в дневнике нет числового предела. Обсуди дозу с врачом или фармацевтом.")
                    if (plan.substance in setOf("B7", "K")) Text(item.scope, color = warningColor)
                } else if (age != null && age < 19) {
                    Text("До 19 лет взрослые уровни не подходят. Дозировку и срок обсуди с врачом.", color = warningColor)
                } else {
                    val levels = when {
                        item.after50 != null && age == null -> "19-50 лет - ${item.usLimit} мг, от 51 года - ${item.after50} мг"
                        else -> "${item.limit(age)} ${item.unit}"
                    }
                    Text("Верхний уровень в США для взрослых за сутки - $levels. ${item.scope}")
                    if (item.efsa != null) Text("В Европе EFSA указывает более низкий уровень - ${item.efsa} ${item.unit} в сутки.")
                    if (plan.substance in Safety.minerals) {
                        Text("Сравнивай массу самого элемента, указанную на этикетке. Масса его соли отличается.")
                    }
                    if (planned != null) Safety.warning(plan.substance, planned, profile)?.let {
                        Text("По плану. $it", color = warningColor, fontWeight = FontWeight.SemiBold)
                    }
                    if (sum != null) Safety.warning(plan.substance, sum, profile)?.let {
                        Text("По отметкам. $it", color = warningColor, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (item.usLimit != null) Text("Уровень относится к регулярному потреблению.")
                Text("Приложение учитывает только отмеченные дозы выбранного вещества. Еда и скрытые компоненты комплексов в сумму не входят.")
            }
            if (profile == null || profile.pregnant || profile.nursing) {
                Text("При беременности, кормлении грудью и для детей дозы нужно отдельно обсуждать с врачом.")
                if (plan.substance == "A") {
                    Text("Во время беременности избегай добавок с ретинолом. Избыток может навредить развитию плода. Если прием уже был, свяжись с акушером-гинекологом.", color = warningColor)
                }
            }
            DurationCheck(plan, profile)
            Text("Взаимодействия и индивидуальная безопасность не проверены. Не меняй назначение самостоятельно.")
            Text(Safety.URGENT, color = warningColor, style = MaterialTheme.typography.bodyMedium)
            key(plan.name, plan.substance) { SafetyLookup(plan, item) }
        }
    }
}

@Composable
private fun DurationCheck(plan: IntakePlan, profile: Profile?) {
    val initial = durationNote(plan, profile)
    if (initial == null) {
        Text("Срок курса не оценен. Сверь его с инструкцией или назначением врача.")
        return
    }
    val uri = LocalUriHandler.current
    var confirmed by remember(plan.id, plan.name, plan.unit) { mutableStateOf(false) }
    var linkFailed by remember(initial.source) { mutableStateOf(false) }
    val note = if (confirmed) durationNote(plan, profile, confirmedForm = true) ?: initial else initial
    Text("Срок курса", fontWeight = FontWeight.SemiBold)
    initial.confirmForm?.let { label ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(confirmed, role = Role.Checkbox) { confirmed = it },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Checkbox(confirmed, onCheckedChange = null)
            Text(label)
        }
    }
    Text(note.text, color = warningColor)
    TextButton(onClick = {
        linkFailed = try { uri.openUri(note.source); false } catch (_: RuntimeException) { true }
    }) { Text("Рекомендации NHS в браузере") }
    if (linkFailed) Text("Не удалось открыть браузер.", color = warningColor)
}

@Composable
private fun SafetyLookup(plan: IntakePlan, item: Nutrient?) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var busy by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SafetyResult?>(null) }
    var linkFailed by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(plan.name.takeIf(SafetyOnline::validName).orEmpty()) }
    if (item == null || item.usLimit != null) OutlinedButton(onClick = { consent = true }, enabled = !busy) {
        Text(when {
            busy -> "Идет поиск…"
            item != null -> "Сверить предел с NIH"
            else -> "Найти инструкцию в openFDA"
        })
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Проверка через интернет") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item == null) {
                    Text("В openFDA (США) уйдет только название из поля ниже. Укажи его по-английски, без дозы и личных данных.")
                    OutlinedTextField(
                        value = name, onValueChange = { if (it.length <= 70) name = it },
                        singleLine = true, label = { Text("Название латиницей") },
                        supportingText = { Text("Латинские буквы, пробелы и дефис") }
                    )
                } else {
                    Text("Запросим страницу NIH (США) о веществе «${item.name}». Название препарата с упаковки не отправляется.")
                }
                Text("Сервис увидит IP-адрес. Дозы, записи дневника и анкета останутся на устройстве при этой проверке.")
            }
        },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Отмена") } },
        confirmButton = {
            Button(
                enabled = item != null || SafetyOnline.validName(name.trim()),
                onClick = {
                    val confirmedName = name.trim()
                    consent = false
                    busy = true
                    result = null
                    scope.launch {
                        result = try {
                            if (item == null) SafetyOnline.label(confirmedName)
                            else SafetyOnline.checkOds(plan.substance)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            SafetyResult("Не удалось получить справку. Проверка не выполнена. Повтори позже или обратись к фармацевту.")
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text("Отправить запрос") }
        }
    )
    result?.let { Text(it.message, fontWeight = FontWeight.Medium) }
    val link = item?.url ?: result?.url
    if (link != null) {
        TextButton(onClick = {
            linkFailed = try { uri.openUri(link); false } catch (_: RuntimeException) { true }
        }) {
            Text(if (item != null) "Справка NIH в браузере" else "Инструкция DailyMed в браузере")
        }
        if (linkFailed) Text("Не удалось открыть браузер.", color = warningColor)
    }
}
