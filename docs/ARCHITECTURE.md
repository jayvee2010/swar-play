# SwarPlay implementation notes

## Product invariants

- Accessibility Mode requires no therapy or exercise.
- Rehabilitation prompts are opt-in; finishing the plan returns to accessible free play.
- The player selects the game action. The AI must never decide gameplay strategy.
- A sensor classifier may only produce a recognition result, never call Android gesture APIs.
- All automatic cues require thresholding, re-arm logic and explicit profile approval.
- The bridge only sends actions to a specific approved foreground package.
- Stop clears the session and removes the input overlay.
- Raw camera and microphone recordings will not be persisted.

## What's real in this commit

A Jetpack Compose Android entry screen, a user-enabled AccessibilityService, a floating in-game manual control panel, Android gesture dispatch, a mode-aware session controller and scoring-based sample mapping recommendations. Unit tests target session/mapping logic.

The control panel is **not** powered by camera or microphone recognition. The 'Move / confirm' button simulates exercise success for UX prototyping. Sample mapping recommendation scores are not assessed from real people, and the approved mapping is not yet used as a real control binding.

## Integration risks / known limitations

- The external game package must be installed and entered exactly. No package is hardcoded or auto-identified.
- Swipes use screen-relative coordinates, not game-specific calibrated board coordinates.
- Foreground detection relies on accessibility window events and may need stricter window interrogation on particular Android versions.
- A gesture may be cancelled by Android or the game; the controller currently counts an approved action before dispatch completion. Future iterations should reconcile results and log failures.
- The overlay occupies part of the display and may obscure the top region of some games.
- Rest display refreshes on interaction; no periodic countdown display update.
- This prototype has not been built or instrumented on a physical device.
- Accessibility use requires explicit, informed consent and policy review before Play Store distribution.
- The speech/vision foreground-service lifecycle is not implemented. Do not advertise it as complete.

## Next implementation milestones

1. Verify a real 2048 APK on a physical device, tune swipe coordinates and window detection.
2. Add consent-driven camera foreground service and MediaPipe Hand/Face Landmarker.
3. Capture individually calibrated resting/target samples; require stable movement and return-to-rest.
4. Add microphone processing and offline personalised acoustic cue matching.
5. Add cognitive recall prompts, local plan persistence, device performance testing and session exports.
