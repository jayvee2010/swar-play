package com.swarplay.mediapipe

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.swarplay.core.RecognitionStatus
import com.swarplay.game.SwarAccessibilityService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Integrated on-device MediaPipe Hand Landmarker & Face Landmarker lab screen.
 * Reuses the existing SwarAccessibilityService / SessionController without duplicating
 * MainActivity, AccessibilityService, or the ML Kit FaceCueCamera demo path.
 */
class MediaPipeLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MediaPipeLabScreen(onClose = { finish() }) } }
    }
}

@Composable
private fun MediaPipeLabScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var activeTab by remember { mutableStateOf(0) } // 0 = Hand, 1 = Head
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraRunning by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Ready. Camera frames stay strictly on-device.") }

    // Hand state
    val handAnalyzer = remember { HandMovementAnalyzer() }
    val handDetector = remember { HandGestureDetector() }
    var selectedHand by remember { mutableStateOf(HandSide.EITHER) }
    var handFrame by remember { mutableStateOf<HandDetectionFrame?>(null) }
    var handFeatures by remember { mutableStateOf<HandMovementFeatures?>(null) }
    var handProfile by remember { mutableStateOf(HandCalibrationProfile()) }
    val handNeutralSamples = remember { mutableStateListOf<Float>() }
    val handOpenSamples = remember { mutableStateListOf<Float>() }

    // Head state
    val headAnalyzer = remember { HeadPoseAnalyzer() }
    val headDetector = remember { HeadOrientationDetector() }
    var headCueSide by remember { mutableStateOf(HeadCueSide.RIGHT) }
    var faceFrame by remember { mutableStateOf<FaceDetectionFrame?>(null) }
    var headFeatures by remember { mutableStateOf<HeadPoseFeatures?>(null) }
    var headProfile by remember { mutableStateOf(HeadCalibrationProfile()) }
    val headNeutralSamples = remember { mutableStateListOf<Float>() }
    val headLeftSamples = remember { mutableStateListOf<Float>() }
    val headRightSamples = remember { mutableStateListOf<Float>() }

    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var executor by remember { mutableStateOf<ExecutorService?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    val handEngine = remember {
        HandLandmarkerEngine(
            context = context,
            onResult = { frame ->
                handFrame = frame
                val f = handAnalyzer.analyze(frame, selectedHand)
                handFeatures = f
                val ev = handDetector.process(f)
                if (ev is DetectorEvent.MovementDetected) {
                    val confirmed = SwarAccessibilityService.active?.session?.confirm(RecognitionStatus.DETECTED)
                    statusText = if (confirmed != null) {
                        "Hand opening detected — confirmed pending ${confirmed.name} move."
                    } else {
                        "Hand opening detected (signal ${"%.2f".format(ev.signal)}). No pending practice move."
                    }
                } else if (ev is DetectorEvent.Uncertain) {
                    statusText = ev.reason
                }
            },
            onError = { statusText = it }
        )
    }

    val faceEngine = remember {
        FaceLandmarkerEngine(
            context = context,
            onResult = { frame ->
                faceFrame = frame
                val f = headAnalyzer.analyze(
                    frame,
                    neutralYawDeg = headProfile.neutralYawDeg,
                    leftThresholdRelDeg = headProfile.leftTriggerRelDeg,
                    rightThresholdRelDeg = headProfile.rightTriggerRelDeg
                )
                headFeatures = f
                val ev = headDetector.process(f)
                if (ev is DetectorEvent.MovementDetected) {
                    val confirmed = SwarAccessibilityService.active?.session?.confirm(RecognitionStatus.DETECTED)
                    statusText = if (confirmed != null) {
                        "Head turn detected — confirmed pending ${confirmed.name} move."
                    } else {
                        "Head orientation detected (rel yaw ${"%.1f".format(ev.signal)}°). No pending practice move."
                    }
                } else if (ev is DetectorEvent.Uncertain) {
                    statusText = ev.reason
                }
            },
            onError = { statusText = it }
        )
    }

    fun stopAll() {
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

    fun startCamera(tab: Int) {
        stopAll()
        if (tab == 0) handEngine.initialize() else faceEngine.initialize()
        val pv = previewViewRef ?: return
        val exec = Executors.newSingleThreadExecutor()
        executor = exec
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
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
                                val bmp = proxy.toBitmap()
                                val m = Matrix().apply {
                                    if (proxy.imageInfo.rotationDegrees != 0) {
                                        postRotate(proxy.imageInfo.rotationDegrees.toFloat())
                                    }
                                    postScale(-1f, 1f, bmp.width / 2f, bmp.height / 2f)
                                }
                                val upright = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                                if (upright !== bmp) bmp.recycle()
                                val ts = System.currentTimeMillis()
                                if (tab == 0) handEngine.detectAsync(upright, ts)
                                else faceEngine.detectAsync(upright, ts)
                            } catch (_: Throwable) {
                                // Safely drop malformed frame.
                            } finally {
                                proxy.close()
                            }
                        }
                    }
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                cameraRunning = true
                statusText = if (tab == 0) "Hand Landmarker active (on-device)." else "Face Landmarker active (on-device)."
            } catch (t: Throwable) {
                statusText = "Camera unavailable: ${t.message}"
                stopAll()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasCameraPermission = ok
        if (ok) startCamera(activeTab)
        else statusText = "Camera permission denied. Manual fallback remains available."
    }

    DisposableEffect(Unit) {
        onDispose { stopAll() }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("MediaPipe Hand & Head Tracking", style = MaterialTheme.typography.headlineSmall)
        Text(
            "On-device only — no frames stored or uploaded. Detects observable movement events only (not strength, attention, or diagnosis).",
            style = MaterialTheme.typography.bodySmall
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { activeTab = 0; if (cameraRunning) startCamera(0) },
                modifier = Modifier.weight(1f)
            ) { Text("Hand Movement") }
            OutlinedButton(
                onClick = { activeTab = 1; if (cameraRunning) startCamera(1) },
                modifier = Modifier.weight(1f)
            ) { Text("Head Movement") }
        }

        Box(
            modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        previewViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (activeTab == 0) {
                    handFrame?.detectedHands?.firstOrNull()?.imageLandmarks?.forEach { pt ->
                        drawCircle(Color(0xFF4FB6BB), radius = 7f, center = Offset(pt.x * size.width, pt.y * size.height))
                    }
                } else {
                    val pts = faceFrame?.imageLandmarks.orEmpty()
                    listOf(1, 33, 263, 234, 454).forEach { i ->
                        pts.getOrNull(i)?.let { pt ->
                            drawCircle(Color(0xFFFFBA6B), radius = 8f, center = Offset(pt.x * size.width, pt.y * size.height))
                        }
                    }
                }
            }
        }

        Text(statusText, style = MaterialTheme.typography.bodyMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (hasCameraPermission) startCamera(activeTab)
                    else permLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.weight(1f)
            ) { Text(if (cameraRunning) "Restart Camera" else "Start Camera") }
            Button(
                onClick = { stopAll(); statusText = "Stopped and camera released." },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f)
            ) { Text("STOP") }
        }

        if (activeTab == 0) {
            Text("Hand signal: ${"%.2f".format(handFeatures?.opennessSignal ?: 0f)} · ${handFeatures?.trackingState?.label ?: "Idle"}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HandSide.entries.forEach { s ->
                    FilterChip(selected = selectedHand == s, onClick = { selectedHand = s }, label = { Text(s.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { handFeatures?.let { if (it.handPresence) handNeutralSamples.add(it.opennessSignal) } },
                    modifier = Modifier.weight(1f)
                ) { Text("Rest (${handNeutralSamples.size})") }
                OutlinedButton(
                    onClick = { handFeatures?.let { if (it.handPresence) handOpenSamples.add(it.opennessSignal) } },
                    modifier = Modifier.weight(1f)
                ) { Text("Open (${handOpenSamples.size})") }
            }
            Button(
                onClick = {
                    val p = HandCalibrationProfile.build(selectedHand, handNeutralSamples.toList(), handOpenSamples.toList())
                    handProfile = p
                    handDetector.updateProfile(p)
                    handDetector.arm()
                    statusText = p.summaryMessage
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Hand Calibration & Arm Detector") }
        } else {
            Text("Relative yaw: ${"%.1f".format(headFeatures?.relativeYawDeg ?: 0f)}° · ${if (headFeatures?.usedMatrix == true) "4×4 Matrix" else "Fallback"}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeadCueSide.entries.forEach { s ->
                    FilterChip(selected = headCueSide == s, onClick = { headCueSide = s }, label = { Text(s.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { headFeatures?.let { if (it.facePresence) headNeutralSamples.add(it.yawDeg) } },
                    modifier = Modifier.weight(1f)
                ) { Text("Neutral (${headNeutralSamples.size})") }
                OutlinedButton(
                    onClick = { headFeatures?.let { if (it.facePresence) headLeftSamples.add(it.relativeYawDeg) } },
                    modifier = Modifier.weight(1f)
                ) { Text("Left (${headLeftSamples.size})") }
                OutlinedButton(
                    onClick = { headFeatures?.let { if (it.facePresence) headRightSamples.add(it.relativeYawDeg) } },
                    modifier = Modifier.weight(1f)
                ) { Text("Right (${headRightSamples.size})") }
            }
            Button(
                onClick = {
                    val neutral = headNeutralSamples.average().toFloat().takeIf { !it.isNaN() } ?: 0f
                    val p = HeadCalibrationProfile.build(neutral, 0f, headNeutralSamples.toList(), headLeftSamples.toList(), headRightSamples.toList())
                    headProfile = p
                    headDetector.updateProfile(p)
                    headDetector.presentCue(headCueSide)
                    statusText = p.summaryMessage
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Head Calibration & Arm Cue") }
        }

        HorizontalDivider()
        OutlinedButton(
            onClick = {
                val moved = SwarAccessibilityService.active?.session?.skipAndMove()
                statusText = if (moved != null) "Manual fallback: sent ${moved.name}." else "Manual fallback used (no pending practice prompt)."
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Play this move (Manual Fallback)") }
        OutlinedButton(onClick = { stopAll(); onClose() }, modifier = Modifier.fillMaxWidth()) {
            Text("Back to Home")
        }
    }
}
