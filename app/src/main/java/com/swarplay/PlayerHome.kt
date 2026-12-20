package com.swarplay

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swarplay.adaptive.*
import com.swarplay.game.SwarAccessibilityService
import com.swarplay.mediapipe.SwarPlayPracticeActivity
import com.swarplay.practice.PracticeActivity

@Composable
internal fun ComponentActivity.PlayerHome(advanced: @Composable () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    var free by rememberSaveable { mutableStateOf(false) }
    val store = remember { AccessStore(this) }
    var access by remember { mutableStateOf(store.plan(ActivityKind.FREE)) }
    DisposableEffect(this) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) access = store.plan(ActivityKind.FREE)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = settings || free) { settings = false; free = false }
    if (settings) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TextButton(onClick = { settings = false }) { Text("‹  Back to activities") }
            Box(Modifier.weight(1f)) { advanced() }
        }
        return
    }
    fun open(kind: ActivityKind, ropes: Boolean = false) {
        SwarAccessibilityService.active?.stopControls()
        val target = if (ropes || kind == ActivityKind.WORDS || kind == ActivityKind.RECALL)
            Intent(this,PracticeActivity::class.java).putExtra("activityKind",kind.name)
        else SwarPlayPracticeActivity.createIntent(this,kind.name)
        startActivity(target)
    }
    val navy = Color(0xFF122A40)
    val teal = Color(0xFF00695C)
    Column(Modifier.fillMaxSize().background(Color(0xFFF2F7F6)).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("SwarPlay",style = MaterialTheme.typography.headlineLarge,color = navy,fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = navy),modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Free Play",style = MaterialTheme.typography.headlineSmall,color = Color.White)
                Text("Play with your preferred control. No exercises required.",color = Color.White)
                Button(onClick = { if (free) open(ActivityKind.FREE) else free = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF92E9CD),contentColor = navy),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (free) "Play 2048 on this phone" else "Choose a game")
                }
                if (free) {
                    TextButton(onClick = { open(ActivityKind.FREE,true) }) { Text("Cut the Rope · setup and play",color = Color.White) }
                    TextButton(onClick = { settings = true; free = false }) { Text("Single switch & external games",color = Color.White) }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth().clickable {
            startActivity(Intent(this@PlayerHome,AccessActivity::class.java))
        },colors = CardDefaults.cardColors(containerColor = Color(0xFFD9F2EA))) {
            Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Find my control",fontWeight = FontWeight.Bold,color = teal)
                    Text(access.label,color = navy)
                }
                Text("Test  ›",color = teal)
            }
        }
        Text("Practise while playing",style = MaterialTheme.typography.titleLarge,color = navy)
        ActivityKind.entries.filter { it.task != null }.forEachIndexed { index,kind ->
            Card(Modifier.fillMaxWidth().clickable { open(kind) },
                colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                    Text("0${index+1}",color = teal,fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(kind.title,color = navy,style = MaterialTheme.typography.titleMedium)
                        Text(kind.detail,color = Color(0xFF445B6D),style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("›",color = teal,style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
        OutlinedButton(onClick = { settings = true; free = false },modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Switch settings, games & history",color = teal)
        }
    }
}
