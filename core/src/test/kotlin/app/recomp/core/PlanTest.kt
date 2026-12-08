package app.recomp.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanTest {
    private val start = LocalDate.of(2026, 11, 16) // a Monday
    private val s = Settings(startDate = start)
    private fun fresh() = AppState.fresh(s)

    private fun doSession(st: AppState, d: LocalDate, hit: Boolean = true): AppState {
        val p = Plan.plannedSession(st, d)
        val log = SessionLog(d, p.type, p.minimum, p.exercises.map { e ->
            ExerciseLog(e.lift, e.weight, List(e.sets) { SetLog(if (hit) e.targetReps else e.targetReps - 1, e.targetReps) })
        })
        return Plan.applySession(st, log)
    }

    @Test fun alternatesAB() {
        var st = fresh()
        val types = mutableListOf<WorkoutType>()
        var d = start
        repeat(6) { types += Plan.plannedSession(st, d).type; st = doSession(st, d); d = d.plusDays(2) }
        assertEquals(listOf("A", "B", "A", "B", "A", "B"), types.map { it.name })
    }

    @Test fun squatAddsTenThenFive() {
        var st = fresh()
        // 3 sessions a week, A/B alternate. Squat on A sessions.
        val days = listOf(0, 2, 4, 7, 9, 11, 14, 16, 18, 21, 23, 25).map { start.plusDays(it.toLong()) }
        for (d in days) st = doSession(st, d)
        // A sessions on days 0,4,9,14,18,23 → +10 for days <21 (5 sessions) then +5 (1)
        assertEquals(60.0 + 50 + 5, st.lifts[Lift.SQUAT]!!.weight)
    }

    @Test fun benchFiveThenTwoAndHalf() {
        var st = fresh()
        var d = start
        repeat(12) { st = doSession(st, d); d = d.plusDays(if (it % 3 == 2) 3 else 2) }
        val bench = st.lifts[Lift.BENCH]!!.weight
        assertTrue(bench in 80.0..90.0, "bench $bench")
    }

    @Test fun deadliftCappedInLearningWeeks() {
        var st = fresh()
        var d = start
        repeat(6) { st = doSession(st, d); d = d.plusDays(2) }
        // B sessions on days 2,6,10 → 70,80,90; cap 95 in first 14 days
        assertEquals(90.0, st.lifts[Lift.DEADLIFT]!!.weight)
    }

    @Test fun missTwiceDropsTenPercent() {
        var st = fresh().let { it.copy(lifts = it.lifts + (Lift.SQUAT to LiftState(150.0))) }
        st = doSession(st, start, hit = false)
        assertEquals(150.0, st.lifts[Lift.SQUAT]!!.weight)
        st = doSession(st, start.plusDays(2)) // B
        st = doSession(st, start.plusDays(4), hit = false)
        assertEquals(135.0, st.lifts[Lift.SQUAT]!!.weight)
    }

    @Test fun plateMath() {
        assertEquals("Load 22.5 lb per side: 10 + 10 + 2.5", Plan.plateText(s.copy(plates = listOf(10.0, 5.0, 2.5)), 90.0))
        assertEquals("Empty bar (45 lb)", Plan.plateText(s, 45.0))
        assertEquals("Load 22.5 lb per side: 10 + 10 + 2.5", Plan.plateText(s.copy(plates = listOf(45.0, 25.0, 10.0, 5.0, 2.5)), 90.0))
    }

    @Test fun onlyFivePoundPlatesMeansTenPoundJumps() {
        val st = AppState.fresh(s.copy(plates = listOf(45.0, 25.0, 10.0, 5.0)))
        assertEquals(10.0, Plan.increment(st, Lift.BENCH, start))
    }

    @Test fun restartAfterTwoAndFourWeeks() {
        var st = doSession(fresh().let { it.copy(lifts = it.lifts + (Lift.SQUAT to LiftState(150.0))) }, start)
        assertNull(Plan.restartNeeded(st, start.plusDays(10)))
        val r = assertNotNull(Plan.restartNeeded(st, start.plusDays(16)))
        assertEquals(0.9, r.factor)
        st = Plan.applyRestart(st, r)
        assertNull(Plan.restartNeeded(st, start.plusDays(16)))
        assertEquals(0.8, Plan.restartNeeded(doSession(fresh(), start), start.plusDays(30))!!.factor)
    }

    @Test fun yellowWeekIsMinimum() {
        val st = fresh().copy(weekModes = mapOf(start to WeekMode.YELLOW))
        val p = Plan.plannedSession(st, start)
        assertTrue(p.minimum); assertEquals(2, p.exercises.size); assertEquals(15, p.minutes)
    }

    @Test fun stepsGoalRamps() {
        assertEquals(8000, Plan.stepsGoal(s, start))
        assertEquals(9000, Plan.stepsGoal(s, start.plusDays(14)))
        assertEquals(11000, Plan.stepsGoal(s, start.plusDays(300)))
    }

    @Test fun phase2DoubleProgression() {
        var st = fresh().let { it.copy(lifts = it.lifts + (Lift.SQUAT to LiftState(200.0, reps = 8))) }
        val d = start.plusDays(Plan.PHASE2_DAY.toLong() + 1)
        st = doSession(st, d)
        assertEquals(205.0, st.lifts[Lift.SQUAT]!!.weight); assertEquals(5, st.lifts[Lift.SQUAT]!!.reps)
    }

    @Test fun todayTasksOnLiftDay() {
        val t = Plan.todayTasks(fresh(), start, HealthDay(steps = 5240, proteinG = 112.0, weightLb = 229.4))
        assertEquals(listOf("weigh", "session", "steps", "protein"), t.map { it.id })
        assertTrue(t[0].done)
        assertEquals("Squat 60 · Bench 60", t[1].subtitle)
    }

    @Test fun swimStages() {
        assertEquals("Swim 2 min without stopping", Plan.swimPlan(s, start.plusDays(1)).goal)
        assertEquals("Swim 20 min without stopping", Plan.swimPlan(s, start.plusDays(7 * 14)).goal)
    }
}
