# SwarPlay physical-device test: interactive controls (Milestone 2)

This milestone adds **a built-in 2048-style test board**, a live on-device microphone **periodic-tone** detector and CameraX + bundled ML Kit **head-yaw** detector. It does **not** recognise rehabilitation words, individual voiceprints, hand movements or eyebrow gestures, and it does not run camera/microphone sensors across other apps.

## Install

1. In GitHub Actions, open the most recent **green** Android build, download artifact `swarplay-debug-apk`, extract `app-debug.apk` and install it on a physical Android phone.
2. Open SwarPlay and tap **Enable accessibility service**. Turn on **SwarPlay accessible game controls** in Android Accessibility settings.
3. Return to SwarPlay. Select **Play Your Way**, then **PLAY BUILT-IN TEST GAME**.
4. A coloured 4x4 numbered board and a dark floating overlay should be visible. Swiping the board with your finger should update **Received gestures**. This verifies the test game itself.

## Verify the accessibility bridge

5. In the floating panel tap an arrow (e.g. LEFT), then **Move / confirm**. The board should update and increment the gesture count; the overlay's `sent:` counter should also increase once Android reports the swipe completed. If it doesn't:
   - Verify the accessibility service is actually enabled.
   - Ensure you are on the built-in game activity, not Android Settings or the launcher.
   - Try tapping inside the board manually.
   - Read the overlay status text for `game not foreground`, `swipe cancelled` or `Move rejected`; a cancelled or rejected swipe increments the overlay's `failed:` counter instead of `sent:`.
6. Tap **Pause** and test that moves are blocked, then resume.
7. Tap **STOP**. The overlay must disappear immediately and stop dispatching actions. In **Show session history**, the totals must include `N sent · M failed` and `sent + failed` must never exceed the moves count.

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

## Cognitive recall practice

16. Back in SwarPlay, choose **Practise Through Play** and **Memory / recall**. Set a practice prompt limit and open the built-in test game.
17. Select a direction using the floating overlay. Press **Start selected-direction recall** on the game screen. The direction appears briefly and is then hidden.
18. After the recall delay, tap the matching direction on the game's four answer buttons. A correct response requests one game move; an incorrect answer does not. You may always use **Skip** to continue playing.
19. The floating panel's generic **Move / confirm** button cannot bypass a memory prompt. After the prescribed limit, the game returns to accessible free play.
20. End the session, return to the SwarPlay home screen, and tap **Show session history** to see aggregate, on-device event counts across every stored session. These are not clinical scores. Tap **Export JSON** and confirm a share sheet appears carrying a document of counts only (no package name, no audio, no video). Then tap **Clear history**: the confirmation prompt must name how many sessions will be erased, **Cancel** must leave them intact, and **Tap again to erase history** must empty the history on this device only (**Show session history** reports `No completed sessions yet.`).\n\n## Rehabilitation policy checks

21. Select **Practise Through Play** and **Hand opening (manual)**, choose a prompt limit, and start the built-in test game.
22. Choose a direction; **Move / confirm** is a **manual simulation** of a completed hand-opening cue, NOT a validated exercise. Verify prompts, rest, skip and free-play transition. Set a prompt limit and rest cadence (e.g. rest every 2 prompts for 5 seconds), start the session and confirm the overlay shows `Rest: Ns remaining`; force-stop and reopen the app and check the chosen exercise, prompt limit and rest cadence were remembered.
23. Camera head turns and vocal tone events must **not** count as prescribed hand-opening rehabilitation cues in this milestone.

## Session backend (new)

24. On a machine with Node 18+, run `npm test` in `backend/`; all 29 schema, HTTP, auth, daily aggregation and persistence tests must pass with no packages to install.
25. Run `npm start`, then `curl -s http://127.0.0.1:8787/health` must return `{"status":"ok","sessions":0}`. Open `http://127.0.0.1:8787/` in a browser: the dashboard should load with zeros and an empty recent-sessions row.
26. On the phone, finish a session and open **Backend sync (optional)**. Enter the backend URL (Android emulator: `http://10.0.2.2:8787`; physical phone: the computer's LAN address) and tap **Upload history to backend**. It must report `Uploaded to backend: 1 new, 0 duplicate(s), 1 stored in total.`; tapping again must report `0 new, 1 duplicate(s)`.
27. Refresh the dashboard: totals, the per-mode table, the 14-day activity chart and the recent-sessions row must match **Show session history** on the phone. These are engineering logs, not clinical scores.
28. Restart the backend with `SWARPLAY_API_TOKEN=secret npm start`. The API must answer `401` without a token, the app must report `Backend requires a valid token (HTTP 401).` for a wrong token, and succeed once the matching token is entered.
29. Try `GET /api/v1/sessions?mode=REHABILITATION`, `GET /api/v1/sessions/summary?mode=ACCESSIBILITY` and `GET /api/v1/sessions/daily`: each must cover only the matching mode; the daily series must return one row per UTC start date, oldest first. `since`/`until` narrow the window; `mode=THERAPY` or `since=abc` must answer `400`.
30. `POST` a document with an extra session field, a negative counter or an unsupported `version`; each must answer `400` and leave the stored total unchanged. `DELETE /api/v1/sessions` (via dashboard button or `curl -X DELETE`) must clear everything.
31. Stop the backend with Ctrl+C: it must exit cleanly, and each request must have produced one log line (`METHOD url status duration`).

## Known technical limitations

- The built-in game is a minimal 2048-like test harness, not a full implementation of 2048 and not a third-party game. Its swipe target now follows the game board's measured on-screen bounds.
- Overlay controls need further ergonomics, a touch-region configuration and accessibility auditing.
- The bridge now reconciles Android's gesture callback into `sent` (completed) and `failed` (cancelled/rejected) counts; `Swipe completed` means Android performed the gesture, not that the game accepted it, and confirming in-game receipt remains a future revision.
- No exercise recognition, fatigue measurement, medical outcomes or clinical validity is established.
- Microphone captures while the built-in activity is visible. The feature is opt-in, ephemeral and not connected to any external game.
- Camera head yaw thresholds are generic; they require comfortable calibration and explicit mapping approval before product use.
- Always use a physical Android phone to verify these sensor and accessibility behaviours. CI only checks build and unit tests.
