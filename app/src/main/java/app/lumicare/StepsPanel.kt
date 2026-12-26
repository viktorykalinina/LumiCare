package app.lumicare

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.LocalDate

@Composable
internal fun StepsPanel(model: CareModel, j: Journal, close: () -> Unit) {
    val context = LocalContext.current
    val target = model.date
    val count = j.day(target).steps
    val status = model.stepStatus
    var goal by rememberSaveable(j.goals.steps) { mutableStateOf(j.goals.steps.toString()) }
    var manual by rememberSaveable(target) { mutableStateOf("") }
    var launchIssue by remember { mutableStateOf(false) }
    var screenshot by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val picture = screenshotPicker({ loading = it }, { issue = it }) { screenshot = it }
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        if (it.containsAll(StepsSource.permissions)) {
            if (j.stepsLinked) model.refreshSteps() else model.setStepsLinked(true)
        } else model.stepStatus(StepStatus.DENIED)
    }
    fun open(intent: Intent) {
        launchIssue = false
        try { context.startActivity(intent) }
        catch (_: RuntimeException) { launchIssue = true }
    }
    fun record(steps: Int?) {
        if (target == LocalDate.now()) {
            model.stopSteps()
            model.save { it.manualSteps(target, steps) }
            model.stepStatus(StepStatus.OFF)
            close()
        } else model.rollover()
    }
    Popup("Шаги", close) {
        val image = screenshot
        if (image != null) {
            Small("Сверь дату и итог за сегодня. Запись заменит число шагов за сегодня." +
                if (j.stepsLinked) " Автоимпорт шагов отключится." else "")
            ScreenshotNumber(image, cancel = { screenshot = null }, steps = true) { record(it) }
            return@Popup
        }
        Text("Сегодня · " + (count?.toString() ?: "без записи") + " из " + j.goals.steps, fontWeight = FontWeight.Bold)
        Small("Подойдет любой шагомер, который записывает шаги в Health Connect. Разреши запись в шагомере, а здесь включи чтение. Количество шагов остается на телефоне.")
        Small("При открытии LumiCare обновляет общий итог за сегодня. Приоритет телефона, часов и других источников задается в Health Connect.")
        Text(status.text, color = pine, fontWeight = FontWeight.Medium)
        val refresh = j.stepsLinked && status != StepStatus.DENIED
        Primary(if (refresh) "Обновить шаги" else "Разрешить чтение шагов", status != StepStatus.BUSY) {
            try {
                when {
                    !StepsSource.available(context) -> model.stepStatus(StepStatus.MISSING)
                    refresh -> model.refreshSteps()
                    else -> launcher.launch(StepsSource.permissions)
                }
            } catch (_: RuntimeException) { model.stepStatus(StepStatus.MISSING) }
        }
        if (StepsSource.available(context)) {
            TextButton({ open(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }) {
                Text("Настройки Health Connect")
            }
        } else if (Build.VERSION.SDK_INT < 34) {
            TextButton({ open(Intent(Intent.ACTION_VIEW,
                "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri())) }) {
                Text("Health Connect в Google Play")
            }
        }
        if (launchIssue) Small("Не удалось открыть настройки. Проверь доступ к Health Connect на телефоне.")
        if (j.stepsLinked) TextButton({ model.setStepsLinked(false) }) { Text("Отключить автоимпорт шагов") }
        OutlinedButton(onClick = picture, enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Взять шаги со скриншота")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        issue?.let { Small(it) }
        HorizontalDivider()
        StepField("Личная цель в шагах", goal) { goal = it }
        val next = goal.toIntOrNull()
        OutlinedButton({
            if (target == LocalDate.now() && next != null) {
                model.save { it.configure(target, it.goals.copy(steps = next)) }
                close()
            } else model.rollover()
        }, enabled = next != null && next > 0 && next != j.goals.steps) { Text("Изменить цель") }
        HorizontalDivider()
        Small("Если шагомер не подключается, перенеси общий итог за день. Он заменит число шагов за сегодня." +
            if (j.stepsLinked) " При ручном изменении автоимпорт шагов отключится." else "")
        StepField("Шагов за сегодня", manual) { manual = it }
        Primary("Сохранить вручную", manual.isNotEmpty()) { record(manual.toInt()) }
        if (count != null) TextButton({ record(null) }) { Text("Убрать шаги за сегодня") }
    }
}

@Composable
private fun StepField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, { input ->
        val digits = input.filterNot { it.isWhitespace() }
        if (digits.length <= 6 && digits.all { it in '0'..'9' }) onChange(digits)
    },
        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
