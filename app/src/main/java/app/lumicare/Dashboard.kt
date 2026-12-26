package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.graphics.StrokeCap
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun Home(model:CareModel, j:Journal, date:LocalDate, open:(Page)->Unit, modal:(DialogId)->Unit, minute:Long, scroll:ScrollState) {
    val d = j.day(date)
    val look = j.look
    val g = j.goals
    val gentle = j.profile?.gentle == true
    val wellbeing = remember(j,date,minute) { j.mood(date) }
    Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Small(date.format(formatted))
            Heading(if (look.user.isBlank()) look.pet else "Привет, ${look.user}!")
        }
        VoiceButton(model,open,modal)
        FilledIconButton({ open(Page.CLOSET) }, Modifier.size(48.dp),
            colors=IconButtonDefaults.filledIconButtonColors(containerColor=sage, contentColor=pine)) {
            Icon(Icons.Rounded.Checkroom,"Изменить образ и имена")
        }
    }
    val mark=model.injuries.takeIf { it.visible }?.records?.get(date.toString())
    val reactions = remember(j,date,minute) { j.reactions(date) }
    var chosen by remember(j,date) { mutableStateOf<Reaction?>(null) }
    LaunchedEffect(chosen) {
        if (chosen != null) {
            kotlinx.coroutines.delay(10000)
            chosen = null
        }
    }
    val state = when {
        wellbeing == Mood.TOO_MUCH -> wellbeing
        chosen!=null -> chosen!!.mood
        mark!=null && d.symptoms.isEmpty() -> Mood.SICK
        wellbeing in listOf(Mood.SICK,Mood.HURT,Mood.SAD,Mood.DIZZY,Mood.RECOVERY,Mood.HUG,Mood.QUIET,Mood.FULL) -> wellbeing
        model.highlight != null && model.highlight in reactions -> model.highlight!!.mood
        else -> wellbeing
    }
    Meadow(d,look,state,mark,j.quit?.held(System.currentTimeMillis()))
    if (reactions.size>1 && wellbeing!=Mood.TOO_MUCH) {
        LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            items(reactions) { reaction ->
                FilterChip(selected=state==reaction.mood && (chosen==null || chosen==reaction),
                    onClick={ chosen=if(chosen==reaction) null else reaction },
                    label={Text(reaction.label)},shape=round)
            }
        }
    }
    if (j.quit!=null) QuitTile(j.quit) { modal(DialogId.QUIT) }
    val help = remember(j,date) { j.help(date) }
    if (help.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().clip(round).background(rose).clickable { model.advice=help }
            .padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.VolunteerActivism,null,tint=ochre)
            Spacer(Modifier.width(10.dp))
            Text("Как позаботиться о себе",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
            Icon(Icons.Rounded.ChevronRight,null)
        }
    }
    Row(Modifier.fillMaxWidth().clip(round).background(if(d.checkedIn) sage else Color(0xFFF4E9EF))
        .clickable { modal(DialogId.FEEL) }.padding(horizontal=16.dp,vertical=14.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Icon(Icons.Rounded.Favorite,null,tint=Color(0xFFC85B79))
        Spacer(Modifier.width(10.dp))
        Text(if (!d.checkedIn) "Как ты себя чувствуешь?" else d.feeling(),Modifier.weight(1f),fontWeight=FontWeight.Medium)
        Icon(Icons.Rounded.ChevronRight,null,tint=muted)
    }
    Section("Мой день","Изменить цели") { modal(DialogId.GOALS) }
    GoalRow("Вода и напитки",d.waterText(),Icons.Rounded.WaterDrop,sky,azure,
        (d.water / (g.glasses * GLASS_ML)).toFloat(),{modal(DialogId.WATER)},
        "Добавить стакан",{ model.today { it.drink(GLASS_ML) } },camera={open(Page.PHOTO)})
    val mealCaption = when {
        gentle && (d.ate || d.kcal > 0) -> "Еда отмечена"
        gentle -> "Без подсчета"
        d.imported != null -> "${d.kcal} ккал · Худеем вместе"
        d.kcal > 0 -> "${d.kcal} ккал" + if (d.confirmed) " · Итог дня" else ""
        else -> "Добавить еду или подключить импорт"
    }
    GoalRow("Питание",mealCaption,Icons.Rounded.Restaurant,ochre,rose,null,
        {modal(DialogId.MEAL)}, "Питание", {modal(DialogId.MEAL)},
        if (d.confirmed || (gentle && (d.ate || d.kcal>0))) Icons.Rounded.Check else if (j.linked) Icons.Rounded.Sync else Icons.Rounded.Add)
    GoalRow("Движение", if (d.rest) "День отдыха" else "${d.minutes} из ${g.minutes} мин",
        Icons.AutoMirrored.Rounded.DirectionsWalk,pine,sage, if (d.rest) 1f else d.minutes.toFloat()/g.minutes,
        {modal(DialogId.MOVE)}, "Добавить движение", {modal(DialogId.MOVE)})
    GoalRow("Шаги",d.steps?.let { "$it из ${g.steps}" } ?: if(j.stepsLinked) model.stepStatus.text else "Подключить шагомер",
        Icons.AutoMirrored.Rounded.DirectionsRun,plum,lilac,d.steps?.toFloat()?.div(g.steps),
        {modal(DialogId.STEPS)},"Открыть шаги",{modal(DialogId.STEPS)},Icons.Rounded.ChevronRight)
    Tile("Сон", if (d.sleep.isEmpty()) "Записать или найти периоды" else durationText(d.slept),
        Icons.Rounded.Bedtime,plum,lilac) {open(Page.SLEEP)}
    val scope=rememberCoroutineScope()
    val latest=j.lastBath(date)
    val bathLabel=when {
        d.washedAt!=null -> "Сегодня в ${atTime(d.washedAt)}"
        latest!=null -> "Последняя отметка · ${LocalDate.parse(latest).format(formatted)}"
        else -> "Можно отметить, когда захочется"
    }
    Tile("Душ или ванна",bathLabel,Icons.Rounded.Shower,sky,azure,
        if(d.washedAt==null) Icons.Rounded.Add else Icons.Rounded.CheckCircle) {
        model.today { it.copy(washedAt=if(it.washedAt==null) System.currentTimeMillis() else null) }
        if(d.washedAt==null) scope.launch { scroll.animateScrollTo(0) }
    }
    Tile("Чистка зубов", brushLabel(d.brushes), Icons.Rounded.Face,plum,lilac,customIcon={ KidPicture("TEETH",Modifier.size(36.dp)) }) {modal(DialogId.TEETH)}
    Tile("Уборка",d.tidiedAt?.let { "Сегодня в ${atTime(it)}" } ?: "Даже одно маленькое дело",
        Icons.Rounded.AutoAwesome,ochre,rose,
        if(d.tidiedAt==null) Icons.Rounded.Add else Icons.Rounded.CheckCircle) {
        model.today { it.copy(tidiedAt=if(it.tidiedAt==null) System.currentTimeMillis() else null) }
        if(d.tidiedAt==null) scope.launch { scroll.animateScrollTo(0) }
    }
    for (habit in g.habits) {
        val achieved = habit in d.done
        Tile(habit,null,Icons.Rounded.AutoAwesome,plum,lilac,
            if (achieved) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            customIcon={ GoalIcon(g.habitIcons[habit] ?: "🎯") }) {
            model.today { it.toggle(habit) }
        }
    }
    OutlinedButton(onClick={modal(DialogId.HABIT)}, modifier=Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Add,null,Modifier.size(20.dp)); Text(" Своя цель")
    }
    Section("Другие записи")
    Tile("Личный дневник","Написать или продиктовать",Icons.Rounded.EditNote) { modal(DialogId.NOTE) }
    if(j.quit == null) QuitTile(null) { modal(DialogId.QUIT) }
    val plans = j.plans.count { it.scheduled(date) }
    Tile("Витамины и лекарства",if(j.plans.isEmpty()) "Настроить расписание" else "Курсов на сегодня · $plans, отметок · ${d.intakes.size}",
        Icons.Rounded.Medication,plum,lilac) {open(Page.COURSES)}
    Tile("Травма и поддержка","Отметить ушиб или найти помощь", Icons.Rounded.Healing) {modal(DialogId.INJURY)}
    Tile("Алкоголь", if (d.alcohol.isEmpty()) "По названию и фото" else "Записей за день: ${d.alcohol.size}",
        Icons.Rounded.WineBar,ochre,rose) {open(Page.ALCOHOL)}
    if (j.profile==null) Tile("Моя анкета","Узнать личный ориентир по питанию",Icons.Rounded.AssignmentInd) { open(Page.PROFILE) }
}

