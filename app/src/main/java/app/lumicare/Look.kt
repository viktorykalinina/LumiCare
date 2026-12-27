package app.lumicare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.serialization.Serializable

@Serializable
enum class Animal { CAT, SQUIRREL, BUNNY, BEAR, FOX, PANDA, SIAMESE, SPHYNX }

@Serializable
enum class Room { MEADOW, PENTHOUSE, HOSPITAL, SCHOOL, HOME }

@Serializable
enum class Limb(val label: String) {
    PAW("Лапка"), ABSENT("Без лапки"), STEEL("Стальной протез"), CYAN("Мятный протез"), BERRY("Розовый протез")
}

@Serializable
enum class Patch(val title: String) { NONE("Без повязки"), LEFT("Слева"), RIGHT("Справа") }

@Serializable
enum class Coat { VANILLA, APRICOT, CINNAMON, LATTE, BLUE, MINT, LILAC, PINK }

@Serializable
enum class Hair { BARE, SPROUT, WAVE, CURLS, BOW, DAISIES }

@Serializable
enum class Frame(val title: String) {
    NONE("Без очков"), ROUND("Круглые"), SQUARE("Прямоугольные"), HEART("Сердечки"), CAT("Кошачьи")
}

@Serializable
enum class LipColor { NONE, ROSE, CHERRY, CORAL }

@Serializable
enum class Collar { SCARF, BOW, LEAF, NONE }

@Serializable
data class Look(
    val user: String = "",
    val pet: String = "Люми",
    val animal: Animal = Animal.CAT,
    val coat: Coat = Coat.VANILLA,
    val hair: Hair = Hair.SPROUT,
    val frame: Frame = Frame.NONE,
    val tinted: Boolean = false,
    val lips: LipColor = LipColor.NONE,
    val collar: Collar = Collar.SCARF,
    val wheelchair: Boolean = false,
    val hearingAid: Boolean = false,
    val stoma: Boolean = false,
    val upperLeft: Limb = Limb.PAW,
    val upperRight: Limb = Limb.PAW,
    val lowerLeft: Limb = Limb.PAW,
    val lowerRight: Limb = Limb.PAW,
    val patch: Patch = Patch.NONE,
    val room: Room = Room.MEADOW,
    val cane: Boolean = false,
    val headphones: Boolean = false,
    val sensor: Boolean = false,
    val communication: Boolean = false
)

// При смене одежды сохраняем имена и выбранные особенности.
internal fun Look.dress(style: Look) = style.copy(
    user = user, pet = pet, wheelchair = wheelchair, hearingAid = hearingAid,
    stoma = stoma, upperLeft = upperLeft, upperRight = upperRight, lowerLeft = lowerLeft,
    lowerRight = lowerRight, patch = patch, room = room,
    cane = cane, headphones = headphones, sensor = sensor, communication = communication
)

private val wardrobeInk = Color(0xFF193F35)
private val wardrobeGreen = Color(0xFF246955)
private val wardrobeMint = Color(0xFFDDF1E6)
private val wardrobeShape = RoundedCornerShape(22.dp)
private val closetPages = listOf("Образы", "Детали", "Тело", "Имена")
private val adultEmotions = Mood.entries.toList()
private val childEmotions = listOf(
    Mood.CALM, Mood.BRIGHT, Mood.PLAY, Mood.DELIGHT, Mood.WINK, Mood.GLEE, Mood.SPARKLE, Mood.EAGER, Mood.LISTEN
)

internal class ClosetState : ViewModel() {
    var draft by mutableStateOf<Look?>(null)
}

