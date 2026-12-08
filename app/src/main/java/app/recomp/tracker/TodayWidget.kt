package app.recomp.tracker

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.recomp.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

private data class WidgetData(
    val header: String,
    val mode: WeekMode,
    val title: String,
    val sub: String,
    val tasks: List<Task>,
    val dayDone: Int,
    val yearFrac: Float,
    val yearText: String,
    val canStart: Boolean,
)

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(180.dp, 110.dp), DpSize(250.dp, 110.dp), DpSize(250.dp, 220.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { load(context) }
        provideContent { Content(data) }
    }

    private fun load(ctx: Context): WidgetData? {
        val st = Store.load(ctx) ?: return null
        val today = LocalDate.now()
        val s = st.settings
        val h = Store.healthToday(ctx, today)
        val tasks = Plan.todayTasks(st, today, h)
        val mode = Plan.mode(st, today)
        val kind = Plan.dayKind(s, today)
        val lifted = st.sessions.any { it.date == today }
        val (title, sub) = when {
            kind == DayKind.LIFT && lifted -> "Lift done" to "Nice work. Hit protein and steps."
            kind == DayKind.LIFT && mode == WeekMode.RED -> "10-minute session" to "Or a walk. Anything counts."
            kind == DayKind.LIFT -> {
                val p = Plan.plannedSession(st, today)
                "${p.title} · ${p.minutes} min" to p.exercises.filter { it.lift.main }.joinToString(" · ") { "${Plan.shortName(it.lift)} ${Plan.fmt(it.weight)}" }
            }
            kind == DayKind.SWIM && mode == WeekMode.GREEN -> Plan.swimPlan(s, today).let { "Swim · ${it.minutes} min" to it.goal }
            else -> "Rest day" to "Walk on your calls, hit protein."
        }
        val lost = (s.startWeightLb - (Plan.sevenDayAvg(st, today) ?: s.startWeightLb)).coerceAtLeast(0.0)
        return WidgetData(
            header = today.format(DateTimeFormatter.ofPattern("EEE")) + " · Week ${Plan.week(s, today)}",
            mode = mode, title = title, sub = sub, tasks = tasks,
            dayDone = tasks.count { it.done },
            yearFrac = Plan.yearProgress(st, today).toFloat(),
            yearText = "${Plan.fmt(Plan.round1(lost))} of ${Plan.fmt(s.startWeightLb - s.goalWeightLb)} lb",
            canStart = kind == DayKind.LIFT && !lifted,
        )
    }

    @Composable
    private fun Content(d: WidgetData?) {
        val ink = ColorProvider(Color(0xFF12161C))
        val muted = ColorProvider(Color(0xFF535B66))
        val track = ColorProvider(Color(0xFFE6E9EE))
        val root = GlanceModifier.fillMaxSize().cornerRadius(22.dp).background(Color.White).padding(14.dp)
            .clickable(actionStartActivity<MainActivity>())
        if (d == null) {
            Column(root) { Text("Open Recomp to set up your plan", style = TextStyle(color = ink, fontSize = 15.sp)) }
            return
        }
        val size = LocalSize.current
        val tall = size.height >= 200.dp
        val wide = size.width >= 240.dp
        Column(root) {
            if (wide) Row(GlanceModifier.fillMaxWidth()) {
                Text(d.header, style = TextStyle(color = muted, fontSize = 12.sp), modifier = GlanceModifier.defaultWeight())
                Text("${d.mode.label} week", style = TextStyle(color = muted, fontSize = 12.sp))
            }
            Text(d.title, style = TextStyle(color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(d.sub, style = TextStyle(color = ink, fontSize = 13.sp), maxLines = if (wide) 1 else 2)
            if (tall) {
                Spacer(GlanceModifier.height(6.dp))
                d.tasks.filter { it.id != "session" && it.id != "swim" }.take(4).forEach { t ->
                    val rowMod = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
                        .let { if (t.id == "protein") it.clickable(actionRunCallback<ToggleProtein>(actionParametersOf())) else it }
                    Row(rowMod, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (t.done) "●" else "○", style = TextStyle(color = ink, fontSize = 14.sp))
                        Spacer(GlanceModifier.width(8.dp))
                        Text(t.title, style = TextStyle(color = ink, fontSize = 13.sp), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                        Text(t.subtitle.substringBefore(" ·"), style = TextStyle(color = muted, fontSize = 12.sp), maxLines = 1)
                    }
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth()) {
                Text("Today", style = TextStyle(color = muted, fontSize = 12.sp), modifier = GlanceModifier.defaultWeight())
                Text("${d.dayDone} of ${d.tasks.size}", style = TextStyle(color = muted, fontSize = 12.sp))
            }
            LinearProgressIndicator(
                progress = if (d.tasks.isEmpty()) 0f else d.dayDone.toFloat() / d.tasks.size,
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = ColorProvider(Color(0xFF3D6BFF)), backgroundColor = track,
            )
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                Text("Year", style = TextStyle(color = muted, fontSize = 12.sp), modifier = GlanceModifier.defaultWeight())
                Text(d.yearText, style = TextStyle(color = muted, fontSize = 12.sp))
            }
            LinearProgressIndicator(
                progress = d.yearFrac,
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = ink, backgroundColor = track,
            )
        }
    }

    companion object {
        suspend fun refreshAll(ctx: Context) {
            runCatching { TodayWidget().updateAll(ctx) }
        }
    }
}

/** Ticking protein on the widget marks today's protein as hit without opening the app. */
class ToggleProtein : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        withContext(Dispatchers.IO) {
            val st = Store.load(context) ?: return@withContext
            val today = LocalDate.now()
            val d = st.days[today] ?: DayLog(today)
            Store.save(context, st.copy(days = st.days + (today to d.copy(proteinHit = !d.proteinHit))))
        }
        TodayWidget().updateAll(context)
    }
}
