package app.recomp.tracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TodayScreen(model: AppModel, onStart: (PlannedSession) -> Unit, connectHealth: () -> Unit) {
    val st = model.state ?: return
    val s = st.settings
    val today = model.today
    val mode = Plan.mode(st, today)
    val kind = Plan.dayKind(s, today)
    val week = Plan.week(s, today)
    val tasks = model.tasks()
    val liftedToday = st.sessions.any { it.date == today }
    var weightDialog by remember { mutableStateOf(false) }
    var swimDialog by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SpacedRow(
                { Label(today.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())) + " · Week $week of 52") },
                { ModeChip(mode) { model.setMode(WeekMode.entries[(mode.ordinal + 1) % 3]) } },
            )
            Title(
                when {
                    kind == DayKind.LIFT && liftedToday -> "Lift done"
                    kind == DayKind.LIFT && mode == WeekMode.RED -> "Keep it tiny today"
                    kind == DayKind.LIFT -> "${Plan.plannedSession(st, today).title} today"
                    kind == DayKind.SWIM && mode == WeekMode.GREEN -> "Swim today"
                    else -> "Rest day"
                }
            )
        }

        model.restart?.let { r ->
            Card {
                Text(r.message, fontSize = 15.sp, color = Color(0xFF5A3B00))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { model.acceptRestart() }, modifier = Modifier.weight(1f)) { Text("Lower weights") }
                    OutlinedButton(onClick = { model.dismissRestart() }, modifier = Modifier.weight(1f)) { Text("Keep weights") }
                }
            }
        }

        if (model.grantedCount == 0) {
            Card {
                Text("Connect your apps", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Label("Weight from Renpho, steps and swims from Zepp, protein from MyFitnessPal, all through Health Connect.")
                OutlinedButton(onClick = connectHealth, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Connect") }
            }
        }

        when {
            kind == DayKind.LIFT && !liftedToday && mode != WeekMode.RED -> SessionCard(st, today, onStart)
            kind == DayKind.LIFT && !liftedToday -> Card(dark = true) {
                Text("Red week: one 10-minute session or a daily walk.", color = Color.White, fontSize = 16.sp)
                PrimaryButton("Start 10-minute session", { onStart(Plan.plannedSession(st, today, forceMinimum = true)) })
            }
            kind == DayKind.SWIM && mode == WeekMode.GREEN -> SwimCard(Plan.swimPlan(s, today)) { swimDialog = true }
            liftedToday -> Card(dark = true) {
                Text("Nice. Next lift: ${Plan.plannedSession(st, today).title} on your next lift day.", color = Color.White, fontSize = 16.sp)
            }
            else -> Card(dark = true) {
                val next = (1..7).map { today.plusDays(it.toLong()) }.firstOrNull { Plan.dayKind(s, it) == DayKind.LIFT }
                Text("Nothing scheduled. Walk on your calls and hit protein.", color = Color.White, fontSize = 16.sp)
                if (next != null) Text("Next: ${Plan.plannedSession(st, today).title} on ${next.format(DateTimeFormatter.ofPattern("EEEE"))}", color = Ui.DarkMuted, fontSize = 14.sp)
            }
        }

        if (Plan.isTrackingSprint(s, today)) {
            Card {
                Text("Tracking sprint week", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                val cal = model.health.calories
                Label("Log calories and protein in MyFitnessPal this week. Target about ${"%,d".format(s.caloriesTarget)} kcal." +
                    (cal?.let { " Today so far: ${"%,d".format(it.roundToInt())}." } ?: ""))
            }
        }
        if (Plan.isDeloadWeek(s, today)) {
            Card { Label("Deload and diet-break week: lifts at 90%, eat at maintenance (about 2,800 kcal). Benchmarks next week.") }
        }

        Text("Also today", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Card {
            tasks.filter { it.id != "session" && it.id != "swim" }.forEach { t ->
                TaskRow(t) {
                    when (t.id) {
                        "weigh" -> weightDialog = true
                        "protein", "review", "measure" -> model.toggleDay(t.id)
                    }
                }
            }
            val done = tasks.count { it.done }
            HorizontalDivider(color = Ui.Track)
            SpacedRow({ Text("Today", fontSize = 15.sp) }, { Text("$done of ${tasks.size}", fontWeight = FontWeight.SemiBold) })
            Bar(if (tasks.isEmpty()) 0.0 else done.toDouble() / tasks.size, Ui.Ink)
            val lost = s.startWeightLb - (Plan.sevenDayAvg(st, today) ?: s.startWeightLb)
            SpacedRow({ Text("Road to ${Plan.fmt(s.goalWeightLb)}", fontSize = 15.sp) },
                { Text("${Plan.fmt(Plan.round1(lost.coerceAtLeast(0.0)))} of ${Plan.fmt(s.startWeightLb - s.goalWeightLb)} lb", fontWeight = FontWeight.SemiBold) })
            Bar(Plan.yearProgress(st, today))
        }
        model.health.sleepMinutes?.let {
            Label("Sleep last night ${it / 60} h ${it % 60} min · goal 7 h" + if (it < 420) ". A fixed lights-out time helps." else "")
        }
    }

    if (weightDialog) NumberDialog("Today's weight (lb)", "", onDismiss = { weightDialog = false }) { v ->
        v.toDoubleOrNull()?.let { model.logWeight(it) }; weightDialog = false
    }
    if (swimDialog) SwimDialog(onDismiss = { swimDialog = false }) { m, l -> model.logSwim(m, l); swimDialog = false }
}

@Composable
fun ModeChip(mode: WeekMode, onClick: () -> Unit) {
    val c = when (mode) { WeekMode.GREEN -> Ui.Green; WeekMode.YELLOW -> Ui.Yellow; WeekMode.RED -> Ui.Red }
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).background(Color.White).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c))
        Text("${mode.label} week", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SessionCard(st: AppState, today: java.time.LocalDate, onStart: (PlannedSession) -> Unit) {
    val p = Plan.plannedSession(st, today)
    Card(dark = true) {
        SpacedRow(
            { Text("${p.minutes} min · ${p.exercises.size} exercises", color = Ui.DarkMuted, fontSize = 14.sp) },
            { if (p.deload) Text("Deload", color = Ui.DarkMuted, fontSize = 14.sp) },
        )
        p.exercises.forEach { e ->
            HorizontalDivider(color = Ui.DarkLine)
            SpacedRow(
                { Text(e.lift.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.widthIn(max = 180.dp)) },
                { Text("${e.scheme.substringBefore(" (")} · ${e.weightLabel}", color = Color.White, fontSize = 15.sp) },
            )
        }
        PrimaryButton("Start session", { onStart(p) })
        if (!p.minimum) OutlinedButton(
            onClick = { onStart(Plan.plannedSession(st, today, forceMinimum = true)) },
            modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF3A424D)),
        ) { Text("Short on time? 15-minute version", color = Color(0xFFE4E8ED)) }
    }
}

