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

## Cognitive recall practice (new)\n\n16. Back in SwarPlay, choose **Practise Through Play** and **Memory / recall**. Set a practice prompt limit and open the built-in test game.\n17. Select a direction using the floating overlay. Press **Start selected-direction recall** on the game screen. The direction appears briefly and is then hidden.\n18. After the recall delay, tap the matching direction on the game's four answer buttons. A correct response requests one game move; an incorrect answer does not. You may always use **Skip** to continue playing.\n19. The floating panel's generic **Move / confirm** button cannot bypass a memory prompt. After the prescribed limit, the game returns to accessible free play.\n20. End the session, return to the SwarPlay home screen, and tap **Show session history** to see aggregate, on-device event counts across every stored session. These are not clinical scores. Tap **Export JSON** and confirm a share sheet appears carrying a document of counts only (no package name, no audio, no video).\n\n## Rehabilitation policy checks

21. Select **Practise Through Play** and **Hand opening (manual)**, choose a prompt limit, and start the built-in test game.
22. Choose a direction; **Move / confirm** is a **manual simulation** of a completed hand-opening cue, NOT a validated exercise. Verify prompts, rest, skip and free-play transition.
23. Camera head turns and vocal tone events must **not** count as prescribed hand-opening rehabilitation cues in this milestone.

## Session backend (new)

24. On a machine with Node 18+, run `npm test` in `backend/`; all schema, HTTP and persistence tests must pass with no packages to install.
25. Run `npm start`, then `curl -s http://127.0.0.1:8787/health` must return `{"status":"ok","sessions":0}`.
26. On the phone, finish a session, tap **Export JSON**, and `POST` the shared document to `/api/v1/sessions`. It must answer `{"added":1,...}`; posting the same document again must report `duplicates` and must not create a second record.
27. `GET /api/v1/sessions/summary` must match the counts shown by **Show session history** on the phone.
28. `POST` a document with an extra session field, a negative counter or an unsupported `version`; each must answer `400` and leave the stored total unchanged. `DELETE /api/v1/sessions` must clear everything.

## Known technical limitations

- The built-in game is a minimal 2048-like test harness, not a full implementation of 2048 and not a third-party game. Its swipe target now follows the game board's measured on-screen bounds.
- Overlay controls need further ergonomics, a touch-region configuration and accessibility auditing.
- The bridge currently records a confirmed move before Android reports gesture completion; actual move receipt should become authoritative in a future revision.
- No exercise recognition, fatigue measurement, medical outcomes or clinical validity is established.
- Microphone captures while the built-in activity is visible. The feature is opt-in, ephemeral and not connected to any external game.
- Camera head yaw thresholds are generic; they require comfortable calibration and explicit mapping approval before product use.
- Always use a physical Android phone to verify these sensor and accessibility behaviours. CI only checks build and unit tests.
