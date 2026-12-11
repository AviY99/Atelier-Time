# D165 / Code59 — DEV candidate, field regressions (2026-12-11)

**Status: source committed; NOT compiled, NOT JVM-tested, NOT installed, NOT user-accepted.**
No new Stable, Play AAB/upload, or paid CI. Stable20 D164/code58 remains frozen at `6791358a237af48cdedf82506e2153c3798377c7` (user-approved Samsung build, 360/360 historical JVM PASS). The user confirmed D164 was the reported version and approved implementing all three fixes together.

DEV branch: [dev/d165-field-regressions-2026-12-11](https://github.com/AviY99/Atelier-Time/tree/dev/d165-field-regressions-2026-12-11). Source-only candidate at `f38788153ef556610b80b6a636305d85b9785600` before this documentation commit. Debug package is com.ateliertime.android.dev.

## Anonymized field evidence

Six user-supplied private JSONL files, 124 records, D164. Raw files stay private and have not been committed.
- Sculpting Class 2026-12-09: 10800s original, 900s Summary, 1500s regular, 300s Break, 900s one automatic Special, Even. Initial correction 692s merges tail to 1408s. Next at 941.503s creates 558s credit, revised correction 134s, 1966s single tail in D164. D165 required: **833s + 300s + 833s**, same physical finish and Summary. This is 32:46, not a confirmed exact 28m log.
- Drawing Class: last pose 830s; 40s completed; Pause; Resume after ~108s rejected repeatedly in D164. D165 shortens only the unperformed remainder when legal. If impossible, explicitly offer new finish (retains remaining plan) or stay paused / existing Exit. No silent change of end.
- Sound OFF at one Class start and one recovery. Missing cue record at early transition; screen state/audibility unrecorded. No proof of OS-specific sound loss. D164 omitted foreground service when notification permission was denied and could stop it before terminal audio; these are plausible source vulnerabilities, not established field causation.

## Implemented candidate changes

- New Class starts with Keep screen awake ON; selected Media/Alarm hardware stream MAX before opening sound check, reads actual level. Other stream/choices retained; Resume does not force max. Android may block MAX; error is logged.
- Bounded partial CPU wake lock while either timer active, released on cancellation/end; optional notification permission no longer gates foreground service; bounded foreground retention for terminal Class/Free audio. No process-death/Doze reliability claim. Android audio focus restrictions remain respected.
- Audio diagnostic request, actual interactive/idle/route/volume/mute state, playback-start/completion/error, intentionally suppressed late cue reason. Transition journal uses preceding published view. A software start event is not proof of physical audibility.
- ConstraintFuturePlanner permits re-splitting a merged tail when delta is positive even if net correction remains positive; uses saved Even/Remainder/Custom and independent planned 25/5 audit. Additional real-work/skip-break audit on Next, with a fresh warning and explicit phase-specific override; initial invalid finish values remain blocked. Restart/Repeat existing warnings retained, safety checks also applied after special relocation. New unapproved plan violations must be rejected. Already approved warnings cannot silently expand.
- Final pose Resume can shorten remaining work; fallback extends finish only on explicit user approval, updates clock/checkpoint/diagnostics. Past performed work and Summary preserved. No changes to saved presets.
- D165FieldRegressionTest: eight source test methods, including exact log-derived 32:46 Even fixture, Custom ratio, late pause, explicit end extension, independent planned/observed safety, mixed seeded stress (thousands of attempted actions), once-only cue and delayed suppression. Old ApprovedFinishRecoveryTest final-pose rejection assertion replaced because user explicitly changed that contract. Full suite must execute; changed safety semantics may expose other legacy expectations needing targeted review, never waive failures.

## Next: guarded Samsung local build

Run in existing CoGo checkout:
```bash
cd /storage/emulated/0/CodeOnTheGoProjects/Atelier-Time-Android/Atelier-Time/android-native &&
git fetch origin &&
git switch dev/d165-field-regressions-2026-12-11 &&
git pull --ff-only &&
bash tools/build_d165_field_regressions_on_phone.sh
```
The first switch uses Git's unique remote tracking branch. If there are local edits, stop; don't reset, uninstall or clear data. Script requires dedicated DEV branch, Stable20 ancestry, Code59/D-165, original approved splash in source and APK, all JVM tests (>=368, zero failures/errors/skips), 8 new D165 tests, AndroidTest APK compiled. It will not copy a failed candidate. No paid CI/signing/Play release.

**Actual gate still pending:** this environment has no Android SDK/Gradle checkout access; no Kotlin/Android test execution or APK claimed. Inspect exact local JVM/compile log. Once passing, install DEV update in place and manually verify Screen OFF / locked for several short Class + Free cues with Media/Alarm, notification allowed/denied, intentional mute and DND, parallel timers, volume/awake defaults, final 13:53 split, Resume normal and impossible paths; verify settings/presets preserved. Check battery/wake lock release. AndroidTest compile != instrumentation execution, software telemetry != physical sound. No guarantee of Android background behavior until Samsung tests. If revised FGS usage impacts Play declaration, update documentation before public release.
