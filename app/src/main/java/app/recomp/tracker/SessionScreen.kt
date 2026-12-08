package app.recomp.tracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.recomp.core.*
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
fun SessionScreen(p: PlannedSession, st: AppState, onExit: () -> Unit, onFinish: (SessionLog) -> Unit) {
    var idx by remember { mutableIntStateOf(0) }
    // (exercise index, set index) -> reps done
    val reps = remember { mutableStateMapOf<Pair<Int, Int>, Int>() }
    var selected by remember { mutableStateOf<Int?>(null) }
    var restUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmExit by remember { mutableStateOf(false) }
    LaunchedEffect(restUntil) {
        while (System.currentTimeMillis() < restUntil) { now = System.currentTimeMillis(); delay(250) }
        now = System.currentTimeMillis()
    }

    val e = p.exercises[idx]
    val last = idx == p.exercises.lastIndex

    fun defaultReps(ex: PlannedExercise): Int = when (ex.lift) {
        Lift.ROW, Lift.GOBLET -> 10
        Lift.PLANK -> 30
        Lift.PULLUP -> lastReps(st, Lift.PULLUP) ?: 3
        else -> ex.targetReps
    }

    fun finish() {
        val logs = p.exercises.mapIndexedNotNull { i, ex ->
            val logged = (0 until ex.sets).mapNotNull { j -> reps[i to j] }
            if (logged.isEmpty()) return@mapIndexedNotNull null
            val sets = if (ex.lift.main) (0 until ex.sets).map { j -> SetLog(reps[i to j] ?: 0, ex.targetReps) }
            else logged.map { SetLog(it, ex.targetReps) }
            ExerciseLog(ex.lift, ex.weight, sets)
        }
        if (logs.isEmpty()) onExit() else onFinish(SessionLog(LocalDate.now(), p.type, p.minimum, logs))
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SpacedRow(
            { OutlinedButton(onClick = { if (reps.isEmpty()) onExit() else confirmExit = true }, modifier = Modifier.height(44.dp)) { Text("End") } },
            { Label("${p.title} · exercise ${idx + 1} of ${p.exercises.size}") },
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(e.lift.label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(e.weightLabel, fontSize = 64.sp, lineHeight = 66.sp, fontWeight = FontWeight.Bold)
            Label("${e.scheme} · ${e.delta}")
        }
        if (e.plates.isNotBlank()) {
            Text(e.plates, fontSize = 14.sp, color = Color(0xFF1A2C66),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.AccentSoft).padding(horizontal = 14.dp, vertical = 10.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            (0 until e.sets).forEach { j ->
                val r = reps[idx to j]
                val done = r != null
                val missed = done && e.lift.main && r!! < e.targetReps
                OutlinedButton(
                    onClick = {
                        if (!done) {
                            reps[idx to j] = defaultReps(e); selected = j
                            restUntil = System.currentTimeMillis() + 90_000
                        } else selected = j
                    },
                    modifier = Modifier.weight(1f).height(64.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(2.dp, if (selected == j) Ui.Accent else Ui.Ink),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = when { missed -> Color(0xFFFFE3E3); done -> Ui.Ink; else -> Color.White },
                        contentColor = if (done && !missed) Color.White else Ui.Ink,
                    ),
                    contentPadding = PaddingValues(4.dp),
                ) {
                    Text(if (done) "$r ${if (e.lift == Lift.PLANK) "s" else "reps"}" else "Set ${j + 1}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        val sel = selected
        if (sel != null && reps[idx to sel] != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("Set ${sel + 1}:")
                OutlinedButton(onClick = { reps[idx to sel] = (reps[idx to sel]!! - 1).coerceAtLeast(0) }, modifier = Modifier.size(48.dp), contentPadding = PaddingValues(0.dp)) { Text("−", fontSize = 20.sp) }
                Text("${reps[idx to sel]}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { reps[idx to sel] = reps[idx to sel]!! + 1 }, modifier = Modifier.size(48.dp), contentPadding = PaddingValues(0.dp)) { Text("+", fontSize = 20.sp) }
                TextButton(onClick = { reps.remove(idx to sel); selected = null }) { Text("Clear") }
            }
        }
        val restLeft = ((restUntil - now) / 1000).coerceAtLeast(0)
        Label(
            if (restLeft > 0) "Rest ${restLeft / 60}:${"%02d".format(restLeft % 60)}" + if (e.lift.main && idx % 2 == 0) "" else " · do the superset now"
            else "Tap a set when it's done. Missed reps? Tap it again and use − to fix the count."
        )

        Card {
            Text("Technique cues", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            e.cues.forEach { c ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("✓", color = Ui.Accent, fontWeight = FontWeight.Bold)
                    Text(c, fontSize = 15.sp, lineHeight = 21.sp)
                }
            }
            if (e.tip.isNotBlank()) Label(e.tip)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (idx > 0) OutlinedButton(onClick = { idx--; selected = null }, modifier = Modifier.height(52.dp)) { Text("Back") }
            PrimaryButton(
                if (last) "Finish session" else "Next: ${p.exercises[idx + 1].lift.label}",
                { if (last) finish() else { idx++; selected = null } },
                modifier = Modifier.weight(1f), color = Ui.Ink,
            )
        }
    }

    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false },
        title = { Text("End session?") },
        text = { Text("Save what you've logged so far, or discard it.") },
        confirmButton = { TextButton(onClick = { confirmExit = false; finish() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { confirmExit = false; onExit() }) { Text("Discard") } },
    )
}

fun lastReps(st: AppState, lift: Lift): Int? =
    st.sessions.asReversed().firstNotNullOfOrNull { s -> s.exercises.firstOrNull { it.lift == lift }?.sets?.maxOfOrNull { it.reps } }
