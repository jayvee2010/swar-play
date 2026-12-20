package com.swarplay

import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swarplay.adaptive.*
import com.swarplay.game.PlayRoute
import com.swarplay.game.SwarAccessibilityService
import com.swarplay.practice.GAME

private val Ink = Color(0xFF102839)
private val Pine = Color(0xFF00685A)
private val Slate = Color(0xFF475F70)
private val Mint = Color(0xFFADefd9)
private val Cloud = Color(0xFFF2F6F6)
private val Round = RoundedCornerShape(20.dp)

@Composable
internal fun ComponentActivity.PlayerHome(advanced: @Composable () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    val store = remember { AccessStore(this) }
    var access by remember { mutableStateOf(store.plan(ActivityKind.FREE)) }
    var installed by remember { mutableStateOf(packageManager.getLaunchIntentForPackage(GAME) != null) }
    val service = SwarAccessibilityService.active
    val enabled = service?.launcherEnabled == true
    DisposableEffect(this) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = store.plan(ActivityKind.FREE)
                installed = packageManager.getLaunchIntentForPackage(GAME) != null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = settings) { settings = false }
    if (settings) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TextButton(onClick = { settings = false }) { Text("‹  Back to games") }
            Box(Modifier.weight(1f)) { advanced() }
        }
        return
    }
    fun open(route: PlayRoute) {
        service?.stopControls()
        startActivity(route.intent(this))
    }

    Column(Modifier.fillMaxSize().background(Cloud).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp,vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_swarplay),null,Modifier.size(42.dp))
            Spacer(Modifier.width(10.dp))
            Text("SwarPlay",fontSize = 26.sp,fontWeight = FontWeight.Bold,color = Ink,modifier = Modifier.weight(1f))
            TextButton(onClick = { settings = true }) { Text("Settings",color = Pine) }
        }
        Column(Modifier.fillMaxWidth().background(Ink,Round).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Floating bubble",modifier = Modifier.weight(1f),color = Color.White,
                    fontWeight = FontWeight.Bold,fontSize = 20.sp)
                if (service != null) Switch(checked = enabled,
                    onCheckedChange = { service.enableBubble(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Mint,checkedThumbColor = Ink))
            }
            Text(when {
                service == null -> "Enable SwarPlay in Accessibility to show a floating launcher and send approved game swipes."
                enabled -> "On outside SwarPlay. Drag to move it or tap to choose a game. It hides while game controls are active."
                else -> "Open a practice mode from your phone’s home screen or another app."
            },color = Color(0xFFDFEBF3),fontSize = 15.sp,lineHeight = 21.sp)
            if (service == null) Button(
                onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint,contentColor = Ink),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("Open accessibility settings") }
            if (enabled) OutlinedButton(onClick = { moveTaskToBack(true) },
                border = BorderStroke(1.dp,Mint),modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Try bubble on home screen",color = Mint)
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFFDCF1EA),Round)
            .clickable { startActivity(Intent(this@PlayerHome,AccessActivity::class.java)) }
            .padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("My control",color = Pine,fontSize = 14.sp)
                Text(access.label,color = Ink,fontWeight = FontWeight.Bold)
            }
            Text("Calibrate  ›",color = Pine,fontWeight = FontWeight.SemiBold)
        }
        Text("Choose a game",fontWeight = FontWeight.Bold,fontSize = 21.sp,color = Ink)
        GameCard(false,"Built in · no setup needed",::open)
        GameCard(true,when {
            android.os.Build.VERSION.SDK_INT < 30 -> "Preview only · Android 11+ for live play"
            !installed -> "Install the original game for live play"
            service == null -> "Installed · enable Accessibility to play"
            else -> "Installed · check rope alignment before play"
        },::open)
        TextButton(onClick = { settings = true },modifier = Modifier.fillMaxWidth()) {
            Text("Switch controls, other games & history",color = Pine)
        }
    }
}

@Composable
private fun GameCard(ropes: Boolean, detail: String, open: (PlayRoute) -> Unit) {
    val options = PlayRoute.entries.filter { it.ropes == ropes }
    val free = options.single { it.kind == ActivityKind.FREE }
    val accent = if (ropes) Color(0xFF85451F) else Pine
    val tint = if (ropes) Color(0xFFFFEADA) else Color(0xFFE1F4EF)
    Column(Modifier.fillMaxWidth().background(Color.White,Round).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).background(tint,RoundedCornerShape(14.dp)),contentAlignment = Alignment.Center) {
                if (ropes) Canvas(Modifier.size(36.dp)) {
                    fun point(x:Float,y:Float) = Offset(size.width*x,size.height*y)
                    for (i in listOf(.25f,.75f)) {
                        drawLine(accent,point(i,.12f),point(1-i,.68f),3.dp.toPx(),StrokeCap.Round)
                        drawCircle(accent,size.width*.14f,point(i,.78f),style = Stroke(3.dp.toPx()))
                    }
                } else Text("2²",fontWeight = FontWeight.Bold,fontSize = 26.sp,color = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(free.game,color = Ink,fontSize = 22.sp,fontWeight = FontWeight.Bold)
                Text(detail,color = Slate,fontSize = 14.sp,lineHeight = 19.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (route in options.filter { it != free }) {
                Button(onClick = { open(route) },modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                    shape = RoundedCornerShape(14.dp),contentPadding = PaddingValues(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = tint,contentColor = accent)) {
                    Text(route.kind.title,fontWeight = FontWeight.Bold,fontSize = 16.sp)
                }
            }
        }
        Button(onClick = { open(free) },modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(14.dp),colors = ButtonDefaults.buttonColors(containerColor = Ink)) {
            Text("Free Play   ›",fontWeight = FontWeight.Bold,fontSize = 16.sp)
        }
    }
}
