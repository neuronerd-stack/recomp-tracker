package app.recomp.tracker

import android.content.Context
import app.recomp.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

/** Everything lives in two JSON files in the app's private storage. Nothing leaves the phone. */
object Store {
    private const val STATE = "state.json"
    private const val HEALTH = "health.json"
    private val lock = Any()

    fun exists(ctx: Context) = File(ctx.filesDir, STATE).exists()

    fun load(ctx: Context): AppState? = synchronized(lock) {
        val f = File(ctx.filesDir, STATE)
        if (!f.exists()) return null
        runCatching { stateFromJson(JSONObject(f.readText())) }.getOrNull()
    }

    fun save(ctx: Context, st: AppState) = synchronized(lock) {
        val f = File(ctx.filesDir, STATE)
        val tmp = File(ctx.filesDir, "$STATE.tmp")
        tmp.writeText(stateToJson(st).toString())
        tmp.renameTo(f)
    }

    fun exportJson(st: AppState): String = stateToJson(st).toString(2)

    // ---------- cached Health Connect data, so the widget can draw without reading again ----------

    data class HealthCache(
        val date: LocalDate,
        val today: HealthDay,
        val stepsByDay: Map<LocalDate, Long>,
        val syncedAt: Long,
    )

    fun loadHealth(ctx: Context): HealthCache? = synchronized(lock) {
        val f = File(ctx.filesDir, HEALTH)
        if (!f.exists()) return null
        runCatching {
            val o = JSONObject(f.readText())
            val t = o.getJSONObject("today")
            val steps = o.optJSONObject("stepsByDay") ?: JSONObject()
            HealthCache(
                date = LocalDate.parse(o.getString("date")),
                today = HealthDay(
                    steps = t.optLongOrNull("steps"), proteinG = t.optDoubleOrNull("proteinG"),
                    calories = t.optDoubleOrNull("calories"), weightLb = t.optDoubleOrNull("weightLb"),
                    bodyFatPct = t.optDoubleOrNull("bodyFatPct"), sleepMinutes = t.optLongOrNull("sleepMinutes"),
                    swimMinutes = t.optLongOrNull("swimMinutes"),
                ),
                stepsByDay = steps.keys().asSequence().associate { LocalDate.parse(it) to steps.getLong(it) },
                syncedAt = o.optLong("syncedAt"),
            )
        }.getOrNull()
    }

    fun saveHealth(ctx: Context, c: HealthCache) = synchronized(lock) {
        val t = JSONObject()
        c.today.steps?.let { t.put("steps", it) }
        c.today.proteinG?.let { t.put("proteinG", it) }
        c.today.calories?.let { t.put("calories", it) }
        c.today.weightLb?.let { t.put("weightLb", it) }
        c.today.bodyFatPct?.let { t.put("bodyFatPct", it) }
        c.today.sleepMinutes?.let { t.put("sleepMinutes", it) }
        c.today.swimMinutes?.let { t.put("swimMinutes", it) }
        val steps = JSONObject()
        c.stepsByDay.forEach { (d, n) -> steps.put(d.toString(), n) }
        val o = JSONObject().put("date", c.date.toString()).put("today", t).put("stepsByDay", steps).put("syncedAt", c.syncedAt)
        File(ctx.filesDir, HEALTH).writeText(o.toString())
    }

    /** Today's health numbers, or empty if the cache is from another day. */
    fun healthToday(ctx: Context, today: LocalDate): HealthDay =
        loadHealth(ctx)?.takeIf { it.date == today }?.today ?: HealthDay()

    // ---------- JSON mapping ----------

    private fun JSONObject.optDoubleOrNull(k: String) = if (has(k) && !isNull(k)) getDouble(k) else null
    private fun JSONObject.optLongOrNull(k: String) = if (has(k) && !isNull(k)) getLong(k) else null
    private fun JSONObject.optIntOrNull(k: String) = if (has(k) && !isNull(k)) getInt(k) else null
    private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    private fun settingsToJson(s: Settings) = JSONObject()
        .put("startDate", s.startDate.toString())
        .put("startWeightLb", s.startWeightLb).put("goalWeightLb", s.goalWeightLb)
        .put("liftDays", JSONArray(s.liftDays.map { it.name }))
        .put("swimDays", JSONArray(s.swimDays.map { it.name }))
        .put("barLb", s.barLb)
        .put("plates", JSONArray(s.plates))
        .put("baselineSteps", s.baselineSteps).put("stepsCap", s.stepsCap)
        .put("proteinG", s.proteinG).put("caloriesTarget", s.caloriesTarget)
        .put("startLifts", JSONObject().apply { s.startLifts.forEach { (l, w) -> put(l.name, w) } })

