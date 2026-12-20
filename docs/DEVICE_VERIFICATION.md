# Independent verification — 20 December 2026

## Recovery and provenance

The supplied workspace `/Users/jiyu/Desktop/svar_play` was empty, with no Git checkout or uncommitted work. Cloned `https://github.com/jayvee2010/swar-play.git` and inspected every fetched branch:

| Branch | Head | Relationship to unified source |
| --- | --- | --- |
| main | 4bb6804 | Included |
| ganesh-works | aee215a | Included, 39 commits behind arjit |
| feat/accessible-head-switch-calibration | 396f6df | Included, 16 commits behind arjit |
| arjit | f936e2e | Latest unified branch |

Created local `feat/speech-and-recall` from `origin/arjit`; that development branch did not exist on the remote at recovery. No teammate branch was reset or overwritten. A failed initial checkout encountered missing `git-lfs`; files left by that interrupted checkout were preserved in stash `codex-preserve-interrupted-lfs-checkout`. The retry left the optional prebuilt APK as an LFS pointer and checked out the source and bundled MediaPipe models successfully. Build the source APK; do not install the LFS pointer as an APK.

The chat attachment inventory was empty. `PROJECT.md` and `CATEGORY_3_4.md` were absent from the fetched trees and their tracked history. The requested previous conversation and those documents have therefore **not** been reviewed. README and the integration guides supplied the available baseline.

## Changes in this development pass

- Prevent duplicate measurements from assigning one cue to multiple actions, and avoid duplicate action mappings. Added a JVM regression test.
- Deliver MediaPipe errors on the main thread, reject stale errors after shutdown/restart, disarm practice detectors after inference failure, and use monotonic timestamps for camera cue ordering.
- Reject stale ML Kit face callbacks across camera restarts; reset tracking and disarm head-switch observations on inference failures.
- Add session-only direct-touch/scan changes and scan slowdown to the 2048 pause screen. Make Pause reachable in direct Free Play, and name direction controls for accessibility services.
- Include a Gradle 8.9 wrapper with the official distribution checksum. Run Android lint and Cloudflare relay tests in CI, with Node 24 for SQLite support.

## Checks actually completed

- Android source APK assembled with JDK 17, Gradle 8.9 and SDK 35.
- Android JVM tests: **171 passed, zero failures/errors** across 23 test suites.
- Android debug lint: **zero errors, 87 warnings**. Warnings include text localization, dependency updates, custom touch accessibility checks, view constructors and orientation. Passing lint is not an accessibility audit.
- Backend: **29 tests passed**.
- Reskilll clue service: **6 tests passed**, using test doubles; no live provider request or paid generation performed.
- Optional Cloudflare relay: **3 tests passed**.
- `git diff --check` passed.

The first lint attempt failed on a Google Maven download timeout. Retrying with a longer socket timeout completed successfully; it was not a source-code failure.

## Physical phone observations

Samsung M21, model SM-M215G, Android 13/API 33. ADB initially reported unauthorized; the user reset USB debugging authorization, then ADB reported `device`.

The freshly built `app/build/outputs/apk/debug/app-debug.apk` installed with `adb install -r` successfully. No existing `com.swarplay` package was present, so no previous SwarPlay app data was removed. MainActivity cold-launched successfully (ADB reported 3222 ms) and its rendered home screen showed the two game cards, the shared control entry, movement categories, Words and Picture recall. The crash buffer was empty when checked after launch.

Phone interaction was paused when the user began the Cut the Rope installation and Google sign-in appeared. No credentials were entered and no system software update was initiated.

| Capability | Physical verification status |
| --- | --- |
| Home and five-category navigation surface | Home rendered; every destination still needs interactive verification |
| Built-in 2048 moves, pause, scan, history | Pending |
| Hand and head calibration/recognition | Pending player gestures and camera permission |
| Words, noise rejection and microphone lifecycle | Pending player speech and microphone permission |
| Picture recall correctness and stale-action rejection | JVM coverage passed; handset test pending |
| Bubble dragging, menu, rotation and screen lock | Pending accessibility-service permission |
| Cut the Rope path teaching and actual rope cuts | Pending original game installation/onboarding and accessibility permission |
| Long-run performance, battery use and crash stress | Pending |

