package app.recomp.tracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.recomp.core.*
import java.time.temporal.ChronoUnit

@Composable
fun ProgressScreen(model: AppModel) {
    val st = model.state ?: return
    val s = st.settings
    val today = model.today
    var weightDialog by remember { mutableStateOf(false) }
    var swimDialog by remember { mutableStateOf(false) }
    var waistDialog by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Title("Progress")

        // ----- weight -----
        val avg = Plan.sevenDayAvg(st, today)
        Card {
            SpacedRow({ Text("7-day average weight", fontSize = 15.sp) }, { Text(avg?.let { "${Plan.fmt(Plan.round1(it))} lb" } ?: "—", fontWeight = FontWeight.Bold) })
            WeightChart(st, today)
            val change = avg?.let { it - s.startWeightLb }
            val weeks = (ChronoUnit.DAYS.between(s.startDate, today) / 7.0).coerceAtLeast(1.0)
            Label(
                (change?.let { "${if (it <= 0) "−" else "+"}${Plan.fmt(Plan.round1(kotlin.math.abs(it)))} lb since start · ${Plan.fmt(Plan.round1(-it / weeks))} lb/week. " } ?: "") +
                    "Dashed line is the plan pace to ${Plan.fmt(s.goalWeightLb)} lb. Daily readings swing 2 to 4 lb; trust the average."
            )
            Bar(Plan.yearProgress(st, today), Ui.Ink)
            st.weights.lastOrNull { it.bodyFatPct != null }?.let { _ ->
                val month = st.weights.filter { it.bodyFatPct != null && it.date.isAfter(today.minusDays(30)) }.mapNotNull { it.bodyFatPct }
                if (month.isNotEmpty()) Label("Body fat, 30-day average: ${Plan.fmt(Plan.round1(month.average()))}% (scale estimate; watch the trend only)")
            }
            OutlinedButton(onClick = { weightDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Log weight by hand") }
        }

        // ----- this week -----
        val ws = Plan.weekStart(today)
        val weekDays = (0..6).map { ws.plusDays(it.toLong()) }.filter { !it.isAfter(today) }
        val sessions = st.sessions.count { !it.date.isBefore(ws) }
        val swims = st.swims.count { !it.date.isBefore(ws) }
        val protein = weekDays.count { d -> st.days[d]?.proteinHit == true || (d == today && (model.health.proteinG ?: 0.0) >= s.proteinG) }
        val stepVals = weekDays.mapNotNull { model.stepsByDay[it] }
        Card {
            Text("This week", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            SpacedRow({ Text("Lift sessions") }, { Text("$sessions of 3", fontWeight = FontWeight.SemiBold) })
            SpacedRow({ Text("Swims") }, { Text("$swims of 2", fontWeight = FontWeight.SemiBold) })
            SpacedRow({ Text("Protein days") }, { Text("$protein of 7", fontWeight = FontWeight.SemiBold) })
            SpacedRow({ Text("Average steps") }, { Text(if (stepVals.isEmpty()) "—" else "%,d".format(stepVals.average().toInt()), fontWeight = FontWeight.SemiBold) })
            Label("Sunday: rate the week green, yellow or red, and set next week's mode on the Today screen.")
        }

        // ----- lifts -----
        Card {
            Text("Lifts vs plan targets", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            listOf(Lift.SQUAT, Lift.BENCH, Lift.DEADLIFT, Lift.OHP).forEach { l ->
                val w = st.lifts[l]?.weight ?: 0.0
                val t = Plan.nextTarget(s, l, today)
                SpacedRow({ Text(Plan.shortName(l)) }, { Text("${Plan.fmt(w)} lb" + (t?.let { " / ${it.first}: ${it.second.first}–${it.second.last}" } ?: ""), fontWeight = FontWeight.SemiBold) })
                t?.let { Bar(w / it.second.first, Ui.Ink, 6.dp) }
            }
            val pu = lastReps(st, Lift.PULLUP)
            if (pu != null) Label("Pull-ups: best set last time $pu reps (band)")
        }

        // ----- swim -----
        Card {
            Text("Swimming", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            val best = st.swims.maxOfOrNull { it.longestNonstopSec } ?: 0
            SpacedRow({ Text("Longest nonstop") }, { Text(if (best == 0) "—" else "${best / 60} min ${best % 60} s", fontWeight = FontWeight.SemiBold) })
            SpacedRow({ Text("Swims logged") }, { Text("${st.swims.size}", fontWeight = FontWeight.SemiBold) })
            Label("Current goal: ${Plan.swimPlan(s, today).goal}")
            OutlinedButton(onClick = { swimDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Log swim") }
        }

        // ----- monthly -----
        Card {
            Text("Monthly check", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            val m = st.measurements.lastOrNull { it.waistIn != null }
            val first = st.measurements.firstOrNull { it.waistIn != null }
            SpacedRow({ Text("Waist at belly button") }, { Text(m?.waistIn?.let { "${Plan.fmt(it)} in" } ?: "—", fontWeight = FontWeight.SemiBold) })
            if (m != null && first != null && first !== m) Label("${Plan.fmt(Plan.round1(first.waistIn!! - m.waistIn!!))} in down since ${first.date}")
            Label("Waist and lifts are the most reliable signs the recomp is working. Take front, side and back photos the same day.")
            OutlinedButton(onClick = { waistDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Log waist") }
        }

        // ----- history -----
        if (st.sessions.isNotEmpty()) Card {
            Text("Recent sessions", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            st.sessions.takeLast(8).asReversed().forEach { ses ->
                Column {
                    Text("${ses.date} · ${if (ses.minimum) "Minimum " else "Lift "}${ses.type}", fontWeight = FontWeight.Medium)
                    Label(ses.exercises.filter { it.lift.main }.joinToString(" · ") { e ->
                        "${Plan.shortName(e.lift)} ${Plan.fmt(e.weight)} × ${e.sets.joinToString("/") { it.reps.toString() }}"
                    })
                }
            }
            TextButton(onClick = { confirmUndo = true }) { Text("Undo last session") }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (weightDialog) NumberDialog("Weight (lb)", "", { weightDialog = false }) { v -> v.toDoubleOrNull()?.let { model.logWeight(it) }; weightDialog = false }
    if (waistDialog) NumberDialog("Waist (inches)", "", { waistDialog = false }) { v -> v.toDoubleOrNull()?.let { model.logMeasurement(it, null) }; waistDialog = false }
    if (swimDialog) SwimDialog({ swimDialog = false }) { m, l -> model.logSwim(m, l); swimDialog = false }
    if (confirmUndo) AlertDialog(
        onDismissRequest = { confirmUndo = false },
        title = { Text("Undo last session?") },
        text = { Text("It is removed and weights are recalculated.") },
        confirmButton = { TextButton(onClick = { model.undoLastSession(); confirmUndo = false }) { Text("Undo") } },
        dismissButton = { TextButton(onClick = { confirmUndo = false }) { Text("Cancel") } },
    )
}

@Composable
fun WeightChart(st: AppState, today: java.time.LocalDate) {
    val s = st.settings
    val from = maxOf(s.startDate, today.minusDays(90))
    val pts = st.weights.filter { !it.date.isBefore(from) && !it.date.isAfter(today) }
    if (pts.size < 2) { Label("The chart appears after a few weigh-ins."); return }
    val days = ChronoUnit.DAYS.between(from, today).coerceAtLeast(1).toFloat()
    val planAt = { d: java.time.LocalDate ->
        val t = ChronoUnit.DAYS.between(s.startDate, d) / 364.0
        s.startWeightLb - (s.startWeightLb - s.goalWeightLb) * t.coerceIn(0.0, 1.0)
    }
    val avgs = pts.map { it.date to (Plan.sevenDayAvg(st, it.date) ?: it.lb) }
    val all = pts.map { it.lb } + avgs.map { it.second } + listOf(planAt(from), planAt(today))
    val lo = all.min() - 1; val hi = all.max() + 1
    val ink = Ui.Ink; val accent = Ui.Accent; val muted = Ui.Muted; val dotColor = Ui.Line
    Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = "Weight chart for the last ${days.toInt()} days" }) {
        fun x(d: java.time.LocalDate) = ChronoUnit.DAYS.between(from, d) / days * size.width
        fun y(v: Double) = ((hi - v) / (hi - lo) * size.height).toFloat()
        drawLine(muted, Offset(x(from), y(planAt(from))), Offset(x(today), y(planAt(today))), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
        pts.forEach { drawCircle(dotColor, 5f, Offset(x(it.date), y(it.lb))) }
        val path = Path()
        avgs.forEachIndexed { i, (d, v) -> if (i == 0) path.moveTo(x(d), y(v)) else path.lineTo(x(d), y(v)) }
        drawPath(path, accent, style = Stroke(width = 6f))
        drawCircle(ink, 7f, Offset(x(avgs.last().first), y(avgs.last().second)))
    }
}
