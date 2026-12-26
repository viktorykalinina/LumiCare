package app.lumicare

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DAILY = "lumicare.daily"
private const val TIPS = "lumicare.tips"
private const val SUPPORT = "lumicare.support"
private const val WORK = "lumicare.local.reminder"
private const val MORNING = "lumicare.local.morning"

private fun manager(context: Context) = checkNotNull(context.getSystemService(NotificationManager::class.java))

internal fun notificationAccess(context: Context, daily: Boolean): Boolean {
    if (Kids.active(context)) return false
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return false
    val service = manager(context)
    val channel = service.getNotificationChannel(if (daily) DAILY else TIPS)
    return service.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
}

private fun postReminder(context: Context, id: Int, message: String, generation: Long, silent: Boolean) {
    val daily = id == DAILY_ID
    val quiet = id == tipIds["support"]
    val channel = if (daily) DAILY else if (quiet) SUPPORT else TIPS
    val label = if (daily) "Дневник" else if (quiet) "Тихие подсказки" else "Важные подсказки"
    val service = manager(context)
    val importance = if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT
    service.createNotificationChannel(NotificationChannel(channel, label, importance).apply {
        lockscreenVisibility = Notification.VISIBILITY_SECRET
        if (quiet) {
            setSound(null, null)
            enableVibration(false)
        }
    })
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val open = PendingIntent.getActivity(
        context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_popup_reminder)
        .setContentTitle(if (daily) "Люми ждет тебя" else "Подсказка от Люми")
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setContentIntent(open)
        .setVisibility(NotificationCompat.VISIBILITY_SECRET)
        .setAutoCancel(true)
        .setOnlyAlertOnce(true)
        .setSilent(silent || quiet)
        .setLocalOnly(quiet)
        .setTimeoutAfter(TimeUnit.HOURS.toMillis(24))
        .build()
    fun publish() {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        // Смена режима и последний шаг публикации неделимы. Вход также убирает видимые карточки.
        synchronized(Kids) {
            if (generation == Kids.generation && notificationAccess(context, daily)) service.notify(id, notification)
        }
    }
    if (quiet) {
        // Повторно читаем согласие под той же блокировкой, что и при его отзыве.
        // Возвращаем исходные данные, поэтому файл не перезаписывается.
        PrivateFile(context, "personal", InjuryLog.serializer()) { InjuryLog() }.update { log ->
            if (log.message(LocalDate.now()) == message) publish()
            log
        }
    } else {
        publish()
    }
}

internal data class ReminderState(val plan: ReminderPlan? = null, val error: String? = null)

object Reminders {
    private val state = MutableStateFlow(ReminderState())
    internal val settings = state.asStateFlow()
    private val serial = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun resume(context: Context) = refresh(context.applicationContext)