Do not interpret empty crash logs after launch as a full stability test. Android gesture completion is not proof that a game accepted a move or a rope actually broke.

## Adaptive mapping and network boundaries

All five categories are routed through one application and share `AccessStore`, `AccessLearner` and `ControlPlan`. The current automatic recommendation surface supports measured direct touch and touch scanning. Recommendations are reviewed and explicitly approved. Practice cues and game outcomes must not be relabelled as access-control trials. Automatic head, hand, brow, hum and external-switch recommendations remain unfinished until those inputs have independent measured trials, task-conflict validation and runtime routing across categories. This development pass does not claim that broader engine is complete.

`INTERNET` permission remains present. Server-only Reskilll credentials, the isolated clue gateway, budget controls, reviewed clue storage and built-in offline clues remain in place. No production clue origin or provider credentials were supplied; the installed debug build uses offline clues. Live API interoperability remains unverified.

## Reproduce

With JDK 17 and Android SDK 35 available through `ANDROID_HOME` or `local.properties`:

```sh
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
(cd backend && node --test)
(cd clue-service && npm ci --ignore-scripts && npm test)
(cd cloudflare && node --test)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Use Node 24 for all server test commands. On the inspected Mac, an isolated JDK, Android SDK, Gradle cache, build logs and temporary phone captures are under `/tmp/swarplay-tools`; no system-wide Java installation was replaced. Android reports are under `app/build/reports/`. No raw camera or microphone recordings were added to the repository.

## Next device session

Finish installing and onboarding the original ZeptoLab `com.zeptolab.ctr.ads`. Enable **SwarPlay accessible game controls** in Android Accessibility settings manually. Then test local 2048, category previews and shared control approval; perform comfortable physical hand/head movements and personal word recordings only when prompted. Teach and visually verify rope paths on a stationary level before testing dispatch. Record observations separately from unit-test expectations.

## Follow-up device session

After the user attempted to enable game controls, Android's accessibility manager reported that the service had been enabled at 21:53:34 and disabled by the system accessibility shortcut at 21:53:57. Bound and enabled service sets were empty at inspection. The shortcut button is not the SwarPlay game bubble.

An existing Hand Movement session showed `Hand inference error: failed precondition: The task graph hasn't been successfully started or error occurs during graph initializaton`. Logcat also reported a camera worker contending with the main thread in MediaPipe `Graph.waitUntilGraphDone()` / `getNativeHandle()`. This supports a shutdown/inference race; it does not establish that every possible model initialization error has been resolved.

Serialized model initialization, frame submission and shutdown in both MediaPipe engines, and added camera-session generation checks before processing/submitting frames. This prevents overlapping access to a model during shutdown and drops obsolete camera-worker frames. The updated build passed all 171 JVM tests and debug lint, and installed successfully with `adb install -r`. MainActivity then cold-launched in 2773 ms. Live recognition regression remains pending.

Before installing, ended the existing practice session through **End Session** to save its summary. Observed: one prompt, zero recognized voluntary events, one uncertain event, one manual fallback, one approved move, one completed board move, zero cancelled moves. These were observed session records, not automated gesture recognition results.

A subsequent Free Play test attempt found the phone on its lock screen before the control could be tapped. No unlock code was entered or lock bypass attempted. The accessibility service remained off and the original Cut the Rope package was still absent when checked. Further device testing requires the user to unlock the phone, enable the service itself and leave SwarPlay foreground; do not use the system shortcut afterward, since it toggles the service off.

## Cut the Rope setup attempt

The original `com.zeptolab.ctr.ads` was subsequently installed: version 4.4.1, versionCode 3000110. The accessibility service was enabled and bound. Inspected a stationary Level 1 opening with two ropes attached to one candy. No purchase, account sign-in or consent flow was completed by the agent.

Selecting **Teach and test · Left rope** opened the game but displayed no teaching overlay. Targeted logging captured the actual event: package `com.zeptolab.ctr.ads`, display `0`, window ID `-1`. Android redacts window IDs for this service, which deliberately has `canRetrieveWindowContent=false`; the adapter's unconditional rejection of negative IDs prevented setup.

