package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val weekdayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
internal val intakeInk = Color(0xFF193F35)
internal val intakeGreen = Color(0xFF246955)
internal fun LocalDate.intakeDate(): String = format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

internal class IntakeSession : ViewModel() {
    var draft by mutableStateOf<IntakeDraft?>(null)
    var recording by mutableStateOf<IntakePlan?>(null)
    var actualDose by mutableStateOf("")
    var recordingDate by mutableStateOf<LocalDate?>(null)
    var placebo by mutableStateOf(false)
    fun finishRecord() {
        recording = null
        recordingDate = null
        placebo = false
        actualDose = ""
    }
}

@Composable
fun IntakeScreen(model: CareModel, onClose: () -> Unit) {
    val journal = model.journal ?: return
    val session: IntakeSession = viewModel()
    val date = model.date
    val today = journal.day(date)
    var undo by remember { mutableStateOf<Intake?>(null) }
    var stop by remember { mutableStateOf<IntakePlan?>(null) }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    val draft = session.draft
    BackHandler {
        if (draft != null) session.draft = null else onClose()
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFFF8F8F0)).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (draft != null) {
            EditIntakePlan(draft, journal, date, onClose = { session.draft = null }) { next ->
                model.save { it.replacePlan(draft.original, next) }
                session.draft = null
            }
        } else {
            val active = journal.plans.filter { it.active(date) }.sortedBy { !it.scheduled(date) && !it.placebo(date) }
            val future = journal.plans.filter { it.stopped == null && date < it.first }
            val ended = journal.plans - active.toSet() - future.toSet()
            LazyColumn(
                Modifier.widthIn(max = 580.dp).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    IntakeHeader("Витамины и лекарства", onClose)
                    Text("Отмечай уже состоявшиеся приемы. Следуй назначению врача и инструкции к препарату.",
                        color = intakeInk)
                    Button(
                        onClick = { session.draft = IntakeDraft(null, date) },
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 50.dp)
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Добавить в расписание")
                    }
                }
                if (today.intakes.isNotEmpty()) {
                    item {
                        IntakeCard("Сегодня · ${date.intakeDate()}") {
                            today.intakes.asReversed().forEach { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(entry.time, color = intakeGreen)
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Text(entry.plan.name, fontWeight = FontWeight.Medium)
                                        Text(entry.doseLabel)
                                    }
                                    IconButton(onClick = { undo = entry }) {
                                        Icon(Icons.AutoMirrored.Rounded.Undo, "Снять отметку ${entry.plan.name} в ${entry.time}")
                                    }
                                }
                            }
                        }
                    }
                }
                if (active.isEmpty()) item {
                    IntakeCard("Сейчас нет активных курсов") {
                        Text("Можно указать число приемов в день или неделю и вести записи без даты окончания.")
                    }
                }
                items(active + future, key = { it.id }) { plan ->
                    CourseCard(journal, date, plan,
                        edit = { session.draft = IntakeDraft(plan, date) },
                        stop = { stop = plan },
                        mark = { placebo ->
                            session.recordingDate = date
                            session.placebo = placebo
                            session.actualDose = plan.dose.asDose()
                            session.recording = plan
                        }
                    )
                }
                if (ended.isNotEmpty()) {
                    item {
                        TextButton(onClick = { showArchive = !showArchive }) {
                            Text(if (showArchive) "Скрыть завершенные курсы" else "Завершенные курсы · ${ended.size}")
                        }
                    }
                    if (showArchive) items(ended, key = { it.id }) { plan ->
                        IntakeCard(plan.name) {
                            CourseDetails(plan)
                            plan.stopped?.let { Text("Снят с расписания ${LocalDate.parse(it).intakeDate()}") }
                        }
                    }
                }
            }
        }
    }
    session.recording?.let { plan ->
        val dose = session.actualDose.parseDose()
        val count = journal.countIntakes(plan, date)
        val placebo = session.placebo
        val valid = session.recordingDate == date && plan.active(date) && plan in journal.plans &&
            (!placebo || plan.placebo(date))
        AlertDialog(
            onDismissRequest = session::finishRecord, title = { Text(plan.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (placebo) {
                        Text("Отметить плацебо за сегодня? Оно не прибавится к дозам действующего вещества.")
                    } else {
                        Text("Запиши количество за один состоявшийся прием.")
                        IntakeDoseField(session.actualDose, plan.unit, dose == null) { session.actualDose = it }
                    }
                    if (!valid) Text("Дата или план изменились. Закрой окно и проверь расписание.")
                    else if (!placebo && (!plan.scheduled(date) || count >= plan.times || (dose != null && dose > plan.dose))) {
                        if (!plan.scheduled(date)) Text("Сегодня прием по плану не предусмотрен. Записывай только фактически принятый препарат. Сверь упаковку и дату.")
                        if (count >= plan.times) Text("Число приемов уже достигло указанного в плане. Проверь, нет ли повторной отметки.")
                        if (dose != null && dose > plan.dose) Text("Указанная доза больше записанной в плане. Проверь число и единицу.")
                        Text(EXTRA_INTAKE)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = valid && dose != null, onClick = {
                    if (session.recording != null && dose != null) {
                        val entry = Intake(plan.copy(dose = dose), scheduledDose = plan.dose, placebo = placebo)
                        session.finishRecord()
                        model.today(showHelp = true) { day ->
                            require(date == LocalDate.now() && date == model.date && model.journal?.plans?.contains(plan) == true)
                            day.recordIntake(date, entry)
                        }
                    }
                }) { Text("Записать") }
            },
            dismissButton = { TextButton(onClick = session::finishRecord) { Text("Отмена") } }
        )
    }
    undo?.let { entry ->
        AlertDialog(
            onDismissRequest = { undo = null }, title = { Text("Снять отметку?") },
            text = {
                Text("${entry.time} · ${entry.plan.name} · ${entry.doseLabel}")
            },
            confirmButton = {
                TextButton(onClick = {
                    undo = null
                    model.today(showHelp = true) { it.undoIntake(entry.id) }
                }) { Text("Снять") }
            },
            dismissButton = { TextButton(onClick = { undo = null }) { Text("Назад") } }
        )
    }
    stop?.let { plan ->
        AlertDialog(
            onDismissRequest = { stop = null }, title = { Text("Снять с расписания?") },
            text = { Text("«${plan.name}» перейдет в завершенные курсы. История сохранится. Изменения лечения обсуди с врачом.") },
            confirmButton = {
                TextButton(onClick = {
                    stop = null
                    model.save { it.replacePlan(plan, plan.copy(stopped = date.toString())) }
                }) { Text("Снять с расписания") }
            },
            dismissButton = { TextButton(onClick = { stop = null }) { Text("Назад") } }
        )
    }
}

