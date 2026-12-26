package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

private val profileGreen = Color(0xFF246955)
private val ink = Color(0xFF193F35)
private val mint = Color(0xFFE0F2E7)
private val profilePaper = Color(0xFFF8F8F0)
private val stepTitles = listOf("Немного о тебе", "Твои цели", "Ритм жизни", "Еда и самочувствие")

// Чувствительные ответы при повороте остаются в памяти, в Bundle их не записываем.
internal class ProfileSession : ViewModel() {
    var draft: ProfileDraft? = null
}

private fun Double?.asInput() = this?.toString()?.removeSuffix(".0")?.replace('.', ',').orEmpty()
private fun String.asWeight() = replace(',', '.').toDoubleOrNull()?.takeIf {
    it in 10.0..700.0 && all { c -> c.isDigit() || c == ',' || c == '.' }
}

internal class ProfileDraft(val initial: Profile?) {
    var step by mutableIntStateOf(0)
    var showErrors by mutableStateOf(false)
    var started = false
    var age by mutableStateOf(initial?.age?.toString().orEmpty())
    var sex by mutableStateOf(initial?.sex ?: Sex.UNSPECIFIED)
    var height by mutableStateOf(initial?.height?.toString().orEmpty())
    var weight by mutableStateOf(initial?.weight.asInput())
    var desired by mutableStateOf(initial?.desired.asInput())
    var aim by mutableStateOf(initial?.aim ?: Aim.WELLBEING)
    var health by mutableStateOf(initial?.healthGoal.orEmpty())
    var activity by mutableStateOf(initial?.activityGoal.orEmpty())
    var lifestyle by mutableStateOf(initial?.lifestyle)
    var workouts by mutableStateOf(initial?.workouts?.toString().orEmpty())
    var walks by mutableStateOf(initial?.walks?.toString().orEmpty())
    var job by mutableStateOf(initial?.job.orEmpty())
    var diet by mutableStateOf(initial?.diet.orEmpty())
    var pregnant by mutableStateOf(initial?.pregnant == true)
    var nursing by mutableStateOf(initial?.nursing == true)
    var competing by mutableStateOf(initial?.competing == true)
    var model by mutableStateOf(initial?.model == true)
    var worried by mutableStateOf(initial?.worried == true)
    var hideNumbers by mutableStateOf(initial?.hideNumbers == true)
    var vegan by mutableStateOf(initial?.vegan == true)

    val adult get() = (age.toIntOrNull() ?: 0) >= 20
    val ageValid get() = (age.toIntOrNull() ?: -1) in 1..120
    val heightValid get() = (height.toIntOrNull() ?: -1) in 50..260
    val desiredValid get() = !adult || desired.isBlank() || desired.asWeight() != null
    val workoutsValid get() = (workouts.toIntOrNull() ?: -1) in 0..50
    val walksValid get() = (walks.toIntOrNull() ?: -1) in 0..1440

    fun valid(page: Int) = when (page) {
        0 -> ageValid && heightValid && weight.asWeight() != null
        1 -> desiredValid
        2 -> lifestyle != null && workoutsValid && walksValid
        else -> true
    }

    fun result() = Profile(
        age = age.toInt(), sex = sex, height = height.toInt(), weight = requireNotNull(weight.asWeight()),
        desired = if (adult) desired.asWeight() else null, aim = aim,
        healthGoal = health.trim(), activityGoal = activity.trim(), lifestyle = requireNotNull(lifestyle),
        workouts = workouts.toInt(), walks = walks.toInt(), job = job.trim(), diet = diet.trim(),
        pregnant = pregnant, nursing = nursing, competing = competing, model = model,
        worried = worried, hideNumbers = hideNumbers, vegan = vegan
    )
}

