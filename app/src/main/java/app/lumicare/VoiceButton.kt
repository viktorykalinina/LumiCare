package app.lumicare

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.delay
import java.time.LocalDate

private const val NO_LOCAL = "Локальное распознавание русской речи недоступно. Можно ввести команду в поле."
private const val NO_MIC = "Нет доступа к микрофону. Команду можно ввести в поле."

// Один сеанс на одно нажатие. Звук, промежуточный текст и команда не попадают в журнал.
internal class LocalSpeech(private val context: Context, private val dictation: Boolean = false) {
    val supported = Build.VERSION.SDK_INT >= 31 &&
        runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
    var current by mutableStateOf<SpeechRecognizer?>(null)
        private set
    var status by mutableStateOf(if (supported) "Речь распознается на устройстве." else NO_LOCAL)
    var text by mutableStateOf("")

    fun stop(message: String = "Запись отменена.") {
        val recognizer = current ?: return
        current = null
        status = message
        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
    }

    fun start() {
        if (current != null || !supported || Build.VERSION.SDK_INT < 31) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status = NO_MIC
            return
        }
        val recognizer = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (_: RuntimeException) {
            status = NO_LOCAL
            return
        }
        current = recognizer
        text = ""
        status = "Подготовка микрофона…"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (recognizer === current) status = if (dictation) "Слушаю…" else "Слушаю. Произнеси одну команду."
                }
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onEndOfSpeech() {
                    if (recognizer === current) status = "Распознаю речь…"
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== current) return
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isBlank() || spoken.length > (if(dictation) 8000 else 160)) {
                        stop("Попробуй повторить короткую команду.")
                    } else {
                        text = spoken
                        stop(if(dictation) "Текст добавлен. Проверь перед сохранением." else "Распознано. $spoken. Проверь команду перед подтверждением.")
                    }
                }
                override fun onError(error: Int) {
                    if (recognizer !== current) return
                    stop(when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> NO_MIC
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> NO_LOCAL
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "Не удалось расслышать команду. Попробуй еще раз."
                        else -> "Локальное распознавание прервалось. Повтори попытку или введи текст."
                    })
                }
            })
            // На Android 12 локальный движок сам сообщает об отсутствии нужного языка.
            if (Build.VERSION.SDK_INT >= 33) checkRussian(recognizer, intent)
            else recognizer.startListening(intent)
        } catch (_: RuntimeException) {
            stop(NO_LOCAL)
        }
    }

    @RequiresApi(33)
    private fun checkRussian(recognizer: SpeechRecognizer, intent: Intent) {
        recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                if (recognizer !== current) return
                val tag = recognitionSupport.installedOnDeviceLanguages.firstOrNull {
                    it.substringBefore('-').substringBefore('_').equals("ru", ignoreCase = true)
                }
                if (tag == null) {
                    stop(NO_LOCAL)
                    return
                }
                try {
                    recognizer.startListening(intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag.replace('_', '-')))
                } catch (_: RuntimeException) {
                    stop(NO_LOCAL)
                }
            }
            override fun onError(error: Int) {
                if (recognizer === current) stop(NO_LOCAL)
            }
        })
    }
}

@Composable
internal fun VoiceButton(model: CareModel, navigate: (Page) -> Unit, show: (DialogId) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FilledIconButton(
        onClick = { open = true }, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = sage, contentColor = pine)
    ) { Icon(Icons.Rounded.Mic, "Голосовые и текстовые команды") }
    val journal = model.journal ?: return
    if (!open) return
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val speech = remember(context) { LocalSpeech(context.applicationContext) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (open && granted) speech.start() else speech.status = NO_MIC
    }
    LifecycleStartEffect(speech) {
        onStopOrDispose { speech.stop() }
    }
    val listening = speech.current != null
    LaunchedEffect(speech.current) {
        if (listening) {
            delay(25_000)
            speech.stop("Время записи вышло. Попробуй еще раз.")
        }
    }
    val action = remember(speech.text) { VoiceCommands.parse(speech.text) }
    val date = model.date
    val issue = (action as? VoiceAction.Record)?.blocked(journal, date)
    fun close() {
        speech.stop()
        focus.clearFocus()
        open = false
    }
    Popup("Команда для дневника", ::close) {
        Text("Назови одно действие. Для воды укажи число стаканов, для движения число минут." +
            if (journal.profile?.gentle == true || journal.linked || journal.day(date).imported != null) ""
            else " Для еды укажи калории.")
        if (speech.supported) {
            OutlinedButton(
                onClick = {
                    focus.clearFocus()
                    if (listening) speech.stop()
                    else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        speech.start()
                    } else permission.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { stateDescription = if (listening) "Микрофон активен" else "Микрофон выключен" }
            ) {
                Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, null)
                Spacer(Modifier.width(8.dp))
                Text(if (listening) "Отменить запись" else "Начать голосовой ввод")
            }
        }
        Text(speech.status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = pine)
        OutlinedTextField(
            value = speech.text,
            onValueChange = { if (it.length <= 160) { speech.text = it; speech.status = "Ручной ввод" } },
            enabled = !listening, label = { Text("Команда") }, maxLines = 4,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)
        )
        if (speech.text.isNotBlank()) {
            Text(issue ?: action?.summary ?: "Не понимаю команду. Уточни действие и единицы измерения.",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.SemiBold)
        }
        Primary("Подтвердить", enabled = !listening && action != null && issue == null) {
            if (open && !listening && action != null && issue == null) {
                close()
                when (action) {
                    is VoiceAction.Open -> navigate(action.page)
                    is VoiceAction.Form -> show(action.dialog)
                    is VoiceAction.Record -> {
                        val now = System.currentTimeMillis()
                        if (action.feeling) {
                            model.today(showHelp = true) { action.applyTo(it, now) }
                        } else {
                            // Повторная проверка по актуальному профилю после возможной синхронизации.
                            model.save { current ->
                                require(date == LocalDate.now() && action.blocked(current, date) == null)
                                current.update(date) { action.applyTo(it, now) }
                            }
                        }
                    }
                }
            }
        }
        Small("Также доступны душ, уборка, отдых и самочувствие. Чтобы открыть раздел, скажи «открой» и его название.")
        Small("Можно ввести текст или использовать диктовку своей клавиатуры. Она может передавать речь своему сервису.")
    }
}