fun Day.feeling() = if (!checkedIn) "Нет отметки" else buildList {
    spirits?.let { add("Настроение $it/5") }
    energy?.let { add("Силы $it/5") }
    symptoms.forEach { add(it.label) }
}.joinToString(" · ").ifEmpty { "Все хорошо" }
internal fun durationText(minutes:Int) = "${minutes / 60} ч ${minutes % 60} мин"
internal fun atTime(ms:Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
fun Day.waterText() = (if (foodWater>0) "≈ " else "") + "${glasses(water)} из ${goals.glasses} ст."

@Composable
private fun GoalRow(title:String,subtitle:String, icon:ImageVector,tint:Color,fill:Color,
                    progress:Float?, onOpen:()->Unit,label:String,add:()->Unit,
                    addIcon:ImageVector=Icons.Rounded.Add,camera:(()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().clip(round).background(Color.White).clickable(onClick=onOpen)
        .padding(start=13.dp,end=8.dp,top=12.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
        BadgeIcon(icon,tint,fill)
        Column(Modifier.weight(1f).padding(horizontal=11.dp)) {
            Text(title,fontWeight=FontWeight.SemiBold)
            Small(subtitle)
            if (progress != null) {
                val p by animateFloatAsState(progress.coerceIn(0f,1f), label=title)
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(progress={p},color=tint,trackColor=fill,strokeCap=StrokeCap.Round,
                    drawStopIndicator={},modifier=Modifier.fillMaxWidth().height(5.dp))
            }
        }
        if (camera!=null) IconButton(onClick=camera) { Icon(Icons.Rounded.PhotoCamera,"Напиток по фото",tint=tint) }
        FilledIconButton(onClick=add,colors=IconButtonDefaults.filledIconButtonColors(
            containerColor=fill,contentColor=tint)) { Icon(addIcon,label) }
    }
}

@Composable
internal fun History(model:CareModel,j:Journal,modal:(DialogId)->Unit) {
    Heading("Дневник")
    Tile("Новая заметка","Текст или диктовка",Icons.Rounded.EditNote,actionIcon=Icons.Rounded.Add) { modal(DialogId.NOTE) }
    var editing by remember { mutableStateOf<Pair<String,Memo>?>(null) }
    editing?.let { (key,note) -> MemoPanel(model,LocalDate.parse(key),note) { editing=null } }
    val dates = (j.days.keys+j.notes.keys).sortedDescending()
    var limit by rememberSaveable { mutableIntStateOf(14) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    if (dates.isEmpty()) {
        Tile("Пока нет записей","Отметь самочувствие или добавь стакан воды на экране «Сегодня».",Icons.AutoMirrored.Rounded.MenuBook) {
            model.advice=listOf("Здесь будут сохраняться твои отметки по дням.")
        }
    }
    dates.take(limit).forEach { key ->
        val d = j.days[key] ?: Day(j.goals)
        Surface(Modifier.fillMaxWidth(),shape=round) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(LocalDate.parse(key).format(DateTimeFormatter.ofPattern("d MMMM yyyy",Locale.forLanguageTag("ru"))),
                        Modifier.weight(1f),fontWeight=FontWeight.Bold)
                    IconButton({delete=key}) { Icon(Icons.Rounded.DeleteOutline,"Удалить за $key",tint=muted) }
                }
                j.notes[key].orEmpty().asReversed().forEach { note ->
                    Surface(onClick={editing=key to note},color=paper,shape=round,modifier=Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Small(atTime(note.time),Modifier.weight(1f))
                                Icon(Icons.Rounded.Edit,"Изменить заметку",Modifier.size(20.dp),tint=pine)
                            }
                            Text(note.text)
                        }
                    }
                }
                if (key !in j.days) return@Column
                d.steps?.let { Small("Шаги · $it из ${d.goals.steps}") }
                Small("Вода и напитки · ${d.waterText()}")
                Small(if (d.rest) "Отдых" else "Движение · ${d.minutes} мин")
                if (d.sleep.isNotEmpty()) Small("Сон · ${durationText(d.slept)}")
                if(d.brushes.isNotEmpty()) Small("Чистка зубов · ${brushLabel(d.brushes)}")
                d.washedAt?.let { Small("Душ или ванна · ${atTime(it)}") }
                d.tidiedAt?.let { Small("Уборка · ${atTime(it)}") }
                if (j.profile?.gentle!=true && (d.kcal>0 || d.confirmed))
                    Small("Питание · ${d.kcal} ккал" + if (d.confirmed) " · Итог дня" else " · Записи")
                if (j.profile?.gentle==true && (d.kcal>0 || d.ate)) Small("Еда отмечена")
                if (d.checkedIn) Small(d.feeling())
                if (d.done.isNotEmpty()) Small(d.done.joinToString(" · "))
                d.intakes.forEach { Small("${it.time} · ${it.plan.name} · ${it.doseLabel}") }
                d.alcohol.forEach { Small("${it.name} · ${it.ml} мл") }
            }
        }
    }
    if (dates.size > limit) TextButton({limit+=14}) { Text("Еще дни") }
    delete?.let { key ->
        Popup("Удалить записи дня?",{delete=null}) {
            Text("Записи и заметки за $key будут удалены с телефона. Данные, включенные в синхронизацию, удалятся и на других устройствах. Импорт за сегодня может появиться снова.")
            Primary("Удалить") { model.save { it.copy(days=it.days-key, notes=it.notes-key) }; delete=null }
        }
    }
}

