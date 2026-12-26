package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.health.connect.client.PermissionController

@Composable
fun Popup(title:String, close:()->Unit, content:@Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(16.dp).widthIn(max=480.dp).fillMaxWidth(), shape=RoundedCornerShape(28.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Heading(title,Modifier.weight(1f))
                    IconButton(onClick=close) { Icon(Icons.Rounded.Close,"Закрыть") }
                }
                content()
            }
        }
    }
}

@Composable
private fun NumberField(label:String,value:String,maxLength:Int,modifier:Modifier=Modifier,change:(String)->Unit) {
    OutlinedTextField(value,{ input -> if(input.length<=maxLength && input.all { it in '0'..'9' }) change(input) },
        modifier.fillMaxWidth(),label={Text(label)},singleLine=true,shape=RoundedCornerShape(16.dp),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}

@Composable
internal fun Check(text:String,on:Boolean,press:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(round).background(if(on) sage else paper)
        .toggleable(on,role=Role.Checkbox,onValueChange={press()}).heightIn(min=50.dp).padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
        Checkbox(on,null,Modifier.padding(4.dp))
        Spacer(Modifier.width(8.dp)); Text(text)
    }
}

@Composable
internal fun Editor(id:DialogId,model:CareModel,j:Journal,d:Day,open:(Page)->Unit,
                    modal:(DialogId)->Unit,close:()->Unit) {
    val date=model.date
    val context=LocalContext.current
    val g=j.goals
    val gentle=j.profile?.gentle==true
    var value by rememberSaveable(id){mutableStateOf("")}
    fun changeGoals(edit:(Goals)->Goals) {
        model.save { it.configure(date,edit(it.goals)) }
        close()
    }
    when(id) {
        DialogId.STEPS -> StepsPanel(model,j,close)
        DialogId.QUIT -> QuitPanel(model,j.quit,close)
        DialogId.NOTE -> MemoPanel(model,date,close=close)
        DialogId.TEETH -> BrushDialog(d.brushes,close) { time -> model.today { it.brush(time) } }
        DialogId.INJURY -> InjuryPanel(model,close)
        DialogId.FEEL -> Popup("Самочувствие",close) {
            var selected by remember(d.symptoms){mutableStateOf(d.symptoms)}
            var spirits by remember(d.spirits) { mutableStateOf(d.spirits) }
            var energy by remember(d.energy) { mutableStateOf(d.energy) }
            RatingRow("Настроение",spirits, listOf("Очень тяжело","Грустно","Ровно","Хорошо","Отлично")) { spirits=it }
            RatingRow("Уровень сил",energy,listOf("Совсем нет сил","Мало сил","Есть силы","Бодро","Много энергии")) { energy=it }
            Small("Можно оценить что-то одно. Повторное нажатие снимает оценку.")
            Check("Без дополнительных жалоб",selected.isEmpty()){selected=emptySet()}
            Symptom.entries.forEach { option ->
                Check(option.label, option in selected) {
                    selected=if(option in selected) selected-option else selected+option
                }
            }
            TextButton({modal(DialogId.INJURY)}) {Text("Травма или нужна помощь")}
            Primary("Сохранить") {
                if(d.checkedIn && selected==d.symptoms && d.spirits==spirits && d.energy==energy) model.advice=d.copy(confirmed=false).guidance
                else model.today(showHelp=true) { it.copy(checkedIn=true,symptoms=selected,spirits=spirits,energy=energy) }
                close()
            }
        }
        DialogId.WATER -> Popup("Вода и напитки",close) {
            Text(d.waterText(),style=MaterialTheme.typography.titleMedium)
            Small("Вода, чай, кофе и другие безалкогольные напитки учитываются стаканами. Один стакан здесь равен четверти литра.")
            if(g.estimateFood) Small("Напитки · ${glasses(d.drinks.sum().toDouble())} ст.\nИз еды · примерно ${glasses(d.foodWater)} ст.\nПо калориям нельзя точно узнать, сколько воды в еде.")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                for ((label,ml) in listOf("½" to 125,"1" to 250,"2" to 500)) {
                    Button({model.today {it.drink(ml)};close()}, Modifier.weight(1f)) {Text("+ $label")}
                }
            }
            Primary("Оценить по фото") {open(Page.PHOTO)}
            if(d.drinks.isNotEmpty()) TextButton({model.today{ it.copy(drinks=it.drinks.dropLast(1)) }}) {
                Text("Убрать последний напиток")
            }
        }
        DialogId.MEAL -> Popup("Питание",close) {
            if (gentle) {
                Text("Бережный режим")
                Small("Люми рядом и в дни, когда нет сил считать. Вода из еды учитывается по доступным записям питания.")
                Primary(if (d.ate) "Снять отметку" else "Отметить еду без цифр") {
                    model.today { it.copy(ate=!it.ate) }; close()
                }
                TextButton({open(Page.PROFILE)}) {Text("Моя анкета")}
            } else {
                Text("Сегодня · ${d.kcal} ккал",fontWeight=FontWeight.SemiBold)
                if(d.goals.low!=null) Small("Игровой диапазон ${d.goals.rangeText}. Сравнение только по итогам дня.")
                else if(j.profile==null) TextButton({open(Page.PROFILE)}) {Text("Рассчитать ориентир по анкете")}
                else TextButton({model.advice=j.profile.notes;close()}) {Text("Что учтено в анкете")}
                if (d.imported!=null) {
                    Small("Взят итог «Худеем вместе». Ручные записи и алкоголь повторно не прибавляются. Включи напитки в дневник источника.")
                    if(j.linked) OutlinedButton({model.refresh()}) {Text("Обновить итог")}
                    else TextButton({model.today {it.withImport(null)}}) {Text("Вернуться к ручным записям")}
                } else {
                    NumberField("Добавить ккал",value,5){value=it}
                    val amount=value.toIntOrNull() ?: 0
                    Primary("Добавить еду",amount>0) { model.today { it.addMeal(amount) };close() }
                    if(d.meals.isNotEmpty()) TextButton({
                        model.today {it.copy(meals=it.meals.dropLast(1),confirmed=false)}
                    }) {Text("Убрать последние ${d.meals.last()} ккал")}
                }
                if (d.foodWater>0) Small("Вода из еды учтена автоматически · около ${glasses(d.foodWater)} ст.")
                if (d.kcal>0 && d.goals.low!=null) {
                    Primary(if(d.confirmed) "Снова открыть день" else "Все за день записано",value.isEmpty()) {
                        model.today(showHelp=!d.confirmed) { it.copy(confirmed=!d.confirmed) };close()
                    }
                }
            }
            HorizontalDivider()
            TextButton({modal(DialogId.CONNECTION)}) {Text(if(j.linked) "Худеем вместе · ${model.sync.text}" else "Подключить «Худеем вместе»")}
        }
        DialogId.MOVE -> Popup("Движение",close) {
            Small("Любое движение в удобном темпе. Отдых тоже важен.")
            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                for (amount in listOf(10,20,30)) {
                    OutlinedButton({model.today {it.exercise(amount)};close()},Modifier.weight(1f),
                        enabled=d.minutes+amount<=1440,contentPadding=PaddingValues(6.dp)) {Text("+ $amount")}
                }
            }
            NumberField("Минуты",value,4){value=it}
            val minutes=value.toIntOrNull() ?: 0
            Primary("Добавить минуты",minutes in 1..(1440-d.minutes)) {
                model.today { it.exercise(minutes) };close()
            }
            TextButton({model.today{it.copy(rest=!it.rest)};close()}) {Text(if(d.rest) "Снять отметку отдыха" else "Сегодня отдыхаю")}
            if (d.workouts.isNotEmpty()) TextButton({model.today {it.copy(workouts=it.workouts.dropLast(1))}}) {
                Text("Убрать последние ${d.workouts.last()} мин")
            }
        }
        DialogId.HABIT -> Popup("Своя цель",close) {
            OutlinedTextField(value,{if(it.length<=40)value=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Название")})
            var icon by rememberSaveable { mutableStateOf("🎯") }
            GoalIconPicker(icon) { icon=it }
            val name=value.trim()
            Primary("Добавить", name.isNotBlank() && g.habits.none{it.equals(name,true)}) {
                changeGoals {it.copy(habits=(it.habits+name).distinct(),habitIcons=it.habitIcons+(name to icon))}
            }
        }
        DialogId.GOALS -> Popup("Цели на день",close) {
            var water by rememberSaveable{ mutableStateOf(g.glasses.toString()) }
            var move by rememberSaveable{ mutableStateOf(g.minutes.toString()) }
            var food by rememberSaveable{ mutableStateOf(g.estimateFood) }
            var habits by remember{ mutableStateOf(g.habits) }
            var pictures by remember { mutableStateOf(g.habitIcons) }
            var editing by remember { mutableStateOf<String?>(null) }
            Small("Выбери удобный ритм. Стартовые значения служат для игры и не являются медицинскими нормами.")
            NumberField("Вода, стаканы",water,2){water=it}
            Check("Примерно учитывать воду из еды",food){food=!food}
            NumberField("Движение, минуты",move,4){move=it}
            for (habit in habits) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    IconButton({ editing=if(editing==habit) null else habit }) {
                        GoalIcon(pictures[habit] ?: "🎯")
                    }
                    TextButton({editing=habit},Modifier.weight(1f)) { Text(habit) }
                    IconButton({habits=habits-habit}) {Icon(Icons.Rounded.RemoveCircleOutline,"Убрать $habit")}
                }
                if (editing==habit) GoalIconPicker(pictures[habit] ?: "🎯") {
                    pictures=pictures+(habit to it)
                    editing=null
                }
            }
            val cups=water.toIntOrNull() ?: 0
            val minutes=move.toIntOrNull() ?: 0
            if(cups !in 1..30 || minutes !in 1..1440) Small("От 1 до 30 стаканов и от 1 до 1440 минут.")
            Primary("Сохранить",cups in 1..30 && minutes in 1..1440) {
                changeGoals {it.copy(glasses=cups,minutes=minutes,estimateFood=food,habits=habits,habitIcons=pictures.filterKeys { key -> key in habits })}
            }
        }
        DialogId.CONNECTION -> Connection(model,j,close)
        DialogId.ABOUT -> Popup("О LumiCare",close) { Privacy() }
        DialogId.CLEAR -> Popup("Очистить устройство?",close) {
            Text("Это удалит местную анкету, журнал, планы, настройки и разрешения приложения на этом устройстве. Копии на Google Диске останутся. Действие нельзя отменить.")
            Primary("Удалить локальные данные") {
                context.getSystemService(android.app.ActivityManager::class.java).clearApplicationUserData()
            }
        }
    }
}

