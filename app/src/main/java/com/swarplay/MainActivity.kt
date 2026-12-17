package com.swarplay

import android.content.Intent
import com.swarplay.demo.DemoGameActivity
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swarplay.core.*
import com.swarplay.game.SwarAccessibilityService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { HomeScreen() } }
    }

    @Composable
    private fun HomeScreen() {
        var mode by remember { mutableStateOf(PlayMode.ACCESSIBILITY) }
        var packageName by remember { mutableStateOf("") }
        var maxPrompts by remember { mutableStateOf("8") }
        var practiceExercise by remember { mutableStateOf(Cue.RECALL) }
        var message by remember { mutableStateOf("Enable the accessibility service to begin.") }
        var cues by remember { mutableStateOf(setOf(Cue.EYEBROW, Cue.HUM)) }
        var suggestions by remember { mutableStateOf(emptyList<Mapping>()) }
        var approved by remember { mutableStateOf(false) }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("SwarPlay", style = MaterialTheme.typography.headlineLarge)
            Text("One engine. Two purposes.")
            Text("Accessibility is always available. Rehabilitation is optional.")
            HorizontalDivider()
            Text("1 · Choose your experience", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { mode = PlayMode.ACCESSIBILITY }) { Text("Play Your Way") }
                OutlinedButton(onClick = { mode = PlayMode.REHABILITATION }) { Text("Practise Through Play") }
            }
            Text("Current mode: ${mode.name}")
            Text("2 · Capability assessment", style = MaterialTheme.typography.titleMedium)
            Text("Sample cues only. These checkboxes are NOT sensor calibration or verified recognition.")
            listOf(Cue.EYEBROW, Cue.HUM, Cue.HAND_OPEN, Cue.HEAD_LEFT).forEach { cue ->
                Row {
                    Checkbox(
                        checked = cue in cues,
                        onCheckedChange = { checked ->
                            cues = if (checked) cues + cue else cues - cue
                            approved = false
                        }
                    )
                    Text(cue.name)
                }
            }
            Button(onClick = {
                suggestions = MappingRecommender.recommend(cues.map { cue ->
                    Capability(cue, if (cue == Cue.HAND_OPEN) .72 else .93, if (cue == Cue.HAND_OPEN) .7 else .2, .1)
                }, GameAction.entries)
                approved = false
            }) { Text("Preview recommended controls") }
            suggestions.forEach { Text("${it.action}: ${it.cue}") }
            if (suggestions.isNotEmpty()) {
                Button(onClick = { approved = true }) { Text("Approve sample mapping") }
            }
            Text(if (approved) "Sample mapping approved; sensors are NOT connected." else "No sample mapping approved.")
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
                    val limit = maxPrompts.toIntOrNull() ?: 8
                    val plan = if (mode == PlayMode.REHABILITATION)
                        RehabPlan(practiceExercise, limit.coerceIn(1,100), 4, 10) else null
                    bridge.begin(GameProfile(applicationContext.packageName, "SwarPlay test board"), mode, plan)
                    startActivity(Intent(this@MainActivity, DemoGameActivity::class.java))
                    message = "Test board launched. Use overlay arrows then Move/confirm."
                }
            }) { Text("PLAY BUILT-IN TEST GAME") }
            HorizontalDivider()
            Text("4 · External game (experimental)", style = MaterialTheme.typography.titleMedium)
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
                    label = { Text("Practice prompt limit") },
                    singleLine = true
                )
                Text("DEMO ONLY: exercise confirmation uses a manual button; no clinical assessment.")
            }
            Button(onClick = {
                val service = SwarAccessibilityService.active
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                val limit = maxPrompts.toIntOrNull()
                message = when {
                    service == null -> "Enable the SwarPlay Accessibility Service first."
                    packageName == applicationContext.packageName -> "Choose a separate game."
                    launch == null -> "Could not find a launchable installed game package."
                    mode == PlayMode.REHABILITATION && (limit == null || limit !in 1..100) ->
                        "Choose a prompt limit between 1 and 100."
                    else -> {
                        val profile = GameProfile(packageName, "Selected game")
                        val plan = if (mode == PlayMode.REHABILITATION)
                            RehabPlan(practiceExercise, limit!!, 4, 30) else null
                        service.begin(profile, mode, plan)
                        startActivity(launch)
                        "Session started. Use the floating control panel in the game."
                    }
                }
            }) { Text("Launch game with SwarPlay") }
            OutlinedButton(onClick = {
                SwarAccessibilityService.active?.stopControls()
                message = "Controls stopped."
            }) { Text("STOP all controls") }
            Text(message)
            HorizontalDivider()
            Text("Local session summary", style = MaterialTheme.typography.titleMedium)
            Button(onClick = {
                val prefs = getSharedPreferences("swarplay_local_summary", MODE_PRIVATE)
                if (!prefs.contains("ended_at")) {
                    message = "No completed practice session yet."
                } else {
                    message = "Last session (${prefs.getString("mode", "UNKNOWN")}): " +
                        "${prefs.getInt("prompts", 0)} prompts; " +
                        "${prefs.getInt("confirmed", 0)} confirmed cues; " +
                        "${prefs.getInt("skipped", 0)} skips; " +
                        "${prefs.getInt("uncertain", 0)} uncertain detections; " +
                        "${prefs.getInt("attempted_moves", 0)} attempted game moves. " +
                        "These are engineering logs, not medical results."
                }
            }) { Text("Show last session summary") }
            Text("MVP status", style = MaterialTheme.typography.titleMedium)
            Text("Working foundation: manual overlay → session policy → Android gestures.")
            Text("Experimental sensors work only with the built-in demo game. Cognitive recall is interactive. Hand exercise recognition, personalised vocal-word recognition, mapping activation and clinical tracking remain in development.")
            Text("Privacy: microphone only runs after permission and Enable sound in the test board. Raw audio is not saved.")
        }
    }
}
