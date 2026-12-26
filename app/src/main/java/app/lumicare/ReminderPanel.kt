package app.lumicare

import android.Manifest
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.ZonedDateTime
import java.util.Locale

@Composable
fun ReminderPanel() {
    val context = LocalContext.current
    val state by Reminders.settings.collectAsStateWithLifecycle()
    var pendingDaily by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var dailyAllowed by remember { mutableStateOf(notificationAccess(context, true)) }
    var tipsAllowed by remember { mutableStateOf(notificationAccess(context, false)) }

    fun toggle(daily: Boolean, enabled: Boolean) {
        Reminders.change(context) { plan ->
            if (daily) plan.changeTime(ZonedDateTime.now(), enabled) else plan.copy(tips = enabled)
        }
    }
    fun refreshAccess() {
        dailyAllowed = notificationAccess(context, true)
        tipsAllowed = notificationAccess(context, false)
        if (dailyAllowed && tipsAllowed) denied = false
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val daily = pendingDaily
        pendingDaily = null
        refreshAccess()
        if (daily != null) {
            denied = !granted || !notificationAccess(context, daily)
            if (!denied) toggle(daily, true)
        }
    }
    LifecycleResumeEffect(Unit) {
        Reminders.resume(context)
        refreshAccess()
        onPauseOrDispose { }
    }
    fun change(daily: Boolean, enabled: Boolean) {
        when {
            !enabled || notificationAccess(context, daily) -> toggle(daily, enabled)
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> {
                pendingDaily = daily
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> denied = true
        }
    }

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = Color.White) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Notifications, null, tint = MaterialTheme.colorScheme.primary)
                Text("Напоминания", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            state.plan?.let { plan ->
                ReminderToggle("Заполнить дневник", "Раз в день по местному времени", plan.daily) { change(true, it) }
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Время · %02d:%02d".format(Locale.ROOT, plan.minute / 60, plan.minute % 60))
                }
                HorizontalDivider()
                ReminderToggle(
                    "Важные подсказки",
                    "После записи, до одного раза в день по каждой причине. О питании напоминаем раз в семь дней.",
                    plan.tips
                ) { change(false, it) }
                Text(
                    "Уведомления скрыты на экране блокировки. Android может немного задержать напоминание.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (denied || (plan.daily && !dailyAllowed) || (plan.tips && !tipsAllowed)) {
                    Text("Android запретил уведомления. Разреши их в настройках телефона и проверь переключатели.",
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        try {
                            context.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)))
                        }
                    }) { Text("Открыть настройки Android") }
                }
                if (picker) DisposableEffect(context) {
                    val dialog = TimePickerDialog(context, { _, h, m ->
                        Reminders.change(context) { it.changeTime(ZonedDateTime.now(), it.daily, h * 60 + m) }
                    }, plan.minute / 60, plan.minute % 60, true)
                    dialog.setOnDismissListener { picker = false }
                    dialog.show()
                    onDispose {
                        dialog.setOnDismissListener(null)
                        dialog.dismiss()
                    }
                }
            }
            state.error?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { Reminders.resume(context) }) { Text("Повторить") }
            }
        }
    }
}

@Composable
private fun ReminderToggle(title: String, note: String, checked: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = set)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(note, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
