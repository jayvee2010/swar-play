# Module 02 — Head Movement (MediaPipe Face Landmarker)

## Status
- **Source implemented** on `ganesh-works` under `com.swarplay.mediapipe` (alongside the existing ML Kit demo `FaceCueCamera`, which is preserved untouched).
- **Bundled model:** `app/src/main/assets/face_landmarker.task` (Apache 2.0, 3,758,596 bytes, uncompressed via `noCompress += "task"`).
- **Unit tests added:** `app/src/test/java/com/swarplay/mediapipe/MediaPipeDetectorsTest.kt`.
- **CI verified:** Verified automatically by `.github/workflows/android.yml` on push to `ganesh-works`.
- **Physical device validation:** Pending.

## How It Works
- `FaceLandmarkerEngine`: Official MediaPipe `FaceLandmarker` (`LIVE_STREAM`, `setOutputFacialTransformationMatrixes(true)`).
- `HeadPoseAnalyzer`: Extracts yaw/pitch/roll in degrees from the 4×4 column-major facial transformation matrix, with a documented nose-to-cheek landmark ratio fallback.
- `HeadCalibrationProfile`: Personal resting baseline + independent left/right thresholds (no fixed universal angle).
- `HeadOrientationDetector`: State machine `NEUTRAL → CUE_PRESENTED → WAITING_FOR_ORIENTATION → ORIENTATION_DETECTED → EVENT_CONSUMED → WAITING_FOR_RETURN → REARMED`.
- **Clinical boundary:** Head orientation alone does not track eye gaze, establish visual attention, or diagnose hemianopia/spatial neglect.
