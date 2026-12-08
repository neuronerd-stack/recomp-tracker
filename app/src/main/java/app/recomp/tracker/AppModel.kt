package app.recomp.tracker

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.recomp.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AppModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    var state by mutableStateOf(Store.load(app))
        private set
    var health by mutableStateOf(HealthDay())
        private set
    var stepsByDay by mutableStateOf<Map<LocalDate, Long>>(emptyMap())
        private set
    var syncedAt by mutableStateOf(0L)
        private set
    var grantedCount by mutableStateOf(0)
        private set
    var hasBackground by mutableStateOf(false)
        private set
    var restart by mutableStateOf<RestartInfo?>(null)
        private set
    var today by mutableStateOf(LocalDate.now())
        private set

    init { loadCache(); refresh() }

    private fun loadCache() {
        Store.loadHealth(ctx)?.let { c ->
            if (c.date == today) health = c.today
            stepsByDay = c.stepsByDay
            syncedAt = c.syncedAt
        }
    }

    fun refresh() {
        today = LocalDate.now()
        viewModelScope.launch {
            val g = runCatching { Health.granted(ctx) }.getOrDefault(emptySet())
            grantedCount = g.count { it in Health.permissions }
            hasBackground = Health.BACKGROUND in g
            if (state != null && grantedCount > 0) {
                withContext(Dispatchers.IO) { Health.syncAndStore(ctx) }
                state = Store.load(ctx)
                loadCache()
            }
            checkRestart()
            TodayWidget.refreshAll(ctx)
        }
    }

    private fun checkRestart() {
        val st = state ?: return
        restart = if (Plan.dayKind(st.settings, today) == DayKind.LIFT) Plan.restartNeeded(st, today) else null
    }

    private fun update(f: (AppState) -> AppState) {
        val st = state ?: return
        val n = f(st)
        state = n
        viewModelScope.launch(Dispatchers.IO) {
            Store.save(ctx, n)
            TodayWidget.refreshAll(ctx)
        }
    }

    fun setup(settings: Settings) {
        val st = AppState.fresh(settings).copy(weights = listOf(WeightEntry(settings.startDate, settings.startWeightLb)))
        state = st
        Store.save(ctx, st)
        refresh()
    }

    fun updateSettings(f: (Settings) -> Settings) = update { st ->
        val ns = f(st.settings)
        // If nothing has been logged yet, start weights follow the settings.
        if (st.sessions.isEmpty()) st.copy(settings = ns, lifts = ns.startLifts.mapValues { LiftState(it.value) }) else st.copy(settings = ns)
    }

    fun acceptRestart() {
        val r = restart ?: return
        update { Plan.applyRestart(it, r) }
        restart = null
    }

    fun dismissRestart() {
        update { it.copy(restartHandledFor = it.sessions.lastOrNull()?.date) }
        restart = null
    }

    fun setMode(m: WeekMode, weekOf: LocalDate = today) = update { it.copy(weekModes = it.weekModes + (Plan.weekStart(weekOf) to m)) }

    fun finishSession(log: SessionLog) = update { Plan.applySession(it, log) }

    fun toggleDay(id: String) = update { st ->
        val d = st.days[today] ?: DayLog(today)
        val nd = when (id) {
            "protein" -> d.copy(proteinHit = !d.proteinHit)
            "session" -> d.copy(walkDone = !d.walkDone)
            "review" -> d.copy(reviewDone = !d.reviewDone)
            "measure" -> d.copy(measurementsDone = !d.measurementsDone)
            else -> d
        }
        st.copy(days = st.days + (today to nd))
    }

    fun logWeight(lb: Double) = update { st ->
        st.copy(weights = (st.weights.filter { it.date != today } + WeightEntry(today, lb)).sortedBy { it.date })
    }

    fun logSwim(minutes: Int, longestSec: Int) = update { it.copy(swims = it.swims + SwimLog(today, minutes, longestSec)) }

    fun logMeasurement(waist: Double?, rhr: Int?) = update { st ->
        val d = st.days[today] ?: DayLog(today)
        st.copy(measurements = st.measurements + Measurement(today, waist, rhr), days = st.days + (today to d.copy(measurementsDone = true)))
    }

    fun undoLastSession() = update { st ->
        // Rebuild progression from scratch without the last session.
        val keep = st.sessions.dropLast(1)
        var n = AppState.fresh(st.settings).copy(
            swims = st.swims, weights = st.weights, days = st.days, weekModes = st.weekModes,
            measurements = st.measurements, restartHandledFor = st.restartHandledFor,
        )
        keep.forEach { n = Plan.applySession(n, it) }
        n
    }

    fun tasks(): List<Task> = state?.let { Plan.todayTasks(it, today, health) } ?: emptyList()

    fun exportJson(): String = state?.let { Store.exportJson(it) } ?: "{}"
}
