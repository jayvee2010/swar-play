# SwarPlay — One engine. Two purposes.

**SwarPlay is an Android-native adaptive gaming foundation** for two experiences:

- **Accessibility Mode / Play Your Way:** player-directed controls with no therapy requirement.
- **Rehabilitation Mode / Practise Through Play:** optional therapist-configured exercise prompts, limits and rest, then accessible free play.

> Nobody has to earn the ability to play by completing a rehabilitation exercise.

## Current implementation (Milestone 2)

- Native Kotlin + Jetpack Compose application with two modes and a game setup screen.
- Playable in-app 2048-style diagnostic board that visibly counts swipes from real touch events.
- Experimental on-device microphone tone detection (not word recognition) and CameraX/ML Kit face-yaw controls, explicitly enabled within the built-in test game.
- User-enabled AccessibilityService and a floating manual in-game control panel.
- Direction selection, one-off touch gesture dispatch and **STOP** control, restricted to a user-configured, foreground Android package.
- Mode-aware session controller: prescribed prompt counting, uncertain-result rejection, skip, pause, timed rest and automatic free play after the limit.
- Explainable capability-to-action mapping recommendation **using illustrative scores only**.
- Privacy-minimal on-device **session history** (bounded, aggregate counts only) with JSON export, plus a zero-dependency **backend service** that accepts the same document and serves aggregates, opt-in device upload, bearer-token auth, filters and a browser dashboard.
- Dispatched swipes are reconciled with Android's gesture callback: the overlay and session totals track moves approved, **sent** (completed) and **failed** (cancelled).
- Rehabilitation settings (exercise, prompt limit, rest cadence) are remembered on the device as a small validated JSON document.
- Pure Kotlin unit tests and a proposed CI build/test workflow.

**Not yet implemented:** hand/eyebrow tracking, camera-based personal calibration, offline speech word recognition, cognitive recall, real assessed capability mapping, therapist storage, cross-app camera/microphone foreground services, and physical-device validation. The in-game **Move / confirm** button represents manual confirmation, not successful AI inference.

## Getting started\n\n**Start with the built-in test game.** From the home screen enable the SwarPlay accessibility service, choose Accessibility Mode, then tap **PLAY BUILT-IN TEST GAME**. Select a direction on the floating overlay and tap Move/confirm: the board should show the received swipe and increment its count. To test live sensors, separately tap **Enable sound cue** or **Enable head turns** on the test screen and grant the requested permission. Only the local built-in test game currently supports those sensors. See [physical-device test guide](docs/TESTING.md).\n

1. Open this repository in Android Studio with JDK 17 and Android SDK 35.
2. Sync Gradle (Gradle 8.9+ recommended), then run the `app` module on a physical Android device (API 26+).
3. Install an offline compatible Android puzzle game separately; identify its **actual installed package ID**.
4. Enable **SwarPlay accessible game controls** in Android Accessibility settings.
5. In SwarPlay choose Accessibility or Rehabilitation mode, enter the external game's package name, then tap **Launch game with SwarPlay**.
6. Use the floating panel to select a direction and tap **Move / confirm**. In Rehabilitation Mode, this **simulates** successful exercise confirmation. Use **Skip** to bypass the practice prompt.
7. Tap **STOP** to remove the overlay and disable input dispatch.

**Security & accessibility:** The service is opt-in and allows actions only for the selected foreground package. It is not a generic game bot. Verify local app-store policy before publication. Swipe locations are currently normalised demo coordinates, not a tested 2048-specific game profile.

## Build and tests

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

The repository does not yet include a Gradle wrapper, APK or instrumented test report. Building requires a configured Gradle 8.9+ / Android SDK environment. CI is intended to validate the project, but its status must be checked in GitHub Actions.

## Session history, export and backend

Every completed session is stored on the device as an aggregate record — counts and timings
only, never a package name, a per-prompt event log, or raw audio and video. The home screen
offers **Show session history** (totals plus the latest session) and **Export JSON**, which
shares the exact versioned document the backend accepts.

The same screen has an optional **Backend sync** section: enter a backend URL (and token, if
one is configured) and tap **Upload history to backend**. Nothing leaves the phone unless that
button is tapped, and the `INTERNET` permission is used for nothing else.

```bash
cd backend
npm test        # schema, HTTP, auth and persistence tests (Node 18+, zero dependencies)
npm start       # http://127.0.0.1:8787 — open http://127.0.0.1:8787/ for the dashboard
```

Endpoints: `GET /health`, `GET /api/v1/sessions?limit=&mode=&since=&until=`,
`GET /api/v1/sessions/summary`, `POST /api/v1/sessions`, `DELETE /api/v1/sessions`, plus a
small browser dashboard at `/` showing totals, per-mode breakdown and recent sessions. Uploads
are idempotent by session id, and anything that breaks the schema is rejected with `400`
without being stored. Set `SWARPLAY_API_TOKEN` to require `Authorization: Bearer <token>` on
every `/api/v1/*` route. See [backend/README.md](backend/README.md) for the API reference and
the shared schema.

The backend is a local/trusted-network prototype: it binds to `127.0.0.1`, has no TLS, and must
not be exposed publicly as-is. The counts it returns are engineering logs, not medical results.

## Architecture

```text
Player intent → SessionController → approved one-off action → AccessibilityService → game
                        ↑
             optional rehabilitation plan

Capability assessment (future) → MappingRecommender → player approval → control profile
Camera / speech inference (future) → candidate recognition result → SessionController
```

See [Architecture & limitations](docs/ARCHITECTURE.md).

## Roadmap

1. Validate in-game gesture dispatch and foreground detection on a real device.
2. Integrate user-controlled CameraX/MediaPipe hand and facial landmarks.
3. Implement guided personal calibration and stable cue re-arm.
4. Add local vocal-cue matching and cognitive recall exercises.
5. Build a clinic-configurable plan, authenticated therapist storage, offline performance tests, and multiple compatible-game profiles.

No clinical efficacy claims are made by this prototype.
