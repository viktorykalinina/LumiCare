package app.lumicare

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
internal fun RatingRow(title: String, value: Int?, labels: List<String>, choose: (Int?) -> Unit) {
    Text(if (value == null) title else "$title · ${labels[value - 1]}", fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (n in 1..5) {
            val on = n == value
            Surface(shape=round,color=if (on) pine else if(title=="Настроение") rose else lilac,
                contentColor=if(on) androidx.compose.ui.graphics.Color.White else forest,
                modifier=Modifier.weight(1f).heightIn(min=50.dp).selectable(on,role=Role.RadioButton) {
                    choose(if (on) null else n)
                }.semantics { contentDescription="$title, ${labels[n-1]}, $n из 5" }) {
                Box(contentAlignment = Alignment.Center) { Text(n.toString(),fontWeight=FontWeight.Bold) }
            }
        }
    }
}

@Composable
internal fun MemoPanel(model: CareModel, date: LocalDate, original: Memo? = null, close: () -> Unit) {
    var draft by remember(original) { mutableStateOf(original?.text.orEmpty()) }
    val context = LocalContext.current
    val speech = remember { LocalSpeech(context.applicationContext,dictation=true) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) speech.start() else speech.status = "Микрофон выключен. Можно вводить текст вручную."
    }
    var trash by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf("") }
    LifecycleStartEffect(speech) { onStopOrDispose { speech.stop() } }
    val active = speech.current != null
    LaunchedEffect(speech.current) {
        if (active) { delay(60000); speech.stop("Запись остановлена. Попробуй короткую фразу.") }
    }
    LaunchedEffect(speech.text) {
        val words = speech.text
        if (words.isNotBlank()) {
            val next = (draft.trimEnd() + " " + words).trim()
            if (next.length <= 8000) draft = next else extra = words
            speech.text = ""
        }
    }
    Popup(if(original == null) "Новая заметка" else "Моя заметка",close) {
        Small(date.format(formatted) + " · Только на этом телефоне")
        OutlinedTextField(draft, { if (it.length <= 8000) draft=it }, Modifier.fillMaxWidth(),
            label={ Text("Что хочется запомнить?") }, minLines=4,maxLines=9,shape=round)
        if (speech.supported) {
            OutlinedButton(onClick={
                if(active) speech.stop()
                else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) speech.start()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Icon(if(active) Icons.Rounded.Stop else Icons.Rounded.Mic,null)
                Text(if(active) " Отменить запись" else " Продиктовать текст")
            }
            Small(speech.status.replace("команду", "текст"))
        } else Small("Диктовка доступна с Android 12 и русским распознаванием на устройстве. Можно использовать микрофон клавиатуры с учетом ее настроек приватности.")
        if(extra.isNotEmpty()) {
            Small("Вместится до 8000 символов. Сократи запись и добавь фразу.")
            Text(extra)
            OutlinedButton({draft=(draft.trimEnd()+" "+extra).trim();extra=""},enabled=draft.length+extra.length<8000){Text("Вставить фразу")}
        }
        Primary("Сохранить",draft.isNotBlank() && !active && extra.isEmpty()) {
            val text = draft
            val now = System.currentTimeMillis()
            model.save {
                if(original==null) it.appendMemo(date,text,now)
                else it.editMemo(date.toString(),original,text)
            }
            close()
        }
        if(original!=null) {
            if(trash) {
                Text("Удалить эту заметку с телефона?")
                TextButton({model.save { it.editMemo(date.toString(),original,null) };close()}) { Text("Да, удалить") }
            } else TextButton({trash=true}) { Text("Удалить заметку") }
        }
    }
}
