package com.swarplay

import android.content.Intent
import com.swarplay.demo.DemoGameActivity
import android.os.Bundle
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.swarplay.core.*
import com.swarplay.data.BackendUploader
import com.swarplay.data.RehabPlanStore
import com.swarplay.data.SessionSummaryStore
import com.swarplay.game.SwarAccessibilityService
import com.swarplay.access.SwitchSource
import com.swarplay.access.SingleSwitchSettings
import com.swarplay.access.SingleSwitchSettingsStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { HomeScreen() } }
    }

    @Composable
    private fun HomeScreen() {
        val restoredPlan = remember { RehabPlanStore(this@MainActivity).load() }
        var mode by remember { mutableStateOf(PlayMode.ACCESSIBILITY) }
        var packageName by remember { mutableStateOf("") }
        var maxPrompts by remember { mutableStateOf(restoredPlan.promptLimit.toString()) }
        var restEvery by remember { mutableStateOf(restoredPlan.restEvery.toString()) }
        var restSeconds by remember { mutableStateOf(restoredPlan.restSeconds.toString()) }
        var practiceExercise by remember { mutableStateOf(restoredPlan.exercise) }
        var message by remember { mutableStateOf("Enable the accessibility service to begin.") }
        var historyText by remember { mutableStateOf("No completed sessions yet.") }
        var confirmClearHistory by remember { mutableStateOf(false) }
        var backendUrl by remember { mutableStateOf("") }
        var backendToken by remember { mutableStateOf("") }
        var backendText by remember { mutableStateOf("No upload attempted.") }
        val switchSettingsStore = remember { SingleSwitchSettingsStore(this@MainActivity) }
        val savedSwitchSettings = remember { switchSettingsStore.load() }
        var useSingleSwitch by remember { mutableStateOf(savedSwitchSettings.enabled) }
        var scanInterval by remember { mutableFloatStateOf(savedSwitchSettings.intervalMillis.toFloat()) }
        var scanConfirmation by remember { mutableStateOf(savedSwitchSettings.confirmation) }
        var chosenSource by remember { mutableStateOf(savedSwitchSettings.source) }
        var preferredFirstDirection by remember { mutableStateOf(savedSwitchSettings.firstDirection) }
        var showSources by remember { mutableStateOf(false) }
        var showDirections by remember { mutableStateOf(false) }

        val activeSwitchSettings = SingleSwitchSettings(
            enabled = useSingleSwitch,
            source = chosenSource,
            intervalMillis = scanInterval.toLong(),
            confirmation = scanConfirmation,
            firstDirection = preferredFirstDirection
        )
        LaunchedEffect(activeSwitchSettings) {
            switchSettingsStore.save(activeSwitchSettings)
        }
        var swipeSpanFraction by remember { mutableFloatStateOf(0.44f) }
        var swipeDurationMs by remember { mutableFloatStateOf(180f) }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("SwarPlay", style = MaterialTheme.typography.headlineLarge)
            Text("One engine. Two purposes.")
            Text("Accessibility is always available. Rehabilitation is optional.")
            Button(onClick = {
                startActivity(Intent(this@MainActivity, com.swarplay.practice.PracticeActivity::class.java))
            }) { Text("Words & picture recall · Cut the Rope") }
            HorizontalDivider()
            Text("1 · Choose your experience", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { mode = PlayMode.ACCESSIBILITY }) { Text("Play Your Way") }
                OutlinedButton(onClick = { mode = PlayMode.REHABILITATION }) { Text("Practise Through Play") }
            }
            Text("Current mode: ${mode.name}")
            Text("2 · Personal controls", style = MaterialTheme.typography.titleMedium)
            Text("Test touch or scanning without sending game input. Review the suggested control before applying it.")
            HorizontalDivider()
            Text("Single-switch Free Play", style = MaterialTheme.typography.titleMedium)
            Text("One comfortable input can select all four directions, practice fallbacks, pause and stop. Accessible play never requires an exercise.")
            Row {
                Checkbox(checked = useSingleSwitch, onCheckedChange = { useSingleSwitch = it })
                Text("Enable one-switch automatic scanning")
            }
            if (useSingleSwitch) {
                Text("Scanning interval: ${scanInterval.toInt()} ms per choice")
                Slider(
                    value = scanInterval,
                    onValueChange = { scanInterval = ((it / 200).toInt() * 200).coerceIn(600, 3000).toFloat() },
                    valueRange = 600f..3000f,
                    steps = 11
                )
                Row {
                    Checkbox(checked = scanConfirmation, onCheckedChange = { scanConfirmation = it })
                    Text("Confirm selection before sending a swipe")
                }
                Box {
                    OutlinedButton(onClick = { showSources = true }) {
                        Text("Input: ${chosenSource.name.replace('_',' ')}")
                    }
                    DropdownMenu(expanded = showSources, onDismissRequest = { showSources = false }) {
                        SwitchSource.entries.forEach { source ->
                            DropdownMenuItem(
                                text = { Text(source.name.replace('_',' ')) },
                                onClick = {
                                    chosenSource = source
                                    showSources = false
                                }
                            )
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { showDirections = true }) {
                        Text("First scan direction: ${preferredFirstDirection.name}")
                    }
                    DropdownMenu(expanded = showDirections, onDismissRequest = { showDirections = false }) {
                        GameAction.entries.forEach { direction ->
                            DropdownMenuItem(
                                text = { Text(direction.name) },
                                onClick = {
                                    preferredFirstDirection = direction
                                    showDirections = false
                                }
                            )
                        }
                    }
                }
                Text("Touch is always an emergency backup. Head and humming inputs only connect in the built-in test game after explicit permission. Eyebrow, hand, external-switch and custom detectors have integration hooks but still need testing.")
            }
            HorizontalDivider()
            Button(onClick = {
                startActivity(Intent(this@MainActivity, com.swarplay.adaptive.AccessActivity::class.java))
            }) { Text("Find my control") }
            HorizontalDivider()
            if (mode == PlayMode.REHABILITATION) {
                Text("Choose practice task (demonstration only)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { practiceExercise = Cue.RECALL }) { Text("Memory / recall") }
                    OutlinedButton(onClick = { practiceExercise = Cue.HAND_OPEN }) { Text("Hand opening (manual)") }
                }
                Text("Selected: ${practiceExercise.name}. Memory recall is interactive; hand opening is not yet linked to camera AI.")
            }
            Text("3 · Test controls on a visible game", style = MaterialTheme.typography.titleMedium)
            Text("Start the built-in test board to verify the overlay sends swipes. No other game needed.")
            Button(onClick = {
                val bridge = SwarAccessibilityService.active
                if (bridge == null) {
                    message = "Enable SwarPlay in Android Accessibility settings first."
                } else {
                    val limit = (maxPrompts.toIntOrNull() ?: RehabPlanJson.DEFAULT.promptLimit)
                        .coerceIn(RehabPlanJson.PROMPT_LIMIT_RANGE)
                    val plan = if (mode == PlayMode.REHABILITATION) {
                        val remembered = RehabPlan(
                            practiceExercise,
                            promptLimit = limit,
                            restEvery = (restEvery.toIntOrNull() ?: RehabPlanJson.DEFAULT.restEvery)
                                .coerceIn(RehabPlanJson.REST_EVERY_RANGE),
                            restSeconds = (restSeconds.toIntOrNull() ?: RehabPlanJson.DEFAULT.restSeconds)
                                .coerceIn(RehabPlanJson.REST_SECONDS_RANGE)
                        )
                        RehabPlanStore(this@MainActivity).save(remembered)
                        remembered
                    } else null
                    bridge.begin(
                        GameProfile(applicationContext.packageName, "SwarPlay test board"),
                        mode, plan, useSingleSwitch, chosenSource,
                        scanInterval.toLong(), scanConfirmation,
                        activeSwitchSettings.directionOrder()
                    )
                    startActivity(Intent(this@MainActivity, DemoGameActivity::class.java))
                    message = "Test board launched. Use overlay arrows then Move/confirm."
                }
            }) { Text("PLAY BUILT-IN TEST GAME") }
            Button(
                onClick = {
                    startActivity(
                        com.swarplay.mediapipe.SwarPlayPracticeActivity.createIntent(
                            this@MainActivity,
                            com.swarplay.mediapipe.SwarPlayPracticeActivity.MODULE_HAND
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Play 2048 · Hand Movement (MediaPipe)") }
            Button(
                onClick = {
                    startActivity(
                        com.swarplay.mediapipe.SwarPlayPracticeActivity.createIntent(
                            this@MainActivity,
                            com.swarplay.mediapipe.SwarPlayPracticeActivity.MODULE_HEAD
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Play 2048 · Head Movement (MediaPipe)") }
            HorizontalDivider()
            Text("4 · External game (multi-game adapter)", style = MaterialTheme.typography.titleMedium)
            Text("Pick a tested preset or enter any swipe-based Android game package ID.")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val p = com.swarplay.game.ExternalGameRegistry.game2048OpenFun
                        packageName = p.packageName
                        swipeSpanFraction = p.swipeSpanFraction
                        swipeDurationMs = p.swipeDurationMs.toFloat()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("2048") }
                OutlinedButton(
                    onClick = {
                        val p = com.swarplay.game.ExternalGameRegistry.candyCrushSaga
                        packageName = p.packageName
                        swipeSpanFraction = p.swipeSpanFraction
                        swipeDurationMs = p.swipeDurationMs.toFloat()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Candy") }
                OutlinedButton(
                    onClick = {
                        val p = com.swarplay.game.ExternalGameRegistry.subwaySurfers
                        packageName = p.packageName
                        swipeSpanFraction = p.swipeSpanFraction
                        swipeDurationMs = p.swipeDurationMs.toFloat()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Subway") }
                OutlinedButton(
                    onClick = {
                        val p = com.swarplay.game.ExternalGameRegistry.bowling3d
                        packageName = p.packageName
                        swipeSpanFraction = p.swipeSpanFraction
                        swipeDurationMs = p.swipeDurationMs.toFloat()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Bowling") }
            }
            Text("Swipe length: ${(swipeSpanFraction * 100).toInt()}% · Duration: ${swipeDurationMs.toInt()} ms")
            Slider(value = swipeSpanFraction, onValueChange = { swipeSpanFraction = it }, valueRange = 0.12f..0.78f)
            Slider(value = swipeDurationMs, onValueChange = { swipeDurationMs = it }, valueRange = 60f..500f)
            OutlinedTextField(
                value = packageName, onValueChange = { packageName = it.trim() },
                label = { Text("Installed game's exact package ID") },
                singleLine = true
            )
            OutlinedButton(onClick = {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("Enable accessibility service") }
            if (mode == PlayMode.REHABILITATION) {
                OutlinedTextField(
                    value = maxPrompts,
                    onValueChange = { maxPrompts = it.filter(Char::isDigit) },
                    label = { Text("Practice prompt limit (1-100)") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = restEvery,
                        onValueChange = { restEvery = it.filter(Char::isDigit) },
                        label = { Text("Rest every N prompts (0 = off)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = restSeconds,
                        onValueChange = { restSeconds = it.filter(Char::isDigit) },
                        label = { Text("Rest seconds") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Practice settings are remembered on this device only; no personal data is stored.")
                Text("DEMO ONLY: exercise confirmation uses a manual button; no clinical assessment.")
            }
            Button(onClick = {
                val service = SwarAccessibilityService.active
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                val limit = maxPrompts.toIntOrNull()
                val cadence = restEvery.toIntOrNull()
                val rest = restSeconds.toIntOrNull()
                message = when {
                    service == null -> "Enable the SwarPlay Accessibility Service first."
                    packageName == applicationContext.packageName -> "Choose a separate game."
                    packageName == com.swarplay.practice.GAME -> "Use Words & picture recall to teach a rope path first."
                    launch == null -> "Could not find a launchable installed game package."
                    mode == PlayMode.REHABILITATION && (limit == null || limit !in RehabPlanJson.PROMPT_LIMIT_RANGE) ->
                        "Choose a prompt limit between 1 and 100."
                    mode == PlayMode.REHABILITATION && (cadence == null || cadence !in RehabPlanJson.REST_EVERY_RANGE) ->
                        "Choose rest cadence between 0 and 100 prompts (0 = no rest)."
                    mode == PlayMode.REHABILITATION && (rest == null || rest !in RehabPlanJson.REST_SECONDS_RANGE) ->
                        "Choose rest between 0 and 600 seconds."
                    else -> {
                        val baseProfile = com.swarplay.game.ExternalGameRegistry.presets
                            .firstOrNull { it.packageName == packageName }
                            ?: com.swarplay.game.ExternalGameRegistry.custom(packageName, "Selected game")
                        val extProfile = baseProfile.copy(
                            swipeSpanFraction = swipeSpanFraction.coerceIn(0.10f, 0.80f),
                            swipeDurationMs = swipeDurationMs.toLong().coerceIn(50L, 800L)
                        )
                        val plan = if (mode == PlayMode.REHABILITATION) {
                            RehabPlan(practiceExercise, limit!!, cadence!!, rest!!).also {
                                RehabPlanStore(this@MainActivity).save(it)
                            }
                        } else null
                        service.beginExternalGame(extProfile, mode, plan, activeSwitchSettings)
                        startActivity(launch)
                        "Session started for ${extProfile.title}. Use the floating control panel in the game."
                    }
                }
            }) { Text("Launch game with SwarPlay") }
            OutlinedButton(onClick = {
                SwarAccessibilityService.active?.stopControls()
                message = "Controls stopped."
            }) { Text("STOP all controls") }
            Text(message)
            HorizontalDivider()
            Text("Session history", style = MaterialTheme.typography.titleMedium)
            Text(
                "Up to ${SessionHistory.MAX_ENTRIES} sessions stay on this device as aggregate " +
                    "counts only: no package names, no raw audio or video."
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val history = SessionSummaryStore(this@MainActivity).history()
                    historyText = if (history.isEmpty()) {
                        "No completed sessions yet."
                    } else {
                        val totals = history.totals()
                        val latest = history.latest()
                        buildString {
                            append("${totals.sessions} session(s) · ${totals.promptsUsed} prompts · ")
                            append("${totals.confirmedPracticeCues} confirmed · ")
                            append("${totals.skippedPracticeCues} skipped · ")
                            append("${totals.uncertainPracticeCues} uncertain · ")
                            append("${totals.approvedMoves} moves · ")
                            append("${totals.completedMoves} sent · ${totals.cancelledMoves} failed · ")
                            append("${totals.totalDurationMillis / 1000}s total play time. ")
                            if (latest != null) {
                                append("Latest: ${latest.mode.name} ending ${formatTimestamp(latest.endedAtMillis)}. ")
                            }
                            append("\n")
                            history.recent(3).forEach { s ->
                                append("• ${s.mode.name} ${formatTimestamp(s.endedAtMillis)} — ")
                                append("${s.durationMillis / 1000}s, ${s.promptsUsed} prompts, ")
                                append("${s.completedMoves} sent, ${s.cancelledMoves} failed\n")
                            }
                            append("These are engineering logs, not medical results.")
                        }
                    }
                }) { Text("Show session history") }
                OutlinedButton(onClick = {
                    val history = SessionSummaryStore(this@MainActivity).history()
                    if (history.isEmpty()) {
                        historyText = "No completed sessions to export."
                    } else {
                        val payload = history.exportJson()
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "SwarPlay session history")
                            putExtra(Intent.EXTRA_TEXT, payload)
                        }
                        startActivity(Intent.createChooser(send, "Export session history"))
                        historyText = "Prepared ${history.size} session(s): aggregate counts only."
                    }
                }) { Text("Export JSON") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (confirmClearHistory) {
                    Button(onClick = {
                        SessionSummaryStore(this@MainActivity).clear()
                        confirmClearHistory = false
                        historyText = "Session history erased from this device."
                    }) { Text("Tap again to erase history") }
                    OutlinedButton(onClick = {
                        confirmClearHistory = false
                        historyText = "Erase cancelled."
                    }) { Text("Cancel") }
                } else {
                    OutlinedButton(onClick = {
                        val history = SessionSummaryStore(this@MainActivity).history()
                        if (history.isEmpty()) {
                            historyText = "No completed sessions to erase."
                        } else {
                            confirmClearHistory = true
                            historyText = "Erase ${history.size} session(s) from this device? " +
                                "Exported or uploaded copies are not affected."
                        }
                    }) { Text("Clear history") }
                }
            }
            Text(historyText)
            HorizontalDivider()
            Text("Backend sync (optional)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Sends the same aggregate-only export document to your own SwarPlay backend. " +
                    "Nothing leaves the phone unless you tap the button."
            )
            OutlinedTextField(
                value = backendUrl,
                onValueChange = { backendUrl = it.trim() },
                label = { Text("Backend URL, e.g. http://10.0.2.2:8787") },
                singleLine = true
            )
            OutlinedTextField(
                value = backendToken,
                onValueChange = { backendToken = it.trim() },
                label = { Text("Backend token (optional)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
            OutlinedButton(onClick = {
                val target = UploadTarget.parse(backendUrl, backendToken)
                if (target == null) {
                    backendText = "Enter a backend URL starting with http:// or https://."
                } else {
                    val history = SessionSummaryStore(this@MainActivity).history()
                    if (history.isEmpty()) {
                        backendText = "No completed sessions to upload."
                    } else {
                        backendText = "Uploading ${history.size} session(s)..."
                        val payload = history.exportJson()
                        Thread {
                            val outcome = BackendUploader().upload(target, payload)
                            runOnUiThread { backendText = outcome.message }
                        }.start()
                    }
                }
            }) { Text("Upload history to backend") }
            Text(backendText)
            Text("MVP status", style = MaterialTheme.typography.titleMedium)
            Text("Working foundation: manual overlay → session policy → Android gestures.")
            Text("Head and hum controls here use the demo game. Open Words & picture recall for a personal sound preview and separate game calibration.")
            Text("Privacy: microphone only runs after permission and Enable sound in the test board. Raw audio is not saved.")
        }
    }

    private fun formatTimestamp(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}
