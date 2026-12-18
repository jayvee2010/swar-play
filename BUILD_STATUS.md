# SwarPlay — Status Update (ganesh-works)

This branch (`ganesh-works`) was fast-forwarded from merged `main` (`4bb6804`, which already includes **merged PR #1** and **merged PR #2**) and extends it with on-device **MediaPipe Hand Landmarker** and **Face Landmarker** modules.

Open PR #3 (single-switch scanning) and PR #4 (personalised ML Kit head-switch calibration) were **not** modified or merged.

| Component | Status |
| --- | --- |
| Android foundation, Compose UI, AccessibilityService (PR #1) | **Merged** in `main` |
| Session history, JSON export, backend & dashboard (PR #2) | **Merged** in `main` (29/29 `node --test` passing locally) |
| Existing ML Kit demo head-turn camera (`FaceCueCamera`) | **Preserved** untouched |
| MediaPipe Hand Landmarker (`com.swarplay.mediapipe`) | **Implemented in source** + unit tests + bundled model; physical-device validation pending |
| MediaPipe Face Landmarker (`com.swarplay.mediapipe`) | **Implemented in source** + unit tests + bundled model; physical-device validation pending |
| GitHub Actions CI (`android.yml`) | Updated to run on pushes to both `main` and `ganesh-works` |
| Real external `org.andstatus.game2048` verification | **Not yet device-verified** |
