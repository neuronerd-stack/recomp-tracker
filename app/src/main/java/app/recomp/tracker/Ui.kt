package app.recomp.tracker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.recomp.core.Lift
import app.recomp.core.Plan
import app.recomp.core.Settings
import java.time.LocalDate

object Ui {
    val Bg = Color(0xFFF4F5F7)
    val Ink = Color(0xFF12161C)
    val Muted = Color(0xFF535B66)
    val Line = Color(0xFFDDE1E6)
    val Track = Color(0xFFE6E9EE)
    val Accent = Color(0xFF3D6BFF)
    val AccentText = Color(0xFF1F4FD8)
    val AccentSoft = Color(0xFFE9EEFF)
    val DarkLine = Color(0xFF2B323C)
    val DarkMuted = Color(0xFFC6CCD4)
    val Green = Color(0xFF2E8540)
    val Yellow = Color(0xFFD9A400)
    val Red = Color(0xFFC1121F)
}

@Composable
fun Card(modifier: Modifier = Modifier, dark: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(if (dark) 20.dp else 16.dp))
            .background(if (dark) Ui.Ink else Color.White).padding(if (dark) 20.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Bar(fraction: Double, color: Color = Ui.Accent, height: Dp = 8.dp, track: Color = Ui.Track) {
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height / 2)).background(color))
    }
}

@Composable
fun Title(text: String) = Text(text, fontSize = 32.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = Ui.Ink)

@Composable
fun Label(text: String, color: Color = Ui.Muted) = Text(text, fontSize = 14.sp, color = color)

@Composable
fun SpacedRow(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { left(); right() }
}

@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Ui.Accent) {
    Button(
        onClick = onClick, modifier = modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}

val ALL_PLATES = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5, 1.25)

/** Shared form for first-run setup and Settings. */
class SettingsForm(s: Settings) {
    var start by mutableStateOf(s.startDate.toString())
    var weight by mutableStateOf(Plan.fmt(s.startWeightLb))
    var goal by mutableStateOf(Plan.fmt(s.goalWeightLb))
    var protein by mutableStateOf(s.proteinG.toString())
    var calories by mutableStateOf(s.caloriesTarget.toString())
    var steps by mutableStateOf(s.baselineSteps.toString())
    var plates by mutableStateOf(s.plates.toSet())
    var lifts by mutableStateOf(listOf(Lift.SQUAT, Lift.BENCH, Lift.DEADLIFT, Lift.OHP).associateWith { Plan.fmt(s.startLifts[it] ?: 45.0) })

    fun toSettings(base: Settings): Settings? {
        val d = runCatching { LocalDate.parse(start.trim()) }.getOrNull() ?: return null
        return base.copy(
            startDate = d,
            startWeightLb = weight.toDoubleOrNull() ?: base.startWeightLb,
            goalWeightLb = goal.toDoubleOrNull() ?: base.goalWeightLb,
            proteinG = protein.toIntOrNull() ?: base.proteinG,
            caloriesTarget = calories.toIntOrNull() ?: base.caloriesTarget,
            baselineSteps = steps.toIntOrNull() ?: base.baselineSteps,
            plates = plates.sortedDescending().ifEmpty { base.plates },
            startLifts = base.startLifts + lifts.mapNotNull { (l, v) -> v.toDoubleOrNull()?.let { l to it } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsFields(f: SettingsForm, liftsEditable: Boolean) {
    OutlinedTextField(f.start, { f.start = it }, label = { Text("Plan start date (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumField("Start weight, lb", f.weight, { f.weight = it }, Modifier.weight(1f))
        NumField("Goal, lb", f.goal, { f.goal = it }, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumField("Protein, g", f.protein, { f.protein = it }, Modifier.weight(1f))
        NumField("Calories", f.calories, { f.calories = it }, Modifier.weight(1f))
    }
    NumField("Your usual daily steps today", f.steps, { f.steps = it })
    Label("Plates you own (decides the smallest jump)")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ALL_PLATES.forEach { p ->
            FilterChip(
                selected = p in f.plates,
                onClick = { f.plates = if (p in f.plates) f.plates - p else f.plates + p },
                label = { Text("${Plan.fmt(p)} lb") },
            )
        }
    }
    if (liftsEditable) {
        Label("Starting working weights (sets of 5)")
        f.lifts.forEach { (l, v) ->
            NumField(Plan.shortName(l) + ", lb", v, { f.lifts = f.lifts + (l to it) })
        }
    }
}

@Composable
fun SetupScreen(onStart: (Settings) -> Unit) {
    val form = remember { SettingsForm(Settings(startDate = LocalDate.now())) }
    var error by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Title("Set up your plan")
        Text("These come from your recomp plan. Change anything that's off; you can edit it later in Settings.", color = Ui.Muted, fontSize = 15.sp)
        SettingsFields(form, liftsEditable = true)
        if (error) Text("Check the start date: use YYYY-MM-DD.", color = Ui.Red)
        PrimaryButton("Start the plan", {
            val s = form.toSettings(Settings(startDate = LocalDate.now()))
            if (s == null) error = true else onStart(s)
        })
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun SettingsScreen(model: AppModel, connectHealth: () -> Unit, openHealthConnect: () -> Unit, share: (String) -> Unit) {
    val st = model.state ?: return
    val form = remember(st.settings) { SettingsForm(st.settings) }
    var saved by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Title("Settings")
        Card {
            Text("Sync", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            val available = remember { Health.available(ctx) }
            val n = model.grantedCount
            Text(
                when {
                    !available -> "Health Connect isn't installed. Tap Connect to get it."
                    n == 0 -> "Not connected. Connect to read weight from Renpho, steps, sleep and swims from Zepp, and protein and calories from MyFitnessPal."
                    n < Health.permissions.size -> "Partly connected ($n of ${Health.permissions.size} data types)."
                    else -> "Connected." + if (model.hasBackground) " Updates in the background every hour." else " Updates when you open the app; allow background reads for the widget to stay fresh."
                }, fontSize = 15.sp,
            )
            if (model.syncedAt > 0) Label("Last sync " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(model.syncedAt)))
            PrimaryButton(if (n == 0) "Connect Health Connect" else "Review permissions", { if (n == 0 || !model.hasBackground) connectHealth() else openHealthConnect() })
            Label("In each app, turn on its Health Connect sync: Renpho Health (Profile › Health Connect), Zepp (Profile › Add accounts › Health Connect), MyFitnessPal (Settings › Sync with Health Connect).")
        }
        Card {
            Text("Plan", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            SettingsFields(form, liftsEditable = st.sessions.isEmpty())
            PrimaryButton(if (saved) "Saved" else "Save", {
                form.toSettings(st.settings)?.let { model.updateSettings { _ -> it }; saved = true }
            }, color = Ui.Ink)
        }
        Card {
            Text("Your data", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text("Everything stays on this phone. Health Connect data is only read, never changed. Export a copy now and then as a backup.", fontSize = 15.sp)
            OutlinedButton(onClick = { share(model.exportJson()) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Export data (JSON)") }
        }
        Spacer(Modifier.height(24.dp))
    }
}