@Composable
private fun CourseCard(
    journal: Journal, date: LocalDate, plan: IntakePlan, edit: () -> Unit, stop: () -> Unit, mark: (Boolean) -> Unit
) {
    IntakeCard(plan.name) {
        CourseDetails(plan)
        if (plan.cyclic || plan.weekdays.isNotEmpty()) ScheduleSummary(plan, date)
        if (plan.scheduled(date)) {
            val count = journal.countIntakes(plan, date)
            val period = if (plan.flexibleWeek) "${plan.periodStart(date).intakeDate()} - ${plan.periodEnd(date).intakeDate()}" else "сегодня"
            Text("Отметки · $period · $count из ${plan.times}", fontWeight = FontWeight.SemiBold)
            if (count > plan.times) Text(EXTRA_INTAKE, color = Color(0xFF8E481E))
            Button(onClick = { mark(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Medication, null)
                Spacer(Modifier.width(8.dp))
                Text("Записать прием")
            }
        } else if (plan.active(date)) {
            if (plan.placebo(date)) {
                val logged = journal.day(date).intakes.any { it.plan.id == plan.id && it.placebo }
                if (logged) Text("Плацебо отмечено")
                else OutlinedButton(onClick = { mark(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Отметить плацебо")
                }
            }
            TextButton(onClick = { mark(false) }) {
                Text(if (plan.placebo(date)) "Записать активную таблетку вне плана" else "Записать прием вне плана")
            }
        } else Text("Начало курса ${plan.first.intakeDate()}")
        IntakeSafety(plan, journal, date)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = edit, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Изменить")
            }
            TextButton(onClick = stop, modifier = Modifier.weight(1f)) { Text("Завершить") }
        }
    }
}

@Composable
private fun CourseDetails(plan: IntakePlan) {
    val frequency = when {
        plan.flexibleWeek -> "в неделю"
        plan.weekdays.isNotEmpty() -> "в выбранный день · " + plan.weekdays.sorted().joinToString { weekdayNames[it - 1] }
        plan.cyclic -> "в день приема"
        else -> "в день"
    }
    val end = plan.last?.let { "по ${it.intakeDate()}" } ?: "без даты окончания"
    Text("${plan.dose.asDose()} ${plan.unit} за прием · ${plan.times} $frequency")
    if (plan.cyclic) {
        val phase = if (plan.placeboDays) "плацебо" else "перерыва"
        Text("Цикл · ${plan.onDays} дн. приема и ${plan.pauseDays} дн. $phase")
    }
    Text("С ${plan.first.intakeDate()} $end", style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun ScheduleSummary(plan: IntakePlan, date: LocalDate) {
    if (plan.active(date)) {
        val phase = when {
            plan.scheduled(date) -> if (plan.substance == "COC") "активные таблетки" else "день приема"
            plan.placebo(date) -> "плацебо"
            plan.cyclic -> "перерыв"
            else -> "приема нет"
        }
        val cycle = if (plan.cyclic) " · день ${plan.cycleDay(date)} из ${plan.onDays + plan.pauseDays}" else ""
        Text("Сегодня · $phase$cycle", fontWeight = FontWeight.SemiBold)
    }
    plan.nextScheduled(date.plusDays(1))?.let {
        val label = if (plan.substance == "COC") "Следующий день активных таблеток" else "Следующий день приема"
        Text("$label · ${weekdayNames[it.dayOfWeek.value - 1]}, ${it.intakeDate()}")
    }
}

@Composable
internal fun IntakeSafety(plan: IntakePlan, journal: Journal, date: LocalDate) {
    var expanded by rememberSaveable(plan.id) { mutableStateOf(false) }
    if (!expanded && (journal.profile?.age ?: 19) >= 19) {
        val amount = Safety.amount(plan)
        if (amount != null) {
            val planned = if (plan.flexibleWeek) amount else amount * BigDecimal(plan.times)
            Safety.warning(plan.substance, planned, journal.profile)?.let {
                Text("По плану. $it", color = Color(0xFF8E481E))
            }
        }
    }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(if (expanded) "Скрыть проверку" else "Проверить дозу и срок")
    }
    if (expanded) SafetyPanel(plan, journal.day(date), journal.profile)
}

@Composable
internal fun IntakeHeader(title: String, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = intakeInk, style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold)
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть", tint = intakeInk) }
    }
}

@Composable
internal fun IntakeCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Color.White, contentColor = intakeInk) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
