package app.lumicare

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch

internal class IntakeDraft(val original: IntakePlan?, today: LocalDate) {
    val id = original?.id ?: UUID.randomUUID().toString()
    var name by mutableStateOf(original?.name.orEmpty())
    var code by mutableStateOf(original?.substance.orEmpty())
    var dose by mutableStateOf(original?.dose?.asDose().orEmpty())
    var unit by mutableStateOf(original?.unit ?: Safety.units(code).first())
    var weekly by mutableStateOf(original?.weekly ?: false)
    var weekdays by mutableStateOf(original?.weekdays.orEmpty())
    var flexibleWeek by mutableStateOf(original?.flexibleWeek == true)
    var cyclic by mutableStateOf(original?.cyclic == true)
    var onDays by mutableStateOf(original?.onDays?.takeIf { it > 0 }?.toString().orEmpty())
    var pauseDays by mutableStateOf(original?.pauseDays?.takeIf { it > 0 }?.toString().orEmpty())
    var placeboDays by mutableStateOf(original?.placeboDays == true)
    var times by mutableStateOf(original?.times?.toString() ?: "1")
    var start by mutableStateOf(original?.first ?: today)
    var duration by mutableStateOf(original?.days?.toString().orEmpty())
    var errors by mutableStateOf(false)

    val title get() = name.trim().ifEmpty { Safety.nutrients[code]?.name.orEmpty() }
    val validCycle get() = !cyclic || ((onDays.toIntOrNull() ?: 0) in 1..36500 &&
        (pauseDays.toIntOrNull() ?: 0) in 1..36500)
    val validWeek get() = !weekly || flexibleWeek || weekdays.any { day ->
        (day - start.dayOfWeek.value + 7) % 7 < (duration.toIntOrNull() ?: 7)
    }
    val validTimes get() = (times.toIntOrNull() ?: 0) in 1..700
    val validDuration get() = duration.isBlank() || (duration.toIntOrNull() ?: 0) in 1..36500

    fun candidate(): IntakePlan? {
        if (title.isBlank() || !validTimes || !validDuration || !validCycle || !validWeek) return null
        return IntakePlan(
            id, title, code, dose.parseDose() ?: return null, unit,
            times.toInt(), weekly, start.toString(), duration.toIntOrNull(),
            weekdays = if (weekly && !flexibleWeek) weekdays else emptySet(),
            onDays = if (cyclic) onDays.toInt() else 0,
            pauseDays = if (cyclic) pauseDays.toInt() else 0,
            placeboDays = cyclic && code == "COC" && placeboDays
        )
    }
}

