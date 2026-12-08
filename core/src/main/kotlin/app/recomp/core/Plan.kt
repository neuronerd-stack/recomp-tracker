package app.recomp.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PlannedExercise(
    val lift: Lift,
    val weight: Double,
    val sets: Int,
    val targetReps: Int,
    val scheme: String,
    val weightLabel: String,
    val delta: String,
    val plates: String,
    val cues: List<String>,
    val tip: String,
    val optional: Boolean,
)

data class PlannedSession(
    val type: WorkoutType,
    val minimum: Boolean,
    val deload: Boolean,
    val minutes: Int,
    val exercises: List<PlannedExercise>,
) {
    val title: String get() = if (minimum) "Minimum session ${type.name}" else "Lift ${type.name}"
}

data class SwimPlan(val minutes: Int, val stage: String, val workout: String, val goal: String)

data class RestartInfo(val gapDays: Long, val factor: Double, val message: String)

enum class DayKind { LIFT, SWIM, OFF }

data class Task(
    val id: String,
    val title: String,
    val subtitle: String,
    val done: Boolean,
    val source: String? = null,
    /** 0..1 for numeric goals, null for yes/no tasks. */
    val fraction: Double? = null,
)

object Plan {
    const val PHASE2_DAY = 16 * 7 // about month 4
    const val PHASE_WEEKS = 13 // 12 weeks + diet break/deload

    fun dayIndex(s: Settings, d: LocalDate) = ChronoUnit.DAYS.between(s.startDate, d)
    fun week(s: Settings, d: LocalDate): Int = (max(0L, dayIndex(s, d)) / 7 + 1).toInt()
    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun isPhase2(s: Settings, d: LocalDate) = dayIndex(s, d) >= PHASE2_DAY
    fun isDeloadWeek(s: Settings, d: LocalDate) = week(s, d) % PHASE_WEEKS == 0
    fun isTrackingSprint(s: Settings, d: LocalDate): Boolean {
        val w = week(s, d)
        return w <= 2 || (w > PHASE_WEEKS && (w - 1) % PHASE_WEEKS == 0)
    }

    fun mode(st: AppState, d: LocalDate): WeekMode = st.weekModes[weekStart(d)] ?: WeekMode.GREEN

    fun dayKind(s: Settings, d: LocalDate): DayKind = when (d.dayOfWeek) {
        in s.liftDays -> DayKind.LIFT
        in s.swimDays -> DayKind.SWIM
        else -> DayKind.OFF
    }

    fun nextType(st: AppState): WorkoutType =
        if (st.sessions.lastOrNull()?.type == WorkoutType.A) WorkoutType.B else WorkoutType.A

    // ---------- plates ----------

    fun plateStep(s: Settings) = s.smallestPlate * 2

    fun roundToPlates(s: Settings, w: Double): Double {
        val step = plateStep(s)
        val r = s.barLb + Math.round((w - s.barLb) / step) * step
        return max(s.barLb, r)
    }

    /** Greedy plates per side, e.g. "Load 22.5 lb per side: 10 + 10 + 2.5". */
    fun plateText(s: Settings, w: Double): String {
        val side = (w - s.barLb) / 2
        if (side <= 0.001) return "Empty bar (${fmt(s.barLb)} lb)"
        var left = side
        val used = mutableListOf<Double>()
        for (p in s.plates.sortedDescending()) {
            while (left + 1e-6 >= p) { used += p; left -= p }
        }
        val tail = if (left > 0.01) " (+${fmt(left)} you can't load)" else ""
        return "Load ${fmt(side)} lb per side: ${used.joinToString(" + ") { fmt(it) }}$tail"
    }

    fun fmt(x: Double): String = if (x % 1.0 == 0.0) x.toInt().toString() else
        (Math.round(x * 100) / 100.0).toString().trimEnd('0').trimEnd('.')

    // ---------- progression ----------

    fun increment(st: AppState, lift: Lift, d: LocalDate): Double {
        val s = st.settings
        val day = dayIndex(s, d)
        val raw = when (lift) {
            Lift.SQUAT -> if (day < 21) 10.0 else 5.0
            Lift.DEADLIFT -> if (st.lifts[lift]?.anyMiss == true) 5.0 else 10.0
            Lift.BENCH, Lift.OHP -> if (day < 28) 5.0 else 2.5
            else -> 5.0
        }
        val step = plateStep(s)
        return ceil(raw / step - 1e-9) * step
    }

