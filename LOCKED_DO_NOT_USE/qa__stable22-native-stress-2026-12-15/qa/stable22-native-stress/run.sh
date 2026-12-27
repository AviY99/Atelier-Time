#!/usr/bin/env bash
# Isolated native JVM QA; no checkout switch, app build, APK, AAB, signing or upload.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
cd "$root"
qa_ref="$1"
qa="$(git rev-parse "$qa_ref")"
d167=3d488e3bbad9b5d1789f0b5e772c79eb3abc538a
d168=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
git cat-file -e "$d167^{commit}"
git cat-file -e "$d168^{commit}"
if git diff --name-only "$d168" "$qa" | grep -v '^qa/stable22-native-stress/' | grep -q .; then
  echo "STOP: QA branch includes non-QA changes." >&2; exit 2
fi
base="/storage/emulated/0/Download"
if [[ ! -d "$base" ]]; then base="$HOME"; fi
out="$base/Atelier-Time-Native-Stress-$(date +%Y%m%d-%H%M%S)"
mkdir "$out"
scratch="$(mktemp -d "$HOME/atelier-native-qa.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
exec > >(tee "$out/runner.log") 2>&1
echo "Output: $out"
echo "QA commit: $qa"
printf 'QA=%s\nD167=%s\nD168=%s\n' "$qa" "$d167" "$d168" > "$out/source-manifest.txt"
git show "$qa:qa/stable22-native-stress/NativeStress.kt" > "$scratch/NativeStress.kt"
git show "$qa:qa/stable22-native-stress/analyze.py" > "$scratch/analyze.py"
python3 -m py_compile "$scratch/analyze.py"
sha256sum "$scratch/NativeStress.kt" "$scratch/analyze.py" >> "$out/source-manifest.txt"
java -version 2>&1 | tee -a "$out/source-manifest.txt"
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
lib="$(dirname "$(dirname "$gradle")")/lib"
domain="android-native/app/src/main/java/com/ateliertime/domain"
editor="android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt"
for v in D167 D168; do
  if [[ "$v" == D167 ]]; then sha="$d167"; else sha="$d168"; fi
  src="$scratch/$v"
  mkdir "$src"
  git archive "$sha" "$domain" "$editor" | tar -xf - -C "$src"
  while IFS= read -r -d '' f; do
    rel="$(realpath --relative-to="$src" "$f")"
    actual="$(git hash-object "$f")"
    expected="$(git rev-parse "$sha:$rel")"
    [[ "$actual" == "$expected" ]] || { echo "STOP: blob mismatch $v/$rel"; exit 2; }
    printf '%s %s %s\n' "$v" "$actual" "$rel" >> "$out/source-manifest.txt"
  done < <(find "$src" -type f -print0)
  mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
  files+=("$src/$editor" "$scratch/NativeStress.kt")
  jar="$scratch/$v.jar"
  echo "Compiling original $v Kotlin source, commit $sha"
  compiled=no
  if command -v kotlinc >/dev/null 2>&1; then
    kotlinc -version 2>&1 | tee -a "$out/source-manifest.txt"
    if kotlinc -jvm-target 17 -include-runtime -d "$jar" "${files[@]}" > "$out/$v-compile.log" 2>&1; then
      cp_path="$jar"; compiled=yes
    fi
  elif compgen -G "$lib/kotlin-compiler-embeddable-*.jar" >/dev/null; then
    stdlib="$(find "$lib" -maxdepth 1 -name 'kotlin-stdlib-[0-9]*.jar' -print -quit)"
    if [[ -n "$stdlib" ]] && java -Xmx768m -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
      -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib" -d "$jar" "${files[@]}" \
      > "$out/$v-compile.log" 2>&1; then
      cp_path="$jar:$stdlib"; compiled=yes
    fi
  fi
  if [[ "$compiled" == yes ]]; then
    echo "$v: standalone native JVM" | tee -a "$out/source-manifest.txt"
    java -Xmx512m -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$v" "$out" | tee "$out/$v-run.log"
  else
    # Local offline JVM unit-test fallback. No assemble/sign/install tasks.
    echo "$v: standalone compiler unavailable/failed; using isolated offline Gradle JVM test"
    [[ -f "$gradle" ]] || { echo "STOP: local Gradle unavailable. See compile log."; exit 3; }
    work="$scratch/$v-gradle"; mkdir "$work"
    git archive "$sha" android-native | tar -xf - -C "$work"
    testdir="$work/android-native/app/src/test/java/com/ateliertime/domain"
    cp "$scratch/NativeStress.kt" "$testdir/NativeStress.kt"
    cat > "$testdir/NativeStressHarnessTest.kt" <<'EOF'
package com.ateliertime.domain
import org.junit.Test
class NativeStressHarnessTest {
    @Test fun execute() {
        main(arrayOf(System.getenv("ATELIER_QA_VERSION")!!, System.getenv("ATELIER_QA_OUTPUT")!!))
    }
}
EOF
    (
      cd "$work/android-native"
      ATELIER_QA_VERSION="$v" ATELIER_QA_OUTPUT="$out" bash "$gradle" \
        "-Pandroid.aapt2FromMavenOverride=$ANDROID_HOME/build-tools/36.0.0/aapt2" \
        :app:testDebugUnitTest --tests com.ateliertime.domain.NativeStressHarnessTest \
        --offline --rerun-tasks --no-daemon --console=plain
    ) > "$out/$v-gradle.log" 2>&1 || {
      grep -E 'e: |error: |FAILURE:|FAILED|\.kt:[0-9]+' "$out/$v-gradle.log" | head -70 || true
      echo "STOP: JVM runner failed. Logs: $out"; exit 3;
    }
    echo "$v: offline Gradle JVM test" | tee -a "$out/source-manifest.txt"
    cp "$work/android-native/app/build/test-results/testDebugUnitTest/TEST-com.ateliertime.domain.NativeStressHarnessTest.xml" "$out/$v-test.xml"
  fi
  for f in "$v-events.jsonl.gz" "$v-runs.jsonl.gz" "$v-fixtures.jsonl"; do
    [[ -s "$out/$f" ]] || { echo "STOP: missing $f"; exit 3; }
  done
done
status=0
python3 "$scratch/analyze.py" "$out" || status=$?
(
  cd "$out"
  find . -maxdepth 1 -type f ! -name 'runner.log' ! -name 'checksums.sha256' -print0 | sort -z | xargs -0 sha256sum > checksums.sha256
)
archive="$out.tar.gz"
tar -czf "$archive" -C "$(dirname "$out")" "$(basename "$out")"
echo "Summary: $out/summary.txt"
echo "Full evidence: $archive"
echo "Analysis exit status: $status (0 = run-count/script integrity passed, NOT absence of algorithm violations)"
exit "$status"
