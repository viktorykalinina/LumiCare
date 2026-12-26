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
    EMPTY("За сегодня нет данных о питании. Проверь запись питания в Health Connect для «Худеем вместе»."),
    MISSING("Health Connect недоступен. На Android 9-13 его можно установить из Google Play. На Android 14 и новее проверь системные обновления."),
    DENIED("Нет доступа к питанию. Разреши чтение в Health Connect."),
    FAILED("Не удалось обновить данные. Сохранен предыдущий итог.")
}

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

    private suspend fun change(edit: (Journal) -> Journal): Boolean = mutex.withLock {
        val before = journal ?: return@withLock false
        try {
            withContext(NonCancellable) {
                val next = withContext(Dispatchers.IO) {
                    store.update { original -> edit(original).markChanges(original) }
                }
                journal = next
                if (next != before) CloudSync.changed(getApplication())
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
                    day.symptoms != old.symptoms || old.checkedIn != day.checkedIn -> day.copy(confirmed=false).guidance.also {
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
                    if (!current.linked) current
                    else current.update(target) { it.withImport(total) }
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
