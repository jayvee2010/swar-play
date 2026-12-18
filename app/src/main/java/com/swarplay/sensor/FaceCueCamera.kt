package com.swarplay.sensor

import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * On-device ML Kit face tracking bound to the visible demo activity.
 * Camera permission MUST be requested before start(). No frames are saved.
 * Does not run over third-party games yet (foreground service is a future task).
 */
class FaceCueCamera(
    private val activity: ComponentActivity,
    private val onTurn: (FaceTurnDetector.Turn) -> Unit,
    private val onStatus: (String) -> Unit,
    private val onObservation: (Float?, Boolean) -> Unit = { _, _ -> }
) {
    private val turnDetector = FaceTurnDetector()
    private val mlKit = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .build()
    )
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var executor: ExecutorService? = null
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        turnDetector.reset()
        val cameraFuture = ProcessCameraProvider.getInstance(activity)
        cameraFuture.addListener({
            if (!running) return@addListener
            try {
                val p = cameraFuture.get()
                provider = p
                val worker = Executors.newSingleThreadExecutor()
                executor = worker
                val analyser = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis = analyser
                analyser.setAnalyzer(worker) { proxy -> analyse(proxy) }
                p.unbindAll()
                p.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, analyser)
                onStatus("Front camera active. Turn head left/right, return to neutral between turns.")
            } catch (e: Exception) {
                onStatus("Camera unavailable: ${e.javaClass.simpleName}")
                stop()
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(activity))
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyse(proxy: androidx.camera.core.ImageProxy) {
        if (!running) { proxy.close(); return }
        val image = proxy.image
        if (image == null) { proxy.close(); return }
        try {
            mlKit.process(InputImage.fromMediaImage(image, proxy.imageInfo.rotationDegrees))
                .addOnSuccessListener { faces ->
                    if (!running) return@addOnSuccessListener
                    val faceYaw = faces.singleOrNull()?.headEulerAngleY
                    onObservation(faceYaw, faces.size == 1)
                    val event = turnDetector.observe(
                        faceYaw,
                        oneFace = faces.size == 1
                    )
                    if (event != null) onTurn(event)
                }
                .addOnFailureListener {
                    onObservation(null, false)
                    onStatus("Face detection temporarily unavailable. Switch disarmed.")
                }
                .addOnCompleteListener { proxy.close() }
        } catch (e: Exception) {
            proxy.close()
        }
    }

    fun stop() {
        running = false
        turnDetector.reset()
        analysis?.clearAnalyzer()
        analysis = null
        provider?.unbindAll()
        provider = null
        executor?.shutdown()
        executor = null
    }

    fun close() {
        stop()
        mlKit.close()
    }
}