@Composable
private fun Connection(model:CareModel,j:Journal,close:()->Unit) {
    val context = LocalContext.current
    var report by remember { mutableStateOf(false) }
    if (report) {
        ReportPanel(model,j) { report=false;close() }
        return
    }
    val launcher=rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if(granted.containsAll(HvNutrition.permissions)) {
            if(j.linked) model.refresh() else model.save {it.copy(linked=true)}
        } else model.status(Sync.DENIED)
    }
    fun launch(intent:Intent?) {
        try { if(intent==null) error("no activity");context.startActivity(intent) }
        catch (_:Exception) { model.advice=listOf("Не удалось открыть приложение. Проверь установку и разрешения.") }
    }
    Popup("Худеем вместе",close) {
        NutritionSourceHint()
        Small("Если «Худеем вместе» поддерживает запись питания в Health Connect, включи ее там. Затем разреши чтение здесь. Загружается сумма съеденных калорий за сегодня.")
        Small("При возврате дневной итог заменяет ручной подсчет. Если новых данных нет, прежний итог сохранится. Норму определяет только анкета LumiCare.")
        Text(model.sync.text,color=pine,fontWeight=FontWeight.Medium)
        if (model.sync==Sync.MISSING && android.os.Build.VERSION.SDK_INT<34) {
            TextButton({launch(Intent(Intent.ACTION_VIEW,"https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri()))}) {Text("Открыть Health Connect в Google Play")}
        }
        Primary(if (j.linked && model.sync!=Sync.DENIED) "Обновить" else "Разрешить чтение питания",model.sync!=Sync.BUSY) {
            try {
                if(!HvNutrition.available(context)) model.status(Sync.MISSING)
                else if (j.linked && model.sync!=Sync.DENIED) model.refresh()
                else launcher.launch(HvNutrition.permissions)
            } catch (_:Exception) {model.status(Sync.MISSING)}
        }
        if (j.profile?.gentle != true) {
            OutlinedButton({report=true},Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text("Перенести из скриншота или отчета") }
        }
        TextButton({launch(context.packageManager.getLaunchIntentForPackage(HvNutrition.PACKAGE_NAME))}) {Text("Открыть «Худеем вместе»")}
        if(HvNutrition.available(context)) TextButton({
            launch(Intent(androidx.health.connect.client.HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
        }) { Text("Настройки Health Connect") }
        if(j.linked) TextButton({model.disconnect();close()}) {Text("Отключить импорт")}
    }
}

@Composable
fun Privacy() {
    Text("Дневник и доступ")
    Small("Данные шифруются на устройстве. Health Connect с отдельного согласия позволяет читать питание из «Худеем вместе», шаги и сон. Шаги, личные заметки и история курения остаются на устройстве. Статистика использования нужна для подбора пауз экрана. В дневник попадают подтвержденные интервалы сна. Его можно отозвать в настройках Android. Отключение импорта сохраняет прошлые дни.")
    Small("Голосовые команды распознаются на устройстве. Снимки обрабатываются локально. Снимок камеры удаляется после обработки, исходник в галерее остается. Место для освещения, отметки травм и детский дневник хранятся только на этом устройстве.")
    Small("Поиск по твоему запросу обращается к NIH, openFDA или Open Food Facts. При подключении Google Диска дневник, анкета и итоги питания сохраняются в папке приложения без дополнительного сквозного шифрования. Синхронизацию можно отключить. Местные данные стираются отдельно.")
    Text("Как считаем")
    Small("Оценка поддержания веса по DRI Health Canada доступна с 20 лет. Запас 15% в обе стороны выбран для игры. Один день вне этого диапазона не говорит о болезни.")
    Small("Оценка воды из еды основана на средних значениях семидневного дневника 178 взрослых. Это около 1,2 стакана на 1000 ккал. Состав отдельных блюд может сильно отличаться. Вода из еды и напитков учитывается вместе, алкоголь исключен.")
    Small("Фото дает грубую оценку по форме сосуда и ширине ладони. Движения Люми и его самочувствие условны. Приложение не определяет степень опьянения и не назначает лечение.")
    Text("Источники")
    val context=LocalContext.current
    for ((label,url) in listOf(
        "EFSA · Вода" to "https://www.efsa.europa.eu/en/efsajournal/pub/1459",
        "Nutrients · Вода из еды" to "https://www.mdpi.com/2072-6643/8/9/559",
        "Health Canada · Энергия" to "https://www.canada.ca/en/health-canada/services/food-nutrition/healthy-eating/dietary-reference-intakes/tables/equations-estimate-energy-requirement.html",
        "NHS · Менструальная боль" to "https://www.nhs.uk/symptoms/period-pain/",
        "NICE · Пищевое поведение" to "https://www.nice.org.uk/guidance/ng69/chapter/recommendations",
        "NIH · Беременность" to "https://ods.od.nih.gov/factsheets/Pregnancy-HealthProfessional/",
        "NIAAA · Похмелье" to "https://www.niaaa.nih.gov/publications/brochures-and-fact-sheets/hangovers"
    )) TextButton({runCatching {context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri()))}}) {Text(label)}
}
