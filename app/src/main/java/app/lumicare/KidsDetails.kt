package app.lumicare

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

internal val kidFood = linkedMapOf("Каша" to "🥣","Фрукты" to "🍎","Суп" to "🍲",
    "Овощи" to "🥕","Омлет" to "🍳","Рис" to "🍚","Хлеб" to "🍞","Рыба" to "🐟","Макароны" to "🍝")
internal val kidDrinks = linkedMapOf("Вода" to "💧","Чай" to "🍵","Молоко" to "🥛",
    "Компот" to "🍒","Какао" to "☕","Сок" to "🍊")

@Composable
internal fun Sticker(value:String, text:String?=null) {
    Text(value, fontSize=34.sp,lineHeight=43.sp,modifier=Modifier.clearAndSetSemantics {
        if(text!=null) contentDescription=text
    })
}

@Composable
internal fun KidsDetail(
    task: KidTask, day: KidsDay, date: LocalDate, today: Boolean, close: () -> Unit, save: ((KidsDay) -> KidsDay) -> Unit
) {
    when (task) {
        KidTask.TEETH -> BrushDialog(day.brushes,close) { time -> save { it.brush(time) }; close() }
        KidTask.SLEEP -> SleepTime(day,close,save)
        KidTask.FOOD, KidTask.DRINK -> KidsMenu(task, day, close, save)
        KidTask.PLAY -> KidsGames(day, date, today, close, save)
        else -> Unit
    }
}

@Composable
private fun SleepTime(day:KidsDay, close: () -> Unit, record:((KidsDay)->KidsDay)->Unit) {
    val current=day.sleep
    val key=KidTask.SLEEP.name
    fun save(minutes:Int?) {
        record { it.slept(minutes) }
        close()
    }
    var hours by remember { mutableStateOf(current?.let { (it / 60).toString() }.orEmpty()) }
    var minutes by remember { mutableStateOf(current?.let { (it % 60).toString() }.orEmpty()) }
    val h = hours.toIntOrNull() ?: 0
    val m = minutes.toIntOrNull() ?: 0
    val valid = (hours.isNotEmpty() || minutes.isNotEmpty()) && m in 0..59 && h * 60 + m <= 1440
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Сколько длился сон?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(onClick={
                    record { it.markSleep() }
                    close()
                },color=lilac,shape=round,modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        KidPicture("SLEEP",Modifier.size(92.dp))
                        Text("Отметить сон",fontWeight=FontWeight.Bold)
                    }
                }
                Text("Время можно добавить вместе со взрослым.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(hours, { if (it.length <= 2 && it.all(Char::isDigit)) hours = it },
                        modifier = Modifier.weight(1f), label = { Text("Часы") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(minutes, { if (it.length <= 2 && it.all(Char::isDigit)) minutes = it },
                        modifier = Modifier.weight(1f), label = { Text("Минуты") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (!valid && (hours.isNotEmpty() || minutes.isNotEmpty())) Text("В сутках 24 часа. Минуты можно выбрать от 0 до 59.", style = MaterialTheme.typography.bodySmall)
                if (current != null || key in day.checked) TextButton(onClick = { save(null) }) { Text("Убрать запись") }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { save(h * 60 + m) }) { Text("Записать") } },
        dismissButton = { TextButton(onClick = close) { Text("Назад") } }
    )
}

@Composable
private fun KidsMenu(task: KidTask, day: KidsDay, close: () -> Unit, save: ((KidsDay) -> KidsDay) -> Unit) {
    val food = task == KidTask.FOOD
    val presets = if (food) kidFood else kidDrinks
    val entries = if (food) day.meals else day.drinks
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (food) "Что было на тарелке?" else "Что было в чашке?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.entries.toList().chunked(3).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (item,photo) ->
                            Surface(onClick={save {it.add(task,item)};close()},modifier=Modifier.weight(1f),
                                shape=RoundedCornerShape(15.dp),color=if(food) Color(0xFFFFF2D3) else azure) {
                                Column(Modifier.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                    Sticker(photo)
                                    Text(item,style=MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(title, { if (it.length <= 50) title = it }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(if (food) "Блюдо" else "Напиток") })
                if (entries.isNotEmpty()) Text("В дневнике", fontWeight = FontWeight.Bold)
                entries.forEachIndexed { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        presets[name]?.let { Sticker(it) }
                        Text(name, Modifier.weight(1f))
                        IconButton(onClick = { save { it.remove(task, index) } }) {
                            Icon(Icons.Rounded.Close, "Убрать запись $name")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                val item = title.trim()
                save { it.add(task, item) }
                close()
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Назад") } }
    )
}

@Composable
internal fun NewKidsTask(tasks: List<String>, close: () -> Unit, save: (String, String) -> Unit) {
    var symbol by rememberSaveable { mutableStateOf("🎨") }
    var name by rememberSaveable { mutableStateOf("") }
    val known = tasks.any { taskId(it) == taskId(kidTaskKey(name, symbol)) }
    AlertDialog(onDismissRequest = close,
        title = { Text("Мое новое дело") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Выбери картинку. Имя можно не писать.")
                GoalIconPicker(symbol) { symbol = it }
                OutlinedTextField(name, { if (it.length <= 40) name = it }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Название по желанию") },
                    supportingText = { if (known) Text("Уже есть на твоей полянке!") })
            }
        },
        confirmButton = {
            Button(enabled = !known, onClick = { save(name.trim(), symbol) }) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(4.dp))
                Text("Добавить")
            }
        },
        dismissButton = {
            TextButton(onClick = close) { Text("Назад") }
        }
    )
}
