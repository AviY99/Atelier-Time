#!/usr/bin/env bash
# Stage 7 / step 1 only: build the isolated D171 Code66 DEV APK on Samsung CoGo.
# No JVM/Android instrumentation tests, solver execution, installation, AAB or cloud build.
set -euo pipefail
cd "$(dirname "$0")/.."
fail() { printf 'STOP: %s\n' "$*" >&2; exit 2; }
branch="dev/unified-planner-v4-stage7-2026-12-21"
expected_app_tree="3092067ae201cd623f902b5ae043e4a91b1edfce"
stable="07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd"
[[ "$(git branch --show-current)" == "$branch" ]] || fail "Wrong branch; switch to $branch."
git merge-base --is-ancestor "$stable" HEAD || fail "Missing frozen Stable22 ancestor."
[[ "$(git rev-parse HEAD:android-native/app)" == "$expected_app_tree" ]] || fail "Unexpected Android app source tree."
for marker in 'versionCode = 66' 'versionName = "D-171"' 'applicationIdSuffix = ".dev"' 'applicationId = "com.ateliertime.android"' 'targetSdk = 36' 'compileSdk = 36'; do
  grep -Fq "$marker" app/build.gradle.kts || fail "Missing package/version guard: $marker"
done
art="app/src/main/assets/atelier_splash_approved_d139.png"
expected_art_git="8950a9c509bbc2c2bac02d18c0b9bfdfca06eabc"
expected_art_sha="c7d69a52c53a86738cc416b4c29eb621f8792cf367539732ce0ffa3639d8460d"
# Preserve the D168/D169 phone build procedure: restore only the approved artwork
# when absent, from the verified Git object, before checking tracked edits.
[[ "$(git rev-parse "HEAD:android-native/$art" 2>/dev/null || true)" == "$expected_art_git" ]] || fail "Approved artwork Git object changed."
if [[ ! -e "$art" && ! -L "$art" ]]; then
  git restore --source=HEAD --worktree -- "$art"
fi
[[ -f "$art" && ! -L "$art" && "$(git hash-object "$art")" == "$expected_art_git" ]] || fail "Approved splash source missing/changed."
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  git status --short --untracked-files=no
  fail "Unexpected tracked local source edits; preserve them before building."
fi
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
[[ -n "$sdk" ]] || fail "Open the existing Samsung CoGo project terminal (Android SDK environment missing)."
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
aapt2="$sdk/build-tools/36.0.0/aapt2"
[[ -f "$gradle" && -s "$aapt2" ]] || fail "CoGo Gradle 9.6.1 or Android SDK36 AAPT2 missing."
command -v python3 >/dev/null || fail "python3 missing."
outdir="/storage/emulated/0/Download"
[[ -d "$outdir" ]] || fail "Download directory missing."
sha="$(git rev-parse HEAD)"
short="$(git rev-parse --short=8 HEAD)"
stem="Atelier-Time-D171-Code66-DEV-$short"
apk_out="$outdir/$stem.apk"
manifest="$outdir/$stem-manifest.txt"
log="$outdir/$stem-build-$(date +%Y%m%d-%H%M%S).log"
[[ ! -e "$apk_out" && ! -e "$manifest" ]] || fail "Artifact already exists; no overwrite."
printf 'D171 / Code66 | DEV | BUILD ONLY\nCommit: %s\nGradle: 9.6.1 | SDK 36 | :app:assembleDebug\n' "$sha"
if ! bash "$gradle" "-Pandroid.aapt2FromMavenOverride=$aapt2" :app:assembleDebug --rerun-tasks --no-daemon --console=plain >"$log" 2>&1; then
  echo "D171 DEV BUILD FAILED:"
  grep -E '(^| )e: |(^| )error: |\.kt:[0-9]+|^FAILURE:|^BUILD FAILED|Execution failed for task|FAILED' "$log" | head -65 || true
  echo "Full log: $log"
  exit 3
fi
apk="app/build/outputs/apk/debug/app-debug.apk"
metadata="app/build/outputs/apk/debug/output-metadata.json"
[[ -s "$apk" && -s "$metadata" ]] || fail "Debug APK or build metadata missing; log: $log"
python3 - "$apk" "$metadata" "$art" "$expected_art_sha" <<'PY'
import hashlib, json, pathlib, sys, zipfile
apk, metadata, art, expected = sys.argv[1:]
d = json.loads(pathlib.Path(metadata).read_text())
if d.get("applicationId") != "com.ateliertime.android.dev":
    raise SystemExit("STOP: wrong APK package metadata")
if not any(e.get("versionCode") == 66 and e.get("versionName") == "D-171" and
           e.get("outputFile") == pathlib.Path(apk).name for e in d.get("elements", [])):
    raise SystemExit("STOP: incorrect APK version metadata")
if hashlib.sha256(pathlib.Path(art).read_bytes()).hexdigest() != expected:
    raise SystemExit("STOP: approved artwork source changed")
with zipfile.ZipFile(apk) as z:
    name = "assets/atelier_splash_approved_d139.png"
    if name not in z.namelist() or hashlib.sha256(z.read(name)).hexdigest() != expected:
        raise SystemExit("STOP: approved artwork missing or changed in APK")
print("DEV PACKAGE/VERSION METADATA AND APPROVED SPLASH PASS")
PY
cp -n "$apk" "$apk_out"
[[ -s "$apk_out" ]] || fail "DEV APK copy failed."
apk_sha="$(sha256sum "$apk_out" | cut -d ' ' -f1)"
[[ "$apk_sha" == "$(sha256sum "$apk" | cut -d ' ' -f1)" ]] || fail "APK copy hash mismatch."
printf 'version=D-171\nversionCode=66\napplicationId=com.ateliertime.android.dev\nbranch=%s\ncommit=%s\nandroid_app_tree=%s\napk_sha256=%s\ngradle_task=:app:assembleDebug\ntests_executed=0\n' "$branch" "$sha" "$expected_app_tree" "$apk_sha" >"$manifest"
printf 'D171 LOCAL DEV BUILD PASS\nAPK: %s\nSHA256: %s\nManifest: %s\nLog: %s\n' "$apk_out" "$apk_sha" "$manifest" "$log"
echo "No test execution, installation, AAB signing, Play upload or release."
