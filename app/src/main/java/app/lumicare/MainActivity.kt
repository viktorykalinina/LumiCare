package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

val pine = Color(0xFF246955)
val forest = Color(0xFF203E36)
val muted = Color(0xFF566C65)
val paper = Color(0xFFF8F8F0)
val sage = Color(0xFFE3F1E6)
val rose = Color(0xFFFFE8DD)
val azure = Color(0xFFE2F1FB)
val plum = Color(0xFF77569A)
val sky = Color(0xFF317BA3)
val ochre = Color(0xFFAE5829)
val lilac = Color(0xFFF0E8FA)
val round = RoundedCornerShape(22.dp)
val formatted = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale.forLanguageTag("ru"))

@Composable
private fun CareTheme(content: @Composable () -> Unit) = Accessible {
    val strong=LocalContrast.current
    MaterialTheme(colorScheme = lightColorScheme(
        primary=if(strong) Color(0xFF003D2C) else pine, onPrimary=Color.White, primaryContainer=sage, onPrimaryContainer=forest,
        secondary=pine, secondaryContainer=sage, onSecondaryContainer=forest, background=paper,
        onBackground=if(strong) Color.Black else forest, surface=Color.White,
        onSurface=if(strong) Color.Black else forest, onSurfaceVariant=if(strong) Color.Black else muted,
        surfaceVariant=sage, surfaceContainerHigh=Color.White, outline=if(strong) Color.Black else Color(0xFF789487)
    ), content=content)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        setContent { CareTheme {
            var kids by remember { mutableStateOf(Kids.active(this)) }
            CompositionLocalProvider(LocalLight provides rememberLighting()) {
                if (kids) KidsScreen { Kids.exit(this);kids=false }
                else CareApp(enterKids={ Kids.enter(this);kids=true })
            }
        } }
    }
}

class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CareTheme {
            Surface(Modifier.fillMaxSize(), color=paper) {
                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Heading("Данные LumiCare")
                    Privacy()
                    Button(onClick={ finish() }) { Text("Закрыть") }
                }
            }
        } }
    }
}

internal enum class Page { HOME, HISTORY, OPTIONS, PHOTO, PROFILE, CLOSET, COURSES, ALCOHOL, SLEEP }
internal enum class DialogId { WATER, MEAL, MOVE, FEEL, GOALS, HABIT, CONNECTION, ABOUT, CLEAR, INJURY, TEETH, STEPS, QUIT, NOTE }