    private val mainA = listOf(Lift.SQUAT, Lift.BENCH)
    private val mainB = listOf(Lift.DEADLIFT, Lift.OHP)

    fun mainLifts(t: WorkoutType) = if (t == WorkoutType.A) mainA else mainB

    fun plannedSession(st: AppState, d: LocalDate, type: WorkoutType = nextType(st), forceMinimum: Boolean = false): PlannedSession {
        val s = st.settings
        val mode = mode(st, d)
        val minimum = mode != WeekMode.GREEN || forceMinimum
        val deload = isDeloadWeek(s, d)
        val phase2 = isPhase2(s, d)
        val lifts = when (type) {
            WorkoutType.A -> listOf(Lift.SQUAT, Lift.BENCH, Lift.ROW, Lift.PLANK)
            WorkoutType.B -> listOf(Lift.DEADLIFT, Lift.OHP, Lift.PULLUP, Lift.GOBLET)
        }.let { if (minimum) it.take(2) else it }

        val ex = lifts.mapIndexed { i, lift ->
            val ls = st.lifts[lift] ?: LiftState(s.startLifts[lift] ?: 0.0)
            val optional = i == 3
            when {
                lift.main -> {
                    var w = ls.weight
                    if (deload) w = roundToPlates(s, w * 0.9)
                    val reps = if (phase2) ls.reps else 5
                    val sets = if (lift == Lift.DEADLIFT) 2 else 3
                    val last = lastWeight(st, lift)
                    val delta = when {
                        deload -> "Deload week: 90% of ${fmt(ls.weight)}"
                        last == null -> "First session"
                        w > last -> "+${fmt(w - last)} from last time"
                        w < last -> "${fmt(w - last)} from last time"
                        else -> "Same as last time: own it"
                    }
                    PlannedExercise(
                        lift, w, sets, reps,
                        scheme = if (phase2) "$sets × $reps (range 5–8)" else "$sets × 5",
                        weightLabel = "${fmt(w)} lb", delta = delta, plates = plateText(s, w),
                        cues = Cues.forLift(lift), tip = Cues.tip(lift, st, d), optional = false,
                    )
                }
                lift == Lift.ROW -> accessory(lift, ls, 3, 12, "3 × 8–12 each arm", "${fmt(ls.weight)} lb DB", optional)
                lift == Lift.GOBLET -> accessory(lift, ls, 2, 10, "2 × 10", "${fmt(ls.weight)} lb DB", optional)
                lift == Lift.PULLUP -> accessory(lift, ls, 3, 1, "3 × max clean", "Band", optional)
                else -> accessory(lift, ls, 2, 1, "2 × 30–45 s", "Body", optional)
            }
        }
        val minutes = when { mode == WeekMode.RED && !forceMinimum -> 10; minimum -> 15; else -> 35 }
        return PlannedSession(type, minimum, deload, minutes, ex)
    }

    private fun accessory(lift: Lift, ls: LiftState, sets: Int, target: Int, scheme: String, label: String, optional: Boolean) =
        PlannedExercise(
            lift, ls.weight, sets, target, scheme, label,
            delta = if (optional) "Skip if short on time" else "Superset: do these in the rest periods",
            plates = "", cues = Cues.forLift(lift), tip = Cues.accessoryTip(lift), optional = optional,
        )

    fun lastWeight(st: AppState, lift: Lift): Double? =
        st.sessions.asReversed().firstNotNullOfOrNull { s -> s.exercises.firstOrNull { it.lift == lift }?.weight }

    /** Records a finished session and moves every lift to its next weight. */
    fun applySession(st: AppState, log: SessionLog): AppState {
        val s = st.settings
        val deload = isDeloadWeek(s, log.date)
        val phase2 = isPhase2(s, log.date)
        val lifts = st.lifts.toMutableMap()
        for (e in log.exercises) {
            val cur = lifts[e.lift] ?: continue
            if (e.sets.isEmpty()) continue
            val hit = e.sets.all { it.hit }
            lifts[e.lift] = when {
                e.lift.main && deload -> cur
                e.lift.main && !phase2 -> progressPhase1(st, e.lift, cur, hit, log.date)
                e.lift.main -> progressPhase2(s, cur, e, hit)
                e.lift == Lift.ROW && e.sets.all { it.reps >= 12 } -> cur.copy(weight = cur.weight + 5)
                e.lift == Lift.GOBLET && e.sets.all { it.reps >= 10 } && e.sets.size >= 2 -> cur.copy(weight = cur.weight + 5)
                else -> cur
            }
        }
        return st.copy(lifts = lifts, sessions = st.sessions + log)
    }

