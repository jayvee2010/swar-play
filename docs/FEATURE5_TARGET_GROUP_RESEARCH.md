# Feature 5 research — who it is for, why, and the targeted demo

**Project:** SwarPlay — Free Play with One Reliable Action  
**Primary technical category:** Assistive technology / alternative access / single-switch scanning  
**Primary product value:** **Independent accessible gaming**, not a medical treatment or a rehabilitation assessment.  
**Focused demo participant profile:** An adult with **tetraplegia following a cervical spinal cord injury (SCI)**, who cannot reliably perform precise touchscreen gestures but **has a small, comfortable, repeatable head turn** and can follow the scan. This is a *functional access profile*, not a claim that every person with tetraplegia can move their head or use a scan.

## Evidence and decision

1. **Google Android Switch Access** is an established accessibility approach using one or more switches instead of the touchscreen, with auto-scan and configurable scanning timing. References: [Android Switch Access](https://support.google.com/accessibility/android/answer/6122836) and [Change Switch Access settings](https://support.google.com/accessibility/android/answer/6301497).
2. **Single-switch scanning** is studied among users with major motor impairments; a 2014 study with children with severe spastic quadriplegic cerebral palsy specifically identifies timing and false selections as significant issues. It does not validate SwarPlay or all target groups. [Study, Journal of NeuroEngineering and Rehabilitation](https://pmc.ncbi.nlm.nih.gov/articles/PMC3975284/).
3. **High cervical SCI** is relevant to alternative head and switch control. Small interface case studies report people with high cervical SCI using head-based interfaces and modified switches. Individual access evaluation matters; these studies do not prove a camera-only solution works for everyone. [Interface selection for high cervical SCI](https://pmc.ncbi.nlm.nih.gov/articles/PMC3713305/) and [Head orientation in high cervical tetraplegia](https://pubmed.ncbi.nlm.nih.gov/27532681/).
4. **Personalisation is not cosmetic.** A 2019 assistive-technology study reported that individual scanning configuration can improve interaction efficiency, while emphasising measured access outcomes. [Effectiveness/usability of Scanning Wizard](https://pmc.ncbi.nlm.nih.gov/articles/PMC5967995/).
5. **Severe motor disability does not imply cognitive disability.** The prototype should measure the required *motor input* and should not infer comprehension, intelligence, prognosis or diagnosis. Scanning can itself have timing and attention demands. [Alternative access overview](https://www.assistivetechnology.org/topics/access-methods/switch-access).

### What the existing Feature 5 got right

- A single binary event can operate multiple game directions instead of requiring four separate movements.
- Large on-screen backup and possible external switch input remain available; head movement is **one optional input source**, not a compulsory choice.
- Adjustable scan timing, held-input rearm, optional confirmation, Pause, STOP, and End Practice preserve access independently of rehabilitation.
- Android foreground-package restriction and one-outstanding-gesture rules reduce unintentional actions outside a selected game.
- The generic `SwitchSource` interface can accept a brow, hand, sound or hardware switch later without modifying scan logic.

### What was weak, and what this branch improves

| Earlier limitation | Focused improvement |
| --- | --- |
| A fixed head-yaw threshold may be uncomfortable, unreachable or over-sensitive | **Individually calibrated rest and one comfortable head movement**, with thresholds relative to that person |
| Head direction steering and a generic scan switch were conflated | In single-switch HEAD mode **either calibrated side movement activates the currently highlighted choice**; it never maps head-left to game-left |
| A movement smaller than the noise might create false activations | **Fail-closed calibration**: uncertain/unstable movement disables automatic input and offers the normal switch |
| Loss of face tracking could create a stale cue | **Disarm on missing, multiple or invalid face observations**; re-arm only after stable neutral return |
| No clear visible calibration stage | A **two-step setup** in the built-in test game: rest, chosen comfortable movement, then return to neutral |
| Risk of excessive movement repetitions | **No forced retries**; movement is optional and can be stopped or replaced with a different switch |
| Risk of remembering biometric samples | The calibration samples and thresholds are **memory-only**, erased when capture stops or activity pauses |

## How to demonstrate without misrepresenting a disability

If no person with cervical SCI has consented to participate, have an able-bodied volunteer demonstrate the **functional scenario**, and label it clearly **"simulated input-access scenario; not a trial involving someone with tetraplegia."** Do not impersonate a disabled user or claim clinical validation.

1. Use a stable phone stand, bright even light and the built-in diagnostic game.
2. Choose **Accessibility Mode → one-switch scanning → HEAD**, with a scan interval around **1.6–2.0 seconds**, and optional confirmation enabled for an error-prone demonstrator.
3. Turn on the demo front camera, explicitly capture a comfortable resting pose, then capture a small intentional head movement. **Never force maximum range.** If the app says unsuitable, switch to the large touch button.
4. Return to neutral; watch the scanner highlight. Make the same small turn to select **Left**, then repeat after returning to neutral for **Up**, **Right** and **Down**.
5. Use the same switch for Options → Pause → Resume → Stop, or use the visible touch backup if a sensor is unstable. Show the scan continuing without any rehabilitation plan.
6. Show a deliberate failure: tracking loss, two faces or no detectable movement should cause **no activation**, and the user can still control/stop the app using the backup button.
7. Capture actual video of the board responding, not just Android's gesture callback. Report successful selections, missed selections, accidental selections and any assistance.

## Suggested engineering acceptance criteria (not measured results)

- Complete **20 fresh intentional head-switch trials** after calibration on the demo handset. Goal: at least 18 correct scanner selections with no duplicate swipe. A failed target must be reported honestly.
- Run **60 seconds at rest** and include negative trials such as ordinary speaking, body movement and face leaving frame. Goal: **zero unintended game swipes**.
- Hold the head turn for several scan intervals; expect **exactly one selection**, until deliberate return to neutral and a new movement.
- Test second face, phone movement, app backgrounding, permission denial, Pause and STOP. Expect **no stale gesture dispatch**. Camera should close when the app demo loses foreground.
- Verify **touch fallback** remains usable if calibration fails, including when the selected head sensor stops.
- Ask a user or assistive-technology professional to assess comfort and fatigue before claiming usability for the disability group.

## Scope boundaries

- The calibrated head switch currently runs **only in SwarPlay's built-in diagnostic game**. The camera stops when the demo activity goes into the background. It **cannot yet track head turns while an external game is foreground**.
- External-game scanning with a touch/hardware switch remains experimental until physically tested, and may require conflict testing with Android Switch Access.
- This is not a measure of cervical range of motion, rehabilitation progress, neck strength or functional recovery.
- Some people with cervical SCI may have **no safe head movement**; they must have an alternative such as a tested hardware switch, facial gesture or other individually assessed access method.
- Do not claim this is novel switch access in itself: the contribution is **game-specific intent, individually selectable inputs, and keeping independent play separate from optional rehabilitation**.

## Integration for other disability profiles

The `SingleSwitchScanner` accepts an **intentional press and release** regardless of source. For cerebral palsy (when one voluntary movement is reliably distinguishable from involuntary motion), advanced motor neurone disease/ALS (when a reliable switch can be identified and fatigue is respected), or permanent hand/finger limitations, a different calibrated input adapter may be appropriate. **Do not activate an untested adapter automatically.** The player should explicitly select, try and approve the control; use the large touch or a verified external switch as fallback.

See [SINGLE_SWITCH_FREE_PLAY.md](SINGLE_SWITCH_FREE_PLAY.md) for the generic interface, menu and session details.