@Composable
private fun CareApp(enterKids:()->Unit,model: CareModel = viewModel()) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Page.HOME) }
    var view by rememberSaveable { mutableStateOf<Page?>(null) }
    var dialog by rememberSaveable { mutableStateOf<DialogId?>(null) }
    val open: (Page) -> Unit = {
        dialog = null
        if(it in listOf(Page.OPTIONS,Page.HISTORY,Page.HOME)) {
            tab = it
            view = null
        } else view = it
    }
    val close: () -> Unit = { view = null }
    val j = model.journal
    val date = model.date
    val day = j?.day(date)
    var minute by remember { mutableLongStateOf(System.currentTimeMillis()/60000) }
    LifecycleResumeEffect(j?.stepsLinked) {
        model.refreshSteps()
        onPauseOrDispose { model.stopSteps() }
    }
    LifecycleResumeEffect(j?.linked) {
        model.rollover()
        model.refresh()
        CloudSync.resume(context)
        Reminders.resume(context)
        onPauseOrDispose { model.stopRefresh() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20000)
            minute = System.currentTimeMillis()/60000
            model.rollover()
        }
    }
    LaunchedEffect(date,j?.hangover(date)) {
        if (j?.hangover(date) == true) Reminders.tip(context,"recovery",RECOVERY_TIP)
    }
    BackHandler(view == null && tab != Page.HOME) { tab = Page.HOME }
    if (model.error != null) {
        AlertDialog(onDismissRequest={}, title={ Text("Дневник недоступен") },
            text={ Text(model.error.orEmpty()) }, confirmButton={
                TextButton(onClick={ model.load() }) { Text("Повторить") }
            })
    }
    if (j == null || day == null) {
        Box(Modifier.fillMaxSize().background(paper), contentAlignment=Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val advice = model.advice
    if (advice.isNotEmpty()) {
        Popup("Позаботимся о тебе", { model.advice = emptyList() }) {
            for (line in advice) Text(line)
            Small("Люми не ставит диагнозы. При угрозе жизни вызови местную экстренную службу.")
            Primary("Понятно") { model.advice = emptyList() }
        }
    }
    val modal: (DialogId) -> Unit = { dialog = it }
    val exitModal: () -> Unit = { dialog = null }
    when (view) {
        Page.PHOTO -> PhotoDrink(j.handWidth,
            { w -> model.save { it.copy(handWidth=w) } },
            { amount -> model.today { it.drink(amount) }; close() },close)
        Page.PROFILE -> ProfileScreen(j.profile, { model.setProfile(it); close() },close)
        Page.CLOSET -> Closet(j.look, { look -> model.save { it.copy(look=look) }; close() },close)
        Page.COURSES -> IntakeScreen(model,close)
        Page.ALCOHOL -> AlcoholScreen(model,close)
        Page.SLEEP -> SleepScreen(model,close)
        else -> {
            Scaffold(
                containerColor=paper,
                bottomBar = {
                    NavigationBar(containerColor=Color.White,tonalElevation=0.dp) {
                        for ((dest,icon,label) in listOf(
                            Triple(Page.HOME,Icons.Rounded.Pets,"Сегодня"),
                            Triple(Page.HISTORY,Icons.AutoMirrored.Rounded.MenuBook,"Дневник"),
                            Triple(Page.OPTIONS,Icons.Rounded.Tune,"Настройки")
                        )) {
                            NavigationBarItem(selected=tab==dest,onClick={ tab=dest },
                                icon={ Icon(icon,null) }, label={ Text(label) },
                                colors=NavigationBarItemDefaults.colors(selectedIconColor=pine,
                                    selectedTextColor=pine,indicatorColor=sage,unselectedIconColor=muted))
                        }
                    }
                }
            ) { inset ->
                Box(Modifier.fillMaxSize().padding(inset),contentAlignment=Alignment.TopCenter) {
                    key(tab) {
                        val scroll = rememberScrollState()
                        Column(Modifier.widthIn(max=570.dp).fillMaxWidth().verticalScroll(scroll)
                            .padding(start=18.dp,end=18.dp,top=12.dp,bottom=24.dp),
                            verticalArrangement=Arrangement.spacedBy(11.dp)) {
                            when (tab) {
                                Page.HOME -> Home(model,j,date,open,modal,minute,scroll)
                                Page.HISTORY -> History(model,j,modal)
                                else -> Options(model,j,open,modal,enterKids)
                            }
                        }
                    }
                }
            }
            key(date) {
                dialog?.let { Editor(it,model,j,day,open,modal,exitModal) }
            }
        }
    }
}

@Composable
fun Small(text: String, modifier: Modifier = Modifier) = Text(text,modifier,
    style=MaterialTheme.typography.bodyMedium,color=if(LocalContrast.current) Color.Black else muted)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text,modifier.semantics { heading() },
    style=MaterialTheme.typography.headlineSmall, fontWeight=FontWeight.Bold, color=if(LocalContrast.current) Color.Black else forest)

@Composable
fun Section(text:String, action:String?=null, onClick:()->Unit={}) {
    Row(Modifier.fillMaxWidth().heightIn(min=36.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(text,Modifier.weight(1f).semantics { heading() },fontSize=20.sp,fontWeight=FontWeight.Bold)
        if (action!=null) TextButton(onClick=onClick,contentPadding=PaddingValues(horizontal=8.dp)) { Text(action) }
    }
}

@Composable
fun Primary(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick=onClick,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp), enabled=enabled) {
        Text(text,fontWeight=FontWeight.SemiBold)
    }
}

@Composable
fun Tile(title:String, subtitle:String?, icon:ImageVector, tint:Color=pine, fill:Color=sage,
         actionIcon:ImageVector=Icons.Rounded.ChevronRight, customIcon: (@Composable () -> Unit)? = null, onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(round).background(Color.White).clickable(onClick=onClick)
        .padding(horizontal=14.dp,vertical=13.dp), verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if (customIcon == null) BadgeIcon(icon,tint,fill) else Box(Modifier.size(44.dp).background(fill,CircleShape),contentAlignment=Alignment.Center) { customIcon() }
        Column(Modifier.weight(1f)) {
            Text(title,fontWeight=FontWeight.SemiBold)
            subtitle?.let { Small(it) }
        }
        Icon(actionIcon,null,tint=muted)
    }
}

@Composable
fun BadgeIcon(icon:ImageVector, tint:Color, fill:Color) {
    Box(Modifier.size(44.dp).background(fill,CircleShape),contentAlignment=Alignment.Center) {
        Icon(icon,null,Modifier.size(24.dp),tint=tint)
    }
}