@Composable
fun Closet(initial: Look, onSave: (Look) -> Unit, onClose: () -> Unit) {
    val kids=Kids.active(androidx.compose.ui.platform.LocalContext.current)
    val emotions = if (kids) childEmotions else adultEmotions
    val state: ClosetState = viewModel(key=if(kids) "kids-closet" else "closet")
    val chosen = state.draft ?: initial
    val focus = LocalFocusManager.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var expression by rememberSaveable(kids) { mutableIntStateOf(emotions.indexOf(Mood.CALM)) }
    var confirm by remember { mutableStateOf(false) }
    fun close() {
        focus.clearFocus()
        state.draft = null
        onClose()
    }
    fun dismiss() {
        if (chosen == initial) close() else confirm = true
    }
    BackHandler(onBack = ::dismiss)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Выйти из гардероба?") },
        text = { Text("Изменения не сохранятся.") },
        confirmButton = { TextButton(onClick = ::close) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Продолжить") } }
    )
    val preview: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Meadow(Day(), chosen.copy(pet = chosen.pet.trim().ifEmpty { "Люми" }), emotions[expression])
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { expression = (expression + emotions.lastIndex) % emotions.size }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Предыдущая эмоция", tint = wardrobeGreen)
                }
                Text("Примерка эмоций · ${expression + 1} из ${emotions.size}", color = wardrobeInk,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = { expression = (expression + 1) % emotions.size }) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Следующая эмоция", tint = wardrobeGreen)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFFF8F8F0)).safeDrawingPadding().imePadding()) {
        val compact = maxHeight < 530.dp
        val previewWidth = (maxHeight * .48f).coerceIn(250.dp, 440.dp)
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 580.dp).fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::dismiss) { Icon(Icons.Rounded.Close, "Закрыть", tint = wardrobeInk) }
                Text("Гардероб", Modifier.weight(1f), fontWeight = FontWeight.Bold,
                    color = wardrobeInk, style = MaterialTheme.typography.titleLarge)
                Button(onClick = {
                    focus.clearFocus()
                    state.draft = null
                    onSave(chosen.copy(user = chosen.user.trim(), pet = chosen.pet.trim().ifEmpty { "Люми" }))
                }) { Text("Сохранить") }
            }
            if (!compact) Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = previewWidth)) { preview() }
            key(page) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (compact && page != 3) {
                        Box(Modifier.widthIn(max = 360.dp).align(Alignment.CenterHorizontally)) { preview() }
                    }
                    Row(Modifier.fillMaxWidth().clip(wardrobeShape).background(Color.White).padding(4.dp).selectableGroup()) {
                        closetPages.forEachIndexed { index, label ->
                            Box(
                                Modifier.weight(1f).clip(wardrobeShape)
                                    .background(if (page == index) wardrobeGreen else Color.White)
                                    .selectable(page == index, role = Role.Tab) { focus.clearFocus(); page = index }
                                    .heightIn(min = 48.dp), contentAlignment = Alignment.Center
                            ) {
                                Text(label, fontWeight = FontWeight.SemiBold,
                                    color = if (page == index) Color.White else wardrobeInk)
                            }
                        }
                    }
                    if (chosen != chosen.visibleLook() && page <= 1) {
                        Text("Некоторые детали скрыты в этой версии. Имена и особенности можно менять без потери образа. Новый образ заменит прежний.", color = wardrobeInk)
                    }
                    when (page) {
                        0 -> WardrobePresets(chosen) { state.draft = it }
                        1 -> WardrobeDetails(chosen) { state.draft = it }
                        2 -> WardrobeBody(chosen) { state.draft = it }
                        3 -> WardrobeNames(chosen) { state.draft = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun WardrobePresets(look: Look, choose: (Look) -> Unit) {
    Text("Выбери образ и измени его в разделе «Детали».", color = wardrobeInk)
    wardrobe.presets.toList().chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { (name, preset) ->
                val style = look.dress(preset)
                val active = style == look
                Column(
                    Modifier.weight(1f).clip(wardrobeShape).background(if (active) wardrobeMint else Color.White)
                        .border(if (active) 2.dp else 0.dp, if (active) wardrobeGreen else Color.Transparent, wardrobeShape)
                        .selectable(active, role = Role.RadioButton) { choose(style) }.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Portrait(style, Modifier.fillMaxWidth().height(92.dp))
                    Text(name, color = wardrobeInk, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text(style.animal.title, color = wardrobeGreen, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun WardrobeDetails(look: Look, choose: (Look) -> Unit) {
    val visible = look.visibleLook()
    if (wardrobe.rooms.size > 1) WardrobeCard("Где живет питомец") {
        WardrobeOptions(wardrobe.rooms.keys.toList(), visible.room, wardrobe.rooms::getValue) { choose(look.copy(room = it)) }
    }
    WardrobeCard("Основа") {
        WardrobeOptions(wardrobe.animals.keys.toList(), visible.animal, wardrobe.animals::getValue) { choose(look.copy(animal = it)) }
        Text("Цвет · ${visible.coat.title}", style = MaterialTheme.typography.titleSmall)
        wardrobe.coats.keys.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { coat ->
                    val active = coat == visible.coat
                    Box(Modifier.size(48.dp).clip(CircleShape)
                        .selectable(active, role = Role.RadioButton) { choose(look.copy(coat = coat)) }
                        .semantics { contentDescription = coat.title }.padding(4.dp).background(Color(coat.fur), CircleShape)
                        .border(if (active) 2.dp else 1.dp, if (active) wardrobeGreen else Color(0x22000000), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Rounded.Check, null, tint = wardrobeInk)
                    }
                }
            }
        }
    }
    WardrobeCard("Очки") {
        WardrobeOptions(Frame.entries, look.frame, { it.title }) {
            choose(look.copy(frame = it, tinted = look.tinted && it != Frame.NONE))
        }
        WardrobeSwitch("Солнцезащитные линзы", look.tinted) {
            choose(look.copy(tinted = it, frame = if (it && look.frame == Frame.NONE) Frame.ROUND else look.frame))
        }
    }
    WardrobeCard("Прическа") {
        WardrobeOptions(wardrobe.hair.keys.toList(), visible.hair, wardrobe.hair::getValue) { choose(look.copy(hair = it)) }
    }
    if (wardrobe.lips.size > 1) WardrobeCard("Помада") {
        WardrobeOptions(wardrobe.lips.keys.toList(), visible.lips, wardrobe.lips::getValue) { choose(look.copy(lips = it)) }
    }
    WardrobeCard("На шею") {
        WardrobeOptions(wardrobe.collars.keys.toList(), visible.collar, wardrobe.collars::getValue) { choose(look.copy(collar = it)) }
    }
}

@Composable
private fun WardrobeBody(look: Look, choose: (Look) -> Unit) {
    WardrobeCard("Особенности") {
        Text("Сохраняются при смене образа. Стороны указаны как на экране.", style = MaterialTheme.typography.bodyMedium)
        WardrobeSwitch("Кресло-коляска", look.wheelchair) { choose(look.copy(wheelchair = it)) }
        WardrobeSwitch("Слуховой аппарат", look.hearingAid) { choose(look.copy(hearingAid = it)) }
        WardrobeSwitch("Стома и стомный мешок", look.stoma) { choose(look.copy(stoma = it)) }
        WardrobeSwitch("Белая трость", look.cane) { choose(look.copy(cane = it)) }
        WardrobeSwitch("Защитные наушники", look.headphones) { choose(look.copy(headphones = it)) }
        WardrobeSwitch("Сенсор глюкозы", look.sensor) { choose(look.copy(sensor = it)) }
        WardrobeSwitch("Доска для общения с картинками", look.communication) { choose(look.copy(communication = it)) }
        Text("Повязка на глаз", fontWeight = FontWeight.SemiBold)
        WardrobeOptions(Patch.entries, look.patch, { it.title }) { choose(look.copy(patch = it)) }
    }
    WardrobeCard("Лапки") {
        PawChoice("Передняя слева", look.upperLeft) { choose(look.copy(upperLeft = it)) }
        PawChoice("Передняя справа", look.upperRight) { choose(look.copy(upperRight = it)) }
        PawChoice("Задняя слева", look.lowerLeft) { choose(look.copy(lowerLeft = it)) }
        PawChoice("Задняя справа", look.lowerRight) { choose(look.copy(lowerRight = it)) }
    }
}

@Composable
private fun PawChoice(title: String, limb: Limb, choose: (Limb) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Text(title, style = MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(limb.label, Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Limb.entries.forEach {
                DropdownMenuItem(text = { Text(it.label) }, onClick = { expanded = false; choose(it) })
            }
        }
    }
}

@Composable
private fun WardrobeNames(look: Look, choose: (Look) -> Unit) {
    WardrobeCard("Как вас зовут?") {
        OutlinedTextField(
            look.user, { if (it.length <= 30) choose(look.copy(user = it)) },
            label = { Text("Твое имя") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = RoundedCornerShape(16.dp), supportingText = { Text("${look.user.length} / 30") }
        )
        OutlinedTextField(
            look.pet, { if (it.length <= 18) choose(look.copy(pet = it)) }, label = { Text("Имя питомца") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
            supportingText = { Text("${look.pet.length} / 18") }
        )
        Text("Оба поля можно пропустить. По умолчанию питомца зовут Люми.")
    }
}

@Composable
private fun WardrobeCard(title: String, body: @Composable ColumnScope.() -> Unit) {
    Surface(shape = wardrobeShape, color = Color.White, contentColor = wardrobeInk, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            body()
        }
    }
}

@Composable
private fun WardrobeSwitch(label: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = update).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> WardrobeOptions(items: List<T>, chosen: T, title: (T) -> String, select: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { value ->
            FilterChip(selected = value == chosen, onClick = { select(value) }, label = { Text(title(value)) },
                shape = RoundedCornerShape(15.dp),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = wardrobeMint))
        }
    }
}
