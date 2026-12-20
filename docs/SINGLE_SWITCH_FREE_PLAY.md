# Feature 5 — Universal Single-Switch Free Play

**Branch:** `feat/universal-single-switch-free-play`  
**Pull request:** [PR #3](https://github.com/jayvee2010/swar-play/pull/3), based on `ganesh-works`  
**Scope:** Free Play with **one reliable action** plus safe use of the same input while practice is active. This is a reusable access system, not an eyebrow-only classifier or a rehabilitation exercise.

## What is implemented

- A **pure Kotlin scanner** cycling **LEFT → UP → RIGHT → DOWN → OPTIONS** with monotonic clock and a configurable 600–5000 ms scan interval.
- A large **ACTIVATE / single switch** button in the accessibility overlay; it is a touch backup even when a different input has been selected.
- Direction selection and an optional second confirmation scan to reduce unintended swipes.
- Options scanning for **PAUSE**, **SLOWER**, **FASTER**, **CHANGE INPUT**, **STOP** and **BACK**; in rehabilitation sessions **END PRACTICE** also appears.
- A paused scan offering **RESUME** and **STOP**, accessible with that same input.
- A practice fallback scan offering **PLAY MOVE**, **CANCEL MOVE**, **END PRACTICE**, **PAUSE**, and **STOP** without changing the player's previously selected direction.
- Selected-game foreground checks, session-policy gating, one outstanding gesture at a time, and callback-aware release of the next scan cycle.
- Edge-triggered input: holding a switch does not repeatedly select items. A release is required before another activation.
- Explicitly selected inputs: **TOUCH**, **EXTERNAL_SWITCH**, **EYEBROW**, **HEAD**, **HUM**, **HAND**, **CUSTOM**.
- An allowlisted USB/Bluetooth keyboard or assistive-switch path via Android accessibility key filtering: DPAD_CENTER, ENTER, SPACE or BUTTON_A. This may conflict with another active key-filtering accessibility service and **needs device testing**.
- When using the *built-in test game only*, the existing optional head-turn and humming detectors can emit an event into the shared scanner. These inputs need permissions and separate enablement.
- Accessible Free Play remains independent of rehabilitation; user can end practice without stopping play.
- Unit tests for basic scanning, input gating, custom order, single activation per held signal, optional confirmation, cancel, stop, practice fallback, source-change release and variable timing.

## Teammate integration contract

Use `SwarAccessibilityService.active` **only from the Android main thread** after the user has explicitly started a single-switch session and chosen that source.

```kotlin
// Source configured in the Home screen, e.g. SwitchSource.EYEBROW:
service.onSwitchDown(SwitchSource.EYEBROW) // stable intentional crossing
service.onSwitchUp(SwitchSource.EYEBROW)   // stable return to rest

// For a detector that ALREADY emits one pulse per gesture and re-arms:
service.onSwitchPulse(SwitchSource.EYEBROW)
```

Source types live at `app/src/main/java/com/swarplay/access/SwitchInputRouter.kt`.
Scan state lives at `app/src/main/java/com/swarplay/access/SingleSwitchScanner.kt`.
The Android bridge/UI remains in `app/src/main/java/com/swarplay/game/SwarAccessibilityService.kt`.

**Rules for a sensor integration:**

1. Require explicit input selection and relevant camera/mic permission before sending events.
2. Debounce with neutral/intentional calibration and emit **one** stable rising edge, then re-arm after release. Do not send every video/audio frame.
3. A detector **never** chooses left/right/up/down. It only calls the selected switch API; the player determines the move from the highlighted scanner item.
4. Always expose a separate large-touch backup and visible STOP.
5. Never send input after switching away from the approved game, pausing the session, STOP or losing permission. For an external game, running a camera/mic sensor in the background still needs a foreground-service lifecycle; that part is **not** implemented.
6. Do not claim an external Bluetooth switch was validated merely because Android key filtering compiles; check the particular key code on a real handset.

## Test Feature 5

1. Download a debug APK from a **successful** GitHub Actions run for the PR branch.
2. Enable the SwarPlay accessibility service under Android Settings.
3. In the app select **Play Your Way**, enable **one-switch automatic scanning**, choose **TOUCH**, set speed (e.g. 1200–1600 ms/item), and enable confirmation if accidental hits are an issue.
4. Start **PLAY BUILT-IN TEST GAME**. The overlay should highlight one direction at a time.
5. Using **only ACTIVATE / single switch**, select each of LEFT, UP, RIGHT, DOWN. The internal board's received-swipe counter and the overlay's Android gesture outcome counters should change accordingly.
6. Let the highlight reach **OPTIONS**, select it using the same switch, then verify slower/faster, Pause, Resume, Change Input, STOP and Back are navigable. STOP must remove the overlay; never require completing an exercise.
7. Hold the button or a hardware switch down through several scan intervals: the scanner must not generate repeated actions. Release and activate again.
8. Optional: select **HUM** or **HEAD** on the home screen, explicitly enable that sensor on the internal game screen, and verify **one sensor event selects the currently highlighted item** rather than steering automatically.
9. In **Practise Through Play**, selecting a direction should retain that pending direction and expose **Play Move**, **Cancel Move**, **End Practice**, **Pause**, **Stop** as scan choices. Use **End Practice** to reach Free Play with no further prompts.
10. Optionally install a *separate compatible Android game*, enter its **exact package name**, and verify the same single-switch scanning overlay dispatches swipes. External games are still experimental; do not claim compatibility without verifying the actual game's on-screen response.

## Known limitations and next steps

- Android CI tests the **logic and APK build**, not successful real-world switch, sensor, overlay or external-game operation.
- An Android gesture callback saying Completed does not establish that the game applied the move.
- The scanner is a **discrete turn-based control**: not a continuous racing accelerator or steering hold.
- Face eyebrow, hand landmark and personal speech-word recognisers are **teammate integration points**, not completed detectors.
- The current HEAD/HUM demos run only while the app's own activity is visible. Cross-app capture foreground services, notifications and permission/lifecycle handling are a separate integration milestone.
- Hardware key filtering may not receive the switch's events if another accessibility service owns filtering; use the on-screen backup.
- Further accessibility testing should cover TalkBack, real assistive switches, haptics, speech labels, high contrast, orientation, fatigue, switch speed and false triggers.
- For an external game, the team's game adapter must be calibrated against a verified board region (the internal demo already reports its measured region). No game strategy is inferred and no game is modified.

**Success means** a user can independently choose all four directions and pause, resume, end practice and stop using a single repeated action, with a safe fallback, on a tested handset and supported game. The automated tests alone do not establish this user outcome.
