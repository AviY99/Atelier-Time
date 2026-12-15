#!/usr/bin/env bash
# D168/Code63: local Samsung DEV-only QA, never a Play signing/upload operation.
set -euo pipefail
cd "$(dirname "$0")/.."
fail() { echo "STOP: $*" >&2; exit 2; }
[[ "$(git branch --show-current)" == "dev/d168-even-three-fallback-2026-12-15" ]] ||
  fail "Wrong branch: switch to the dedicated D168 development branch."
git merge-base --is-ancestor 6791358a237af48cdedf82506e2153c3798377c7 HEAD ||
  fail "Candidate does not descend from the frozen Stable20 commit."
for line in 'versionCode = 63' 'versionName = "D-168"' 'applicationIdSuffix = ".dev"'             'targetSdk = 36' 'compileSdk = 36'; do
  grep -Fq "$line" app/build.gradle.kts || fail "Missing version/package guard: $line"
done
root="app/src/main/java/com/ateliertime"
for entry in "$root/domain/PauseWarningTracker.kt"              "$root/android/PauseWarningBeeper.kt"              "$root/android/ClassRunCheckpointStore.kt"; do
  [[ -s "$entry" ]] || fail "Missing D161 code: $entry"
done
for test in D161PreparationInEditorTimelineTest D161PauseWarningTrackerTest             D161ClassCrashRecoverySnapshotTest D161ClassCrashRecoveryTest             D161PreparationPresetCompatibilityTest D162PreparationRepeatChoiceTest D163WhatsAppInternalTestLinkTest D164PauseWarningActionsTest; do
  [[ -s "app/src/test/java/com/ateliertime/domain/$test.kt" ]] ||
    fail "Missing regression test: $test"
done
for check in 'PhaseKind.PREPARATION' 'classCheckpointStore?.write'              'pause_over_one_minute_red_warning'              'run_interrupted_class_recovery_dialog'              'saveActiveClassCheckpoint()'; do
  grep -Fq "$check" "$root/android/SessionEditorScreen.kt"     "$root/domain/ScheduleEngine.kt" || fail "Missing D161/D162 integration: $check"
done
for check in 'repeat_last_choose_preparation'              'repeat_last_choose_previous_session'              'Then: ' 'Repeat Last — choose what to repeat'; do
  grep -Fq "$check" "$root/android/SessionTimerScreen.kt" ||
    fail "Missing D162 Next/Repeat UI: $check"
done
grep -Fq 'AtelierShareContent.whatsappMessage()' "$root/android/AtelierDesign.kt" ||
  fail "WhatsApp must use the owner-provided internal-test link."
grep -Fq 'https://play.google.com/apps/internaltest/4701316454174169620'   "$root/domain/AtelierShareContent.kt" ||
  fail "Wrong Google Play internal testing invitation."
if grep -Fq 'ATELIER_GOOGLE_PLAY_URL' "$root/android/AtelierDesign.kt"; then
  fail "Old unavailable public Store link was retained in WhatsApp share."
fi
for check in 'pause_alert_resume' 'pause_alert_remind' 'pause_alert_no_reminder' \
             'pause_alert_minutes_' 'PauseWarningTracker.REMINDER_MINUTES'; do
  grep -Fq "$check" "$root/android/SessionEditorScreen.kt" ||
    fail "D168 Pause dialog choice missing: $check"
done
grep -Fq 'fun snoozeVisible(' "$root/domain/PauseWarningTracker.kt" ||
  fail "Missing independent repeat Pause alarms."
for token in 'keepScreenAwake by remember { mutableStateOf(true) }' 'applySelectedVolumeMax(recordEvent = false)' 'run_end_25_5_acknowledge' 'audio_trace_opening'; do
  grep -Fq "$token" "$root/android/SessionEditorScreen.kt" || fail "Missing D168 UI integration: $token"