    private fun progressPhase1(st: AppState, lift: Lift, cur: LiftState, hit: Boolean, d: LocalDate): LiftState {
        val s = st.settings
        if (hit) {
            var next = cur.weight + increment(st, lift, d)
            // Learn the deadlift: first 2 weeks stay between 60 and 95 lb.
            if (lift == Lift.DEADLIFT && dayIndex(s, d) < 14) next = min(next, 95.0)
            return cur.copy(weight = roundToPlates(s, next), fails = 0)
        }
        val fails = cur.fails + 1
        return if (fails >= 2) cur.copy(weight = roundToPlates(s, cur.weight * 0.9), fails = 0, anyMiss = true)
        else cur.copy(fails = fails, anyMiss = true)
    }

    private fun progressPhase2(s: Settings, cur: LiftState, e: ExerciseLog, hit: Boolean): LiftState {
        if (!hit) {
            val fails = cur.fails + 1
            return if (fails >= 2) cur.copy(weight = roundToPlates(s, cur.weight * 0.9), reps = 5, fails = 0, anyMiss = true)
            else cur.copy(fails = fails, anyMiss = true)
        }
        return if (cur.reps >= 8) cur.copy(weight = roundToPlates(s, cur.weight + 5), reps = 5, fails = 0)
        else cur.copy(reps = cur.reps + 1, fails = 0)
    }

    // ---------- restart protocol ----------

    fun restartNeeded(st: AppState, today: LocalDate): RestartInfo? {
        val last = st.sessions.lastOrNull() ?: return null
        if (st.restartHandledFor == last.date) return null
        val gap = ChronoUnit.DAYS.between(last.date, today)
        return when {
            gap >= 28 -> RestartInfo(gap, 0.8, "Back after $gap days. Weights dropped 20% and rebuild over 3 to 4 weeks. Restart the swim stage you were in, and run a two-week tracking sprint.")
            gap >= 14 -> RestartInfo(gap, 0.9, "Back after $gap days. Weights dropped 10% and climb back in about 2 weeks. Swim a third less, and run a one-week tracking sprint.")
            else -> null
        }
    }

    fun applyRestart(st: AppState, info: RestartInfo): AppState {
        val s = st.settings
        val lifts = st.lifts.mapValues { (lift, ls) ->
            if (lift.main) ls.copy(weight = max(s.barLb, roundToPlates(s, ls.weight * info.factor)), fails = 0) else ls
        }
        return st.copy(lifts = lifts, restartHandledFor = st.sessions.lastOrNull()?.date)
    }

    // ---------- cardio ----------

    fun stepsGoal(s: Settings, d: LocalDate): Int {
        val w = week(s, d)
        return min(s.stepsCap, s.baselineSteps + 2000 + 1000 * ((w - 1) / 2))
    }

    fun swimPlan(s: Settings, d: LocalDate): SwimPlan {
        val w = week(s, d)
        val long = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
        val min = if (long) 30 else 25
        return when {
            w <= 4 -> SwimPlan(min, "Weeks 1–4",
                if (long) "Drills, then easy single lengths. Build to 20 lengths in total."
                else "5 min breathing every 2–3 strokes, hips high. Kickboard and pull-buoy drills, then easy lengths, rest as needed.",
                "Swim 2 min without stopping")
            w <= 12 -> SwimPlan(min, "Weeks 5–12",
                if (long) "Build to 3 × 5 min nonstop." else "Sets of 4 lengths easy, 30 s rest.",
                "Swim 10 min without stopping")
            w <= 26 -> SwimPlan(min, "Weeks 13–26",
                if (long) "Longest nonstop swim; add 2 min a week." else "10 × 1 length fast, 30 s rest, then easy swimming.",
                "Swim 20 min without stopping")
            else -> SwimPlan(if (long) 40 else min, "Weeks 27–52",
                if (long) "30 to 40 min nonstop." else "8 × 2 min steady-hard, 30 s rest.",
                "Swim 30 to 40 min without stopping")
        }
    }

    // ---------- weight trend ----------

    fun sevenDayAvg(st: AppState, d: LocalDate): Double? {
        val xs = st.weights.filter { !it.date.isAfter(d) && it.date.isAfter(d.minusDays(7)) }.map { it.lb }
        return if (xs.isEmpty()) null else xs.average()
    }

    fun latestWeight(st: AppState): WeightEntry? = st.weights.maxByOrNull { it.date }

