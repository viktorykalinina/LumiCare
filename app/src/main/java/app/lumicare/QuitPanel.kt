package app.lumicare

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SmokeFree
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val quitFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm:ss")
private fun dateTime(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms),ZoneId.systemDefault())

@Composable
private fun clockSince(plan:Quit): String {
    var tick by remember(plan) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(plan) {
        while (true) {
            tick=System.currentTimeMillis()
            delay(1000L - (tick - plan.since).coerceAtLeast(0) % 1000L)
        }
    }
    return plan.elapsed(tick)
}

@Composable
internal fun QuitTile(plan:Quit?, open:()->Unit) {
    val title = when {
        plan==null -> "Бросить курить"
        plan.regular -> "После последней отметки"
        else -> "Без сигарет и вейпа"
    }
    Tile(title,if(plan==null) "Сигареты или вейп" else clockSince(plan),Icons.Rounded.SmokeFree,pine,sage,onClick=open)
}

@Composable
internal fun QuitPanel(model:CareModel, plan: Quit?, close:()->Unit) {
    val context = LocalContext.current
    var kind by remember(plan) { mutableStateOf(plan?.latestKind ?: Use.CIGARETTE) }
    var regular by remember(plan) { mutableStateOf(plan?.regular == true) }
    var start by remember(plan) { mutableStateOf(plan?.since?.let(::dateTime)) }
    var editing by remember(plan) { mutableStateOf(plan == null) }
    var confirm by remember { mutableStateOf(false) }
    fun save(next:Quit?) {
        model.save { it.copy(quit=next) }
        close()
    }
    Popup("Без сигарет и вейпа",close) {
        if (editing) {
            Small("Что ты хочешь оставить в прошлом?")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Use.entries.forEach { item ->
                    FilterChip(selected=kind==item,onClick={kind=item},label={Text(item.title)})
                }
            }
            val current = start ?: LocalDateTime.now()
            Text("Последнее использование",fontWeight=FontWeight.Bold)
            Text(start?.format(quitFormat) ?: "С момента старта")
            Row {
                TextButton({
                    val picker=DatePickerDialog(context,{_,year,month,day ->
                        start=LocalDateTime.of(java.time.LocalDate.of(year,month+1,day),current.toLocalTime())
                    },current.year,current.monthValue-1,current.dayOfMonth)
                    picker.datePicker.maxDate=System.currentTimeMillis()
                    picker.show()
                }) { Text("Дата") }
                TextButton({
                    TimePickerDialog(context,{_,hour,minute ->
                        start=current.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                    },current.hour,current.minute,true).show()
                }) { Text("Время") }
                TextButton({start=null}) { Text("Сейчас") }
            }
            Check("Пока курю регулярно",regular) { regular=!regular }
            Small("При регулярном курении у питомца будет сигарета или вейп. Когда захочешь начать перерыв, выбери «Я больше не курю».")
            val at=start?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
            val valid = at == null || at <= System.currentTimeMillis()
            if (!valid) Small("Выбери время в прошлом.")
            if(plan!=null && plan.events.isNotEmpty()) Small("Новая точка отсчета заменит историю этого счетчика.")
            Primary(if(plan==null) "Начать отсчет" else "Начать новый отсчет",valid) {
                save(Quit(kind,at ?: System.currentTimeMillis(),regular))
            }
        } else if (plan!=null) {
            Small(if(plan.regular) "С последней отметки" else "Время без курения")
            Text(clockSince(plan),style=MaterialTheme.typography.headlineMedium,color=pine,fontWeight=FontWeight.Bold)
            Text(plan.latestKind.title+" · "+dateTime(plan.since).format(quitFormat))
            if(plan.regular) Primary("Я больше не курю") { save(plan.copy(regular=false)) }
            else TextButton({save(plan.copy(regular=true))}) { Text("Снова курю регулярно") }
            HorizontalDivider()
            Text("Отметить сейчас",fontWeight=FontWeight.Bold)
            Small("Отсчет начнется заново. Предыдущие усилия по-прежнему важны.")
            Use.entries.forEach { item ->
                OutlinedButton({save(plan.record(item,System.currentTimeMillis()))}, Modifier.fillMaxWidth(),
                    enabled=plan.since<=System.currentTimeMillis()) { Text(if(item==Use.VAPE) "Использован вейп" else "Выкурена сигарета") }
            }
            if(plan.events.isNotEmpty()) {
                TextButton({save(plan.undo())}) { Text("Отменить последнюю отметку") }
                plan.events.takeLast(5).asReversed().forEach { Small(it.kind.title+" · "+dateTime(it.time).format(quitFormat)) }
            }
            TextButton({editing=true}) { Text("Изменить начало отсчета") }
            if(confirm) {
                Text("Убрать цель и все отметки курения с телефона?")
                TextButton({save(null)}) { Text("Да, удалить") }
            } else TextButton({confirm=true}) { Text("Убрать цель") }
        }
        Small("Счетчик хранится только на телефоне. В детском режиме он скрыт.")
    }
}