done
grep -Fq 'resumeActiveFinal = activeFinal' "$root/domain/MonotonicSessionTimer.kt" || fail "Missing terminal Resume fix."
grep -Fq 'focus_granted' "$root/android/MelodyAudio.kt" || fail "Missing audio diagnostics."
git merge-base --is-ancestor 001ae69f8193c231ec8f07bf9f8243bb901b3d33 HEAD || fail "Missing D165 QA checkpoint."
grep -Fq 'android.permission.WAKE_LOCK' app/src/main/AndroidManifest.xml || fail "Missing wake permission."
grep -Fq 'PowerManager.PARTIAL_WAKE_LOCK' "$root/android/ClassNotificationTaskService.kt" || fail "Missing partial CPU protection."
grep -Fq 'ClassNotificationTaskService.heartbeat()' "$root/android/SessionEditorScreen.kt" || fail "Missing live renewal."
git merge-base --is-ancestor a36ae0c06aa69e627267fb0ba12ee4fc95ce14a4 HEAD || fail "Missing frozen Stable21."
grep -Fq 'EDITOR_PREPARATION_SECONDS = 10' "$root/domain/Models.kt" || fail "Wrong Editor preparation duration."
grep -Fq 'EDITOR_PREPARATION_SECONDS else 0' "$root/android/EditorInput.kt" || fail "Missing Editor calculation."
grep -Fq 'val freeVolumes = deviceVolumes' "$root/android/SessionEditorScreen.kt" || fail "Free readback missing."
grep -Fq 'val volumes = deviceVolumes' "$root/android/SessionEditorScreen.kt" || fail "Class readback missing."
grep -Fq 'host?.volumeControlStream = route' "$root/android/SessionEditorScreen.kt" || fail "Missing physical key routing."
[[ "$(grep -Fc 'applySelectedVolumeMax(recordEvent = false)' "$root/android/SessionEditorScreen.kt")" == 1 ]] || fail "Automatic Max must occur exactly once in source."
for unchanged in ClassNotificationTaskService.kt MelodyAudio.kt RunningClassQuickControls.kt AtelierSlimSlider.kt; do
  git diff --quiet a36ae0c06aa69e627267fb0ba12ee4fc95ce14a4 HEAD -- "$root/android/$unchanged" || fail "Unexpected D166 audio/service/UI change: $unchanged"
done
for unchanged in MonotonicSessionTimer.kt FinalPairCompensation.kt Presets.kt TimerWakePolicy.kt; do
  git diff --quiet a36ae0c06aa69e627267fb0ba12ee4fc95ce14a4 HEAD -- "$root/domain/$unchanged" || fail "Unexpected D166 algorithm change: $unchanged"
done
git merge-base --is-ancestor 3d488e3bbad9b5d1789f0b5e772c79eb3abc538a HEAD || fail "Missing accepted D167 fixes."
grep -Fq 'evenThreeFallback(session, active, ordinary, boundary)' "$root/domain/ConstraintFuturePlanner.kt" || fail "Missing guarded Even fallback."
grep -Fq 'Text("Next: Preparation" +' "$root/android/SessionTimerScreen.kt" || fail "Duplicated preparation label remains."
for unchanged in ClassVolumeControl.kt SessionEditorScreen.kt EditorInput.kt; do
  git diff --quiet 3d488e3bbad9b5d1789f0b5e772c79eb3abc538a HEAD -- "$root/android/$unchanged" || fail "Unexpected D167 volume/Editor change: $unchanged"
done
art="app/src/main/assets/atelier_splash_approved_d139.png"
expected_git="8950a9c509bbc2c2bac02d18c0b9bfdfca06eabc"
expected_sha="c7d69a52c53a86738cc416b4c29eb621f8792cf367539732ce0ffa3639d8460d"
[[ "$(git rev-parse "HEAD:android-native/$art" 2>/dev/null || true)" == "$expected_git" ]] ||
  fail "Approved artwork Git object changed."
if [[ ! -f "$art" && ! -L "$art" ]]; then git restore --source=HEAD --worktree -- "$art"; fi
[[ -f "$art" && ! -L "$art" && "$(git hash-object "$art")" == "$expected_git" ]] ||
  fail "Approved splash source missing/changed."
[[ -z "$(git status --porcelain --untracked-files=no)" ]] ||
  fail "Unexpected tracked local source edits."
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
aapt2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
[[ -f "$gradle" && -s "$aapt2" ]] ||
  fail "Gradle 9.6.1 or Android SDK36 AAPT2 is missing."
outdir="/storage/emulated/0/Download"
[[ -d "$outdir" ]] || fail "Download directory missing."
apk_out="$outdir/Atelier-Time-D168-Code63-DEV-QA.apk"
[[ ! -e "$apk_out" ]] ||
  fail "D168 candidate already exists; do not silently overwrite it."
