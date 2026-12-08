package app.recomp.core

import java.time.LocalDate

object Cues {
    fun forLift(l: Lift): List<String> = when (l) {
        Lift.SQUAT -> listOf(
            "Bar on your upper back, hands just outside shoulders",
            "Brace: big breath into your belly, then sit down between your heels",
            "Knees track over toes; hips just below knee height",
            "Drive up with chest and hips rising together",
        )
        Lift.BENCH -> listOf(
            "Safety pins set just below chest height",
            "Shoulder blades squeezed together, feet flat",
            "Lower to mid-chest with elbows about 45° from your body",
            "Press up and slightly back over your shoulders",
        )
        Lift.DEADLIFT -> listOf(
            "Bar stays touching your legs the whole way",
            "Back flat, chest up before you pull",
            "Hips and shoulders rise together",
            "Stand tall at the top; don't lean back",
        )
        Lift.OHP -> listOf(
            "Squeeze glutes, ribs down",
            "Bar close to your face, then push your head through",
            "Lock out over mid-foot",
        )
        Lift.ROW -> listOf(
            "Hand and knee on the bench, back flat",
            "Pull the dumbbell to your hip, not your chest",
            "Lower under control, full stretch at the bottom",
        )
        Lift.PULLUP -> listOf(
            "Start from a full hang",
            "Pull elbows down to your ribs",
            "Lower slowly, 2 seconds",
        )
        Lift.GOBLET -> listOf(
            "Hold the dumbbell at your chest, elbows inside knees",
            "Sit down between your heels",
            "Stand tall and squeeze at the top",
        )
        Lift.PLANK -> listOf(
            "Elbows under shoulders, body in one straight line",
            "Squeeze glutes and brace like you're about to be poked",
            "Breathe; stop when your hips sag",
        )
    }

    fun tip(l: Lift, st: AppState, d: LocalDate): String {
        val day = Plan.dayIndex(st.settings, d)
        return when (l) {
            Lift.DEADLIFT -> if (day < 14) "Learning weeks: treat it as practice and film one set from the side. If the bar sits low with small plates, set it on two stacked plates."
            else "Film one set from the side now and then: bar on legs, back flat, hips and shoulders together."
            Lift.SQUAT -> "Two warm-up sets with the empty bar first."
            Lift.BENCH -> "Superset with dumbbell rows during the rest."
            Lift.OHP -> if (day < 21) "If the last reps grind, do 3 × 5 with 20–25 lb dumbbells for 2–3 weeks, then return to the bar."
            else "Superset with band pull-ups during the rest."
            else -> ""
        }
    }

    fun accessoryTip(l: Lift): String = when (l) {
        Lift.ROW -> "Top of the range on all sets: move up one dumbbell."
        Lift.PULLUP -> "Band-assisted, then 3 slow negatives a set, then strict reps. Lighter band as you get stronger."
        Lift.GOBLET -> "Or walking lunges. 10 clean reps on both sets: next dumbbell up."
        Lift.PLANK -> "Skip if short on time."
        else -> ""
    }
}