@Composable
internal fun Options(model:CareModel,j:Journal,open:(Page)->Unit,modal:(DialogId)->Unit,enterKids:()->Unit) {
    Heading("Настройки")
    AccessPanel()
    Tile("Детский режим","Свой дневник и игры без уведомлений",Icons.Rounded.ChildCare,ochre,rose, onClick=enterKids)
    Tile("Питомец и имена",j.look.pet,Icons.Rounded.Checkroom,plum,lilac) {open(Page.CLOSET)}
    val p=j.profile
    Tile("Моя анкета",p?.let { if(it.gentle) "Бережный режим" else it.aim.label } ?: "Цели, питание и образ жизни", Icons.Rounded.Person) { open(Page.PROFILE) }
    if (p!=null) Tile("Подсказки по анкете",p.maintenance?.let { "Поддержание веса · около $it ккал" },Icons.Rounded.FavoriteBorder,ochre,rose) {
        model.advice=p.notes
    }
    Tile("Цели на день","Вода, движение, привычки",Icons.Rounded.Flag) { modal(DialogId.GOALS) }
    Tile("Шаги",model.stepStatus.text,Icons.AutoMirrored.Rounded.DirectionsRun) {modal(DialogId.STEPS)}
    Tile("Худеем вместе",model.sync.text,Icons.Rounded.Sync,plum,lilac) {modal(DialogId.CONNECTION)}
    ReminderPanel()
    LightingPanel()
    CloudPanel()
    Tile("Как это работает","Расчеты, источники и личные данные",Icons.Rounded.Info) {modal(DialogId.ABOUT)}
    TextButton(onClick={modal(DialogId.CLEAR)}) { Text("Удалить данные с телефона",color=ochre) }
}
