# SwarPlay

**Accessible Android gaming with optional movement, speech and memory practice.**

[Download the test APK](https://media.githubusercontent.com/media/jayvee2010/swar-play/main/apk/SwarPlay-debug.apk) · [Try it on a phone](#try-it-on-a-phone) · [Explore the architecture](#how-a-turn-works) · [Device results](docs/DEVICE_VERIFICATION.md)

Imagine playing 2048. You want to slide the tiles **left**, but the movement you can comfortably repeat is a small turn of your head **right**. In SwarPlay you choose Left, rest, then turn right. The tiles slide left.

That distinction between **what you want to do** and **how you can signal it** is the design behind SwarPlay. One comfortable movement can confirm any of four directions. If choosing a direction also takes effort, an optional on-device solver can suggest the next move.

Practice is always optional. You can start in Free Play, pause to change controls, or keep playing after a practice session ends.

## Five ways to play

| Activity | What the player does | Where it runs |
| --- | --- | --- |
| [Hand movement](docs/HAND_MOVEMENT.md) | Choose a move and open a hand within a calibrated range, or confirm manually. | Built-in 2048 |
| [Head movement](docs/HEAD_MOVEMENT.md) | Confirm a chosen direction with a calibrated head turn, then return to rest. | Built-in 2048 |
| [Words](docs/WORDS_AND_RECALL.md) | Try a word with English or Hindi hints. Use personal voice examples or tap **I tried it**. | Preview or a taught rope in Cut the Rope |
| [Picture recall](docs/WORDS_AND_RECALL.md) | Remember a picture and its rope. In paired play, Apple goes with the left rope and Sun with the right. | Preview or a taught rope in Cut the Rope |
| [Free Play](docs/SINGLE_SWITCH_FREE_PLAY.md) | Play directly or let choices highlight in sequence and select with one switch. | Built-in 2048 or taught rope paths |

## Try it on a phone

### Start with 2048 · Android 8 or later

1. Install the [debug APK](apk/SwarPlay-debug.apk) and open **2048 → Free Play**. Swipe to make a move. This route works offline without camera, microphone or accessibility access.
2. Open **My control → Calibrate**. Try direct touch and one-switch scanning, rate the effort and review the recommendation. Approve the control you want to use.
3. Choose **Hand movement** or **Head movement**. Allow camera access for tracking or use manual confirmation. Pick a direction and confirm it. Try holding the cue to check that a single movement produces one move.
4. Turn on **Auto-pick best move** to let the phone choose a direction. You still decide when to confirm it. Pause to change the control or slow the scan for this session.

### Take the controls into Cut the Rope · Android 11 or later

Install [ZeptoLab’s original Cut the Rope](https://play.google.com/store/apps/details?id=com.zeptolab.ctr.ads) separately. The in-app previews are available without the game.

1. In SwarPlay, choose **Open accessibility settings**, enable **SwarPlay accessible game controls**, then return and enable **Floating bubble**. Tap **Try bubble on home screen**. Drag the handle to either edge and tap it for shortcuts.
2. Open a level with a stationary starting position. Tap the bubble and choose **Words** or **Picture recall**. Opening the shortcut sends no gesture.
3. Teach a path by tracing a short line across one rope. Choose **Finish teaching**, then **Test**. Save only after you see the rope break. Repeat for the second rope if using paired recall.
4. Reset the level manually and check alignment before each attempt. Try an incorrect picture first. The chosen rope should remain intact. Retry with the matching picture and confirm the cut.

**Why the visual check matters** · Android can report that it sent a swipe without knowing whether a rope broke. SwarPlay replays a taught path and cannot reliably identify every menu, ad or shifted level. Only arm controls on the aligned game screen.

## How a turn works

SwarPlay is one Kotlin Android app with a Jetpack Compose interface and native accessibility overlays. The five activities share an approved control profile. Each game manages its own turn because SwarPlay owns the 2048 board and can only observe limited signals from an external game.

```mermaid
flowchart TD
    Trials["Voluntary trials and effort ratings"] --> Learner["Local access learner"]
    Learner --> Review["Player reviews and approves"]
    Review --> Profile["Shared control and scan timing"]
    Profile --> Board["2048 session controller"]
    Profile --> Rope["Single-use rope turn"]
    Choice["Player choice or optional solver"] --> Board
    Cue["Hand, head or manual confirmation"] --> Board
    Board --> Tiles["Update the local board"]
    Prompt["Words, recall or Free Play"] --> Rope
    Rope --> Check{"Confirmed and aligned?"}
    Check -->|Yes| Service["Accessibility service sends one taught swipe"]
    Check -->|No| Stop["Keep the rope intact"]
```

### What adapts on the phone

| Component | How it works | What the player controls |
| --- | --- | --- |
| [Access learner](app/src/main/java/com/swarplay/adaptive/AccessLearner.kt) | Bayesian estimates track hits and accidental activations separately. Recent trials carry more weight. Scan timing adds a margin to the slowest recent successful response. | Effort ratings matter. The learner can withhold a recommendation, and the player approves changes. |
| [Movement tracking](app/src/main/java/com/swarplay/mediapipe) | CameraX feeds bundled MediaPipe landmark models. Relative head rotation and hand opening are compared with a calibrated baseline. Separate activation and release thresholds help prevent repeat triggers. | Choose a comfortable cue or confirm manually. |
| [2048 solver](app/src/main/java/com/swarplay/mediapipe/Game2048Solver.kt) | A local expectimax search compares legal slides and samples possible tile spawns. It weighs merge gains and board layout. | Auto-pick is off by default. It queues a direction for confirmation. |
| [Personal word matching](app/src/main/java/com/swarplay/practice/PersonalWord.kt) | Three personal examples form a reference. Mel-frequency cepstral coefficients capture sound patterns and dynamic time warping compares attempts spoken at different speeds. | Similarity is a cue for review. The player can confirm or self-report. |

### Where each game draws the line

- **2048** · [SessionController](app/src/main/java/com/swarplay/core/SessionController.kt) keeps the pending direction separate from the confirmation cue. It coordinates rest, pause, practice limits and the transition to Free Play.
- **Cut the Rope** · [PracticeTurn](app/src/main/java/com/swarplay/practice/PracticeTurn.kt) ties a prompt to one target and rejects stale callbacks. An incorrect answer cannot redirect a swipe to another rope. [RopeBridge](app/src/main/java/com/swarplay/practice/RopeBridge.kt) handles taught paths. The [floating bubble](app/src/main/java/com/swarplay/game/PlayBubble.kt) launches setup.

See the [adaptive access guide](docs/ADAPTIVE_ACCESS.md) for the calibration model and the [architecture notes](docs/ARCHITECTURE.md) for implementation details.

## Offline operation and optional services

Core controls, movement detection, word matching and 2048 move selection run on the phone. Online clues are optional. If the service is unavailable, bundled clues keep practice available.

- **Clues** · The test APK points to `https://swarplay-clues.arjit-ujjawal-btech2025.workers.dev`. The [Cloudflare Worker](cloudflare/README.md) or [Node service](clue-service/README.md) can supply a household clue pack. Camera frames and voice recordings stay out of clue requests. Keep provider credentials on the server.
- **History** · Session summaries are stored locally. Sharing or uploading is a separate player action. The [optional history backend](backend/README.md) is intended for a trusted development network.

## What has been verified

Earlier [Samsung M21 testing on Android 13](docs/DEVICE_VERIFICATION.md) confirmed taught rope paths, Free Play cuts, manually confirmed Words turns and paired picture recall. The wrong-picture check left the rope intact. A correct answer followed by confirmation produced a visible cut.

**The combined APK still needs a fresh device pass.** Priorities include camera calibration, personal voice matching, held switches, bubble behavior across rotation and screen lock, and the new swipe and auto-pick controls. This is an accessibility prototype. Clinical outcomes have not been evaluated.

## Build and test

Use JDK 17, Android SDK 35 and the included Gradle 8.9 wrapper. Set `ANDROID_HOME` or configure `sdk.dir` in `local.properties`. Install Git LFS to retrieve the prebuilt APK when cloning.

```sh
# macOS or Linux
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

```powershell
# Windows PowerShell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

With USB debugging enabled, connect the phone, approve its authorization prompt and check that ADB lists it as `device`.

```sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Follow the [testing guide](docs/TESTING.md) and record the phone, Android version, game version and visible result of each action.

<details>
<summary>Prebuilt APK provenance and checksum</summary>

The [Git LFS artifact](apk/SwarPlay-debug.apk) was built from [Android source commit 3e88203](https://github.com/jayvee2010/swar-play/commit/3e88203) with the clue origin above. The checksum applies to this downloadable debug build.

SHA-256 · `282a18570d4797f5619802b6aff9bb43a90ae08565bfa37bef8abe90d4fd164d`

</details>
