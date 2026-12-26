package app.lumicare

import android.accounts.Account
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable

private const val ON_CHANGE = "lumicare.drive.refresh"
private const val HOURLY = "lumicare.drive.hourly"
private const val WAITING = "Ждем доступа в интернет без роуминга."

@Serializable
private data class CloudLink(
    val install: String = UUID.randomUUID().toString(),
    val owner: CloudOwner? = null,
    val lastSuccess: Long? = null
)

internal data class CloudStatus(
    val email: String? = null,
    val syncedAt: Long? = null,
    val working: Boolean = false,
    val restore: Boolean = false,
    val message: String = "Дневник хранится только на телефоне."
)

internal fun cloudAuth(email: String?) = AuthorizationRequest.builder()
    .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
    .setOptOutIncludingGrantedScopes(true)
    .apply {
        if (email == null) setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
        else setAccount(Account(email, "com.google"))
    }.build()

internal fun AuthorizationResult.cloudToken(): String {
    val scopes = grantedScopes
    if (hasResolution() || (DRIVE_SCOPE !in scopes && "https://www.googleapis.com/auth/drive.appfolder" !in scopes)) {
        throw CloudOwnerMismatch()
    }
    return accessToken?.takeIf { it.isNotEmpty() } ?: throw CloudOwnerMismatch()
}

internal fun cloudError(e: Exception): String = when (e) {
    is CloudOffline -> WAITING
    is CloudOwnerMismatch -> "Подтверди доступ к тому же аккаунту Google. Данные не отправлены."
    is CloudBadCopy, is IllegalArgumentException -> "Копия повреждена или создана другой версией. Обнови приложение и проверь данные."
    is CloudTooLarge -> "Копия больше 16 МиБ или 4 МиБ после сжатия. Отправка остановлена."
    is CloudHttp -> when {
        e.status == 401 -> "Войди снова, чтобы подтвердить доступ."
        e.quota || e.status == 429 -> "Достигнут лимит запросов. Повторим позже."
        e.status == 403 -> "Google Диск не разрешил доступ. Проверь разрешения и свободное место."
        else -> "Google Диск вернул код ${e.status}. Повторим позже."
    }
    is ApiException -> when (e.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> "Для этой сборки нужно настроить клиент OAuth Android и включить Drive API."
        CommonStatusCodes.CANCELED -> "Вход отменен."
        CommonStatusCodes.NETWORK_ERROR -> "Нет связи с Google."
        else -> "Проверь доступ к аккаунту и сервисы Google Play."
    }
    is IOException -> "Не удалось прочитать или записать данные. Повторим позже."
    else -> "Синхронизация недоступна. Проверь сервисы Google Play и разблокировку телефона."
}