@Composable
fun ProfileScreen(initial: Profile?, onSave: (Profile) -> Unit, onClose: () -> Unit) {
    val session: ProfileSession = viewModel()
    val draft = remember(initial) {
        session.draft?.takeIf { it.initial == initial } ?: ProfileDraft(initial).also { session.draft = it }
    }
    val focus = LocalFocusManager.current
    var confirm by remember { mutableStateOf(false) }
    fun close() {
        focus.clearFocus()
        session.draft = null
        onClose()
    }
    fun leave() {
        focus.clearFocus()
        if (!draft.started && initial == null && draft.age.isBlank() && draft.height.isBlank() &&
            draft.weight.isBlank() && draft.sex == Sex.UNSPECIFIED
        ) close() else confirm = true
    }
    fun back() {
        focus.clearFocus()
        draft.showErrors = false
        if (draft.step > 0) draft.step-- else leave()
    }
    BackHandler(onBack = ::back)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Закрыть анкету?") },
        text = { Text("Несохраненные ответы пропадут.") },
        confirmButton = { TextButton(onClick = ::close) { Text("Закрыть") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Продолжить") } }
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(profilePaper).safeDrawingPadding().imePadding()) {
        val page = draft.step
        key(page) {
            val scroll = rememberScrollState()
            val scope = rememberCoroutineScope()
            Column(
                Modifier.align(Alignment.TopCenter).widthIn(max = 560.dp).fillMaxWidth()
                    .verticalScroll(scroll).heightIn(min = maxHeight).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Анкета  ·  Шаг ${page + 1} из ${stepTitles.size}", Modifier.weight(1f),
                            color = profileGreen, style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = ::leave) { Icon(Icons.Rounded.Close, "Закрыть анкету", tint = ink) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(stepTitles.size) {
                            Spacer(Modifier.weight(1f).height(5.dp)
                                .background(if (it <= page) profileGreen else Color(0xFFDCE7DF), CircleShape))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val icon = when (page) {
                            0 -> Icons.Rounded.Person
                            1 -> Icons.Rounded.Flag
                            2 -> Icons.AutoMirrored.Rounded.DirectionsWalk
                            else -> Icons.Rounded.Favorite
                        }
                        Icon(icon, null, Modifier.background(mint, CircleShape).padding(10.dp), tint = profileGreen)
                        Text(stepTitles[page], Modifier.semantics { heading() }, color = ink,
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    when (page) {
                        0 -> AboutYou(draft)
                        1 -> PersonalAims(draft)
                        2 -> Routine(draft)
                        else -> FoodAndCare(draft)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (page > 0) TextButton(onClick = ::back) { Text("Назад") }
                    Button(
                        onClick = {
                            focus.clearFocus()
                            if (!draft.valid(page)) {
                                draft.showErrors = true
                                val atEnd = page == 1 || (page == 2 && draft.lifestyle != null)
                                scope.launch { scroll.animateScrollTo(if (atEnd) scroll.maxValue else 0) }
                            } else if (page == stepTitles.lastIndex) {
                                val result = draft.result()
                                session.draft = null
                                onSave(result)
                            } else {
                                draft.started = true
                                if (page == 0 && !draft.adult) {
                                    draft.desired = ""
                                    if (draft.aim != Aim.MAINTAIN) draft.aim = Aim.WELLBEING
                                }
                                draft.showErrors = false
                                draft.step = page + 1
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = profileGreen)
                    ) { Text(if (page == stepTitles.lastIndex) "Сохранить анкету" else "Дальше") }
                }
            }
        }
    }
}

@Composable
private fun AboutYou(d: ProfileDraft) {
    Text("Для оценки потребности в калориях Люми использует твои ответы. Из других приложений можно взять только сумму калорий за день.",
        color = ink)
    ProfileCard("Основные данные") {
        ProfileField("Возраст, лет", d.age, KeyboardType.Number, d.showErrors && !d.ageValid, "Укажи возраст от 1 до 120 лет") { d.age = it }
        ProfileField("Рост, см", d.height, KeyboardType.Number, d.showErrors && !d.heightValid, "Укажи рост от 50 до 260 см") { d.height = it }
        ProfileField("Текущий вес, кг", d.weight, KeyboardType.Decimal, d.showErrors && d.weight.asWeight() == null,
            "Проверь вес в килограммах (от 10 до 700)") { d.weight = it }
    }
    ProfileCard("Пол для расчета") {
        Choices(Sex.entries, d.sex, { it.label }) { d.sex = it }
        if (d.sex == Sex.UNSPECIFIED) {
            Text("Без этого ответа Люми пропустит расчет калорий.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PersonalAims(d: ProfileDraft) {
    ProfileCard("Что сейчас важно?") {
        val aims = if (d.adult) Aim.entries else listOf(Aim.WELLBEING, Aim.MAINTAIN)
        Choices(aims, d.aim, { it.label }) { d.aim = it }
        if (d.adult) {
            ProfileField("Желаемый вес, кг (по желанию)", d.desired, KeyboardType.Decimal,
                d.showErrors && !d.desiredValid, "Проверь вес в килограммах или оставь поле пустым") { d.desired = it }
        } else {
            Text("До 20 лет Люми не задает цель по весу. Питание можно обсудить с врачом, которому ты доверяешь.")
        }
    }
    ProfileCard("По желанию") {
        ProfileField("Цель для здоровья", d.health) { d.health = it }
        ProfileField("Цель для движения", d.activity) { d.activity = it }
    }
}

@Composable
private fun Routine(d: ProfileDraft) {
    ProfileCard("Твоя обычная неделя") {
        Text("Учитывай все движение за день, включая работу, прогулки и тренировки.")
        Choices(Lifestyle.entries, d.lifestyle, { it.label }, { it.hint }) { d.lifestyle = it }
        if (d.showErrors && d.lifestyle == null) {
            Text("Выбери самый близкий вариант", color = MaterialTheme.colorScheme.error)
        }
    }
    ProfileCard("Сколько ты двигаешься?") {
        Text("Подойдет примерная оценка. Если тренировок или прогулок нет, укажи 0.")
        ProfileField("Тренировок в неделю", d.workouts, KeyboardType.Number,
            d.showErrors && !d.workoutsValid, "Укажи целое число от 0 до 50") { d.workouts = it }
        ProfileField("Минут ходьбы в день", d.walks, KeyboardType.Number,
            d.showErrors && !d.walksValid, "Укажи целое число от 0 до 1440") { d.walks = it }
        ProfileField("Род занятий (по желанию)", d.job) { d.job = it }
    }
}

@Composable
private fun FoodAndCare(d: ProfileDraft) {
    Text("Отметь только то, чем хочется поделиться. Любой пункт можно пропустить.", color = ink)
    ProfileCard("Питание") {
        ProfileField("Что ты обычно ешь?", d.diet) { d.diet = it }
        CheckLine("Веганский рацион", d.vegan) { d.vegan = it }
    }
    ProfileCard("Что важно учесть") {
        CheckLine("Беременность", d.pregnant) { d.pregnant = it }
        CheckLine("Грудное вскармливание", d.nursing) { d.nursing = it }
        CheckLine("Соревнования по бодибилдингу", d.competing) { d.competing = it }
        CheckLine("Модельные показы", d.model) { d.model = it }
    }
    ProfileCard("Поддержка") {
        CheckLine("Еда вызывает тревогу, бывает трудно есть достаточно или остановиться", d.worried) { d.worried = it }
        CheckLine("Мне спокойнее без подсчета калорий", d.hideNumbers) { d.hideNumbers = it }
    }
}

@Composable
private fun ProfileCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Color.White, contentColor = ink) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun ProfileField(
    title: String, value: String, type: KeyboardType = KeyboardType.Text,
    invalid: Boolean = false, message: String = "", onChange: (String) -> Unit
) {
    val text = type == KeyboardType.Text
    val limit = if (text) 120 else 16
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= limit) onChange(it) },
        label = { Text(title) }, modifier = Modifier.fillMaxWidth(),
        singleLine = !text, maxLines = if (text) 4 else 1, shape = RoundedCornerShape(15.dp),
        keyboardOptions = KeyboardOptions(keyboardType = type),
        isError = invalid,
        supportingText = when {
            invalid -> ({ Text(message) })
            text && value.length > 80 -> ({ Text("${value.length} / 120") })
            else -> null
        }
    )
}

@Composable
private fun <T> Choices(
    values: List<T>, selected: T?, label: (T) -> String, hint: ((T) -> String)? = null,
    onSelect: (T) -> Unit
) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        values.forEach { item ->
            val active = selected == item
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .background(if (active) mint else Color.Transparent, RoundedCornerShape(15.dp))
                    .selectable(selected = active, role = Role.RadioButton) { onSelect(item) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RadioButton(selected = active, onClick = null)
                Column(Modifier.weight(1f)) {
                    Text(label(item), fontWeight = FontWeight.Medium)
                    if (hint != null) Text(hint(item), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun CheckLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(title)
    }
}
