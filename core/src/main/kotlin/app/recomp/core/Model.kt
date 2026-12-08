package app.recomp.core

import java.time.DayOfWeek
import java.time.LocalDate

enum class Lift(val label: String, val barbell: Boolean, val main: Boolean) {
    SQUAT("Barbell back squat", true, true),
    BENCH("Bench press", true, true),
    DEADLIFT("Deadlift", true, true),
    OHP("Overhead press", true, true),
    ROW("One-arm dumbbell row", false, false),
    PULLUP("Band pull-up", false, false),
    GOBLET("Goblet squat", false, false),
    PLANK("Plank or dead bug", false, false),
}

enum class WorkoutType { A, B }

enum class WeekMode(val label: String) { GREEN("Green"), YELLOW("Yellow"), RED("Red") }

/** Progression state for one lift. For dumbbell lifts, weight is the dumbbell weight. */
data class LiftState(
    val weight: Double,
    /** Phase 2 rep target (5..8). Phase 1 always uses 5. */
    val reps: Int = 5,
    /** Consecutive sessions with missed reps at this weight. */
    val fails: Int = 0,
    /** True once any session of this lift had a missed rep (ends deadlift +10 jumps). */
    val anyMiss: Boolean = false,
)

data class SetLog(val reps: Int, val target: Int) {
    val hit: Boolean get() = reps >= target
}

data class ExerciseLog(val lift: Lift, val weight: Double, val sets: List<SetLog>)

data class SessionLog(
    val date: LocalDate,
    val type: WorkoutType,
    val minimum: Boolean,
    val exercises: List<ExerciseLog>,
)

data class SwimLog(val date: LocalDate, val minutes: Int, val longestNonstopSec: Int, val source: String = "Logged")

data class WeightEntry(val date: LocalDate, val lb: Double, val bodyFatPct: Double? = null, val source: String = "Logged")

data class DayLog(
    val date: LocalDate,
    val proteinHit: Boolean = false,
    val walkDone: Boolean = false,
    val reviewDone: Boolean = false,
    val measurementsDone: Boolean = false,
)

data class Measurement(val date: LocalDate, val waistIn: Double?, val restingHr: Int?)

data class Settings(
    val startDate: LocalDate,
    val startWeightLb: Double = 230.0,
    val goalWeightLb: Double = 170.0,
    val liftDays: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
    val swimDays: Set<DayOfWeek> = setOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY),
    val barLb: Double = 45.0,
    /** Plate sizes you own (lb), one pair each at least. */
    val plates: List<Double> = listOf(45.0, 25.0, 10.0, 5.0, 2.5, 1.25),
    val baselineSteps: Int = 6000,
    val stepsCap: Int = 11000,
    val proteinG: Int = 170,
    val caloriesTarget: Int = 2200,
    val startLifts: Map<Lift, Double> = DEFAULT_START,
) {
    val smallestPlate: Double get() = plates.minOrNull() ?: 5.0

    companion object {
        val DEFAULT_START = mapOf(
            Lift.SQUAT to 60.0, Lift.BENCH to 60.0, Lift.DEADLIFT to 60.0, Lift.OHP to 45.0,
            Lift.ROW to 30.0, Lift.PULLUP to 0.0, Lift.GOBLET to 30.0, Lift.PLANK to 0.0,
        )
    }
}

data class AppState(
    val settings: Settings,
    val lifts: Map<Lift, LiftState>,
    val sessions: List<SessionLog> = emptyList(),
    val swims: List<SwimLog> = emptyList(),
    val weights: List<WeightEntry> = emptyList(),
    val days: Map<LocalDate, DayLog> = emptyMap(),
    /** Keyed by the Monday of the week. */
    val weekModes: Map<LocalDate, WeekMode> = emptyMap(),
    val measurements: List<Measurement> = emptyList(),
    /** Date of the last session before a gap that has already been restart-adjusted. */
    val restartHandledFor: LocalDate? = null,
) {
    companion object {
        fun fresh(settings: Settings) = AppState(
            settings = settings,
            lifts = settings.startLifts.mapValues { LiftState(it.value) },
        )
    }
}

/** Data read from Health Connect for one day. Nulls mean "no data". */
data class HealthDay(
    val steps: Long? = null,
    val proteinG: Double? = null,
    val calories: Double? = null,
    val weightLb: Double? = null,
    val bodyFatPct: Double? = null,
    val sleepMinutes: Long? = null,
    val swimMinutes: Long? = null,
)
