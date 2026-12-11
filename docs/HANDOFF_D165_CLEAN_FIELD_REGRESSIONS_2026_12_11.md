# D165 clean field regressions — source candidate, not yet accepted

2026-12-11. Owner explicitly approved the combined proposal. Frozen base: Stable20 D164/Code58, 6791358a237af48cdedf82506e2153c3798377c7. New DEV branch: `dev/d165-clean-field-regressions-2026-12-11`. Rejected earlier D165 branch `dev/d165-field-regressions-2026-12-11` (head dc9d7a9d08dc89d4e71d57d7c60e83c5123acd57) is not a source ancestor and must not be built, merged or installed. Branch deletion is not supported by the available connector; owner may delete separately. Code60 avoids collision with rejected Code59. Stable refs, original application ID and Play signed Stable19 Code54 remain unchanged.

## Evidence and implementation

Six private D164 reports inspected. Never commit raw reports or user IDs. Sculpting run: initial correction +692s merges terminal pair to 1408s; Next at 941.505s leads to +134s correction, old terminal 1966s. D165 decides rebuild from positive incremental delta, restores selected Even 833s + 300s regular break + 833s (not a forced 1500s/166s), Remainder and Custom remain distinct. Keep single-tail P+B+60 threshold and strict pair insertion >2P+B, original special constraints, fixed Summary and physical finish. At a 25/5 risk newly increased by a planned Next or initial finish, show explicit acknowledgement; unchanged approved risk is not prohibited. Existing observed-work Restart/Repeat Last warnings unchanged. No runtime Summary shortening.

Drawing final Session pause: active work ID/start and all prior phases/history fixed; only remaining unperformed final regular work may shrink on Resume, under the shared validator, min 60s total work and positive remaining cursor, fixed Summary, physical deadline tolerance. If impossible, clear legal choices (stay paused until approved end or Exit). No restart/Repeat/Next rule relaxation; no old Summary extension. One obsolete test of blanket final-Session Resume rejection replaced with positive protection assertions.

New confirmed Class only: Screen Awake ON and selected Android stream Max with actual readback, persist Sound state by existing mechanism; no other stream changes, no restoring previous volume, no resetting on Resume/recovery/Free start. Audio traces capture actual Media/Alarm volume, interactive/idle/process importance, focus result, player start, elapsed/cancel/error; traces do not establish audibility. Reports remain private. No new permissions, forced wake locks or service changes; locked-screen sound causation unproven and requires Samsung test. Existing sound settings, gain, DND and Android policy respected.

## Legacy regression compatibility

Existing tests of mathematical Next/reflow behavior now explicitly supply the result of the read-only new planned-risk warning preview as a simulated user acknowledgement, in 46 call sites across 9 legacy suites. All of their assertions, fixture durations, expected phase layouts, protected prefix, special-break counts and deadline checks remain identical; the dedicated new tests independently require rejection without consent and acceptance with consent. Only the formerly blanket final-Session Resume rejection assertion was superseded by the owner-approved positive unperformed-suffix protection contract. No suites removed, disabled or skipped.

## Verification gate

13 new JVM test methods (sanitized approximate report-derived action sequences covering six reports, terminal and pair thresholds, risk consent, cumulative warning, final pause, fixed end, 100 randomized subsecond pauses and 2500 deterministic randomized tail budgets) plus full prior suite, including explicitly superseded final-Resume assertion. Local-only QA script derived from approved D164 build gate, requires >=373 tests, zero errors/failures/skips, dedicated new suite 13, AndroidTest APK compile only, approved splash source and APK SHA check. No tests run yet; no build or install claimed. Test fixture timestamps normalized; process checkpoints reconstructed with same logical clock, not full device replay. No real audio or screen-off evidence from JVM. After successful local build, request separate in-place DEV install authorization, then verify all field cases, Sound Max, Awake on, user changes retained on Resume, screen-off Media/Alarm/DND, actual cue trace, classes and existing data, fixed end/summary. Public release paused until accepted stable. No cloud CI or Play upload, signing or data clearing.

```bash
cd /storage/emulated/0/CodeOnTheGoProjects/Atelier-Time-Android/Atelier-Time/android-native
git status --short
git fetch origin dev/d165-clean-field-regressions-2026-12-11
git switch -c dev/d165-clean-field-regressions-2026-12-11 --track origin/dev/d165-clean-field-regressions-2026-12-11
bash tools/build_d165_clean_field_regressions_on_phone.sh
```
If local checkout has tracked changes or branch already exists, do not reset or force; inspect first. Stop on any gate failure.

## First actual Samsung QA — 2026-12-11 13:44

Owner screenshot confirms 373 JVM tests completed, one failed: SpecialBreakRebalancerTest.manyNextActionsKeepReplanningFutureAndNeverRepaintPast, IllegalStateException at line 99 (direct nextPhase() without the new consent input). The log excerpt does not expose the exception message; source review indicates the new planned 25/5 gate is the likely cause. The 13 new D165 tests did not appear among failures. No successful build claimed. Updated only that test's call path: read the warning preview, verify rejection with the specific 25/5 message and an unchanged recovery snapshot when consent is withheld, then explicitly consent when required. All existing special-break, elapsed-work and fixed-end assertions preserved. Production source unchanged. Test-fix commit c4e7fa13897608a377262182dc33665b504461d1. Full Samsung retest required; if a different exception occurs, investigate rather than relaxing assertions. No install or Play release.
