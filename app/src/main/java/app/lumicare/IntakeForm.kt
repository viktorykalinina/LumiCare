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
    var times by mutableStateOf(original?.times?.toString().orEmpty())
    var start by mutableStateOf(original?.first ?: today)
    var duration by mutableStateOf(original?.days?.toString().orEmpty())
    var errors by mutableStateOf(false)

    val title get() = name.trim().ifEmpty { if (code.isEmpty()) "" else Safety.substances.getValue(code) }
    val validTimes get() = (times.toIntOrNull() ?: 0) in 1..700
    val validDuration get() = duration.isBlank() || (duration.toIntOrNull() ?: 0) in 1..36500

    fun candidate(): IntakePlan? {
        if (title.isBlank() || !validTimes || !validDuration) return null
        return IntakePlan(
            id, title, code, dose.parseDose() ?: return null, unit,
            times.toInt(), weekly, start.toString(), duration.toIntOrNull()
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
                    draft.code = it
                    draft.unit = Safety.units(it).first()
                    draft.dose = ""
                }
            }
            if (recorded) Text("Для другого вещества добавь отдельный курс. Записанные дозы останутся в истории.")
            OutlinedTextField(
                value = draft.name, onValueChange = { if (it.length <= 80) draft.name = it },
                label = { Text(if (draft.code.isEmpty()) "Название препарата" else "Название на упаковке (по желанию)") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
                isError = duplicate || (draft.errors && draft.title.isBlank())
            )
            if (draft.errors && draft.title.isBlank()) InputProblem("Укажи название препарата.")
            if (duplicate) InputProblem("На эти даты уже есть курс с таким названием. Проверь расписание или уточни название.")
            Text(
                when (draft.code) {
                    "" -> "Перенеси дозу и единицу из назначения. Для лекарств и добавок вне списка автоматического сравнения доз нет."
                    "A" -> "Укажи количество готового витамина A (ретинола) в пересчете на RAE. Бета-каротин сюда не входит."
                    "B9" -> "Укажи количество фолиевой кислоты с этикетки. Значение в DFE не подходит."
                    "Ca", "Cu", "Fe", "I", "Mg", "Se", "Zn" -> "Укажи массу самого минерала, указанную на этикетке."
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(!draft.weekly, { draft.weekly = false }, { Text("В день") })
                FilterChip(draft.weekly, { draft.weekly = true }, { Text("В неделю") })
            }
            OutlinedTextField(
                value = draft.times, onValueChange = { if (it.length <= 6) draft.times = it },
                label = { Text(if (draft.weekly) "Приемов в неделю" else "Приемов в день") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true,
                isError = draft.errors && !draft.validTimes, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()
            )
            if (draft.errors && !draft.validTimes) InputProblem("Укажи положительное целое число приемов из назначения.")
            if (draft.weekly) Text("Неделя начинается в первый день курса и длится семь дней. Следуй интервалам из назначения.")
        }
        IntakeCard("Срок курса") {
            CourseStart(draft, editable = !recorded)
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