    /** 0..1 progress from start weight to goal weight using the 7-day average. */
    fun yearProgress(st: AppState, d: LocalDate): Double {
        val s = st.settings
        val avg = sevenDayAvg(st, d) ?: latestWeight(st)?.lb ?: return 0.0
        return ((s.startWeightLb - avg) / (s.startWeightLb - s.goalWeightLb)).coerceIn(0.0, 1.0)
    }

    // ---------- today's to-do ----------

    fun todayTasks(st: AppState, d: LocalDate, h: HealthDay): List<Task> {
        val s = st.settings
        val mode = mode(st, d)
        val log = st.days[d] ?: DayLog(d)
        val out = mutableListOf<Task>()

        val weighed = h.weightLb != null || st.weights.any { it.date == d }
        val wLabel = (h.weightLb ?: st.weights.lastOrNull { it.date == d }?.lb)?.let { "${fmt(round1(it))} lb" } ?: "After the bathroom, before coffee"
        out += Task("weigh", "Weigh-in", wLabel, weighed, if (h.weightLb != null) "Renpho" else null)

        val liftedToday = st.sessions.any { it.date == d }
        val swamToday = st.swims.any { it.date == d } || (h.swimMinutes ?: 0) >= 10
        when (dayKind(s, d)) {
            DayKind.LIFT -> {
                if (mode == WeekMode.RED) {
                    out += Task("session", "10-minute session or walk", "Anything counts this week", liftedToday || log.walkDone)
                } else {
                    val p = plannedSession(st, d)
                    val sub = p.exercises.filter { it.lift.main }.joinToString(" · ") { "${shortName(it.lift)} ${fmt(it.weight)}" }
                    out += Task("session", "${p.title} · ${p.minutes} min", sub, liftedToday)
                }
            }
            DayKind.SWIM -> if (mode == WeekMode.GREEN) {
                val sp = swimPlan(s, d)
                out += Task("swim", "Swim · ${sp.minutes} min", sp.goal, swamToday, if ((h.swimMinutes ?: 0) > 0) "Zepp" else null)
            }
            DayKind.OFF -> {}
        }

        val goal = stepsGoal(s, d)
        val steps = h.steps ?: 0
        out += Task("steps", "Walk ${"%,d".format(goal)} steps", if (h.steps != null) "${"%,d".format(steps)} so far" else "Walking pad on camera-off calls",
            steps >= goal, if (h.steps != null) "Zepp" else null, (steps.toDouble() / goal).coerceIn(0.0, 1.0))

        val prot = h.proteinG
        out += Task("protein", "Protein ${s.proteinG} g", if (prot != null) "${prot.roundToInt()} g logged" else "4 servings of about 40 g",
            log.proteinHit || (prot ?: 0.0) >= s.proteinG, if (prot != null) "MyFitnessPal" else null,
            prot?.let { (it / s.proteinG).coerceIn(0.0, 1.0) })

        if (d.dayOfWeek == DayOfWeek.SUNDAY) out += Task("review", "Weekly review · 10 min", "4 numbers, rate the week, pick next week's mode", log.reviewDone)
        if (d.dayOfMonth == 1) out += Task("measure", "Monthly check · 10 min", "Waist, photos, resting heart rate", log.measurementsDone)
        return out
    }

    fun shortName(l: Lift) = when (l) {
        Lift.SQUAT -> "Squat"; Lift.BENCH -> "Bench"; Lift.DEADLIFT -> "Deadlift"; Lift.OHP -> "Press"
        else -> l.label
    }

    fun round1(x: Double) = floor(x * 10 + 0.5) / 10

    // ---------- expected numbers (working sets of 5) ----------

    data class Target(val month3: IntRange, val month6: IntRange, val month12: IntRange)

    val targets = mapOf(
        Lift.SQUAT to Target(145..165, 175..195, 215..245),
        Lift.BENCH to Target(105..115, 125..140, 155..175),
        Lift.DEADLIFT to Target(175..205, 225..255, 285..315),
        Lift.OHP to Target(70..80, 85..95, 105..120),
    )

    fun nextTarget(s: Settings, lift: Lift, d: LocalDate): Pair<String, IntRange>? {
        val t = targets[lift] ?: return null
        val m = dayIndex(s, d) / 30.4
        return when {
            m < 3 -> "Month 3" to t.month3
            m < 6 -> "Month 6" to t.month6
            else -> "Month 12" to t.month12
        }
    }
}
