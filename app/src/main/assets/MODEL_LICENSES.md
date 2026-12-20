# Bundled Model Sources and Licensing

All computer-vision models in `app/src/main/assets/` are processed 100% on-device. No camera frames, images, videos, or landmarks are transmitted to any server.

## 1. MediaPipe Hand Landmarker
- **File:** `hand_landmarker.task`
- **Source:** `https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task`
- **Provider:** Google MediaPipe Solutions
- **Documentation:** https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker
- **License:** Apache License 2.0 (see https://www.apache.org/licenses/LICENSE-2.0)

## 2. MediaPipe Face Landmarker
- **File:** `face_landmarker.task`
- **Source:** `https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task`
- **Provider:** Google MediaPipe Solutions
- **Documentation:** https://developers.google.com/edge/mediapipe/solutions/vision/face_landmarker
- **License:** Apache License 2.0 (see https://www.apache.org/licenses/LICENSE-2.0)

## Boundary Note
These models output observable geometric landmarks and transformation matrices. They do not measure muscle strength, diagnose visual field loss or spatial neglect, establish visual attention, or certify clinical recovery.
