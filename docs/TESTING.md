# SwarPlay physical-device test: interactive controls (Milestone 2)

This milestone adds **a built-in 2048-style test board**, a live on-device microphone **periodic-tone** detector and CameraX + bundled ML Kit **head-yaw** detector. It does **not** recognise rehabilitation words, individual voiceprints, hand movements or eyebrow gestures, and it does not run camera/microphone sensors across other apps.

## Install

1. In GitHub Actions, open the most recent **green** Android build, download artifact `swarplay-debug-apk`, extract `app-debug.apk` and install it on a physical Android phone.
2. Open SwarPlay and tap **Enable accessibility service**. Turn on **SwarPlay accessible game controls** in Android Accessibility settings.
3. Return to SwarPlay. Select **Play Your Way**, then **PLAY BUILT-IN TEST GAME**.
4. A coloured 4x4 numbered board and a dark floating overlay should be visible. Swiping the board with your finger should update **Received gestures**. This verifies the test game itself.

## Verify the accessibility bridge

5. In the floating panel tap an arrow (e.g. LEFT), then **Move / confirm**. The board should update and increment the gesture count. If it doesn't:
   - Verify the accessibility service is actually enabled.
   - Ensure you are on the built-in game activity, not Android Settings or the launcher.
   - Try tapping inside the board manually.
   - Read the overlay status text for `game not foreground`, `swipe cancelled` or `Move rejected`.
6. Tap **Pause** and test that moves are blocked, then resume.
7. Tap **STOP**. The overlay must disappear immediately and stop dispatching actions.

## Test microphone sensor (Accessibility Mode only)

8. Relaunch the test game, tap **Enable sound cue**, and grant microphone permission.
9. Select a direction in the overlay. Hold a clear humming sound for approximately one second.
10. The app should display **Vocal cue detected** and attempt the selected move. Silence and very quiet audio should not trigger. Test background noise and unrelated speech, which may also trigger; this is **not** reliable speech recognition.
11. Tap **STOP sound**. The microphone must stop; no audio is uploaded or saved.

## Test camera sensor (Accessibility Mode only)

12. Tap **Enable head turns**, grant camera permission. The front-facing camera runs locally while this test activity is foreground.
13. Face the phone, turn your head deliberately left or right, then return to neutral before trying again. The app detects face yaw on the phone using ML Kit; labels may be visually reversed because of front-camera orientation.
14. The test board should receive **one move per completed head turn**. If no action occurs, check the status text and confirm only one face is visible. Extreme lighting, occlusion and certain devices may reduce reliability.
15. Tap **STOP camera** or navigate away; camera capture must stop. This camera input is *not* available while another game's activity is foreground.

## Rehabilitation policy checks

16. Select **Practise Through Play**, choose a prompt limit, and start the built-in test game.
17. Choose a direction; **Move / confirm** is a **manual simulation** of a completed rehabilitation cue, NOT a validated exercise. Verify prompts, rest, skip and free-play transition.
18. Camera head turns and vocal tone events must **not** count as prescribed hand-opening rehabilitation cues in this milestone.

## Known technical limitations

- The built-in game is a minimal 2048-like test harness, not a full implementation of 2048 and not a third-party game.
- Overlay controls need further ergonomics, a touch-region configuration and accessibility auditing.
- The bridge currently records a confirmed move before Android reports gesture completion; actual move receipt should become authoritative in a future revision.
- No exercise recognition, fatigue measurement, medical outcomes or clinical validity is established.
- Microphone captures while the built-in activity is visible. The feature is opt-in, ephemeral and not connected to any external game.
- Camera head yaw thresholds are generic; they require comfortable calibration and explicit mapping approval before product use.
- Always use a physical Android phone to verify these sensor and accessibility behaviours. CI only checks build and unit tests.
