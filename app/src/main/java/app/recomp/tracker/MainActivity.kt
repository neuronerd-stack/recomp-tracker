package app.recomp.tracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    private val requestHealth = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        model.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncWorker.schedule(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { model.refresh() }
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Ui.Accent, onPrimary = Color.White, background = Ui.Bg, surface = Color.White)) {
                Surface(Modifier.fillMaxSize(), color = Ui.Bg) {
                    App(
                        model,
                        connectHealth = { connectHealth() },
                        openHealthConnect = { openHealthConnect() },
                        share = { text -> share(text) },
                    )
                }
            }
        }
    }

    private fun connectHealth() {
        if (!Health.available(this)) {
            // Health Connect is built into Android 14+. On older phones, send people to install it.
            val uri = android.net.Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            return
        }
        lifecycleScope.launch {
            val granted = Health.granted(this@MainActivity)
            val want = Health.permissions + Health.BACKGROUND
            if (!granted.containsAll(want)) requestHealth.launch(want) else openHealthConnect()
        }
    }

    private fun openHealthConnect() {
        val i = if (android.os.Build.VERSION.SDK_INT >= 34) Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra(Intent.EXTRA_PACKAGE_NAME, packageName)
        else Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) } }
    }

    private fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_SUBJECT, "Recomp tracker export")
        startActivity(Intent.createChooser(i, "Export data"))
    }
}

enum class Tab { TODAY, PROGRESS, SETTINGS }

@Composable
fun App(model: AppModel, connectHealth: () -> Unit, openHealthConnect: () -> Unit, share: (String) -> Unit) {
    val st = model.state
    if (st == null) {
        SetupScreen(onStart = { model.setup(it) })
        return
    }
    var tab by remember { mutableStateOf(Tab.TODAY) }
    var session by remember { mutableStateOf<app.recomp.core.PlannedSession?>(null) }

    val s = session
    if (s != null) {
        BackHandler { session = null }
        SessionScreen(s, st, onExit = { session = null }, onFinish = { log -> model.finishSession(log); session = null })
        return
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.TODAY -> TodayScreen(model, onStart = { session = it }, connectHealth = connectHealth)
                Tab.PROGRESS -> ProgressScreen(model)
                Tab.SETTINGS -> SettingsScreen(model, connectHealth, openHealthConnect, share)
            }
        }
        HorizontalDivider(color = Ui.Line)
        Row(Modifier.fillMaxWidth().background(Color.White)) {
            Tab.entries.forEach { t ->
                TextButton(
                    onClick = { tab = t },
                    modifier = Modifier.weight(1f).height(64.dp),
                ) {
                    Text(
                        t.name.lowercase().replaceFirstChar { it.uppercase() },
                        fontSize = 15.sp,
                        color = if (tab == t) Ui.AccentText else Ui.Muted,
                    )
                }
            }
        }
    }
}