@Composable
fun SwimCard(sp: SwimPlan, onLog: () -> Unit) {
    Card(dark = true) {
        SpacedRow({ Text("Swim · ${sp.minutes} min", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            { Text(sp.stage, color = Ui.DarkMuted, fontSize = 14.sp) })
        Text(sp.workout, color = Color.White, fontSize = 15.sp)
        Text("Goal: ${sp.goal}", color = Ui.DarkMuted, fontSize = 14.sp)
        Text("Pool is warm: keep hard efforts short, bottle on deck. Missed it? A 30-minute brisk walk counts.", color = Ui.DarkMuted, fontSize = 14.sp)
        PrimaryButton("Log swim", onLog)
    }
}

@Composable
fun TaskRow(t: Task, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(if (t.done) Ui.Ink else Color.White)
                    .then(if (t.done) Modifier else Modifier.background(Color.Transparent)),
                contentAlignment = Alignment.Center,
            ) {
                if (t.done) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                else Box(Modifier.size(24.dp).clip(CircleShape).background(Ui.Track).padding(2.dp).clip(CircleShape).background(Color.White))
            }
            Column(Modifier.weight(1f)) {
                Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Label(t.subtitle + (t.source?.let { " · $it" } ?: ""))
            }
        }
        t.fraction?.let { if (!t.done) Bar(it) }
    }
}

@Composable
fun NumberDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { NumField("Value", v, { v = it }) },
        confirmButton = { TextButton(onClick = { onSave(v) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun SwimDialog(onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var minutes by remember { mutableStateOf("25") }
    var longest by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log swim") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Total minutes", minutes, { minutes = it })
                NumField("Longest nonstop (minutes, e.g. 1.5)", longest, { longest = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(minutes.toIntOrNull() ?: 0, ((longest.toDoubleOrNull() ?: 0.0) * 60).roundToInt())
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