log="$outdir/Atelier-Time-D168-Code63-QA-$(date +%Y%m%d-%H%M%S).log"
echo "D168: full JVM tests, DEV debug APK and AndroidTest COMPILE; no install."
if ! bash "$gradle" "-Pandroid.aapt2FromMavenOverride=$aapt2"     :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest     --rerun-tasks --no-daemon --console=plain >"$log" 2>&1; then
  echo "D168 BUILD FAILED:"
  grep -E '(^| )e: |(^| )error: |\.kt:[0-9]+|^FAILURE:|^BUILD FAILED|Execution failed for task|FAILED'     "$log" | head -65 || true
  echo "Full log: $log"
  exit 3
fi
python3 - app/build/test-results/testDebugUnitTest <<'PY'
import pathlib, sys, xml.etree.ElementTree as ET
counts = dict.fromkeys(("tests","failures","errors","skipped"),0)
classes={}
for f in pathlib.Path(sys.argv[1]).glob("TEST-*.xml"):
    root=ET.parse(f).getroot()
    for suite in ([root] if root.tag=="testsuite" else root.findall(".//testsuite")):
        n={k:int(suite.attrib.get(k,"0")) for k in counts}
        classes[suite.attrib.get("name","")]=n
        for k in counts: counts[k]+=n[k]
print("D168 JVM ACTUAL: "+" ".join(k+"="+str(v) for k,v in counts.items()))
for klass, expected in [
  ("D158BackgroundNotificationsTest",8),
  ("D161PreparationInEditorTimelineTest",5),
  ("D161PauseWarningTrackerTest",2),
  ("D161ClassCrashRecoverySnapshotTest",4),
  ("D161ClassCrashRecoveryTest",4),
  ("D161PreparationPresetCompatibilityTest",2),
  ("D162PreparationRepeatChoiceTest",5),
  ("D163WhatsAppInternalTestLinkTest",4),
  ("D164PauseWarningActionsTest",8),
  ("D165FieldRegressionTest",13),
  ("D166WakePolicyTest",11),
  ("D167VolumeAndPreparationTest",12),
  ("D168EvenThreeFallbackTest",8),
]:
    record=classes.get("com.ateliertime.domain."+klass)
    print(klass, record)
    if not record or record["tests"] < expected or any(
        record[k] for k in ("failures","errors","skipped")):
        raise SystemExit("STOP: required regression suite missing/failed: "+klass)
if counts["tests"] < 404 or any(counts[k] for k in ("failures","errors","skipped")):
    raise SystemExit("STOP: full JVM regression tests failed or incomplete.")
print("D168 FULL JVM PASS")
PY
apk="app/build/outputs/apk/debug/app-debug.apk"
[[ -s "$apk" ]] || fail "DEV APK missing."
[[ -n "$(find app/build/outputs/apk/androidTest -type f -name '*.apk' -print -quit 2>/dev/null)" ]] ||
  fail "AndroidTest APK was not compiled."
python3 - "$apk" "$art" "$expected_sha" <<'PY'
import hashlib, pathlib, sys, zipfile
apk, art, expected = sys.argv[1:]
if hashlib.sha256(pathlib.Path(art).read_bytes()).hexdigest() != expected:
    raise SystemExit("STOP: original splash source hash changed.")
with zipfile.ZipFile(apk) as z:
    name="assets/atelier_splash_approved_d139.png"
    if name not in z.namelist() or hashlib.sha256(z.read(name)).hexdigest()!=expected:
        raise SystemExit("STOP: approved splash missing or modified inside APK.")
print("D168 SPLASH HASH PASS")
PY
cp -n "$apk" "$apk_out"
[[ -s "$apk_out" ]] || fail "DEV APK copy failed."
sha256sum "$apk_out"
manifest="$outdir/Atelier-Time-D168-Code63-DEV-QA-manifest.txt"
printf 'version=D-168\nversionCode=63\nbranch=%s\ncommit=%s\napp_sha256=%s\n' "$(git branch --show-current)" "$(git rev-parse HEAD)" "$(sha256sum "$apk_out" | cut -d ' ' -f1)" > "$manifest"
echo "QA manifest: $manifest"
echo "D168 LOCAL BUILD PASS: $apk_out"
echo "D168 LOG: $log"
echo "AndroidTest COMPILED, NOT EXECUTED. No app install, uninstall, key signing, AAB, Play upload or public release."
echo "Debug package com.ateliertime.android.dev does NOT replace Play-signed com.ateliertime.android."
