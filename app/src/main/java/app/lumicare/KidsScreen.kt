package app.lumicare

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

internal class KidsModel(app: Application) : AndroidViewModel(app) {
    private val data = PrivateFile(app, "kids", KidsBook.serializer()) { KidsBook() }
    private val serial = Mutex()
    var book by mutableStateOf<KidsBook?>(null)
        private set
    var error by mutableStateOf(false)
        private set
    var celebration by mutableIntStateOf(0)
        private set

    init { load() }
    fun load() = save { it }

    fun save(edit: (KidsBook) -> KidsBook) {
        viewModelScope.launch {
            serial.withLock {
                try {
                    val next = withContext(NonCancellable + Dispatchers.IO) { data.update(edit) }
                    if (book != null && book != next) celebration++
                    book = next
                    error = false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                }
            }
        }
    }
}

@Composable
fun KidsScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    val model = viewModel<KidsModel>()
    val book = model.book
    var closet by rememberSaveable { mutableStateOf(false) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var date by remember(today) { mutableStateOf(today) }
    var detail by remember(date) { mutableStateOf<KidTask?>(null) }
    var addTask by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    var happy by remember { mutableStateOf(false) }
    var seen by remember { mutableIntStateOf(model.celebration) }
    LaunchedEffect(Unit) {
        // Повторный запуск после остановки процесса тоже убирает отложенные напоминания.
        synchronized(Kids) {
            if (Kids.active(context)) Reminders.silence(context.applicationContext)
        }
        while (isActive) {
            today = LocalDate.now()
            delay(15_000)
        }
    }
    LaunchedEffect(model.celebration) {
        if (seen != model.celebration) {
            seen = model.celebration
            happy = true
            delay(3000)
            happy = false
        }
    }
    fun record(edit: (KidsDay) -> KidsDay) {
        val selected = date
        model.save { it.change(selected, edit) }
    }
    if (closet && book != null) {
        Closet(book.look, onSave = { next ->
            model.save { it.copy(look = next) }
            closet = false
        }, onClose = { closet = false })
        return
    }
    BackHandler(date != today) { date = today }
    Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding().imePadding()) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 580.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Мой день", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold,
                    color = forest, modifier = Modifier.weight(1f))
                AdultsOnly(onExit)
            }
            if (model.error) {
                Text("Дневнику нужна помощь взрослого. Попробуем открыть его снова?")
                Button(onClick = model::load) { Text("Открыть дневник") }
                return@Column
            }
            if (book == null) {
                CircularProgressIndicator()
                return@Column
            }
            val day = book.day(date)
            val mood = when {
                happy -> Mood.DELIGHT
                day.completedGames.isNotEmpty() -> Mood.PLAY
                day.stars.isNotEmpty() -> Mood.BRIGHT
                else -> Mood.CALM
            }
            Box(Modifier.fillMaxWidth()) {
                Meadow(Day(), book.look, mood)
                FilledTonalIconButton(onClick = { closet = true },
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.White)) {
                    Icon(Icons.Rounded.Checkroom, "Гардероб", tint = pine)
                }
            }
            Row(Modifier.fillMaxWidth().background(Color.White, round).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { date = date.minusDays(1) }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Предыдущий день")
                }
                TextButton(onClick = { date = today }, modifier = Modifier.weight(1f)) {
                    Text(if (today == date) "Сегодня" else date.format(formatted), fontWeight = FontWeight.Bold)
                }
                IconButton(enabled = date < today, onClick = { date = date.plusDays(1) }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Следующий день")
                }
                Icon(Icons.Rounded.Star, "Звездочки", tint = Color(0xFFF0A713), modifier = Modifier.size(28.dp))
                Text("${day.stars.size}", style = MaterialTheme.typography.titleLarge, color = forest,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
            }
            Text(when {
                happy -> "Здорово! ${book.look.pet} радуется вместе с тобой!"
                day.stars.isEmpty() -> "Нажми на дело, чтобы зажечь звездочку!"
                else -> "Смотри, как сияют твои звездочки!"
            }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = forest)
            KidTask.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { task ->
                        KidTile(task, day, Modifier.weight(1f).fillMaxHeight()) {
                            when (task) {
                                KidTask.HELP -> record { it.toggle(task.name) }
                                else -> detail = task
                            }
                        }
                    }
                }
            }
            Text("Мои дела", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = forest)
            book.tasks.forEach { name ->
                val id = taskId(name)
                val symbol = book.taskPictures[id] ?: "🎨"
                val iconOnly = name == symbol
                val label = if (iconOnly) goalIconTitle(symbol) else name
                Row(Modifier.fillMaxWidth().background(Color.White, round).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Surface(checked = id in day.checked, onCheckedChange = { record { it.toggle(id) } },
                        modifier = Modifier.weight(1f).heightIn(min = 62.dp), color = Color.White, shape = round) {
                        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PictureSymbol(symbol, if (iconOnly) label else null, size = if (iconOnly) 42 else 34)
                            if (iconOnly) Spacer(Modifier.weight(1f))
                            else Text(name, Modifier.weight(1f), color = forest)
                            Checkbox(checked = id in day.checked, onCheckedChange = null)
                        }
                    }
                    if (id in day.stars) Icon(Icons.Rounded.Star, "Звезда", tint = Color(0xFFF0A713))
                    IconButton(onClick = { removing = name }) { Icon(Icons.Rounded.Close, "Убрать дело $label") }
                }
            }
            OutlinedButton(onClick = { addTask = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Rounded.Add, null)
                Text("Придумать дело")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (book != null) {
        detail?.let { task ->
            KidsDetail(task, book.day(date), date, date == today, close = { detail = null }, save = ::record)
        }
        if (addTask) NewKidsTask(book.tasks, close = { addTask = false }) { name,picture ->
            model.save { it.withTask(name,picture) }
            addTask = false
        }
        removing?.let { name ->
            AlertDialog(onDismissRequest = { removing = null },
                title = { Text("Убрать дело «$name»?") },
                text = { Text("Твои звездочки останутся с тобой.") },
                confirmButton = { TextButton(onClick = {
                    model.save { it.copy(tasks=it.tasks-name,taskPictures=it.taskPictures-taskId(name)) }
                    removing = null
                }) { Text("Убрать") } },
                dismissButton = { TextButton(onClick = { removing = null }) { Text("Оставить") } })
        }
    }
}

