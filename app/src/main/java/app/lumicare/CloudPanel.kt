package app.lumicare

import android.app.Activity
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

// Не записываем адрес, результат Google или токен в saved instance state.
internal class CloudLogin : ViewModel() {
    var pending by mutableStateOf<CloudOwner?>(null)
    var working by mutableStateOf(false)
    var awaitingAccount by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    fun runAction(action: suspend () -> Unit) {
        if (working) return
        error = null
        working = true
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = cloudError(e)
                awaitingAccount = false
            } finally {
                working = false
            }
        }
    }

    suspend fun identify(context: Context, result: AuthorizationResult) {
        val token = result.cloudToken()
        pending = onCloudNetwork(context) { guard -> CloudDrive(token, guard).owner() }
    }
}

@Composable
fun CloudPanel() {
    val context = LocalContext.current
    val app = context.applicationContext
    val login = viewModel<CloudLogin>()
    val state by CloudSync.status.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (!login.awaitingAccount) return@rememberLauncherForActivityResult
        login.awaitingAccount = false
        if (result.resultCode == Activity.RESULT_OK) {
            login.runAction {
                val account = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
                login.identify(app, account)
            }
        } else login.error = "Вход отменен. Настройки не изменены."
    }

    fun authorize() = login.runAction {
        val response = onCloudNetwork(app) {
            Identity.getAuthorizationClient(context).authorize(cloudAuth(state.email)).await()
        }
        if (response.hasResolution()) {
            if (!cloudOnline(app)) throw CloudOffline()
            val intent = checkNotNull(response.pendingIntent)
            login.awaitingAccount = true
            launcher.launch(IntentSenderRequest.Builder(intent).build())
        } else login.identify(app, response)
    }

    login.pending?.let { owner ->
        var nutrition by remember(owner) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { login.pending = null },
            title = { Text("Объединить дневники?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(owner.emailAddress, fontWeight = FontWeight.Bold)
                    Text("Данные этого телефона объединятся с копиями в скрытой папке LumiCare на Google Диске. При изменениях на разных устройствах важны дата и время на них.")
                    Text("В копию входят анкета, цели, питомец, ширина ладони, напитки, активность, сон, уход за собой, алкоголь, оценки настроения и сил, симптомы, витамины и лекарства с расписанием.")
                    Text("Копия хранится без дополнительного сквозного шифрования. Шаги, заметки, история курения, фото, разрешения Health Connect и напоминания остаются на устройстве.")
                    Row(
                        Modifier.fillMaxWidth().toggleable(nutrition, role = Role.Checkbox, onValueChange = { nutrition = it })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(checked = nutrition, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text("Разрешаю синхронизировать данные о питании с Google Диском, включая калории из Health Connect.", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = nutrition, onClick = {
                    login.pending = null
                    login.runAction { CloudSync.connect(app, owner) }
                }) { Text("Объединить") }
            },
            dismissButton = { TextButton(onClick = { login.pending = null }) { Text("Отмена") } }
        )
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Отключить Google Диск?") },
        text = { Text("Дневник останется на телефоне, копии на Диске сохранятся. Новые правки с этого устройства перестанут отправляться.") },
        confirmButton = {
            TextButton(onClick = {
                leaving = false
                login.runAction { CloudSync.disconnect(app) }
            }) { Text("Отключить") }
        },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Отмена") } }
    )

    Surface(Modifier.fillMaxWidth(), color = Color.White, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.CloudSync, null, tint = MaterialTheme.colorScheme.primary)
                Text("Google Диск", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            state.email?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            val busy = login.working || login.awaitingAccount
            Text(when {
                busy -> "Проверяем доступ к аккаунту…"
                login.error != null -> login.error.orEmpty()
                else -> state.message
            }, style = MaterialTheme.typography.bodyMedium)
            if (busy || state.working) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.syncedAt?.let {
                val timestamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
                Text("Последний обмен · $timestamp", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                if (state.email == null) "Подключи один аккаунт на своих устройствах, чтобы вести общий дневник."
                else "Без интернета и в роуминге изменения ждут в очереди на телефоне.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = {
                    if (state.email == null || state.restore) authorize()
                    else {
                        login.error = null
                        CloudSync.resume(app)
                    }
                },
                enabled = !busy && !state.working,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(when {
                    state.email == null -> "Выбрать аккаунт Google"
                    state.restore -> "Восстановить доступ"
                    else -> "Синхронизировать"
                })
            }
            if (state.email != null) {
                TextButton(onClick = { leaving = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Отключить синхронизацию")
                }
            }
        }
    }
}
