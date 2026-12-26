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
import android.content.Context
import androidx.core.content.edit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.selection.toggleable

private class AccessSettings(context: Context) {
    private val settings=context.getSharedPreferences("access",Context.MODE_PRIVATE)
    var size by mutableIntStateOf(settings.getInt("text",100))
    var contrast by mutableStateOf(settings.getBoolean("contrast",false))
    var still by mutableStateOf(settings.getBoolean("still",false))
    fun apply() {
        settings.edit {
            putInt("text",size)
            putBoolean("contrast",contrast)
            putBoolean("still",still)
        }
    }
}
private val LocalAccessSettings=staticCompositionLocalOf<AccessSettings> { error("Нет настроек") }
val LocalStill = compositionLocalOf { false }
val LocalContrast = compositionLocalOf { false }

@Composable
internal fun Accessible(content:@Composable () -> Unit) {
    val ctx=LocalContext.current
    val state=remember { AccessSettings(ctx.applicationContext) }
    val current=LocalDensity.current
    val scale=maxOf(current.fontScale, state.size / 100f)
    CompositionLocalProvider(LocalDensity provides Density(current.density,scale), LocalAccessSettings provides state,
        LocalStill provides state.still, LocalContrast provides state.contrast,content=content)
}

@Composable
fun AccessPanel() {
    val settings=LocalAccessSettings.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape=round,modifier=Modifier.fillMaxWidth()) {
        Column {
            Tile("Доступность", "Размер текста, контраст, движение",Icons.Rounded.AccessibilityNew,
                actionIcon=if(expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) { expanded=!expanded }
            if (expanded) Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                val scale=(LocalDensity.current.fontScale*100).toInt()
                Text("Размер текста · $scale%",fontWeight=FontWeight.Bold)
                Small("Системный размер Android применяется, если он крупнее.")
                Row(verticalAlignment=Alignment.CenterVertically) {
                    FilledIconButton(onClick = {settings.size-=25;settings.apply()},enabled=settings.size>100) {
                        Icon(Icons.Rounded.Remove,"Уменьшить текст")
                    }
                    TextButton(onClick={settings.size=100;settings.apply()},modifier=Modifier.weight(1f)) { Text("Системный") }
                    FilledIconButton(onClick = {settings.size+=25;settings.apply()},enabled=settings.size<200) {
                        Icon(Icons.Rounded.Add,"Увеличить текст")
                    }
                }
                fun saveContrast(value:Boolean) { settings.contrast=value; settings.apply() }
                fun saveStill(value:Boolean) { settings.still=value; settings.apply() }
                AccessToggle("Высокий контраст",settings.contrast,::saveContrast)
                AccessToggle("Убрать движение питомца",settings.still,::saveStill)
                Small("На экране «Сегодня» нажми на микрофон для голосовой команды. Голосовое управление доступно при поддержке русского языка на устройстве.")
                val ctx=LocalContext.current
                TextButton(onClick={runCatching {ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))}}) {
                    Text("Открыть настройки TalkBack и Android")
                }
            }
        }
    }
}

@Composable
private fun AccessToggle(title:String,state:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).toggleable(state,role=Role.Switch,onValueChange=change),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(title,Modifier.weight(1f))
        Switch(state,null)
    }
}
