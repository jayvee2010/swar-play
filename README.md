# SwarPlay — One engine. Two purposes.

**SwarPlay is an Android-native adaptive gaming foundation** for two experiences:

- **Accessibility Mode / Play Your Way:** player-directed controls with no therapy requirement.
- **Rehabilitation Mode / Practise Through Play:** optional therapist-configured exercise prompts, limits and rest, then accessible free play.

> Nobody has to earn the ability to play by completing a rehabilitation exercise.

## Current implementation (Milestone 1)

- Native Kotlin + Jetpack Compose application with two modes and a game setup screen.
- User-enabled AccessibilityService and a floating manual in-game control panel.
- Direction selection, one-off touch gesture dispatch and **STOP** control, restricted to a user-configured, foreground Android package.
- Mode-aware session controller: prescribed prompt counting, uncertain-result rejection, skip, pause, timed rest and automatic free play after the limit.
- Explainable capability-to-action mapping recommendation **using illustrative scores only**.
- Pure Kotlin unit tests and a proposed CI build/test workflow.

**Not yet implemented:** MediaPipe camera recognition, personalised gesture calibration, offline voice matching, cognitive recall, real capability assessment, automatic application of approved mappings, therapist storage, privacy-preserving session summaries, and actual physical-device validation. The in-game **Move / confirm** button represents manual confirmation, not successful AI inference.

## Getting started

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
5. Build a clinic-configurable plan, private session summary, offline performance tests, and multiple compatible-game profiles.

No clinical efficacy claims are made by this prototype.
