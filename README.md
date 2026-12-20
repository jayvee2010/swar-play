# SwarPlay — One engine. Two purposes.

**Find my control** · [Adaptive access and five-category integration](docs/ADAPTIVE_ACCESS.md) covers local calibration, manual approval, model limits and how to add verified inputs.

**Speech and recall branch** · See [Words and picture recall](docs/WORDS_AND_RECALL.md) for the new sample activities, test procedure and integration boundaries. The original feature table and build audit below describe the earlier baseline.

SwarPlay is a smartphone-native adaptive gaming prototype built around **two independent purposes**:

- **Accessibility Mode — Play Your Way:** player-directed, accessible controls for compatible games; no therapist or rehabilitation exercises required.
- **Rehabilitation Mode — Practise Through Play:** optional practice prompts, limits and rests combined with gameplay. After the planned practice ends, accessible play stays available.

> A person never needs to complete rehabilitation exercises to earn the ability to play.

## Feature 5 — One-switch accessibility (new development)

The dedicated [single-switch implementation guide](docs/SINGLE_SWITCH_FREE_PLAY.md) documents the reusable scanner, input-source contract, safety/stop behaviour, integration instructions for teammates and physical-device tests. Its source is being developed on [PR #3](https://github.com/jayvee2010/swar-play/pull/3); features in that PR have not been merged into the upstream branches.

The scanner supports directional selection with one repeating input, options, Pause/Resume, STOP, practice fallback, end-practice, adjustable speed, optional confirmation and persisted access settings. A large on-screen switch is always available; optional head/hum events work only in the built-in demo. This is not yet validated on an external game or a physical assistive switch.

## Current development status

**Read [BUILD_STATUS.md](BUILD_STATUS.md) for the full, audited feature-by-feature implementation status, build evidence, limitations and remaining work (18 December 2026).** The status file is authoritative when older project notes disagree.

| Capability | Current level |
| --- | --- |
| Android app (Kotlin/Jetpack Compose), two modes | Implemented prototype |
| User-enabled AccessibilityService + floating manual game controls | Implemented; third-party game compatibility unverified |
| Built-in interactive 2048-style diagnostic board | Implemented test harness (not a full game) |
| On-device camera head-turn controls and microphone humming/tone detection | Experimental; **built-in test game only** |
| Hand-opening recognition and prescribed-word speech recognition | **Not implemented** |
| Timed direction-recall cognitive exercise | Interactive prototype |
| Practice rules: limits, skip, pause, rest and accessible free play | Implemented |
| Personal capability matching | Illustrative recommendation UI and calibration utilities; **not a working automatic assessment/mapping pipeline** |
| Completed/failed Android gesture callback tracking | Implemented; does not establish game receipt |
| Local session history, JSON export and saved rehab settings | Implemented on `ganesh-works` |
| Explicit optional upload + Node.js backend/API/dashboard | Implemented prototype; **not production secure** |
| Android and backend CI tests | Passing on the combined development branch |
| Verified external-game rehabilitation with camera/microphone AI | **Not implemented or device-verified** |

## Branches and pull requests

- **`main`** contains the merged Android foundation (**PR #1 — merged**) and session history / backend / dashboard work (**PR #2 — merged**).
- **`ganesh-works`** is fast-forwarded to `main` and adds the on-device **MediaPipe Hand Landmarker** and **Face Landmarker** modules (`com.swarplay.mediapipe`, `MediaPipeLabActivity`), bundled `.task` models, unit tests, and CI trigger updates. See [docs/HAND_MOVEMENT.md](docs/HAND_MOVEMENT.md) and [docs/HEAD_MOVEMENT.md](docs/HEAD_MOVEMENT.md).
- Open draft PRs #3 (`feat/universal-single-switch-free-play`) and #4 (`feat/accessible-head-switch-calibration`) remain separate and unmodified.

To inspect the **latest combined source**, check out `ganesh-works`:

```bash
git clone --branch ganesh-works https://github.com/jayvee2010/swar-play.git
cd swar-play
```

## Build and test Android

Open the project in Android Studio using **JDK 17**, Android SDK 35, and Gradle 8.9+. The app targets Android API 26+.

```bash
gradle :app:assembleDebug :app:testDebugUnitTest
```

For easier installation, open a **green GitHub Actions Android build on `ganesh-works`**, download the `swarplay-debug-apk` artifact, extract `app-debug.apk`, and install it on a physical Android phone.

**Start with the built-in test game:** enable **SwarPlay accessible game controls** under Android Accessibility Settings, return to the app, choose Accessibility Mode and tap **PLAY BUILT-IN TEST GAME**. Select a direction on the floating overlay, then select **Move / confirm**. A visible received-gesture counter helps troubleshoot actual swipe delivery. In the demo only, opt into the microphone/head-turn sensor tests with the corresponding buttons and Android permission prompts.

For rehabilitation, choose **Practise Through Play**, select **Memory / recall** or **Hand opening (manual)** and configure practice limits. The recall task is interactive; the hand-opening confirmation remains a **manual simulation**.

See [docs/TESTING.md](docs/TESTING.md) for the device checklist. No handset-level performance or sensor-accuracy results have been established by CI.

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
