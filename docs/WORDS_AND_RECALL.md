# Words and picture recall

Open **Words** or **Picture recall** on the home screen. Each launch starts a new fictional one-prompt plan or Free Play. These fixtures do not represent a prescription. Built-in English and Hindi clues work offline. An optional HTTPS service can supply reviewed clue packs for scissors and book. See [deployment](../clue-service/README.md).

## Try it without game input

1. Pick opening B and Preview picture recall. Check the Apple and Sun legend. Arm once, select Left rope, wait for the pictures and choose Sun. The move must remain Left. Show the pair, select Apple and confirm. The preview reports no swipe. The next turn offers Free Play.
2. Pick A for single-object recognition. Only the Apple represents a valid choice. The Sun cannot pick another action.
3. Preview Words without microphone permission. Reveal meaning, first sound and the answer. Use I tried it to reach a separate confirmation. Skip and cancel have distinct effects.
4. For optional voice matching, enable the microphone and notification, then start setup. Capture room noise, three examples of the same word and a different word. Use a quiet room with game audio muted. In preview, try an unrelated sound and a fresh target separately. Record false matches. Every positive result still requires confirmation. Stop, change languages or clear the profile to discard examples. No raw audio goes to disk or to the backend.
5. Try the scan intervals. Hold Select while the highlight is on one item. It must freeze until release. Test Stop, pause and an interrupted listening window.

## Verify on a handset

Use JDK 17, SDK 35 and Gradle 8.9. Run `gradle testDebugUnitTest assembleDebug`. The preview supports the app minimum SDK. Live teaching uses Android 11+ window metrics on the default display. Install the original game separately. Allow the user to enable the existing accessibility service. No game art or software is bundled.

1. Open the game manually, dismiss onboarding, find a stationary isolated rope and verify a manual cut. Restore the same opening. Check that it fits above the bottom control panel. Never arm on ads, menus or purchase screens. The package alone cannot distinguish them.
2. Select A, Teach and test. The trace surface should consume touches. Inspect the line, finish teaching and press the separate test button. Save only after seeing the intended rope break. Record a hit, miss or wrong rope separately from Android completion. Aim for three clean trials with a manual reset between trials.
3. Verify B only if two isolated paths fit. Teach each from the same restored opening. Both saved paths are required for play. Use A if either fails. Clear stored paths when the layout changes. The app cannot inspect game pixels.
4. Test Free Play, Words and Recall separately. Reset before rearming. Check held input, concurrent stop, a wrong picture, unrelated speech, permission loss, rotation, locking and switching apps. An already submitted stroke may finish. There must be no subsequent automatic stroke. Record device, build, game version, assistance, actual rope outcome and unwanted inputs.

## Integration notes

* Keep one app and one SwarAccessibilityService. The directional adapter and RopeBridge are mutually exclusive. Preserve beginRopes, event forwarding and shutdown hooks when resolving changes to the shared service. Do not map CUT_LEFT to a leftward swipe.
* PracticeTurn accepts opaque choice IDs and emits the original ID once. The UI owns timers and switch edges. The adapter owns the profile, foreground checks and dispatch. A session has a single sample allowance. A fresh arm never restores it. An interrupted launch never automatically resumes. Local storage keeps the last sample and last free event only. A pending record after process death is treated as interrupted or unknown.
* The integrated app shares the approved pace across the board and rope panels. Additional sources can feed PracticePanel.switchEdge after routing an approved input. Use only one scan clock. Head, hum and hardware switches from the other branch are not connected yet. Preserve the existing directional SessionController until it and the partner scanner accept opaque action IDs. The rope sample uses a separate turn controller and local log meanwhile.
* PersonalWord uses MFCC features and dynamic time warping. Its threshold comes from voluntary examples. It cannot verify pronunciation. Nothing in this flow chooses an action from speech or changes plan limits. The baseline MappingRecommender still ranks illustrative capabilities. Benchmark personal controls using held-out activations, resting false events and reported effort before recommending one.
* Pending device evidence includes foreground transitions, overlay placement, real speech accuracy, thermal behaviour and actual cuts. Unit tests with synthetic signals do not establish these results.
