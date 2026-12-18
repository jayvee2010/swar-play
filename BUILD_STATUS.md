# SwarPlay — Build Status and Implemented Features

**Audit date:** 18 December 2026  
**Product:** SwarPlay — *One engine, two purposes*  
**Primary product:** Adaptive mobile gaming for accessibility, with optional rehabilitation practice  
**Status:** Working **prototype source**, not a validated end-to-end rehabilitation product

> **Important:** This document describes what is implemented in the repository, not what has been proven on a physical handset. A successful Android build or unit test does not prove sensor accuracy, third-party game compatibility, clinical effectiveness, or Play Store policy compliance.

## 1. Where the code lives

| Branch / PR | Contents | Integration status |
| --- | --- | --- |
| `main` | Initial repository README only | Does **not** contain the application yet |
| `feat/android-accessibility-foundation` — [PR #1](https://github.com/jayvee2010/swar-play/pull/1) | Android UI, accessibility gesture bridge, built-in test game, experimental camera/microphone cues, cognitive task, local basic summaries | Open **draft** PR targeting `main` |
| `ganesh-works` — [PR #2](https://github.com/jayvee2010/swar-play/pull/2) | Everything in PR #1 **plus** bounded history, JSON export, local backend, opt-in upload, gesture outcome accounting, saved rehabilitation settings | Open PR targeting `feat/android-accessibility-foundation`; **not merged into `main`** |

**Use `ganesh-works` to inspect the most complete combined implementation.** Do not assume GitHub's default `main` branch contains these features.

## 2. Features currently implemented in source

| Area | What is built | Status / limitation |
| --- | --- | --- |
| Native Android foundation | Kotlin, Jetpack Compose, Android application, permissions and build configuration | **Implemented**; Android CI builds and JVM unit tests have passed |
| Two purposes | Accessibility Mode (*Play Your Way*) and optional Rehabilitation Mode (*Practise Through Play*) | **Implemented** as modes sharing the session/gesture system |
| Accessibility consent | Explicit user enablement of an Android `AccessibilityService` | **Implemented**; actual enablement is user-controlled in Android settings |
| Game input bridge | Floating accessibility overlay; directional selection; `dispatchGesture()` touch swipes; pause, skip and STOP | **Implemented**, but compatibility with third-party games is **not device-verified** |
| Target restrictions | User-selected supported game package and foreground package checks | **Implemented**; package detection and game integration still need device testing |
| Swipe targeting | Built-in test board supplies its measured on-screen rectangle | **Implemented for built-in board**; external-game coordinates still need profiles/calibration |
| Diagnostic game | Interactive **2048-style test board** displaying tiles and received gesture counts | **Implemented** as a test harness, **not** a full commercial 2048 game |
| Camera sensing | CameraX front camera + on-device Google ML Kit face detection; head yaw into discrete left/right cues; neutral re-arm | **Experimental; built-in test game only**; no cross-app background camera |
| Microphone sensing | `AudioRecord` capture and local pitch/periodicity test for a sustained humming-like tone; silence/re-arm and stop controls | **Experimental; built-in test game only**; **not** Hindi word recognition or speech assessment |
| Personal cue utilities | Pure Kotlin calibration thresholds and one-event-per-movement detector with tests | **Implemented as utilities**, **not wired to a full guided live sensor assessment** |
| Capability mapping | Reliability/effort/accidental-activation scoring and example mapping approval UI | **Prototype only**: example capability scores are invented for UI illustration, not sensed; approved suggestions do not yet activate real control bindings |
| Physical rehabilitation | Manual hand-opening prompt and confirmation workflow | **Simulation only**; hand landmarks/exercise quality are **not detected** |
| Cognitive rehabilitation | Timed direction-recall exercise and visible answer UI; correct answer can confirm a selected move; wrong answer is rejected | **Interactive prototype**; not a clinical cognitive test |
| Session policy | Prompt counting, manual confirmation, skip, uncertain-input rejection, pause, timed rest and prompt limit; free play after plan | **Implemented**, with unit tests |
| User autonomy | Accessible play does not require completing exercises; rehabilitation can end while accessible free play continues | **Implemented at session-policy level** |
| Safety lifecycle | STOP removes overlay and stops built-in demo sensor listeners; demo camera/audio stop on lifecycle pause | **Implemented in demo flow**; requires manual device validation |
| Practice accounting | Separate counts for prompts, confirmations, skips, uncertain cues and approved moves | **Implemented**; these are engineering observations, not evidence of patient progress |
| Gesture results | Android callback reconciles approved vs completed/cancelled gesture counts | **Implemented**; Android completing a gesture does **not** prove the game accepted it |
| Session history | Store up to **50** completed aggregate session summaries locally using SharedPreferences and versioned JSON, with a three-session recap on the home screen and a two-step **Clear history** erase control | **Implemented on `ganesh-works`** |
| Export | User-initiated Android share action for versioned JSON session history | **Implemented on `ganesh-works`** |
| Opt-in upload | User enters a backend URL and optional bearer token; explicit upload action | **Implemented on `ganesh-works`**; **no automatic sync** |
| Backend | Dependency-free Node.js HTTP service: session ingestion, schema validation, de-duplication, filtering, totals, per-UTC-day aggregation, bearer-token option, browser dashboard with a 14-day activity chart | **Implemented on `ganesh-works`**; development/trusted-network prototype, **not** a production medical backend |
| Saved rehabilitation settings | Local storage/restore of exercise, prompt limit, rest cadence and rest duration with validation | **Implemented on `ganesh-works`** |
| Automated checks | Android build/JVM unit tests, backend Node tests and debug APK artifact in GitHub Actions | **Implemented**; see CI section |

## 3. Current user-visible flow

### A. Accessibility Mode — Play Your Way

1. Open SwarPlay, enable its accessibility service, and choose Accessibility Mode.
2. Launch the built-in test board (preferred for testing), or experiment with a separately installed Android game using its exact package ID.
3. Select a direction in the floating overlay and explicitly confirm a swipe.
4. In the **built-in board only**, optionally grant permission and turn on **head-turn input** or the **humming/tone cue**.
5. Pause or STOP at any time. No prescription, therapist or practice requirement applies.

**Reality check:** Camera/microphone inputs and the accessible overlay are connected in the source, but no on-device evidence here establishes that they work reliably on a particular phone or in a third-party game.

### B. Rehabilitation Mode — Practise Through Play

1. Choose a sample rehabilitation task and configure prompt/rest limits; `ganesh-works` remembers these settings.
2. Launch the built-in board. The player chooses the intended game direction.
3. For **Memory / recall**, start the task, remember the direction and choose the answer after the delay. An incorrect answer does not approve a practice-triggered move.
4. For **Hand opening (manual)**, the user presses a manual confirmation control; this **does not** detect a physical exercise.
5. The session policy counts prompts, allows skipping, enforces rests and transitions to accessible free play when the practice limit is reached.
6. End the session; on `ganesh-works`, view history, export JSON or explicitly upload aggregate data to the optional backend.

**Reality check:** There is **no working prescribed-word speech rehabilitation**, **no live hand-opening recognition**, and **no validated clinical measurement**.

## 4. Architecture implemented

```text
Jetpack Compose setup / saved rehab plan
                 |
                 v
       SessionController (intent + policy)
        |          |            |
        |          |            +--> RecallExercise (cognitive demo)
        |          +--> optional practice limits/rest/skip
        v
SwarAccessibilityService + user-enabled overlay
        |
        +--> approved Android gesture --> demo board or selected external app
        +--> gesture callback --> completed / cancelled counters
        |
Local demo only: CameraX/ML Kit head turn or AudioRecord tone --> selected action
        |
SessionSummary -> bounded SessionHistory -> local JSON export
                                      |
                                      +--> explicit upload -> Node backend/dashboard
```

The `MappingRecommender` and `PersonalCueCalibrator` also exist, but the production pipeline **capability assessment → approved mapping → continuous adaptive control** is **not connected end to end**.

## 5. Testing and build verification

- **Latest checked combined-branch Android workflow:** [GitHub Actions successful run #50159613417](https://github.com/jayvee2010/swar-play/actions/runs/50159613417), head `f79af95ed1` on `ganesh-works`. The workflow includes Android `assembleDebug` + `testDebugUnitTest`, backend `node --test`, and debug APK artifact upload.
- **Tests implemented:** Kotlin/JVM session policy, mapping, personalised cue utilities, head turns, tone detection, cognitive recall, session history/JSON, recent-session recap, gesture reconciliation, plan persistence helpers, upload response/URL handling; backend schema, routes, authentication, daily aggregation and storage.
- **Not verified by CI:** successful gameplay on a real Android device; camera/microphone recognition reliability; accessibility gesture acceptance by third-party games; real-world false-positive rates, energy use and latency; offline clinical performance.
- **To test:** get the `swarplay-debug-apk` artifact from a successful run on `ganesh-works`, install on a physical Android phone, follow [docs/TESTING.md](docs/TESTING.md), and record actual results. For the backend, use `cd backend && npm test && npm start`.

Passing automated tests should be reported as **software test success**, not clinical validation.

## 6. Data and privacy boundaries

- Camera frames and microphone samples are processed in memory in the current sensor demos; the session history does **not** persist raw recordings.
- Stored and exported session records contain aggregate counters, times, mode and random session IDs, not individual exercise media or game package names.
- Backend upload is opt-in and initiated by a user action; there is no background upload.
- The Node service binds locally by default and has no TLS. Optional bearer-token authentication is **not** a substitute for a secure production hosting setup.
- No diagnosis, medical recommendation, rehabilitation efficacy, or regulatory clearance is established.

## 7. Not yet built / important known gaps

### Required for a credible hackathon demonstration

- [ ] Verify the complete gesture path on a **physical Android phone**, including real receipt by the built-in board and a separately installed compatible game.
- [ ] Implement **actual hand landmark tracking** and a therapist-approved hand-opening recognition task rather than a manual simulation.
- [ ] Complete **guided sensor calibration** with real measured reliability/effort and connect the approved cue-to-control profile to runtime controls.
- [ ] Implement personalised **speech-word/sound matching** for speech rehabilitation, with positive/negative calibration.
- [ ] Properly test background camera/microphone foreground-service behaviour for **external games**, or restrict the live demo to the built-in test game and state that limitation.
- [ ] Test accessibility controls and gesture dispatch safety, device performance, false activations, rest/STOP logic and offline operation.

### Later product development

- [ ] Multiple verified external-game profiles and continuous racing controls.
- [ ] More physical/facial/fine-motor exercises and true patient/therapist configuration workflows.
- [ ] User-tested accessible setup, individual sensitivity settings and assistive switch/scanning.
- [ ] Secure authenticated clinician accounts, protected remote storage and production privacy/compliance review.
- [ ] Clinical research assessing adherence/usability; do not extrapolate outcomes from engineering gesture tests.

## 8. Repository entry points

| Source | Purpose |
| --- | --- |
| [README.md](README.md) | Overview and development setup |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Engine constraints and session/backend design |
| [docs/TESTING.md](docs/TESTING.md) | Physical-device test plan |
| [backend/README.md](backend/README.md) | Backend API, dashboard, auth and local development |
| [app/src/main/java/com/swarplay/MainActivity.kt](app/src/main/java/com/swarplay/MainActivity.kt) | Android setup UI |
| [app/src/main/java/com/swarplay/game/SwarAccessibilityService.kt](app/src/main/java/com/swarplay/game/SwarAccessibilityService.kt) | Overlay, Android input dispatch and gesture outcomes |
| [app/src/main/java/com/swarplay/demo/DemoGameActivity.kt](app/src/main/java/com/swarplay/demo/DemoGameActivity.kt) | Playable diagnostic board and demo sensor controls |
| [app/src/main/java/com/swarplay/core/SessionController.kt](app/src/main/java/com/swarplay/core/SessionController.kt) | Shared accessibility/rehabilitation policy |
| [app/src/main/java/com/swarplay/core/RecallExercise.kt](app/src/main/java/com/swarplay/core/RecallExercise.kt) | Cognitive recall prototype |
| [app/src/main/java/com/swarplay/sensor](app/src/main/java/com/swarplay/sensor) | Camera, microphone and local cue detectors |
| [backend](backend) | Optional Node backend |

---

**Bottom line:** SwarPlay has a buildable native Android test application, shared mode/session logic, a manual cross-app gesture bridge, experimental on-device head-turn/humming inputs for its internal test game, a cognitive recall prototype, local aggregate histories/exports, an optional local backend and automated tests. **It is not yet a working end-to-end personalised rehabilitation engine for existing third-party mobile games.** The next priority is physical-device verification, followed by real rehabilitation sensor recognition and approved control mapping.
