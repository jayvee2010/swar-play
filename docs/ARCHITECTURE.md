# SwarPlay implementation notes

## Product invariants

- Accessibility Mode requires no therapy or exercise.
- Rehabilitation prompts are opt-in; finishing the plan returns to accessible free play.
- The player selects the game action. The AI must never decide gameplay strategy (except the opt-in, off-by-default on-device `Game2048Solver` auto-pick helper in built-in 2048 Hand/Head practice; Free Play remains strictly manual and the player can turn it off anytime).
- A sensor classifier may only produce a recognition result, never call Android gesture APIs.
- All automatic cues require thresholding, re-arm logic and explicit profile approval.
- The bridge only sends actions to a specific approved foreground package.
- Stop clears the session and removes the input overlay.
- Raw camera and microphone recordings will not be persisted.

## What's real in this commit

A Jetpack Compose Android entry screen, a user-enabled AccessibilityService, a floating in-game manual control panel, Android gesture dispatch, a mode-aware session controller and scoring-based sample mapping recommendations. Unit tests target session/mapping logic.

## Session history, export and backend

Stopping a session appends a `SessionSummary` to a bounded on-device history (50 sessions,
oldest dropped). The record holds aggregate counts and timings only — no package name, no
per-prompt event log, no capability scores and no raw sensor data, which keeps the existing
invariant that raw camera and microphone recordings are never persisted.

- `core/SessionSummary`, `core/SessionHistory` — pure Kotlin, clock-injectable, unit tested.
- `core/SessionSummaryJson` — versioned document codec (`schema: swarplay.session-history`,
  `version: 2`). Unknown top-level keys are ignored for forward compatibility; unknown session
  fields are rejected so a mismatched client fails loudly, and counters outside `Int` range
  are rejected instead of truncated.
- **Gesture reconciliation:** `SessionController` counts `approvedMoves` when the session
  policy approves a dispatch, then `completedMoves` / `cancelledMoves` from Android's gesture
  callback (or when dispatch is refused). Outcome counters can never exceed approvals, and a
  stale callback from a previous session is ignored because `start()` resets the counters.
  The overlay shows `sent` and `failed` live, and the counts are part of every summary.
- `data/SessionSummaryStore` — persists the history as one JSON document in SharedPreferences,
  so no database dependency is introduced. A corrupt document degrades to an empty history
  rather than crashing the app.
- `core/RehabPlanJson` + `data/RehabPlanStore` — remembers the rehabilitation plan (exercise,
  prompt limit, rest every N prompts, rest seconds) on the device; the home screen restores it
  on launch and saves it whenever a practice session starts. Every value is range-checked on
  read (`prompt_limit` 1–100, `rest_every` 0–100, `rest_seconds` 0–600) and unknown, missing
  or mistyped fields are rejected, so a corrupt or hand-edited document falls back to the
  defaults instead of crashing or scheduling hours-long rests. Only practice settings are
  stored — no personal data.
- The home screen renders totals and can share the document via `ACTION_SEND`.
- `backend/` — a dependency-free Node.js service that validates the same schema, stores
  sessions de-duplicated by id, and serves aggregates over HTTP, with optional bearer-token
  auth, filters, per-mode and per-UTC-day totals, a browser dashboard at `/` with a 14-day
  activity chart and one-line request logging.
- **Opt-in upload:** the home screen can POST the same export document to a user-entered
  backend URL, optionally with a bearer token. `core/UploadTarget` validates the URL and
  `core/UploadResponse` maps HTTP results to messages — both pure Kotlin and unit tested
  without a network. `data/BackendUploader` performs the request with `HttpURLConnection`, so
  no networking dependency is added.

The contract is pinned on both sides: `SessionSummaryJsonTest` asserts the exact document and
`backend/fixtures/sample-export.json` is that same document.

**Network surface:** the app declares `INTERNET` only for the upload button, and allows
cleartext traffic so a backend on a LAN or the emulator host (`http://10.0.2.2:8787`) can be
reached. There is no background sync, no automatic retry and no upload queue: nothing leaves
the device without an explicit tap. The backend has no TLS; put it behind a real gateway for
anything beyond a local prototype.

The control panel is **not** powered by camera or microphone recognition. The 'Move / confirm' button simulates exercise success for UX prototyping. Sample mapping recommendation scores are not assessed from real people, and the approved mapping is not yet used as a real control binding.

## Integration risks / known limitations

- The external game package must be installed and entered exactly. No package is hardcoded or auto-identified.
- Swipes use screen-relative coordinates, not game-specific calibrated board coordinates.
- Foreground detection relies on accessibility window events and may need stricter window interrogation on particular Android versions.
- Gesture outcomes are reconciled with Android's `GestureResultCallback`: `completedMoves` means Android performed the swipe, not that the game accepted it. A gesture still in flight when the session stops counts as approved with no outcome, so `completedMoves + cancelledMoves` can be less than `approvedMoves`. Confirming in-game receipt remains future work.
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
5. Add device performance testing and multiple compatible-game profiles; session export, bounded on-device history, the `backend/` service and local rehab plan persistence now exist (`SessionHistory`, `SessionSummaryJson`, `RehabPlanJson`, `RehabPlanStore`).