@Composable
internal fun EditIntakePlan(
    draft: IntakeDraft, journal: Journal, date: LocalDate,
    onClose: () -> Unit, onSave: (IntakePlan) -> Unit
) {
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val plan = draft.candidate()
    val recorded = remember(draft.id, journal.days) {
        draft.original != null && journal.days.values.any { day -> day.intakes.any { it.plan.id == draft.id } }
    }
    val duplicate = plan != null && journal.duplicateCourse(plan)
    val expired = plan?.last?.let { it < date } == true
    Column(
        Modifier.widthIn(max = 580.dp).fillMaxWidth().verticalScroll(scroll)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        IntakeHeader(if (draft.original == null) "Новый курс" else "Изменить курс", onClose)
        IntakeCard("Что ты принимаешь?") {
            Text("Действующее вещество")
            IntakeChoice(Safety.substances, draft.code, enabled = !recorded) {
                if (draft.code != it) {
                    if (it == "COC" || draft.code == "COC") {
                        draft.weekly = false
                        draft.cyclic = false
                        draft.placeboDays = false
                        draft.times = "1"
                        draft.onDays = ""
                        draft.pauseDays = ""
                    }
                    draft.code = it
                    draft.unit = Safety.units(it).first()
                    draft.dose = ""
                }
            }
            if (recorded) Text("Для другого вещества добавь отдельный курс. Записанные дозы останутся в истории.")
            OutlinedTextField(
                value = draft.name, onValueChange = { if (it.length <= 80) draft.name = it },
                label = { Text(if (draft.code !in Safety.nutrients) "Название препарата" else "Название на упаковке (по желанию)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
                isError = duplicate || (draft.errors && draft.title.isBlank())
            )
            if (draft.errors && draft.title.isBlank()) InputProblem("Укажи название препарата.")
            if (duplicate) InputProblem("На эти даты уже есть курс с таким названием. Проверь расписание или уточни название.")
            Text(
                when (draft.code) {
                    "" -> "Перенеси дозу и единицу из назначения. Для лекарств и добавок вне списка автоматического сравнения доз нет."
                    "COC" -> "Перенеси схему именно своей упаковки. Для перерыва или плацебо выбери режим «По циклу» и укажи первый день активных таблеток."
                    "A" -> "Укажи количество готового витамина A (ретинола) в пересчете на RAE. Бета-каротин сюда не входит."
                    "B9" -> "Укажи количество фолиевой кислоты с этикетки. Значение в DFE не подходит."
                    in Safety.minerals -> "Укажи массу самого минерала, указанную на этикетке."
                    else -> "Укажи количество действующего вещества с этикетки за один прием."
                }, style = MaterialTheme.typography.bodyMedium
            )
            IntakeChoice(Safety.units(draft.code).associateWith { it }, draft.unit) {
                if (draft.unit != it) {
                    draft.unit = it
                    draft.dose = ""
                }
            }
            IntakeDoseField(draft.dose, draft.unit, draft.errors && draft.dose.parseDose() == null) { draft.dose = it }
        }
        IntakeCard("Как часто?") {
            ScheduleOptions(draft)
            OutlinedTextField(
                value = draft.times, onValueChange = { if (it.length <= 6) draft.times = it },
                label = { Text(when {
                    draft.weekly && draft.flexibleWeek -> "Приемов в неделю"
                    draft.weekly || draft.cyclic -> "Приемов в выбранный день"
                    else -> "Приемов в день"
                }) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                isError = draft.errors && !draft.validTimes, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()
            )
            if (draft.errors && !draft.validTimes) InputProblem("Укажи положительное целое число приемов из назначения.")
            if (draft.weekly && !draft.flexibleWeek && draft.weekdays.isNotEmpty() && draft.validTimes) {
                Text("Всего за полную неделю · ${draft.weekdays.size * draft.times.toInt()}")
            }
        }
        IntakeCard("Срок курса") {
            CourseStart(draft, editable = !recorded)
            if (draft.cyclic) Text("Цикл повторяется с даты начала курса. В общую длительность входят все дни, включая перерывы.")
            if (draft.weekly && draft.weekdays.isNotEmpty() && draft.validDuration && !draft.validWeek)
                InputProblem("Выбранные дни не попадают в срок курса. Проверь дату начала и длительность.")
            OutlinedTextField(
                value = draft.duration, onValueChange = { if (it.length <= 7) draft.duration = it },
                label = { Text("Длительность в днях") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                shape = RoundedCornerShape(15.dp), isError = expired || (draft.errors && !draft.validDuration)
            )
            if (draft.errors && !draft.validDuration) InputProblem("Укажи число дней от 1 до 36500 или оставь поле пустым.")
            if (expired) InputProblem("Курс закончился до сегодняшней даты. Проверь дату начала и длительность.")
            Text(plan?.last?.let { "Последний день включительно · ${it.intakeDate()}" }
                ?: "Оставь поле пустым для курса без даты окончания.")
        }
        if (plan != null && !expired && !duplicate) {
            if (plan.cyclic || plan.weekdays.isNotEmpty()) {
                IntakeCard("Проверь расписание") {
                    ScheduleSummary(plan, date)
                }
            }
            IntakeCard("О дозе и сроке") {
                Text("Сверь план с назначением врача. Дневник не проверяет совместимость препаратов.")
                IntakeSafety(plan, journal, date)
            }
        }
        Button(
            onClick = {
                focus.clearFocus()
                if (plan != null && !duplicate && !expired) onSave(plan)
                else {
                    draft.errors = true
                    scope.launch { scroll.animateScrollTo(0) }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text("Сохранить курс") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleOptions(draft: IntakeDraft) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!draft.weekly && !draft.cyclic, {
            if (draft.weekly && draft.flexibleWeek) draft.times = "1"
            draft.weekly = false
            draft.cyclic = false
        }, { Text("Каждый день") })
        if (draft.code != "COC") FilterChip(draft.weekly, {
            if (draft.flexibleWeek) draft.times = "1"
            draft.weekly = true
            draft.cyclic = false
            draft.flexibleWeek = false
        }, { Text("По дням недели") })
        FilterChip(draft.cyclic, {
            if (draft.weekly && draft.flexibleWeek) draft.times = "1"
            draft.cyclic = true
            draft.weekly = false
        }, { Text("По циклу") })
    }
    if (draft.weekly && draft.flexibleWeek) {
        Text("В этом курсе задано только число приемов за семь дней от даты начала. Можно сохранить его или перейти на конкретные дни.")
        OutlinedButton(onClick = {
            draft.flexibleWeek = false
            draft.times = "1"
        }) { Text("Выбрать дни") }
    } else if (draft.weekly) {
        Text("Выбери все дни приема")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            weekdayNames.forEachIndexed { index, name ->
                val day = index + 1
                val selected = day in draft.weekdays
                FilterChip(selected, {
                    draft.weekdays = if (selected) draft.weekdays - day else draft.weekdays + day
                }, { Text(name) }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp))
            }
        }
        if (draft.errors && draft.weekdays.isEmpty()) InputProblem("Выбери хотя бы один день.")
    } else if (draft.cyclic) {
        Text("Укажи длину каждого этапа по назначению. Первый день курса совпадает с первым днем приема.")
        if (draft.code == "COC") {
            Check("После активных таблеток идут таблетки плацебо", draft.placeboDays) {
                draft.placeboDays = !draft.placeboDays
            }
        }
        CycleField("Дней приема подряд", draft.onDays, draft.errors) { draft.onDays = it }
        CycleField(if (draft.code == "COC" && draft.placeboDays) "Дней плацебо" else "Дней перерыва",
            draft.pauseDays, draft.errors) { draft.pauseDays = it }
        if (draft.errors && !draft.validCycle) InputProblem("Укажи для каждого этапа целое число дней от 1 до 36500.")
    }
}

@Composable
private fun CycleField(label: String, value: String, errors: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 5 && it.all(Char::isDigit)) change(it) },
        label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(15.dp), isError = errors && (value.toIntOrNull() ?: 0) !in 1..36500)
}

@Composable
internal fun IntakeDoseField(value: String, unit: String, invalid: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= 18) onChange(it) },
        label = { Text("Доза за прием, $unit") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
        shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth(), isError = invalid
    )
    if (invalid) InputProblem("Укажи положительное число, до 6 знаков после запятой. Проверь единицу измерения.")
}

@Composable
private fun InputProblem(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun IntakeChoice(values: Map<String, String>, selected: String, enabled: Boolean = true, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box {
        OutlinedButton(
            onClick = { focus.clearFocus(); expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled,
            shape = RoundedCornerShape(15.dp)
        ) {
            Text(values.getValue(selected), Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { (key, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onPick(key) })
            }
        }
    }
}

@Composable
private fun CourseStart(draft: IntakeDraft, editable: Boolean) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var picking by remember { mutableStateOf(false) }
    if (picking) DisposableEffect(draft, context) {
        val date = draft.start
        val dialog = DatePickerDialog(context, { _, y, month, day ->
            if (y in 1900..2100) draft.start = LocalDate.of(y, month + 1, day)
        }, date.year, date.monthValue - 1, date.dayOfMonth)
        dialog.setOnDismissListener { picking = false }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
    OutlinedButton(
        onClick = { focus.clearFocus(); picking = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = editable
    ) {
        Icon(Icons.Rounded.DateRange, null)
        Spacer(Modifier.width(8.dp))
        Text("Начало · ${draft.start.intakeDate()}")
    }
}