    internal fun silence(context: Context) {
        manager(context).cancelAll()
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(WORK)
            cancelUniqueWork(MORNING)
        }
    }

    internal fun refresh(app: Context, finished: () -> Unit = {}) {
        scope.launch {
            try {
                reconcile(app)
            } finally {
                finished()
            }
        }
    }

    internal fun change(context: Context, edit: (ReminderPlan) -> ReminderPlan) {
        val app = context.applicationContext
        scope.launch { reconcile(app, edit = edit) }
    }

    private fun storage(context: Context) =
        PrivateFile(context, "reminders", ReminderPlan.serializer()) { ReminderPlan() }

    private fun advise(
        app: Context, kind: String, message: String, generation: Long,
        data: PrivateFile<ReminderPlan>, plan: ReminderPlan, now: ZonedDateTime
    ): ReminderPlan {
        val id = tipIds[kind] ?: return plan
        if (generation != Kids.generation || !plan.tips || !notificationAccess(app, daily = false)) return plan
        if (kind == "support" && manager(app).getNotificationChannel(SUPPORT)?.importance ==
            NotificationManager.IMPORTANCE_NONE) return plan
        val visible = manager(app).activeNotifications.any { it.id == id }
        return when (tipAction(kind, now.toLocalDate().toEpochDay(), plan.sent[id], visible)) {
            TipAction.SKIP -> plan
            TipAction.REFRESH -> {
                postReminder(app, id, message, generation, silent = true)
                plan
            }
            TipAction.POST -> {
                val next = plan.record(id, now)
                data.write(next)
                state.value = ReminderState(next)
                postReminder(app, id, message, generation, silent = visible)
                next
            }
        }
    }

    // Сначала фиксируем факт отправки. Если процесс будет остановлен, второй сигнал не прозвучит.
    // Текст подсказок в настройках и задачах WorkManager не хранится.
    fun tip(context: Context, kind: String, message: String) {
        if (kind !in tipIds) return
        val generation = Kids.generation
        if (message.isBlank() || Kids.active(context)) return
        val app = context.applicationContext
        scope.launch {
            serial.withLock {
                try {
                    if (generation != Kids.generation || Kids.active(app)) return@withLock
                    val data = storage(app)
                    advise(app, kind, message, generation, data, data.read(), ZonedDateTime.now())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    state.value = state.value.copy(error = "Не удалось показать подсказку. Проверь разрешения уведомлений.")
                }
            }
        }
    }

    internal suspend fun reconcile(
        context: Context, deliver: Boolean = false, morning: Boolean = false,
        edit: ((ReminderPlan) -> ReminderPlan)? = null
    ): Boolean = serial.withLock {
        try {
            val generation = Kids.generation
            synchronized(Kids) {
                if (Kids.active(context)) {
                    silence(context)
                    return@withLock true
                }
            }
            val data = storage(context)
            val previous = data.read()
            var plan = edit?.invoke(previous) ?: previous
            if (plan != previous) data.write(plan)
            state.value = ReminderState(plan)
            val now = ZonedDateTime.now()
            if (!plan.tips && (previous.tips || morning)) {
                tipIds.values.forEach { manager(context).cancel(it) }
                WorkManager.getInstance(context).cancelUniqueWork(MORNING)
            }
            if (plan.tips) {
                if (morning && !plan.morning(now).isAfter(now)) {
                    if (generation != Kids.generation || Kids.active(context)) return@withLock true
                    if (notificationAccess(context, daily = false) &&
                        JournalStore(context).read().hangover(now.toLocalDate())) {
                        plan = advise(context, "recovery", RECOVERY_TIP, generation, data, plan, now)
                    }
                    plan = plan.copy(morningChecked = now.toLocalDate().toEpochDay())
                    data.write(plan)
                    state.value = ReminderState(plan)
                }
                val work = PeriodicWorkRequestBuilder<MorningWorker>(1, TimeUnit.DAYS)
                    .setNextScheduleTimeOverride(plan.morning(now).toInstant().toEpochMilli()).build()
                val scheduled = synchronized(Kids) {
                    if (generation != Kids.generation || Kids.active(context)) return@withLock true
                    WorkManager.getInstance(context).enqueueUniquePeriodicWork(MORNING, ExistingPeriodicWorkPolicy.UPDATE, work)
                }
                scheduled.result.get(6, TimeUnit.SECONDS)
            }
            if (!plan.daily) {
                if (previous.daily || deliver) {
                    manager(context).cancel(DAILY_ID)
                    WorkManager.getInstance(context).cancelUniqueWork(WORK).result.get(6, TimeUnit.SECONDS)
                }
                return@withLock true
            }
            val due = plan.next(now)
            val allowed = notificationAccess(context, daily = true)
            if (deliver && allowed && !due.isAfter(now)) {
                plan = plan.record(DAILY_ID, now)
                data.write(plan)
                state.value = ReminderState(plan)
                postReminder(context, DAILY_ID, "Загляни в дневник и отметь, как прошел день.", generation, silent = false)
            }
            // Пересчитываем по настенным часам, чтобы время не уплывало из-за задержек Android и смены зоны.
            val next = if (!allowed && !due.isAfter(now)) plan.next(now.plusDays(1)) else plan.next(now)
            val work = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
                .setNextScheduleTimeOverride(next.toInstant().toEpochMilli()).build()
            val scheduled = synchronized(Kids) {
                if (generation != Kids.generation || Kids.active(context)) return@withLock true
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, work)
            }
            scheduled.result.get(6, TimeUnit.SECONDS)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state.value = state.value.copy(error = "Не удалось настроить напоминания. Разблокируй телефон и повтори попытку.")
            false
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (Reminders.reconcile(applicationContext, deliver = true)) Result.success() else Result.retry()
    }
}

class MorningWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (Reminders.reconcile(applicationContext, morning = true)) Result.success() else Result.retry()
    }
}

class ReminderClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) return
        val pending = goAsync()
        Reminders.refresh(context.applicationContext) { pending.finish() }
    }
}
