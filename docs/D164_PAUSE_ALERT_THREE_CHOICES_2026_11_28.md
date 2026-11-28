# D164 — Compact red Pause warning with three explicit choices

**Request:** User confirmed D163 works on Samsung, but the red Pause warning modal has too much text. Replace it with a compact red dialog offering exactly three actions.  
**Status:** implemented in separate **DEV** source branch `dev/d164-pause-alert-actions-2026-11-28`; **NOT BUILT OR USER-TESTED ON SAMSUNG** at the time of writing; not a stable or Play production release.

## User-approved behavior

After a timer (Class or Free) remains in Pause for **strictly more than 1 minute**, show a compact red modal and repeat the existing alert beep continuously until the user explicitly picks one of these actions:

1. **Resume timer** — stop beeping immediately and resume the timer. For Class, use its existing physically fixed finish/compensation validation; if resumption cannot fit, leave the timer Paused and show its existing error instead of changing the Class end.
2. **Stay paused · remind in …** — stop beeping immediately, **remain Paused**, and schedule a new alarm for **1, 2, 5, 10, 15, or 20 minutes**, selected in the same window. Count the chosen duration from the moment of that choice. When the interval elapses while still Paused, the same red modal and continuing beep return, with all three choices available again. Default highlighted interval: **5 minutes**, changeable.
3. **Stay paused · no alerts** — stop beeping immediately and remain Paused with no additional warnings for this **current** Pause episode. Resume and a later fresh Pause automatically restore the original >60s warning behavior.

No selection merely because of tapping outside / pressing Back: an explicit option is required to stop a beep. Selecting reminder interval alone does **not** silence the beep; the user must then press **Stay paused · remind**.

**Parallel timers:** Class and Free Pause episodes have separate clocks and deferred-alarm schedules. If both alarm together, the dialog identifies **Class + Free Timer** and the selected action applies to both currently alarming timers. If only one alarm is active, the other is not resumed/silenced/snoozed and retains its own reminder schedule. Audio is still one shared repeating warning. Android background rules still apply: an in-app dialog cannot be forced on top of other apps.

## Code committed on D164 only

- `domain/PauseWarningTracker.kt`: preserve existing >60s first alarm (exactly 60,001ms), add the six approved snooze durations, per-timer next-alert timestamps, dismiss-for-current-episode and reset behavior.
- `android/SessionEditorScreen.kt`: replace old wordy red AlertDialog with succinct title/affected-timer label, 3 full-width action buttons and selectable 1/2/5/10/15/20-minute chips. High-contrast white on red and clear selected minute chip. Continue repeating audio until an action. Resume via existing `timerAction` / `freeTimer.resume` and update clock diagnostics/notifications; snooze and silence do not resume.
- `app/build.gradle.kts`: `versionName = "D-164"`, `versionCode = 58`, **debug application ID remains `com.ateliertime.android.dev`**, so updating DEV over D163 preserves DEV data and does not replace user-installed Play-signed app.
- `domain/D164PauseWarningActionsTest.kt`: **eight** new JVM tests for strict 60-second boundary, all six intervals, postponement measured from action, no warning for current episode, reactivation after a fresh Pause, concurrent timer isolation and shared choice, and invalid interval rejection. Preserve all D158/D161/D162/D163 cases.

## Local Samsung quality gate

Script `android-native/tools/build_d164_pause_alert_choices_on_phone.sh` on the D164 branch only. Source-pin Git tree `a44b34f8b9833473d12476f6c2cf11ba255067b8`; checks debug D164/Code58, source markers, actual approved splash source/APK checksums, **>=360 JVM tests with 0 failures/errors/skips**, all earlier D161/D162/D163 suites and D164 8/8, debug APK, AndroidTest **compilation only (not execution)**.

Expected output only on successful build: `/storage/emulated/0/Download/Atelier-Time-D164-Code58-DEV-QA.apk`. No auto-install, no signed AAB, no update to Google Play, no change to frozen Stable19 or the user-working D163 source.

**On-device acceptance:** pause Class timer 61s; ensure beep+red modal. Confirm Resume silences and resumes; fresh Pause with 2m repeat tests 1/2/5/10/15/20 choices; confirm beep continues while choosing interval and ends only with decision; Pause/no alerts remains silent until Resume+new Pause. Repeat with Free Timer and Class+Free concurrently. Ensure hard approved Class finish unchanged, as are Next, Repeat Last, and the user-verified WhatsApp internal-test opt-in link `https://play.google.com/apps/internaltest/4701316454174169620`.

**Separate tasks still pending:** Google Play public release and official approved-asset ZIP replacement on GitHub. Do not confuse DEV build with Production acceptance.
