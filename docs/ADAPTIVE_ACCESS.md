# Find my control

Open **Find my control** from home or Words & picture recall. This screen stops any active overlay. Choose direct touch or one-button scan. Each optional test uses three labelled trials. Rate the effort to save the test, review the suggested setting, then apply it explicitly. All five home activities load the approved setting. The advanced directional overlay can import it explicitly.

The one-button test measures response to the highlighted star. Press freezes the choice and release commits once. Direct touch measures a response to a randomly named button. Pressing before the cue or within 100 ms counts as early. A wrong target is an unintended selection. A five-second timeout is a miss. Incomplete tests are discarded. No clinical meaning is attached to these timings.

## What learns

AccessLearner estimates intentional success and unintended activation separately with two Beta(1,1) priors. For each event type the posterior mean is (1 + weighted events) / (2 + weighted trials). Each older block receives 0.75 times the weight of the next block. AccessStore retains the last six rated blocks per route locally, plus a separate approved setting. Clear history before changing players. No raw sensor signals, diagnoses or game choices enter the model.

Only available, independent routes are candidates. The latest block must have at least two hits, no unintended selections and an acceptable effort rating. Comfort ranks first, followed by lower learned accident risk, higher learned success and shorter median response time. The scan interval uses the slowest latest hit plus 20% and 150 ms, rounded up to 100 ms. The minimum is 600 ms. If the result exceeds 5000 ms the app abstains. These are prototype parameters. Three trials cannot establish real-world accuracy.

Learning occurs only during explicit calibration. A wrong recall answer, a failed word match or the Android gesture callback cannot label an access attempt. A new test never silently changes approval. **Pause · change control** allows a slower pace or a different control for this session. A pending prompt is cancelled and stays spent. Resume requires a fresh alignment check.

## Merge contract

Keep one access profile, one running scan clock and one owner of gesture dispatch. AccessLearner returns a route and timing only. The practice controller owns the prompt and the game adapter owns verified paths. Keep the two existing directional and rope dispatchers mutually exclusive during migration.

| Activity | Access rule |
| --- | --- |
| Hand | Remove HAND when hand opening is the task. |
| Head | Remove HEAD and EYEBROW during head turns. |
| Words | Remove HUM during naming. Keep microphone ownership exclusive. |
| Recall | Route switch edges to picture choices. Keep the pending game action fixed. |
| Free Play | Pass no practice task. Keep direct touch available as backup. |

For the partner scanner, translate DIRECT to scanning disabled and TOUCH to SwitchSource.TOUCH. Other Route names match their corresponding SwitchSource. Map intervalMs to intervalMillis only for scanning. Preserve the player's direction order and confirmation settings. Supply available routes after checking permissions, detector reliability and cross-trigger tests. Pass the actual task to recommend and approved. If the approved route is unavailable or conflicts, pause and ask the player to choose. Never silently substitute a sensor. The current build exposes only direct touch and the touch scan. MediaPipe movement detectors confirm practice cues separately. The advanced demo supports head and hum selection after setup. They are excluded from automatic recommendations until measured independently.

## Handset checks

1. Compare both routes. Include an early press, a hold across the timeout and a missed trial. Verify that a hold produces one result.
2. Approve one pace, reopen the app and check both preview and Free Play. Retest at a different pace and verify the approved setting stays unchanged until explicitly replaced.
3. Pause with a selected rope, switch control and resume. Verify no stale cut and no extra prompt. Clear history and reopen to check manual defaults.
4. Compare the original fixed pace with the approved pace on fresh trials. Record actual intended hits, misses, accidental activations, response times and effort separately. Do not claim improvement from calibration trials.
