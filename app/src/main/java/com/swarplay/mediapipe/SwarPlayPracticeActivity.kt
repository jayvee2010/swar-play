package com.swarplay.mediapipe

import com.swarplay.access.BoardSwitch
import com.swarplay.access.BoardChoice
import com.swarplay.adaptive.ActivityKind
import com.swarplay.adaptive.AccessStore
import com.swarplay.adaptive.AccessSetting
import com.swarplay.adaptive.Route
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.swarplay.core.*
import com.swarplay.data.RehabPlanStore
import com.swarplay.data.SessionSummaryStore
import kotlinx.coroutines.delay
import kotlin.math.abs
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Full end-to-end playable SwarPlay experience for Modules 01 (Hand) and 02 (Head):
 *   1. Select module (Hand or Head)
 *   2. Real front-camera MediaPipe calibration (rest vs comfortable movement + overlap check)
 *   3. Play the built-in 2048 board via SessionController:
 *        - Player picks intended direction (LEFT / UP / RIGHT / DOWN)
 *        - Pending direction stays visible (never altered by detector)
 *        - Head cue side is independent (e.g. pick LEFT, cue RIGHT -> turn RIGHT -> board moves LEFT)
 *        - Real MediaPipe detection confirms once, executes exactly ONE move, waits for neutral
 *        - Prompt counter, Rest countdown, Pause/Resume, Manual Fallback, Skip, Cancel, Stop
 *        - Automatically continues into Free Play once prompt cap is reached
 *   4. Factual Session Summary saved to SessionSummaryStore (visible in Home history/export/backend)
 */
class SwarPlayPracticeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialMode = intent.getStringExtra(EXTRA_MODULE) ?: MODULE_HAND
        setContent {
            MaterialTheme(colorScheme = swarPlayLightColors()) {
                SwarPlayPracticeRoot(
                    initialModule = initialMode,
                    onExit = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_MODULE = "extra_module"
        const val MODULE_HAND = "HAND"
        const val MODULE_HEAD = "HEAD"

        fun createIntent(context: Context, module: String): Intent =
            Intent(context, SwarPlayPracticeActivity::class.java).putExtra(EXTRA_MODULE, module)
    }
}

private enum class PracticeScreenStep {
    INTRO,
    CALIBRATE,
    PLAY,
    SUMMARY
}

private fun swarPlayLightColors() = lightColorScheme(
    primary = Color(0xFF0E6F74),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDECEF),
    onPrimaryContainer = Color(0xFF002022),
    secondary = Color(0xFFB55D00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE5C7),
    onSecondaryContainer = Color(0xFF2B1500),
    error = Color(0xFFB3261E),
    onError = Color.White,
    background = Color(0xFFF6F9F9),
    surface = Color.White
)