@Composable
private fun KidTile(task: KidTask, day: KidsDay, modifier: Modifier, click: () -> Unit) {
    val background = when (task) {
        KidTask.SLEEP -> lilac
        KidTask.FOOD -> Color(0xFFFFEDC7)
        KidTask.DRINK -> azure
        KidTask.TEETH -> sage
        KidTask.HELP -> rose
        KidTask.PLAY -> Color(0xFFE7EBFC)
    }
    val summary = when (task) {
        KidTask.SLEEP -> day.sleep?.let { "${it / 60} ч ${it % 60} мин" } ?: if(task.name in day.checked) "Сон отмечен" else "Сколько спал?"
        KidTask.FOOD -> day.meals.joinToString().ifEmpty { "Что было вкусного?" }
        KidTask.DRINK -> day.drinks.joinToString().ifEmpty { "Что пил?" }
        KidTask.TEETH -> brushLabel(day.brushes)
        KidTask.HELP -> if (task.name in day.checked) "Готово!" else "Отметить"
        KidTask.PLAY -> if (task.name in day.checked) "Здорово!" else "Счет, пары, узоры"
    }
    Surface(onClick = click, color = background, shape = round, modifier = modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth()) {
                KidPicture(task.name, Modifier.align(Alignment.Center).size(68.dp))
                Column(Modifier.align(Alignment.TopEnd)) {
                    val keys=if (task==KidTask.TEETH) Brushing.entries.map { it.starKey } else listOf(task.name)
                    keys.filter { it in day.stars }.forEach { _ ->
                        Icon(Icons.Rounded.Star, "Звезда", tint = Color(0xFFB56B00))
                    }
                }
            }
            Text(task.label, style = MaterialTheme.typography.titleMedium, color = forest, fontWeight = FontWeight.Bold)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = forest, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun AdultsOnly(onExit: () -> Unit) {
    val context = LocalContext.current
    val lock = context.getSystemService(KeyguardManager::class.java)
    var confirm by remember { mutableStateOf(false) }
    var waiting by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf(false) }
    val auth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val requested = waiting
        waiting = false
        if (requested && result.resultCode == Activity.RESULT_OK) onExit()
    }
    TextButton(onClick = { confirm = true; problem = false }) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Взрослым")
    }
    if (!confirm) return
    val secure = lock?.isDeviceSecure == true
    val a = remember { Random.nextInt(12, 21) }
    val b = remember { Random.nextInt(6, 10) }
    var answer by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Вернуться во взрослый дневник?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (secure) Text("Подтверди выход с помощью блокировки телефона.")
                else {
                    Text("На телефоне нет блокировки. Задача защищает только от случайного выхода. Позови взрослого.")
                    OutlinedTextField(answer, { if (it.length <= 3 && it.all(Char::isDigit)) answer = it },
                        label = { Text("$a × $b") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (problem) Text("Открыть проверку не удалось. Попробуй еще раз.")
            }
        },
        confirmButton = {
            TextButton(enabled = secure || answer.toIntOrNull() == a * b, onClick = {
                if (!secure && lock?.isDeviceSecure != true) {
                    onExit()
                } else {
                    try {
                        // Системная проверка кода устройства совместима с Android 9 и не требует биометрии.
                        val intent = checkNotNull(lock?.createConfirmDeviceCredentialIntent("LumiCare", "Выход из детского режима"))
                        waiting = true
                        auth.launch(intent)
                        confirm = false
                    } catch (_: RuntimeException) {
                        waiting = false
                        problem = true
                    }
                }
            }) { Text("Продолжить") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("К игре") } }
    )
}