Added `RopeWindowPolicy` to require the exact installed game's launcher activity (`com.unity3d.player.UnityPlayerActivity`), package and default display. Known window-ID changes still stop the session; unavailable IDs use the activity identity instead. Own overlay widget events are ignored while that overlay is attached, while other apps and game dialogs are rejected. No screen-content retrieval permission was added. This does not make the adapter recognize menus or ads drawn inside the same Unity activity: explicit scene alignment remains required.

The updated APK built, installed and passed **173 JVM tests**, with **zero lint errors and 87 warnings**. Two regression tests cover redacted IDs, known window changes, other apps, dialogs and displays. Before teaching could be retried, the phone was found locked. Actual path saving, Free Play dispatch, Words, Recall and actual rope cuts remain **unverified**. The original game opening has not been marked as a verified path.

## Completed Cut the Rope handset flows

Continued after the user unlocked the M21. Kept it awake temporarily while USB-powered, then restored the original setting (`0`). Important test-harness finding: stock `uiautomator dump` temporarily suppresses other accessibility services. This made SwarPlay's service disappear and reflowed the home screen during early inspection. Live rope tests were subsequently performed using screenshots and `adb shell input`, without UiAutomator. Do not use the old hierarchy-dump helper during active accessibility sessions.

With the window-ID fix installed, the teaching overlay remained visible. Observed real game events identify the Unity activity with redacted window ID `-1`; own overlay events identify `android.widget.FrameLayout` or `android.widget.LinearLayout` and were ignored correctly.

Verified and saved three paths in SwarPlay's own preferences:

- Two-rope opening: Left rope, crossing the left vertical rope near screen y=790; observed only that rope break.
- Same two-rope opening: Right rope, crossing its curved upper section near y=790; observed only that rope break, leaving the candy suspended from the left rope.
- Single-rope tutorial: Only rope; observed the rope break, candy reach the character, and the game display **Great!**.

Game resets and retries were performed through its own controls. The modern game has a limited candy/cut allowance and may return to the single-rope tutorial after failure; the two layouts must not be confused. Out-of-candies dialogs were dismissed without buying anything, watching ads or spending coins. No game data was cleared or edited. Saved paths are scene-specific even though storage keys currently identify display geometry, game version and one/two-rope mode rather than a level ID. A matching layout must be checked before every arm.

| Full flow | Handset result |
| --- | --- |
| Free Play | Armed matching two-rope scene, selected Right rope, separately confirmed; only right rope visibly broke; returned to scene check. Local record: `CUT_RIGHT / Free Play / NONE / Android completed`. |
| Words, manual route | On single-rope tutorial, selected Only rope, saw the scissors prompt, used **I tried it**, observed **Self-reported attempt** and a separate confirmation while rope remained intact. Confirmed once; rope broke and game showed **Great!**. Local record: `CUT_ONLY / WORD / SELF_REPORTED / Android completed`. This is not a microphone-recognition result. |
| Picture recall | On paired scene selected Right rope. Wrong Apple answer showed **Different picture. Right rope is still ready.**, both ropes intact. Reviewed legend, answered Sun, observed **Picture matched** and separate confirmation, then confirmed. Only right rope broke; returned to Free Play. Record: `CUT_RIGHT / RECALL / RECALLED / hints=1 / mismatch=true / Android completed`. |
| Interruption | A system volume popup interrupted an earlier path-save attempt; no right path was stored, so it was retested and explicitly saved. A Samsung edge-panel popup interrupted an earlier Words turn; its pending `WORD / SELF_REPORTED` record ended as `INTERRUPTED`. Retried successfully afterward. |
| Crash check | Android crash buffer empty after the completed flows. This is bounded smoke-test evidence, not a long-run stability or latency benchmark. |

The ordinary touch/manual-confirmation Cut the Rope flow is now set up and physically verified for Free Play, Words and paired Recall. Personal microphone enrollment/matching, scan timing/held switches, rotation, screen-lock stress and other levels remain separate uncompleted checks. No new sensor-access claim is implied.

Screenshots and targeted Logcat evidence from this session remain under `/tmp/swarplay-tools/device` and the temporary build folder. Key captures: `left-test-result.png`, `right-retest.png`, `freeplay-cut-result.png`, `single-words-confirm.png`, `words-cut-success.png`, `recall-wrong-answer.png`, `recall-correct-confirm.png`, `recall-cut-result.png`.