@Composable
private fun SwarPlayPracticeRoot(
    initialModule: String,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val calStore = remember { CalibrationStore(context) }
    val savedPlan = remember { RehabPlanStore(context).load() }
    val summaryStore = remember { SessionSummaryStore(context) }

    var module by remember { mutableStateOf(initialModule) }
    val isHand = module == SwarPlayPracticeActivity.MODULE_HAND
    val freeOnly = initialModule == ActivityKind.FREE.name
    var controls by remember(module) { mutableStateOf(AccessStore(context).plan(ActivityKind.valueOf(module))) }
    var manual by remember { mutableStateOf(freeOnly) }
    var step by remember { mutableStateOf(if (freeOnly) PracticeScreenStep.PLAY else PracticeScreenStep.INTRO) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // Session & game state
    val session = remember { SessionController().apply {
        if (freeOnly) { start(PlayMode.ACCESSIBILITY); endPractice() }
    } }
    var sessionTick by remember { mutableIntStateOf(0) } // bumps UI on SessionController mutations
    var sessionSaved by remember { mutableStateOf(false) }
    var promptLimit by remember { mutableIntStateOf(savedPlan.promptLimit.coerceIn(1, 20)) }
    var restEvery by remember { mutableIntStateOf(savedPlan.restEvery.coerceIn(0, 10)) }
    var restSeconds by remember { mutableIntStateOf(savedPlan.restSeconds.coerceIn(0, 60)) }
    var restRemainingSec by remember { mutableIntStateOf(0) }

    var board by remember { mutableStateOf(Game2048Board()) }
    var statusMessage by remember { mutableStateOf(if (freeOnly) "Choose a direction to slide tiles." else "Camera processing stays on this phone.") }
    var cameraRunning by remember { mutableStateOf(false) }
    var autoPickMove by remember { mutableStateOf(false) }
    var summarySnapshot by remember { mutableStateOf<SessionSummary?>(null) }

    // Hand state
    val handAnalyzer = remember { HandMovementAnalyzer() }
    val handDetector = remember { HandGestureDetector() }
    var handProfile by remember { mutableStateOf(calStore.loadHand() ?: HandCalibrationProfile()) }
    var selectedHand by remember { mutableStateOf(handProfile.selectedHand) }
    var handFrame by remember { mutableStateOf<HandDetectionFrame?>(null) }
    var handFeatures by remember { mutableStateOf<HandMovementFeatures?>(null) }
    val handRestSamples = remember { mutableStateListOf<Float>() }
    val handOpenSamples = remember { mutableStateListOf<Float>() }
    var lastDiagMs by remember { mutableLongStateOf(0L) }
    var lastFrameDiagMs by remember { mutableLongStateOf(0L) }

    // Head state
    val headAnalyzer = remember { HeadPoseAnalyzer() }
    val headDetector = remember { HeadOrientationDetector() }
    val loadedHead = remember { calStore.loadHead() }
    var headProfile by remember { mutableStateOf(loadedHead?.first ?: HeadCalibrationProfile()) }
    var mirrorPreview by remember { mutableStateOf(loadedHead?.second ?: true) }
    var headCueSide by remember { mutableStateOf(HeadCueSide.RIGHT) }
    var faceFrame by remember { mutableStateOf<FaceDetectionFrame?>(null) }
    var headFeatures by remember { mutableStateOf<HeadPoseFeatures?>(null) }
    val headNeutralSamples = remember { mutableStateListOf<Float>() }
    val headLeftSamples = remember { mutableStateListOf<Float>() }
    val headRightSamples = remember { mutableStateListOf<Float>() }

    // Camera plumbing
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var executor by remember { mutableStateOf<ExecutorService?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    fun saveSessionIfNeeded(reason: String) {
        if (sessionSaved) return
        if (session.startedAtMillis == null) return
        val snap = SessionSummary.from(session, endedAtMillis = System.currentTimeMillis())
        summarySnapshot = snap
        summaryStore.append(snap)
        sessionSaved = true
        statusMessage = "$reason Session saved to history."
    }

    fun executeMoveOnBoard(action: GameAction, fromFallback: Boolean) {
        val prev = board
        val next = board.move(action)
        board = next
        if (next.moves > prev.moves) {
            session.reportGestureCompleted()
            statusMessage = if (fromFallback) {
                "Manual fallback confirmed — moved ${action.name}."
            } else {
                "Moved ${action.name}!"
            }
        } else {
            session.reportGestureCancelled()
            statusMessage = "${action.name} cannot slide tiles on this board. Choose another direction."
        }
        sessionTick++
    }

    fun onVerifiedMovementDetected(detail: String) {
        if (step != PracticeScreenStep.PLAY || !lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        if (session.state != SessionController.State.AWAITING_CUE) return
        val confirmed = session.confirm(RecognitionStatus.DETECTED) ?: return
        executeMoveOnBoard(confirmed, fromFallback = false)
        // Detector disarms automatically inside HandGestureDetector / HeadOrientationDetector
        // until a distinct return to neutral occurs.
        statusMessage = "$detail Confirmed ${confirmed.name}!"
        sessionTick++
    }

    var armedAt by remember { mutableLongStateOf(Long.MAX_VALUE) }
    var neutralSeen by remember { mutableStateOf(false) }
    var uncertaintyRecorded by remember { mutableStateOf(false) }

    val handEngine = remember {
        HandLandmarkerEngine(
            context = context,
            onResult = { frame ->
                handFrame = frame
                val f = handAnalyzer.analyze(frame, selectedHand)
                handFeatures = f
                val now = System.currentTimeMillis()
                if (now - lastDiagMs >= 1000L) {
                    lastDiagMs = now
                    val sides = frame.detectedHands.joinToString(",") { "${it.handedness.name}:${"%.2f".format(it.confidence)}" }
                    Log.d("SwarDiag", "HAND hands=${frame.detectedHands.size} [$sides] sel=${selectedHand.name} ok=${f.handPresence} open=${"%.2f".format(f.opennessSignal)} issue=${f.issueReason}")
                }
                if (session.state != SessionController.State.AWAITING_CUE || frame.timestampMs <= armedAt) return@HandLandmarkerEngine
                if (!neutralSeen && handProfile.autoConfirmEnabled) {
                    neutralSeen = f.handPresence && f.trackingState !in setOf(TrackingState.UNCERTAIN,TrackingState.UNAVAILABLE) &&
                        f.opennessSignal <= handProfile.releaseThreshold
                    return@HandLandmarkerEngine
                }
                val ev = handDetector.process(f)
                when (ev) {
                    is DetectorEvent.MovementDetected -> {
                        onVerifiedMovementDetected("Hand opening detected.")
                    }
                    is DetectorEvent.Uncertain -> {
                        if (session.state == SessionController.State.AWAITING_CUE) {
                            if (!uncertaintyRecorded) session.confirm(RecognitionStatus.UNCERTAIN)
                            uncertaintyRecorded = true
                            statusMessage = ev.reason
                            sessionTick++
                        }
                    }
                    is DetectorEvent.StatusChanged -> {
                        if (ev.state == TrackingState.RETURN_TO_NEUTRAL && session.state == SessionController.State.READY) {
                            statusMessage = "Hand returned to neutral. Pick your next direction."
                        }
                    }
                    null -> Unit
                }
            },
            onError = { err ->
                neutralSeen = false
                handDetector.disarm()
                headDetector.stop()
                statusMessage = "$err Automatic confirmation stopped. Use manual confirmation or restart the camera."
            }
        )
    }

    val faceEngine = remember {
        FaceLandmarkerEngine(
            context = context,
            onResult = { frame ->
                faceFrame = frame
                val f = headAnalyzer.analyze(
                    frame = frame,
                    neutralYawDeg = headProfile.neutralYawDeg,
                    leftThresholdRelDeg = headProfile.leftTriggerRelDeg,
                    rightThresholdRelDeg = headProfile.rightTriggerRelDeg
                )
                headFeatures = f
                val now = System.currentTimeMillis()
                if (now - lastDiagMs >= 1000L) {
                    lastDiagMs = now
                    Log.d("SwarDiag", "HEAD faces=${frame.faceCount} ok=${f.facePresence} yaw=${"%.1f".format(f.yawDeg)} matrix=${f.usedMatrix} issue=${f.issueReason}")
                }
                if (session.state != SessionController.State.AWAITING_CUE || frame.timestampMs <= armedAt) return@FaceLandmarkerEngine
                val release = headProfile.releaseFor(headCueSide)
                if (!neutralSeen && release != null) {
                    neutralSeen = f.facePresence && f.faceCount == 1 &&
                        MediaPipeCalibrationMath.isReleased(f.relativeYawDeg, release, headProfile.isIncreasingFor(headCueSide))
                    return@FaceLandmarkerEngine
                }
                val ev = headDetector.process(f)
                when (ev) {
                    is DetectorEvent.MovementDetected -> {
                        onVerifiedMovementDetected("Head orientation toward ${headCueSide.label.lowercase()} detected.")
                    }
                    is DetectorEvent.Uncertain -> {
                        if (session.state == SessionController.State.AWAITING_CUE) {
                            if (!uncertaintyRecorded) session.confirm(RecognitionStatus.UNCERTAIN)
                            uncertaintyRecorded = true
                            statusMessage = ev.reason
                            sessionTick++
                        }
                    }
                    is DetectorEvent.StatusChanged -> {
                        if (ev.state == TrackingState.RETURN_TO_NEUTRAL && session.state == SessionController.State.READY) {
                            statusMessage = "Head returned to neutral. Pick your next direction."
                        }
                    }
                    null -> Unit
                }
            },
            onError = { err ->
                neutralSeen = false
                handDetector.disarm()
                headDetector.stop()
                statusMessage = "$err Automatic confirmation stopped. Use manual confirmation or restart the camera."
            }
        )
    }

    val cameraGeneration = remember { java.util.concurrent.atomic.AtomicLong() }
    fun stopCamera() {
        cameraGeneration.incrementAndGet()
        handDetector.disarm()
        headDetector.stop()
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        executor?.shutdownNow()
        executor = null
        handEngine.close()
        faceEngine.close()
        cameraRunning = false
    }

    fun startCamera() {
        stopCamera()
        val generation = cameraGeneration.get()
        val pv = previewViewRef ?: return
        val modelReady = if (isHand) {
            handDetector.updateProfile(handProfile)
            if (step == PracticeScreenStep.PLAY && session.state == SessionController.State.AWAITING_CUE) {
                handDetector.arm()
            }
            handEngine.initialize()
        } else {
            headDetector.updateProfile(headProfile)
            if (step == PracticeScreenStep.PLAY && session.state == SessionController.State.AWAITING_CUE) {
                headDetector.presentCue(headCueSide)
            }
            faceEngine.initialize()
        }
        val exec = Executors.newSingleThreadExecutor()
        executor = exec
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                if (cameraGeneration.get() != generation) return@addListener
                val p = future.get()
                cameraProvider = p
                p.unbindAll()
                val preview = Preview.Builder().build().also { it.surfaceProvider = pv.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { ia ->
                        ia.setAnalyzer(exec) { proxy ->
                            try {
                                if (cameraGeneration.get() != generation) return@setAnalyzer
                                val bmp = proxy.toBitmap()
                                val rawW = bmp.width
                                val rawH = bmp.height
                                val m = Matrix().apply {
                                    if (proxy.imageInfo.rotationDegrees != 0) {
                                        postRotate(proxy.imageInfo.rotationDegrees.toFloat())
                                    }
                                    if (mirrorPreview) {
                                        postScale(-1f, 1f, rawW / 2f, rawH / 2f)
                                    }
                                }
                                val upright = Bitmap.createBitmap(bmp, 0, 0, rawW, rawH, m, true)
                                if (upright !== bmp) bmp.recycle()
                                val ts = android.os.SystemClock.uptimeMillis()
                                if (cameraGeneration.get() != generation) return@setAnalyzer
                                if (ts - lastFrameDiagMs >= 1000L) {
                                    lastFrameDiagMs = ts
                                    Log.d("SwarDiag", "FRAME ${rawW}x${rawH} rot=${proxy.imageInfo.rotationDegrees} upright=${upright.width}x${upright.height} mirror=$mirrorPreview")
                                }
                                if (isHand) handEngine.detectAsync(upright, ts)
                                else faceEngine.detectAsync(upright, ts)
                            } catch (t: Throwable) {
                                Log.w("SwarDiag", "FRAME_ERR ${t.javaClass.simpleName}: ${t.message}")
                            } finally {
                                proxy.close()
                            }
                        }
                    }
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                cameraRunning = true
                if (modelReady) {
                    statusMessage = if (isHand) "Front camera active — MediaPipe Hand Landmarker." else "Front camera active — MediaPipe Face Landmarker."
                }
            } catch (t: Throwable) {
                statusMessage = "Camera unavailable: ${t.message ?: "check permissions"}"
                stopCamera()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
        if (granted) {
            step = PracticeScreenStep.CALIBRATE
        } else {
            manual = true
            statusMessage = "Camera permission denied. You can still play using manual confirmation or Free Play."
            step = PracticeScreenStep.PLAY
            val plan = RehabPlan(if (isHand) Cue.HAND_OPEN else Cue.HEAD_RIGHT, promptLimit, restEvery, restSeconds)
            session.start(PlayMode.REHABILITATION, plan)
            sessionSaved = false
            sessionTick++
        }
    }

    // Rest timer ticker
    LaunchedEffect(sessionTick, session.state) {
        while (session.state == SessionController.State.RESTING) {
            val until = session.restUntilMillis ?: break
            val rem = ((until - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
            restRemainingSec = rem
            if (System.currentTimeMillis() >= until) {
                session.updateRest()
                sessionTick++
                break
            }
            delay(400L)
        }
    }

    // Auto-start camera when entering CALIBRATE or PLAY with permission
    val currentState = remember(sessionTick) { session.state }
    val useCamera = !manual && hasCameraPermission && (step == PracticeScreenStep.CALIBRATE ||
        (step == PracticeScreenStep.PLAY && currentState in setOf(SessionController.State.READY,SessionController.State.AWAITING_CUE)))
    LaunchedEffect(step, useCamera, module, mirrorPreview, previewViewRef) {
        if (useCamera && previewViewRef != null) {
            startCamera()
        } else {
            stopCamera()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && step == PracticeScreenStep.PLAY) {
                session.pause()
                stopCamera()
                sessionTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopCamera()
        }
    }


    val pendingAction = remember(sessionTick) { session.pendingAction }
    val promptsUsed = remember(sessionTick) { session.promptsUsed }

    fun startPracticeSessionNow() {
        val cue = if (isHand) Cue.HAND_OPEN else if (headCueSide == HeadCueSide.LEFT) Cue.HEAD_LEFT else Cue.HEAD_RIGHT
        val plan = RehabPlan(cue, promptLimit, restEvery, restSeconds)
        if (freeOnly) { session.start(PlayMode.ACCESSIBILITY); session.endPractice() }
        else session.start(PlayMode.REHABILITATION, plan)
        sessionSaved = false
        board = Game2048Board(cells = Game2048Board.deterministicDemoBoard())
        statusMessage = "Choose your next game direction on the controls below."
        step = PracticeScreenStep.PLAY
        sessionTick++
    }

    fun chooseDirection(dir: GameAction) {
        if (!session.choose(dir)) return
        if (session.state == SessionController.State.FREE_PLAY) {
            session.accessibleMove()?.let { executeMoveOnBoard(it, false) }
        } else if (session.state == SessionController.State.AWAITING_CUE) {
            armedAt = android.os.SystemClock.uptimeMillis()
            neutralSeen = false
            uncertaintyRecorded = false
            if (useCamera && isHand) {
                handDetector.updateProfile(handProfile)
                handDetector.arm()
            } else if (useCamera) {
                headDetector.updateProfile(headProfile)
                headDetector.presentCue(headCueSide)
            }
            statusMessage = if (useCamera) "Start at rest, then use your cue or Play this move."
                else "Manual mode · choose Play this move to continue."
        }
        sessionTick++
    }

    // Opt-in only: queues the best legal 2048 move locally so the player just performs their exercise.
    // Free Play stays strictly manual, and neutralSeen still gates every trigger until return to rest.
    LaunchedEffect(step, autoPickMove, currentState, board, freeOnly) {
        if (step == PracticeScreenStep.PLAY && !freeOnly && autoPickMove &&
            currentState == SessionController.State.READY && !board.isGameOver()
        ) {
            val best = Game2048Solver.bestMove(board)
            if (best != null) {
                chooseDirection(best)
                statusMessage = "AI queued ${best.name} — start at rest, then do your ${if (isHand) "hand" else "head"} move."
            }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Column(
        modifier = Modifier
            .weight(1f)
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (freeOnly) "Free Play · 2048" else if (isHand) "Hand Movement · 2048" else "Head Movement · 2048",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    controls.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (step == PracticeScreenStep.PLAY) {
                Button(
                    onClick = {
                        session.stop()
                        stopCamera()
                        saveSessionIfNeeded("Stopped by player.")
                        step = PracticeScreenStep.SUMMARY
                        sessionTick++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("STOP") }
            }
        }

        when (step) {
            PracticeScreenStep.INTRO -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { module = SwarPlayPracticeActivity.MODULE_HAND },
                        colors = if (isHand) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                    ) { Text("Hand Movement") }
                    Button(
                        onClick = { module = SwarPlayPracticeActivity.MODULE_HEAD },
                        colors = if (!isHand) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                    ) { Text("Head Movement") }
                }

                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (isHand) "Module 01 — Comfortable Hand Opening" else "Module 02 — Head Orientation to Cue",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            if (isHand) {
                                "Uses MediaPipe Hand Landmarker on-device to detect a comfortable hand-opening/release event confirming the game direction YOU choose."
                            } else {
                                "Uses MediaPipe Face Landmarker on-device to detect a comfortable head orientation toward an independent left/right cue — confirming the game direction YOU choose."
                            }
                        )
                        Text("• Frames stay strictly on this phone (zero uploads, zero recordings).", style = MaterialTheme.typography.bodySmall)
                        Text("• Does not diagnose, measure strength, prove visual attention, or claim clinical recovery.", style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Sample plan config
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Sample Practice Limits (demo only, not a prescription)", style = MaterialTheme.typography.titleSmall)
                        Text("Prompts: $promptLimit · Rest every: ${if (restEvery == 0) "Off" else "$restEvery"} · Rest: ${restSeconds}s")
                        Slider(value = promptLimit.toFloat(), onValueChange = { promptLimit = it.toInt() }, valueRange = 1f..10f)
                        if (!isHand) {
                            Text("Orientation cue side (independent of game direction):")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HeadCueSide.entries.forEach { s ->
                                    FilterChip(selected = headCueSide == s, onClick = { headCueSide = s }, label = { Text(s.label) })
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Auto-pick best move (on-device AI)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Queues the best legal 2048 move automatically so you just do your exercise. Free Play stays manual.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(checked = autoPickMove, onCheckedChange = { autoPickMove = it })
                        }
                    }
                }

                Button(
                    onClick = {
                        manual = false
                        if (hasCameraPermission) step = PracticeScreenStep.CALIBRATE
                        else permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Calibrate Camera & Start") }

                if ((isHand && handProfile.autoConfirmEnabled) || (!isHand && headProfile.acceptedSides.isNotEmpty())) {
                    OutlinedButton(
                        onClick = { manual = false; startPracticeSessionNow() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) { Text("Use Saved Calibration & Play 2048") }
                }

                OutlinedButton(
                    onClick = { manual = true; startPracticeSessionNow() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text("Skip Calibration (Play with Manual Fallback)") }

                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Back to Home") }
            }

            PracticeScreenStep.CALIBRATE -> {
                CameraWithOverlay(
                    onPreviewReady = { previewViewRef = it },
                    onPreviewDisposed = { if (previewViewRef === it) previewViewRef = null },
                    isHand = isHand,
                    handFrame = handFrame,
                    faceFrame = faceFrame
                )
                Text(statusMessage, style = MaterialTheme.typography.bodyMedium)

                if (isHand) {
                    val liveVal = handFeatures?.opennessSignal ?: 0f
                    SignalBar("Live hand-opening signal", liveVal, handProfile.triggerThreshold.takeIf { handProfile.autoConfirmEnabled }, 1.0f)
                    handFeatures?.issueReason?.let {
                        Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Mirror front camera")
                        Switch(checked = mirrorPreview, onCheckedChange = { mirrorPreview = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HandSide.entries.forEach { s ->
                            FilterChip(selected = selectedHand == s, onClick = { selectedHand = s }, label = { Text(s.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val feat = handFeatures
                                if (feat != null && feat.handPresence) {
                                    handRestSamples.add(feat.opennessSignal)
                                    statusMessage = "Saved Rest sample (${handRestSamples.size}/3): ${"%.2f".format(feat.opennessSignal)}"
                                } else {
                                    statusMessage = feat?.issueReason ?: "No hand detected yet — show one palm or switch to Either hand."
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) { Text("Rest (${handRestSamples.size}/3)") }
                        OutlinedButton(
                            onClick = {
                                val feat = handFeatures
                                if (feat != null && feat.handPresence) {
                                    handOpenSamples.add(feat.opennessSignal)
                                    statusMessage = "Saved Open sample (${handOpenSamples.size}/3): ${"%.2f".format(feat.opennessSignal)}"
                                } else {
                                    statusMessage = feat?.issueReason ?: "No hand detected yet — show one palm or switch to Either hand."
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) { Text("Open (${handOpenSamples.size}/3)") }
                    }
                    Button(
                        onClick = {
                            val built = HandCalibrationProfile.build(selectedHand, handRestSamples.toList(), handOpenSamples.toList())
                            handProfile = built
                            calStore.saveHand(built)
                            handDetector.updateProfile(built)
                            statusMessage = built.summaryMessage
                            startPracticeSessionNow()
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Save Hand Calibration & Play 2048") }
                } else {
                    val neutralYaw = headNeutralSamples.average().toFloat().takeIf { !it.isNaN() } ?: headProfile.neutralYawDeg
                    val relYaw = (headFeatures?.yawDeg ?: 0f) - neutralYaw
                    Text("Live relative yaw: ${"%.1f".format(relYaw)}° · ${if (headFeatures?.usedMatrix == true) "4×4 pose matrix" else "landmark fallback"}")
                    headFeatures?.issueReason?.let {
                        Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Mirror front camera")
                        Switch(checked = mirrorPreview, onCheckedChange = { mirrorPreview = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val feat = headFeatures
                                if (feat != null && feat.facePresence) {
                                    headNeutralSamples.add(feat.yawDeg)
                                    statusMessage = "Saved Neutral sample (${headNeutralSamples.size}): ${"%.1f".format(feat.yawDeg)}°"
                                } else {
                                    statusMessage = feat?.issueReason ?: "No face detected yet — center your face in good lighting."
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) { Text("Neutral (${headNeutralSamples.size})") }
                        OutlinedButton(
                            onClick = {
                                val feat = headFeatures
                                if (feat != null && feat.facePresence) {
                                    headLeftSamples.add(relYaw)
                                    statusMessage = "Saved Left sample (${headLeftSamples.size}): ${"%.1f".format(relYaw)}°"
                                } else {
                                    statusMessage = feat?.issueReason ?: "No face detected yet — center your face in good lighting."
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) { Text("Left (${headLeftSamples.size})") }
                        OutlinedButton(
                            onClick = {
                                val feat = headFeatures
                                if (feat != null && feat.facePresence) {
                                    headRightSamples.add(relYaw)
                                    statusMessage = "Saved Right sample (${headRightSamples.size}): ${"%.1f".format(relYaw)}°"
                                } else {
                                    statusMessage = feat?.issueReason ?: "No face detected yet — center your face in good lighting."
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                        ) { Text("Right (${headRightSamples.size})") }
                    }
                    Button(
                        onClick = {
                            val built = HeadCalibrationProfile.build(
                                neutralYawDeg = neutralYaw,
                                neutralPitchDeg = headFeatures?.pitchDeg ?: 0f,
                                neutralAbsoluteSamplesDeg = headNeutralSamples.toList(),
                                leftRelativeSamplesDeg = headLeftSamples.toList(),
                                rightRelativeSamplesDeg = headRightSamples.toList()
                            )
                            headProfile = built
                            calStore.saveHead(built, mirrorPreview)
                            headDetector.updateProfile(built)
                            statusMessage = built.summaryMessage
                            startPracticeSessionNow()
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Save Head Calibration & Play 2048") }
                }

                OutlinedButton(
                    onClick = { startPracticeSessionNow() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Skip Calibration (Manual Fallback)") }
                OutlinedButton(
                    onClick = { stopCamera(); step = PracticeScreenStep.INTRO },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Back") }
            }

            PracticeScreenStep.PLAY -> {
                // Top status chips: mode + prompt counter + score
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            when (currentState) {
                                SessionController.State.FREE_PLAY -> "FREE PLAY"
                                SessionController.State.PAUSED -> "PAUSED"
                                SessionController.State.RESTING -> "RESTING (${restRemainingSec}s)"
                                else -> "Prompts: $promptsUsed / $promptLimit"
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text("Score: ${board.score} · Moves: ${board.moves}", style = MaterialTheme.typography.titleSmall)
                }

                // Live 2048 board (supports direct swipe in addition to direction buttons)
                Game2048BoardView(
                    board = board,
                    onSwipe = { dir ->
                        if (currentState == SessionController.State.READY ||
                            currentState == SessionController.State.FREE_PLAY
                        ) chooseDirection(dir)
                    }
                )
                if (board.isGameOver()) {
                    Text(
                        "No more moves left — tap Reset 2048 to start a new board.",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                // Independent Head orientation cue banner when awaiting movement
                if (!isHand && currentState == SessionController.State.AWAITING_CUE && pendingAction != null) {
                    HeadCueTargetBanner(cueSide = headCueSide)
                }

                // Pending move card
                if (currentState == SessionController.State.AWAITING_CUE && pendingAction != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Pending move: ${pendingAction.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                if (isHand) "Open your hand comfortably to confirm ${pendingAction.name}."
                                else "Turn comfortably toward the ${headCueSide.label.lowercase()} to confirm ${pendingAction.name}.",
                                textAlign = TextAlign.Center
                            )
                            if (autoPickMove) {
                                Text(
                                    "Queued by on-device 2048 AI · Turn off auto-pick below to choose manually next turn.",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                if (!freeOnly && currentState != SessionController.State.FREE_PLAY) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Auto-pick best move (on-device AI)", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = autoPickMove, onCheckedChange = { autoPickMove = it })
                    }
                }

                // Compact live camera preview during practice (released in Free Play)
                if (useCamera) {
                    CameraWithOverlay(
                        onPreviewReady = { previewViewRef = it },
                        onPreviewDisposed = { if (previewViewRef === it) previewViewRef = null },
                        isHand = isHand,
                        handFrame = handFrame,
                        faceFrame = faceFrame,
                        heightDp = 150
                    )
                }

                Text(statusMessage, style = MaterialTheme.typography.bodyMedium)

                // Controls based on SessionController state
                when (currentState) {
                    SessionController.State.RESTING -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Brief rest: ${restRemainingSec}s remaining", style = MaterialTheme.typography.titleMedium)
                                Text("Take your time. You can end practice anytime and keep playing in Free Play.")
                                OutlinedButton(onClick = {
                                    session.pause()
                                    handDetector.disarm(); headDetector.stop()
                                    sessionTick++
                                }, modifier = Modifier.fillMaxWidth()) { Text("Pause") }
                            }
                        }
                    }

                    SessionController.State.PAUSED -> {
                        Text("Control for this session · ${controls.label}")
                        if (controls.scanMs > 0) {
                            if (controls.scanMs < 5000) OutlinedButton(onClick = {
                                controls = controls.copy(access = controls.access.copy(
                                    intervalMs = minOf(5000, controls.scanMs + 500)))
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("Slow scan by up to 500 ms")
                            }
                            OutlinedButton(onClick = {
                                controls = controls.copy(access = AccessSetting(Route.DIRECT, 0))
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("Use direct touch")
                            }
                        } else OutlinedButton(onClick = {
                            controls = controls.copy(access = AccessSetting(Route.TOUCH, 2000))
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Use one-button scan · 2000 ms")
                        }
                        Button(
                            onClick = { session.resume(); sessionTick++ },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        ) { Text("Resume") }
                    }

                    SessionController.State.AWAITING_CUE -> {
                        Button(
                            onClick = {
                                val moved = session.skipAndMove()
                                handDetector.disarm(); headDetector.stop()
                                if (moved != null) executeMoveOnBoard(moved, fromFallback = true)
                                sessionTick++
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        ) { Text("Play this move (Manual Fallback)") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    session.pause()
                                    handDetector.disarm(); headDetector.stop()
                                    statusMessage = "Paused. Pending move cleared."
                                    sessionTick++
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Pause / Cancel") }
                            OutlinedButton(
                                onClick = {
                                    session.stop()
                                    saveSessionIfNeeded("Recalibrating.")
                                    manual = false
                                    step = PracticeScreenStep.CALIBRATE
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Recalibrate") }
                        }
                    }

                    SessionController.State.READY,
                    SessionController.State.FREE_PLAY -> {
                        Text(
                            if (currentState == SessionController.State.FREE_PLAY) {
                                "Free Play — choose any direction to move immediately:"
                            } else {
                                "Step 1 — Choose your intended game direction:"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(GameAction.LEFT, GameAction.UP, GameAction.RIGHT, GameAction.DOWN).forEach { dir ->
                                Button(
                                    onClick = {
                                        chooseDirection(dir)
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                                        .semantics { contentDescription = "Move ${dir.name.lowercase()}" },
                                    shape = RoundedCornerShape(12.dp)
                                ) { Text(dir.name.take(1), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                        if (currentState == SessionController.State.FREE_PLAY) {
                            OutlinedButton(
                                onClick = {
                                    stopCamera()
                                    saveSessionIfNeeded("Practice complete.")
                                    step = PracticeScreenStep.SUMMARY
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text("Finish & View Session Summary") }
                        }
                    }

                    SessionController.State.STOPPED -> Unit
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (currentState in setOf(SessionController.State.READY, SessionController.State.FREE_PLAY)) {
                        OutlinedButton(onClick = {
                            session.pause()
                            handDetector.disarm(); headDetector.stop()
                            sessionTick++
                        }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Pause") }
                    }
                    OutlinedButton(
                        onClick = { board = Game2048Board(); statusMessage = "Board reset." },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("Reset 2048") }
                    OutlinedButton(
                        onClick = {
                            session.stop()
                            stopCamera()
                            saveSessionIfNeeded("Session finished.")
                            step = PracticeScreenStep.SUMMARY
                            sessionTick++
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("End Session") }
                }
            }

            PracticeScreenStep.SUMMARY -> {
                val snap = summarySnapshot
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Session Summary (factual counts only)", style = MaterialTheme.typography.titleLarge)
                        if (snap != null) {
                            Text("Prompts used: ${snap.promptsUsed}")
                            Text("Recognised voluntary events: ${snap.confirmedPracticeCues}")
                            Text("Uncertain events: ${snap.uncertainPracticeCues}")
                            Text("Skipped / manual fallback: ${snap.skippedPracticeCues}")
                            Text("Approved moves: ${snap.approvedMoves}")
                            Text("Completed board moves: ${snap.completedMoves}")
                            Text("Cancelled / blocked moves: ${snap.cancelledMoves}")
                        }
                        Text("No clinical, strength, attention, or recovery scores are calculated.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(
                    onClick = { startPracticeSessionNow() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text("Play Again") }
                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text("Back to Home (History Saved)") }
            }
        }
    }
    if (step == PracticeScreenStep.PLAY) {
        BoardSwitch(currentState,controls.scanMs) { choice ->
            if (currentState != session.state) return@BoardSwitch
            when (choice) {
                BoardChoice.SKIP -> {
                    handDetector.disarm(); headDetector.stop()
                    session.skipAndMove()?.let { executeMoveOnBoard(it,true) }
                }
                BoardChoice.END -> { session.endPractice(); stopCamera() }
                BoardChoice.PAUSE -> { session.pause(); stopCamera() }
                BoardChoice.RESUME -> session.resume()
                BoardChoice.STOP -> {
                    session.stop(); stopCamera()
                    saveSessionIfNeeded("Stopped by player.")
                    step = PracticeScreenStep.SUMMARY
                }
                else -> choice.move?.let(::chooseDirection)
            }
            sessionTick++
        }
    }
    }
}

@Composable
private fun CameraWithOverlay(
    onPreviewReady: (PreviewView) -> Unit,
    onPreviewDisposed: (PreviewView) -> Unit,
    isHand: Boolean,
    handFrame: HandDetectionFrame?,
    faceFrame: FaceDetectionFrame?,
    heightDp: Int = 220
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    onPreviewReady(this)
                }
            },
            onRelease = onPreviewDisposed,
            modifier = Modifier.fillMaxSize()
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (isHand) {
                handFrame?.detectedHands?.firstOrNull()?.imageLandmarks?.forEach { pt ->
                    drawCircle(Color(0xFF4FB6BB), radius = 7f, center = Offset(pt.x * size.width, pt.y * size.height))
                }
            } else {
                val pts = faceFrame?.imageLandmarks.orEmpty()
                listOf(1, 33, 263, 234, 454, 10, 152).forEach { i ->
                    pts.getOrNull(i)?.let { pt ->
                        drawCircle(Color(0xFFFFBA6B), radius = 8f, center = Offset(pt.x * size.width, pt.y * size.height))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeadCueTargetBanner(cueSide: HeadCueSide) {
    val color = MaterialTheme.colorScheme.secondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(BorderStroke(2.dp, color), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (cueSide == HeadCueSide.LEFT) Arrangement.Start else Arrangement.End
    ) {
        if (cueSide == HeadCueSide.LEFT) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text("TURN LEFT (orientation cue)", fontWeight = FontWeight.Bold)
        } else {
            Text("TURN RIGHT (orientation cue)", fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(34.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun SignalBar(label: String, value: Float, trigger: Float?, max: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "$label: ${"%.2f".format(value)}" + (trigger?.let { " (trigger: ${"%.2f".format(it)})" } ?: ""),
            style = MaterialTheme.typography.bodySmall
        )
        LinearProgressIndicator(
            progress = { (value / max.coerceAtLeast(0.01f)).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
        )
    }
}

@Composable
private fun Game2048BoardView(
    board: Game2048Board,
    onSwipe: (GameAction) -> Unit
) {
    val latestOnSwipe by rememberUpdatedState(onSwipe)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFBBADA0))
            .pointerInput(Unit) {
                var totalX = 0f
                var totalY = 0f
                var dispatched = false
                detectDragGestures(
                    onDragStart = {
                        totalX = 0f
                        totalY = 0f
                        dispatched = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (dispatched) return@detectDragGestures
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        val threshold = 40.dp.toPx()
                        if (maxOf(abs(totalX), abs(totalY)) >= threshold) {
                            dispatched = true
                            val dir = if (abs(totalX) >= abs(totalY)) {
                                if (totalX < 0f) GameAction.LEFT else GameAction.RIGHT
                            } else {
                                if (totalY < 0f) GameAction.UP else GameAction.DOWN
                            }
                            latestOnSwipe(dir)
                        }
                    }
                )
            }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (r in 0 until 4) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until 4) {
                    val v = board.valueAt(r, c)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(tileColor(v)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (v > 0) {
                            Text(
                                text = v.toString(),
                                color = if (v <= 4) Color(0xFF776E65) else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (v >= 1024) 16.sp else 20.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tileColor(value: Int): Color = when (value) {
    0 -> Color(0xFFCDC1B4)
    2 -> Color(0xFFEEE4DA)
    4 -> Color(0xFFEDE0C8)
    8 -> Color(0xFFF2B179)
    16 -> Color(0xFFF59563)
    32 -> Color(0xFFF67C5F)
    64 -> Color(0xFFF65E3B)
    128 -> Color(0xFFEDCF72)
    256 -> Color(0xFFEDCC61)
    512 -> Color(0xFFEDC850)
    else -> Color(0xFFEDC22E)
}
