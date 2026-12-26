package app.lumicare

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Sync(val text: String) {
    OFF("Импорт выключен"),
    BUSY("Читаем данные за сегодня…"),
    READY("Данные за сегодня обновлены"),
    EMPTY("В Health Connect нет калорий из «Худеем вместе» за сегодня. Прежний итог сохранен. Можно выбрать скриншот или отчет."),
    MISSING("Health Connect недоступен. На Android 9-13 его можно установить из Google Play. На Android 14 и новее проверь системные обновления."),
    DENIED("Нет доступа к питанию. Разреши чтение в Health Connect."),
    FAILED("Не удалось обновить данные. Сохранен предыдущий итог.")
}

internal fun Journal.refreshNutrition(target: LocalDate, total: Int?): Journal =
    if (!linked || total == null) this else update(target) { it.withImport(total) }

class CareModel(app: Application) : AndroidViewModel(app) {
    private val store = JournalStore(app)
    private val mutex = Mutex()
    private val localSupport = PrivateFile(app,"personal",InjuryLog.serializer()){ InjuryLog() }
    var injuries by mutableStateOf(InjuryLog())
        private set
    var injuryReady by mutableStateOf(false)
        private set

    fun saveInjuries(data:InjuryLog) {
        val app = getApplication<Application>()
        val target = date
        viewModelScope.launch {
            try {
                mutex.withLock {
                    val original=injuries
                    injuries=withContext(Dispatchers.IO) { localSupport.update { check(it==original);data } }
                    val message=data.message(target)
                    if (message==null) app.getSystemService(android.app.NotificationManager::class.java).cancel(526)
                    else if (original.message(target)!=message) Reminders.tip(app,"support",message)
                }
            } catch(e:CancellationException) {throw e}
            catch(_:Exception) {error="Отметка не сохранена. Попробуй перечитать данные."}
        }
    }
    var stepStatus by mutableStateOf(StepStatus.OFF)
        private set
    private var stepJob: Job? = null

    fun stepStatus(value: StepStatus) { stepStatus = value }
    fun stopSteps() { stepJob?.cancel() }
    fun setStepsLinked(enabled: Boolean) {
        stopSteps()
        if (!enabled) stepStatus = StepStatus.OFF
        save { it.copy(stepsLinked = enabled) }
    }

    fun refreshSteps() {
        stopSteps()
        if (journal?.stepsLinked != true) return
        val target = date
        stepJob = viewModelScope.launch {
            val app = getApplication<Application>()
            stepStatus = StepStatus.BUSY
            try {
                if (!StepsSource.available(app)) {
                    stepStatus = StepStatus.MISSING
                    return@launch
                }
                val total = withContext(Dispatchers.IO) {
                    if (!StepsSource.permitted(app)) throw SecurityException()
                    StepsSource.read(app, target)
                }
                if (target != date || target != LocalDate.now()) return@launch
                if (total == null) stepStatus = StepStatus.EMPTY
                else {
                    val ok = change { current ->
                        if (!current.stepsLinked) current
                        else current.update(target) { it.copy(steps = total) }
                    }
                    if (journal?.stepsLinked == true)
                        stepStatus = if (ok) StepStatus.READY else StepStatus.FAILED
                }
            } catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { stepStatus = StepStatus.DENIED }
            catch (_: Exception) { stepStatus = StepStatus.FAILED }
        }
    }

    private var fetch: Job? = null
    var journal by mutableStateOf<Journal?>(null)
        private set
    var date by mutableStateOf(LocalDate.now())
        private set
    var sync by mutableStateOf(Sync.OFF)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var advice by mutableStateOf<List<String>>(emptyList())

    init {
        load()
        viewModelScope.launch { CloudSync.updates.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            mutex.withLock {
                error = null
                try {
                    journal = withContext(Dispatchers.IO) { store.read() }
                    injuryReady=false
                    injuries=withContext(Dispatchers.IO) { localSupport.read() }
                    injuryReady=true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    error = "Не удалось открыть защищенный дневник. Данные не перезаписаны. Разблокируй устройство и повтори попытку."
                }
            }
        }
    }