object CloudSync {
    private val gate = Any()
    private val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serial = Mutex()
    private val constraints by lazy { Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_ROAMING).build() }
    private val statusState = MutableStateFlow(CloudStatus())
    internal val status = statusState.asStateFlow()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val updates: Flow<Unit> = changes.asSharedFlow()
    private var store: PrivateFile<CloudLink>? = null
    @Volatile private var link: CloudLink? = null

    // Вызывается под gate, включая холодный запуск процесса через WorkManager.
    private fun load(context: Context): CloudLink {
        link?.let { return it }
        val vault = PrivateFile(context, "drive", CloudLink.serializer()) { CloudLink() }
        val value = vault.read()
        store = vault
        link = value
        if (value.owner != null) {
            statusState.value = CloudStatus(value.owner.emailAddress, value.lastSuccess, message = "Синхронизация включена.")
        }
        return value
    }

    private fun save(value: CloudLink) {
        checkNotNull(store).write(value)
        link = value
    }

    internal suspend fun connect(context: Context, owner: CloudOwner) = withContext(Dispatchers.IO) {
        synchronized(gate) {
            val old = load(context)
            if (old.owner != null && owner.permissionId != old.owner.permissionId) throw CloudOwnerMismatch()
            save(old.copy(owner = owner))
            statusState.value = CloudStatus(owner.emailAddress, old.lastSuccess, message = "Подключено.")
            queue(context, schedule = true)
        }
    }

    internal suspend fun disconnect(context: Context) = withContext(Dispatchers.IO) {
        synchronized(gate) {
            val old = load(context)
            save(CloudLink(install = old.install))
            statusState.value = CloudStatus(message = "Синхронизация выключена. Копия в Google Диске сохранена.")
            WorkManager.getInstance(context).apply {
                cancelUniqueWork(ON_CHANGE)
                cancelUniqueWork(HOURLY)
            }
            Unit
        }
    }

    fun changed(context: Context) = request(context.applicationContext, schedule = false)
    fun resume(context: Context) = request(context.applicationContext, schedule = true)

    private fun request(context: Context, schedule: Boolean) {
        jobs.launch {
            synchronized(gate) {
                try {
                    queue(context, schedule)
                } catch (e: Exception) {
                    statusState.value = statusState.value.copy(message = cloudError(e))
                }
            }
        }
    }

    private fun queue(context: Context, schedule: Boolean) {
        if (load(context).owner == null || statusState.value.restore) return
        val manager = WorkManager.getInstance(context)
        if (schedule) {
            val hourly = PeriodicWorkRequestBuilder<CloudWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints).setInitialDelay(1, TimeUnit.HOURS).build()
            manager.enqueueUniquePeriodicWork(HOURLY, ExistingPeriodicWorkPolicy.KEEP, hourly)
        }
        if (schedule && statusState.value.working) return
        val note = if (cloudOnline(context)) "Обновление в очереди." else WAITING
        statusState.value = statusState.value.copy(message = note)
        // В параметрах задачи нет токенов, email или содержимого дневника.
        val work = OneTimeWorkRequestBuilder<CloudWorker>().setConstraints(constraints).build()
        manager.enqueueUniqueWork(ON_CHANGE, ExistingWorkPolicy.REPLACE, work)
    }

    // Периодический запуск и очередь изменений не должны отправлять разные версии одновременно.
    internal suspend fun exchange(context: Context): Boolean = serial.withLock {
        val active = synchronized(gate) { load(context) }
        val owner = active.owner ?: return@withLock true
        if (statusState.value.restore) return@withLock true
        fun checkLink() {
            if (link !== active) throw CancellationException("Сеанс завершен")
        }
        synchronized(gate) {
            checkLink()
            statusState.value = statusState.value.copy(working = true, message = "Сверяем данные…")
        }
        var token: String? = null
        try {
            val done = onCloudNetwork(context) { checkNetwork ->
                fun guard() { checkLink(); checkNetwork() }
                guard()
                val client = Identity.getAuthorizationClient(context)
                val access = client.authorize(cloudAuth(owner.emailAddress)).await().cloudToken()
                token = access
                val journal = JournalStore(context)
                exchangeCloud(
                    CloudDrive(access, ::guard), owner.permissionId, "lumicare-v1-${active.install}.json.gz",
                    read = { guard(); journal.read() },
                    integrate = { cloud ->
                        synchronized(gate) {
                            guard()
                            var modified = false
                            val latest = journal.update { current ->
                                current.merge(cloud).also { modified = current != it }
                            }
                            if (modified) changes.tryEmit(Unit)
                            latest
                        }
                    }
                )
            }
            currentCoroutineContext().ensureActive()
            synchronized(gate) {
                checkLink()
                if (done) {
                    val now = System.currentTimeMillis()
                    save(active.copy(lastSuccess = now))
                    statusState.value = CloudStatus(owner.emailAddress, now, message = "Дневник синхронизирован.")
                } else {
                    statusState.value = statusState.value.copy(message = "Обнаружены новые правки. Повторим обмен.")
                }
            }
            done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is CloudHttp && e.status == 401 && cloudOnline(context) && link === active) {
                token?.let {
                    Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(it).build())
                }
            }
            val restore = e is CloudOwnerMismatch ||
                (e is CloudHttp && (e.status == 401 || (e.status == 403 && !e.quota))) ||
                (e is ApiException && e.statusCode in setOf(
                    CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.DEVELOPER_ERROR
                ))
            synchronized(gate) {
                checkLink()
                statusState.value = statusState.value.copy(restore = restore, message = cloudError(e))
            }
            restore || e is CloudBadCopy || e is CloudTooLarge || e is IllegalArgumentException
        } finally {
            synchronized(gate) {
                if (link === active) statusState.value = statusState.value.copy(working = false)
            }
        }
    }
}

class CloudWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (CloudSync.exchange(applicationContext)) Result.success() else Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
