# Module 01 — Hand Movement (MediaPipe Hand Landmarker)

## Status
- **Source implemented** on `ganesh-works` under `com.swarplay.mediapipe`.
- **Bundled model:** `app/src/main/assets/hand_landmarker.task` (Apache 2.0, 7,819,105 bytes, uncompressed via `noCompress += "task"`).
- **Unit tests added:** `app/src/test/java/com/swarplay/mediapipe/MediaPipeDetectorsTest.kt`.
- **CI verified:** Verified automatically by `.github/workflows/android.yml` on push to `ganesh-works`.
- **Physical device validation:** Pending.

## How It Works
- `HandLandmarkerEngine`: Official MediaPipe `HandLandmarker` (`LIVE_STREAM`, `numHands=2`).
- `HandMovementAnalyzer`: Combines palm-width-normalised fingertip-to-wrist / fingertip-to-palm distances (median across 4 fingers) and PIP/DIP joint extension angles, with exponential smoothing.
- `HandCalibrationProfile` / `MediaPipeCalibrationMath`:
  - `trigger = R + 0.60 × (A - R)`
  - `release = R + 0.25 × (A - R)`
  - Automatically disables auto-confirm when rest and movement samples overlap.
- `HandGestureDetector`: 150 ms dwell, hysteresis, return-to-neutral disarming, at most one event per arming cycle.
- **Clinical boundary:** Observes visible hand shape change only. Does not measure grip force, strength, or clinical recovery.
