package com.swarplay.mediapipe

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

class HandLandmarkerEngine(
    private val context: Context,
    private val onResult: (HandDetectionFrame) -> Unit,
    private val onError: (String) -> Unit
) {
    private var landmarker: HandLandmarker? = null
    private var lastTs = 0L
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var generation = 0L

    @Synchronized fun initialize() {
        if (landmarker != null) return
        val token = ++generation
        try {
            val opts = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ ->
                    val hands = result.landmarks().indices.map { i ->
                        val cat = result.handednesses().getOrNull(i)?.firstOrNull()
                        val side = when (cat?.categoryName()?.lowercase()) {
                            "left" -> HandSide.LEFT
                            "right" -> HandSide.RIGHT
                            else -> HandSide.EITHER
                        }
                        val imgPts = result.landmarks()[i].map { LandmarkPoint(it.x(), it.y(), it.z()) }
                        val worldPts = result.worldLandmarks().getOrNull(i)?.map { LandmarkPoint(it.x(), it.y(), it.z()) } ?: emptyList()
                        SingleHandData(side, cat?.score() ?: 0f, imgPts, worldPts)
                    }
                    val frame = HandDetectionFrame(result.timestampMs(), hands)
                        ui.post { if (token == generation) onResult(frame) }
                }
                .setErrorListener { error ->
                    ui.post { if (token == generation) onError(error.message ?: "Hand Landmarker error") }
                }
                .build()
            landmarker = HandLandmarker.createFromOptions(context, opts)
        } catch (t: Throwable) {
            ui.post { if (token == generation) onError("Hand model init failed: ${t.message}") }
        }
    }

    @Synchronized fun detectAsync(bitmap: Bitmap, timestampMs: Long) {
        val inst = landmarker ?: return
        val token = generation
        val ts = if (timestampMs <= lastTs) lastTs + 1L else timestampMs
        lastTs = ts
        try {
            inst.detectAsync(BitmapImageBuilder(bitmap).build(), ts)
        } catch (t: Throwable) {
            ui.post { if (token == generation) onError("Hand inference error: ${t.message}") }
        }
    }

    @Synchronized fun close() {
        generation++
        runCatching { landmarker?.close() }
        landmarker = null
    }
}

class FaceLandmarkerEngine(
    private val context: Context,
    private val onResult: (FaceDetectionFrame) -> Unit,
    private val onError: (String) -> Unit
) {
    private var landmarker: FaceLandmarker? = null
    private var lastTs = 0L
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var generation = 0L

    @Synchronized fun initialize() {
        if (landmarker != null) return
        val token = ++generation
        try {
            val opts = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumFaces(2)
                .setOutputFacialTransformationMatrixes(true)
                .setMinFaceDetectionConfidence(0.5f)
                .setMinFacePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ ->
                    val faces = result.faceLandmarks()
                    if (faces.isEmpty()) {
                        val frame = FaceDetectionFrame(result.timestampMs(), 0)
                        ui.post { if (token == generation) onResult(frame) }
                    } else {
                        val pts = faces[0].map { LandmarkPoint(it.x(), it.y(), it.z()) }
                        val mat = result.facialTransformationMatrixes()?.orElse(null)?.firstOrNull()
                        val frame = FaceDetectionFrame(result.timestampMs(), faces.size, mat, pts, 1f)
                        ui.post { if (token == generation) onResult(frame) }
                    }
                }
                .setErrorListener { error ->
                    ui.post { if (token == generation) onError(error.message ?: "Face Landmarker error") }
                }
                .build()
            landmarker = FaceLandmarker.createFromOptions(context, opts)
        } catch (t: Throwable) {
            ui.post { if (token == generation) onError("Face model init failed: ${t.message}") }
        }
    }

    @Synchronized fun detectAsync(bitmap: Bitmap, timestampMs: Long) {
        val inst = landmarker ?: return
        val token = generation
        val ts = if (timestampMs <= lastTs) lastTs + 1L else timestampMs
        lastTs = ts
        try {
            inst.detectAsync(BitmapImageBuilder(bitmap).build(), ts)
        } catch (t: Throwable) {
            ui.post { if (token == generation) onError("Face inference error: ${t.message}") }
        }
    }

    @Synchronized fun close() {
        generation++
        runCatching { landmarker?.close() }
        landmarker = null
    }
}
