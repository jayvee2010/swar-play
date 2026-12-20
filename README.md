# SwarPlay — One engine. Two purposes.

**[Download the Android test APK](https://media.githubusercontent.com/media/jayvee2010/swar-play/arjit/apk/SwarPlay-debug.apk)** · [View file on GitHub](apk/SwarPlay-debug.apk)

This debug build uses Android source commit `3e88203` (built with `SWARPLAY_CLUE_ORIGIN=https://swarplay-clues.arjit-ujjawal-btech2025.workers.dev`, currently backed by Groq `openai/gpt-oss-120b` while Reskilll credits are unavailable). It includes merged `main` (`5e095ad`, see `docs/DEVICE_VERIFICATION.md` for earlier device notes); physical device testing of this combined build is pending. The five activities use local controls and fall back offline cleanly. The optional [Cloudflare deployment](cloudflare/README.md) and [Node service](clue-service/README.md) are alternatives. Keep provider credentials on the server.

APK SHA-256 · `282a18570d4797f5619802b6aff9bb43a90ae08565bfa37bef8abe90d4fd164d`

**Find my control** · [Adaptive access and five-category integration](docs/ADAPTIVE_ACCESS.md) covers local calibration, manual approval, model limits and how to add verified inputs.

**Speech and recall branch** · See [Words and picture recall](docs/WORDS_AND_RECALL.md) for the new sample activities, test procedure and integration boundaries. The original feature table and build audit below describe the earlier baseline.

SwarPlay is a smartphone-native adaptive gaming prototype built around **two independent purposes**:

- **Accessibility Mode — Play Your Way:** player-directed, accessible controls for compatible games; no therapist or rehabilitation exercises required.
- **Rehabilitation Mode — Practise Through Play:** optional practice prompts, limits and rests combined with gameplay. After the planned practice ends, accessible play stays available.

> A person never needs to complete rehabilitation exercises to earn the ability to play.

## Five activities, one Android app

The local branch **feat/speech-and-recall** integrates main (4bb6804), ganesh-works (aee215a) and feat/accessible-head-switch-calibration (396f6df). Treat the earlier BUILD_STATUS and branch-specific guides as historical where they differ from this page.

| Home choice | Where to try it | Input |
| --- | --- | --- |
| Hand movement | Built-in 2048 | Calibrated MediaPipe hand opening or manual fallback |
| Head movement | Built-in 2048 | Calibrated head turn or manual fallback |
| Words | Preview or a verified rope | Personal acoustic examples, bilingual hints or self-report |
| Picture recall | Preview or a verified rope | Apple and Sun, plus a single-object task |
| Free Play | Built-in 2048, taught rope paths or advanced overlays | Direct touch or single-switch scanning |

Start with **My control → Calibrate**. Rate a short test and approve the control. The [adaptive access profile](docs/ADAPTIVE_ACCESS.md) supplies touch or scan timing to all five routes. 2048 → Free Play works without camera, accessibility permission, a network connection or a practice plan. Settings opens the additional directional test board and external game presets. Use **Use my personal control** there to import the approved setting while preserving overlay order and confirmation preferences. The head and hum access switches are experimental in that test board.

### Floating launcher and phone test

1. Open SwarPlay and choose **Open accessibility settings**. Enable SwarPlay accessible game controls, return to SwarPlay, then turn on **Floating bubble**. It stays enabled for the service session. No draw-over-other-apps permission is needed.
2. Tap **Try bubble on home screen**. Drag the handle to either edge, rotate the phone, then tap to open the shortcuts. Hide and re-enable it. Check that the handle disappears on lock and during active controls.
3. Verify that Hand and Head use the same built-in 2048 board. Check both calibrated and manual confirmation, wrong-side turns, a held cue and Free Play after the sample. The test board under Settings is for input diagnostics.
4. Install the original Cut the Rope by ZeptoLab separately. Finish onboarding. Use a stationary opening. Tap the bubble, select Words or Picture recall, then teach and test each required path. The launcher opens setup without sending any gesture. Verify the rope actually broke before saving a path. Reset the level manually.
5. Test the two practice modes with a fresh alignment for each. Confirm an incorrect picture leaves the chosen rope intact. Check unrelated speech, microphone denial, screen lock, switching apps, and a second attempt after a reset. Never arm on ads or menus.
6. Verify the adaptive pace with touch and scan. Online clues are optional. Internet permission remains available for a configured server and optional upload. Record the device, Android and game versions and measured outcomes separately.

### Build and verify

Use JDK 17 and Android SDK 35. The included wrapper pins Gradle 8.9. Set ANDROID_HOME or use local.properties, then run:

~~~sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
~~~

The test APK is under app/build/outputs/apk/debug/app-debug.apk. The merged build includes local JVM tests. No live sensor, actual game cut, phone latency or clinical result is implied. Verify the handset using [the movement guide](docs/HAND_MOVEMENT.md), [head guide](docs/HEAD_MOVEMENT.md), [rope guide](docs/WORDS_AND_RECALL.md) and [switch checklist](docs/SINGLE_SWITCH_FREE_PLAY.md). The external game itself is installed separately. Android 11+ is required for teaching actual rope paths.

### Ownership and integration boundaries

PlayerHome routes to the five activities. AccessStore and ControlPlan own the approved input and scan timing. SessionController handles board and directional sessions. PracticeTurn handles one-use scene tokens and opaque rope actions. A single SwarAccessibilityService owns external gestures, with exclusive rope and direction modes. The built-in 2048 board accepts local actions without injecting Android gestures. A selection cannot increase a practice limit. Camera inference stops in Free Play.

### Optional model gateway

The [deployment guide](clue-service/README.md) covers the isolated Reskilll clue service, billing guard and public HTTPS origin. The app runs offline by default. Online builds request only a fixed household pack when the player asks. Review the pack before saving. The provider key belongs on the server. Camera, microphone, control learning and gesture decisions stay on the phone.

## Local session records and backend (optional)

The app stores at most **50** aggregate session records, with counters and timestamps but no raw audio/video. Users can view history, share its JSON document and, by explicit action, upload to a backend they configure. Gesture outcomes distinguish approved, Android-completed and cancelled/rejected actions.

```bash
cd backend
npm test
npm start
```

The Node.js backend has **no third-party runtime dependencies**, works on Node 18+, and serves its local dashboard at `http://127.0.0.1:8787/` with totals, a 14-day activity chart, per-mode breakdown and recent sessions. It supports the shared versioned JSON schema, de-duplication, summary/filter endpoints, per-UTC-day activity aggregation and optional bearer-token authentication. It is a **development/trusted-network prototype**, not an internet-facing service or clinician portal.

Full API details: [backend/README.md](backend/README.md).

## Key architecture

```text
Player chooses a game action
        |
SessionController: accessible play / optional practice policy
        |
Android AccessibilityService → one-off approved swipe → supported game
        |
Android gesture callback → local aggregate history → share / optional upload

Demo-only camera head turns or microphone tone → accessible action
Cognitive direction recall → optional rehabilitation confirmation

Future: actual capability measurement → player-approved mapping → runtime controls
Future: clinician-approved physical / vocal exercise recognition
```

## Current priorities

See [current device verification](docs/DEVICE_VERIFICATION.md) for independently observed results and remaining handset checks.

1. Verify the app, overlay and sensor controls on a physical phone, and document results.
2. Verify the integrated MediaPipe hand and head calibration on physical devices, including missed tracking and held gestures.
3. Verify personal acoustic word matching against unrelated speech, noise, permission denial and microphone interruption.
4. Extend shared adaptive access beyond direct touch and touch scanning only after independent labelled trials and task-conflict checks; sensor practice cues are not access measurements.
5. Support real external games with tested profiles and a compliant cross-app camera/microphone lifecycle.
6. Validate accessibility, privacy, latency, false activations and clinician workflows before making rehabilitation effectiveness claims.

Additional details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/TESTING.md](docs/TESTING.md), [BUILD_STATUS.md](BUILD_STATUS.md).

**This is an engineering prototype, not a clinically validated treatment system.**
