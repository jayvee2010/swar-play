# SwarPlay — One engine. Two purposes.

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

Start with **Find my control**. Rate a short test and approve the control. The [adaptive access profile](docs/ADAPTIVE_ACCESS.md) supplies touch or scan timing to all five routes. Free Play → Choose a game → Play 2048 works without camera, accessibility permission, a network connection or a practice plan. Switch settings, games & history opens the additional directional test board and external game presets. Use **Use my personal control** there to import the approved setting while preserving overlay order and confirmation preferences. The head and hum access switches are experimental in that test board.

### Build and verify

Use JDK 17, Gradle 8.9 and Android SDK 35. Set ANDROID_HOME or use local.properties, then run:

~~~sh
gradle testDebugUnitTest assembleDebug
~~~

The test APK is under app/build/outputs/apk/debug/app-debug.apk. The merged build passed 163 local JVM tests. No live sensor, actual game cut, phone latency or clinical result is implied. Verify the handset using [the movement guide](docs/HAND_MOVEMENT.md), [head guide](docs/HEAD_MOVEMENT.md), [rope guide](docs/WORDS_AND_RECALL.md) and [switch checklist](docs/SINGLE_SWITCH_FREE_PLAY.md). The external game itself is installed separately. Android 11+ is required for teaching actual rope paths.

### Ownership and integration boundaries

PlayerHome routes to the five activities. AccessStore and ControlPlan own the approved input and scan timing. SessionController handles board and directional sessions. PracticeTurn handles one-use scene tokens and opaque rope actions. A single SwarAccessibilityService owns external gestures, with exclusive rope and direction modes. The built-in 2048 board accepts local actions without injecting Android gestures. A selection cannot increase a practice limit. Camera inference stops in Free Play.

### Optional model gateway

No paid model is required or contacted by this APK. Plan a separate authenticated server endpoint for generic bilingual clue packs only after Reskilll confirms the base URL, permitted models, retention terms and prices. Keep credentials in server secrets. Send preset catalogue IDs only. Validate returned IDs, languages, length and answer leakage, then require human approval before offline caching. No raw audio, images, player profiles or gameplay commands belong in that request. Reserve estimated costs before sending and stop at the internal $20 cap. Preserve the remaining $30. Keep bundled clues available on every failure. A future local text model can produce the same draft format.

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

1. Verify the app, overlay and sensor controls on a physical phone, and document results.
2. Implement on-device **hand landmark/exercise recognition** and guided personal calibration.
3. Add personalised **speech word/sound recognition**, not simply tone detection.
4. Complete the user-approved capability-to-game mapping pipeline.
5. Support real external games with tested profiles and a compliant cross-app camera/microphone lifecycle.
6. Validate accessibility, privacy, latency, false activations and clinician workflows before making rehabilitation effectiveness claims.

Additional details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/TESTING.md](docs/TESTING.md), [BUILD_STATUS.md](BUILD_STATUS.md).

**This is an engineering prototype, not a clinically validated treatment system.**
