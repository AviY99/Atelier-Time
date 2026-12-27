#!/usr/bin/env bash
# D169 Code64 DEV-only: compare integrated native traces, run all JVM tests,
# compile AndroidTest, create local debug APK. Never install/sign/upload.
set -euo pipefail
cd "$(dirname "$0")/.."
fail() { echo "STOP: $*" >&2; exit 2; }
base=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
[[ "$(git branch --show-current)" == "dev/d169-special-break-control-2026-12-15" ]] || fail "Wrong branch."
git merge-base --is-ancestor "$base" HEAD || fail "Missing frozen Stable22."
for line in 'versionCode = 64' 'versionName = "D-169"' 'applicationIdSuffix = ".dev"' 'targetSdk = 36' 'compileSdk = 36'; do
  grep -Fq "$line" app/build.gradle.kts || fail "Missing version/package guard: $line"
done
root="app/src/main/java/com/ateliertime"
unexpected="$(git -C "$(git rev-parse --show-toplevel)" diff --name-only "$base" HEAD -- android-native/app | grep -vE '^android-native/app/(build.gradle.kts|src/main/java/com/ateliertime/domain/(MonotonicSessionTimer|SpecialBreakPlacementControl)\.kt|src/test/java/com/ateliertime/domain/D169SpecialBreakPlacementControlTest\.kt)$' || true)"
[[ -z "$unexpected" ]] || fail "Unexpected D169 app changes: $unexpected"
grep -Fq 'SpecialBreakPlacementControl.choose(' "$root/domain/MonotonicSessionTimer.kt" || fail "Missing D169 integration."
grep -Fq 'private const val TOLERANCE_PP = 4.0' "$root/domain/SpecialBreakPlacementControl.kt" || fail "Wrong D169 tolerance."
grep -Fq 'minOf(20L * 60_000L, regularPoseSeconds * 800L)' "$root/domain/SpecialBreakPlacementControl.kt" || fail "Wrong D169 threshold."
if grep -Eq 'System\.getProperty|lastDecision|QaPlacementControl' "$root/domain/SpecialBreakPlacementControl.kt" "$root/domain/MonotonicSessionTimer.kt"; then
  fail "QA instrumentation leaked into app."
fi
grep -Fq 'evenThreeFallback(session, active, ordinary, boundary)' "$root/domain/ConstraintFuturePlanner.kt" || fail "Missing D168 Even fallback."
grep -Fq 'resumeActiveFinal = activeFinal' "$root/domain/MonotonicSessionTimer.kt" || fail "Missing terminal Resume fix."
art="app/src/main/assets/atelier_splash_approved_d139.png"
expected_git="8950a9c509bbc2c2bac02d18c0b9bfdfca06eabc"
expected_sha="c7d69a52c53a86738cc416b4c29eb621f8792cf367539732ce0ffa3639d8460d"
[[ "$(git rev-parse "HEAD:android-native/$art" 2>/dev/null || true)" == "$expected_git" ]] || fail "Approved artwork Git object changed."
if [[ ! -f "$art" && ! -L "$art" ]]; then git restore --source=HEAD --worktree -- "$art"; fi
[[ -f "$art" && ! -L "$art" && "$(git hash-object "$art")" == "$expected_git" ]] || fail "Approved splash source missing/changed."
[[ -z "$(git status --porcelain --untracked-files=no)" ]] || fail "Unexpected tracked local source edits."
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
aapt2="$ANDROID_HOME/build-tools/36.0.0/aapt2"
[[ -f "$gradle" && -s "$aapt2" ]] || fail "Gradle 9.6.1 or Android SDK36 AAPT2 is missing."
outdir="/storage/emulated/0/Download"
[[ -d "$outdir" ]] || fail "Download directory missing."
apk_out="$outdir/Atelier-Time-D169-Code64-DEV-QA.apk"
[[ ! -e "$apk_out" ]] || fail "D169 candidate already exists; do not silently overwrite it."
log="$outdir/Atelier-Time-D169-Code64-QA-$(date +%Y%m%d-%H%M%S).log"
replay="$outdir/Atelier-Time-D169-Code64-Native-Replay-$(date +%Y%m%d-%H%M%S)"
echo "D169: replay all four fixtures using integrated source, before any APK build."
bash tools/verify_d169_integrated_native_on_phone.sh "$replay" || fail "Native replay did not match; evidence: $replay"
echo "D169: full JVM tests, DEV debug APK and AndroidTest COMPILE; no install."
if ! bash "$gradle" "-Pandroid.aapt2FromMavenOverride=$aapt2" :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest --rerun-tasks --no-daemon --console=plain >"$log" 2>&1; then
  echo "D169 BUILD FAILED:"
  grep -E '(^| )e: |(^| )error: |\.kt:[0-9]+|^FAILURE:|^BUILD FAILED|Execution failed for task|FAILED' "$log" | head -65 || true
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
print("D169 JVM ACTUAL: "+" ".join(k+"="+str(v) for k,v in counts.items()))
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
  ("D168EvenThreeFallbackTest",9),
  ("D169SpecialBreakPlacementControlTest",7),
]:
    record=classes.get("com.ateliertime.domain."+klass)
    print(klass, record)
    if not record or record["tests"] < expected or any(record[k] for k in ("failures","errors","skipped")):
        raise SystemExit("STOP: required regression suite missing/failed: "+klass)
if counts["tests"] < 412 or any(counts[k] for k in ("failures","errors","skipped")):
    raise SystemExit("STOP: full JVM regression tests failed or incomplete.")
print("D169 FULL JVM PASS")
PY
apk="app/build/outputs/apk/debug/app-debug.apk"
[[ -s "$apk" ]] || fail "DEV APK missing."
[[ -n "$(find app/build/outputs/apk/androidTest -type f -name '*.apk' -print -quit 2>/dev/null)" ]] || fail "AndroidTest APK was not compiled."
python3 - "$apk" "$art" "$expected_sha" <<'PY'
import hashlib, pathlib, sys, zipfile
apk, art, expected = sys.argv[1:]
if hashlib.sha256(pathlib.Path(art).read_bytes()).hexdigest() != expected:
    raise SystemExit("STOP: original splash source hash changed.")
with zipfile.ZipFile(apk) as z:
    name="assets/atelier_splash_approved_d139.png"
    if name not in z.namelist() or hashlib.sha256(z.read(name)).hexdigest()!=expected:
        raise SystemExit("STOP: approved splash missing or modified inside APK.")
print("D169 SPLASH HASH PASS")
PY
cp -n "$apk" "$apk_out"
[[ -s "$apk_out" ]] || fail "DEV APK copy failed."
sha256sum "$apk_out"
manifest="$outdir/Atelier-Time-D169-Code64-DEV-QA-manifest.txt"
printf 'version=D-169\nversionCode=64\nbranch=%s\ncommit=%s\napp_sha256=%s\n' "$(git branch --show-current)" "$(git rev-parse HEAD)" "$(sha256sum "$apk_out" | cut -d ' ' -f1)" > "$manifest"
echo "QA manifest: $manifest"
echo "D169 LOCAL BUILD PASS: $apk_out"
echo "D169 LOG: $log"
echo "D169 INTEGRATED REPLAY: $replay/integrated-replay.json"
echo "AndroidTest COMPILED, NOT EXECUTED. No app install, uninstall, Play key signing, AAB, upload or public release."
echo "Debug package com.ateliertime.android.dev does NOT replace Play-signed com.ateliertime.android."