    internal var highlight by mutableStateOf<Reaction?>(null)
        private set
    private var resetHighlight: Job? = null

    private fun react(before: Journal, next: Journal) {
        val now = System.currentTimeMillis()
        val added = next.reactions(date,now) - before.reactions(date,now).toSet()
        resetHighlight?.cancel()
        highlight = added.firstOrNull()
        if (highlight != null) resetHighlight = viewModelScope.launch {
            kotlinx.coroutines.delay(10_000)
            highlight = null
        }
    }

    private suspend fun change(edit: (Journal) -> Journal): Boolean = mutex.withLock {
        val before = journal ?: return@withLock false
        try {
            withContext(NonCancellable) {
                val next = withContext(Dispatchers.IO) {
                    store.update { original -> edit(original).markChanges(original) }
                }
                journal = next
                if (next != before) react(before,next)
                if (next != before && next.forCloud() != before.forCloud()) CloudSync.changed(getApplication())
            }
            true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            error = "Изменение не сохранено. Проверь свободное место и перечитай дневник."
            false
        }
    }

    fun save(edit: (Journal) -> Journal) {
        viewModelScope.launch { change(edit) }
    }

    fun setProfile(profile: Profile) {
        viewModelScope.launch {
            if (change { it.withProfile(date, profile) }) advice = profile.notes
        }
    }

    fun today(showHelp: Boolean = false, edit: (Day) -> Day) {
        val target = date
        viewModelScope.launch {
            val old = journal?.day(target) ?: return@launch
            if (change { it.update(target, edit) } && showHelp) {
                val snapshot = journal ?: return@launch
                val day = snapshot.day(target)
                val context = getApplication<Application>()
                advice = when {
                    old.intakes != day.intakes -> snapshot.medicationAlerts(target).also {
                        if (it.isNotEmpty() && old.intakes.size < day.intakes.size)
                            Reminders.tip(context, "overdose", OVERDOSE_TIP)
                    }
                    old.alcohol.size < day.alcohol.size -> snapshot.alcoholWarnings(target).also {
                        Reminders.tip(context, "alcohol", DRINK_TIP)
                    }
                    day.symptoms != old.symptoms || old.checkedIn != day.checkedIn || day.energy != old.energy || day.spirits != old.spirits -> day.copy(confirmed=false).guidance.also {
                        if (it.isNotEmpty()) Reminders.tip(context, "health", "Если тебе плохо, обратись за медицинской помощью. При резком ухудшении вызови экстренную помощь.")
                    }
                    day.confirmed -> (day.copy(symptoms=emptySet()).guidance + snapshot.foodAdvice(target)).also {
                        if (it.isNotEmpty()) Reminders.tip(context, "food", FOOD_TIP)
                    }
                    else -> emptyList()
                }
            }
        }
    }

    fun rollover() {
        val now = LocalDate.now()
        if (now != date) {
            date = now
            advice = emptyList()
            refresh()
            refreshSteps()
        }
    }

    fun stopRefresh() { fetch?.cancel() }

    fun disconnect() {
        stopRefresh()
        save { it.unlink(date) }
        sync = Sync.OFF
    }

    fun status(value: Sync) { sync = value }

    fun refresh() {
        stopRefresh()
        if (journal?.linked != true) return
        val target = date
        fetch = viewModelScope.launch {
            val context = getApplication<Application>()
            sync = Sync.BUSY
            try {
                if (!HvNutrition.available(context)) {
                    sync = Sync.MISSING
                    return@launch
                }
                val total = withContext(Dispatchers.IO) {
                    if (!HvNutrition.permitted(context)) throw SecurityException()
                    HvNutrition.read(context, target)
                }
                if (target != date || target != LocalDate.now()) return@launch
                val ok = change { current ->
                    current.refreshNutrition(target,total)
                }
                sync = when {
                    !ok -> Sync.FAILED
                    total == null -> Sync.EMPTY
                    else -> Sync.READY
                }
            } catch (e: CancellationException) { throw e }
            catch (_: SecurityException) { sync = Sync.DENIED }
            catch (_: Exception) { sync = Sync.FAILED }
        }
    }
}