    private fun settingsFromJson(o: JSONObject): Settings {
        val d = Settings(startDate = LocalDate.parse(o.getString("startDate")))
        fun days(k: String, def: Set<DayOfWeek>) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { DayOfWeek.valueOf(a.getString(it)) }.toSet() } ?: def
        return d.copy(
            startWeightLb = o.optDouble("startWeightLb", d.startWeightLb),
            goalWeightLb = o.optDouble("goalWeightLb", d.goalWeightLb),
            liftDays = days("liftDays", d.liftDays),
            swimDays = days("swimDays", d.swimDays),
            barLb = o.optDouble("barLb", d.barLb),
            plates = o.optJSONArray("plates")?.let { a -> (0 until a.length()).map { a.getDouble(it) } } ?: d.plates,
            baselineSteps = o.optInt("baselineSteps", d.baselineSteps),
            stepsCap = o.optInt("stepsCap", d.stepsCap),
            proteinG = o.optInt("proteinG", d.proteinG),
            caloriesTarget = o.optInt("caloriesTarget", d.caloriesTarget),
            startLifts = o.optJSONObject("startLifts")?.let { j -> Lift.entries.filter { j.has(it.name) }.associateWith { j.getDouble(it.name) } }
                ?.let { Settings.DEFAULT_START + it } ?: d.startLifts,
        )
    }

    fun stateToJson(st: AppState): JSONObject = JSONObject()
        .put("version", 1)
        .put("settings", settingsToJson(st.settings))
        .put("lifts", JSONObject().apply {
            st.lifts.forEach { (l, s) -> put(l.name, JSONObject().put("weight", s.weight).put("reps", s.reps).put("fails", s.fails).put("anyMiss", s.anyMiss)) }
        })
        .put("sessions", JSONArray(st.sessions.map { s ->
            JSONObject().put("date", s.date.toString()).put("type", s.type.name).put("minimum", s.minimum)
                .put("exercises", JSONArray(s.exercises.map { e ->
                    JSONObject().put("lift", e.lift.name).put("weight", e.weight)
                        .put("sets", JSONArray(e.sets.map { JSONObject().put("reps", it.reps).put("target", it.target) }))
                }))
        }))
        .put("swims", JSONArray(st.swims.map { JSONObject().put("date", it.date.toString()).put("minutes", it.minutes).put("longest", it.longestNonstopSec).put("source", it.source) }))
        .put("weights", JSONArray(st.weights.map { w ->
            JSONObject().put("date", w.date.toString()).put("lb", w.lb).put("source", w.source).apply { w.bodyFatPct?.let { put("bf", it) } }
        }))
        .put("days", JSONArray(st.days.values.map {
            JSONObject().put("date", it.date.toString()).put("protein", it.proteinHit).put("walk", it.walkDone).put("review", it.reviewDone).put("measure", it.measurementsDone)
        }))
        .put("weekModes", JSONObject().apply { st.weekModes.forEach { (d, m) -> put(d.toString(), m.name) } })
        .put("measurements", JSONArray(st.measurements.map { m ->
            JSONObject().put("date", m.date.toString()).apply { m.waistIn?.let { put("waist", it) }; m.restingHr?.let { put("rhr", it) } }
        }))
        .apply { st.restartHandledFor?.let { put("restartHandledFor", it.toString()) } }

    fun stateFromJson(o: JSONObject): AppState {
        val settings = settingsFromJson(o.getJSONObject("settings"))
        val lj = o.optJSONObject("lifts") ?: JSONObject()
        val lifts = Lift.entries.associateWith { l ->
            lj.optJSONObject(l.name)?.let { LiftState(it.getDouble("weight"), it.optInt("reps", 5), it.optInt("fails", 0), it.optBoolean("anyMiss", false)) }
                ?: LiftState(settings.startLifts[l] ?: 0.0)
        }
        val modes = o.optJSONObject("weekModes")
        return AppState(
            settings = settings,
            lifts = lifts,
            sessions = o.optJSONArray("sessions").map { s ->
                SessionLog(LocalDate.parse(s.getString("date")), WorkoutType.valueOf(s.getString("type")), s.optBoolean("minimum"),
                    s.optJSONArray("exercises").map { e ->
                        ExerciseLog(Lift.valueOf(e.getString("lift")), e.getDouble("weight"), e.optJSONArray("sets").map { SetLog(it.getInt("reps"), it.getInt("target")) })
                    })
            },
            swims = o.optJSONArray("swims").map { SwimLog(LocalDate.parse(it.getString("date")), it.getInt("minutes"), it.optInt("longest"), it.optString("source", "Logged")) },
            weights = o.optJSONArray("weights").map { WeightEntry(LocalDate.parse(it.getString("date")), it.getDouble("lb"), it.optDoubleOrNull("bf"), it.optString("source", "Logged")) },
            days = o.optJSONArray("days").map {
                DayLog(LocalDate.parse(it.getString("date")), it.optBoolean("protein"), it.optBoolean("walk"), it.optBoolean("review"), it.optBoolean("measure"))
            }.associateBy { it.date },
            weekModes = modes?.keys()?.asSequence()?.associate { LocalDate.parse(it) to WeekMode.valueOf(modes.getString(it)) } ?: emptyMap(),
            measurements = o.optJSONArray("measurements").map { Measurement(LocalDate.parse(it.getString("date")), it.optDoubleOrNull("waist"), it.optIntOrNull("rhr")) },
            restartHandledFor = o.optString("restartHandledFor", "").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) },
        )
    }
}
