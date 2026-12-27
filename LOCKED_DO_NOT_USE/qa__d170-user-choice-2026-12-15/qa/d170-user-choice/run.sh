#!/usr/bin/env bash
# QA only: actual pinned D168/D169 domain; three simulated consent policies.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
qa="$(git rev-parse "$1")"
d168=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
d169=c2be91e4ef0e39fd2b32e2aeb1c6b94e2305d886
prior=e5ec06a7a7ecfaf471f96ff85dedc49dc688a0fb
qadir=qa/d170-user-choice
for ref in "$d168" "$d169" "$prior" "$qa"; do git cat-file -e "$ref^{commit}"; done
if git diff --name-only "$d168" "$qa" | grep -vE '^qa/' | grep -q .; then
    echo "STOP: QA branch contains non-QA changes"; exit 2
fi
out="/storage/emulated/0/Download/Atelier-Time-User-Choice-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out/long" "$out/short"
scratch="$(mktemp -d "$HOME/atelier-choice-qa.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
exec > >(tee "$out/runner.log") 2>&1
printf 'QA=%s\nD168=%s\nD169=%s\nPRIOR_QA=%s\n' "$qa" "$d168" "$d169" "$prior" >"$out/source-manifest.txt"
git show "$prior:qa/stable22-native-stress/NativeStress.kt" >"$scratch/original.kt"
for family in five control short; do
    if [[ "$family" == five ]]; then sub=five-way; else sub="$family"; fi
    git show "$prior:qa/stable22-placement-$sub/prepare.py" >"$scratch/prepare-$family.py"
done
git show "$prior:qa/stable22-placement-short/QaPlacementControl.kt" >"$scratch/QaPlacementControl.kt"
for f in prepare.py analyze.py QaExceptionChoice.kt; do git show "$qa:$qadir/$f" >"$scratch/$f"; done
python3 -m py_compile "$scratch/"*.py
sha256sum "$scratch/"*.py "$scratch/"*.kt >>"$out/source-manifest.txt"
java -version 2>&1 | tee -a "$out/source-manifest.txt"
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
lib="$(dirname "$(dirname "$gradle")")/lib"
domain="android-native/app/src/main/java/com/ateliertime/domain"
editor="android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt"
compile() {
    local name="$1" sha="$2" family="$3" mode="$4"
    local src="$scratch/$name" jar="$scratch/$name.jar" cp_path stdlib rel actual expected
    mkdir "$src"
    git archive "$sha" "$domain" "$editor" | tar -xf - -C "$src"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        actual="$(git hash-object "$f")";expected="$(git rev-parse "$sha:$rel")"
        [[ "$actual" == "$expected" ]] || { echo "STOP: original blob mismatch $rel"; exit 2; }
        printf 'BASE %s %s %s\n' "$name" "$actual" "$rel" >>"$out/source-manifest.txt"
    done < <(find "$src" -type f -print0)
    cp "$scratch/original.kt" "$src/NativeStress.kt"
    python3 "$scratch/prepare.py" "$src" "$family" "$mode" "$src/NativeStress.kt" "$scratch"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        actual="$(git hash-object "$f")"
        printf 'COMPILED %s %s %s\n' "$name" "$actual" "$rel" >>"$out/source-manifest.txt"
        if [[ "$rel" != NativeStress.kt ]]; then
            expected="$(git rev-parse "$sha:$rel")"
            if [[ "$mode" != choice || "$rel" != "$domain/MonotonicSessionTimer.kt" ]]; then
                [[ "$actual" == "$expected" ]] || { echo "STOP: unexpected domain change $rel"; exit 2; }
            fi
        fi
    done < <(find "$src" -type f -print0)
    local -a files
    mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
    files+=("$src/$editor" "$src/NativeStress.kt" "$scratch/QaExceptionChoice.kt" "$scratch/QaPlacementControl.kt")
    echo "Compiling $name"
    if command -v kotlinc >/dev/null 2>&1; then
        kotlinc -jvm-target 17 -include-runtime -d "$jar" "${files[@]}" >"$out/$name-compile.log" 2>&1 ||
          { tail -80 "$out/$name-compile.log"; exit 3; }
        cp_path="$jar"
    else
        stdlib="$(find "$lib" -maxdepth 1 -name 'kotlin-stdlib-[0-9]*.jar' -print -quit)"
        [[ -n "$stdlib" ]] || { echo "STOP: Kotlin compiler unavailable"; exit 3; }
        java -Xmx768m -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
          -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib" -d "$jar" "${files[@]}" \
          >"$out/$name-compile.log" 2>&1 || { tail -80 "$out/$name-compile.log"; exit 3; }
        cp_path="$jar:$stdlib"
    fi
    printf '%s\n' "$cp_path" >"$scratch/$name-classpath"
}
run_policy() {
    local family="$1" version="$2" jar="$3" cp_path
    cp_path="$(cat "$scratch/$jar-classpath")"
    echo "Running $family $version"
    java -Xmx512m -Datelier.qa.threshold=off -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$version" "$out/$family" | tee "$out/$family/$version-run.log"
    for f in "$version-events.jsonl.gz" "$version-runs.jsonl.gz" "$version-fixtures.jsonl"; do
        [[ -s "$out/$family/$f" ]] || { echo "STOP: missing $f"; exit 3; }
    done
}
for family in long short; do
    compile "$family-168" "$d168" "$family" baseline
    run_policy "$family" D168 "$family-168"
    compile "$family-169" "$d169" "$family" baseline
    run_policy "$family" D169 "$family-169"
    compile "$family-choice" "$d169" "$family" choice
    for v in D170-A D170-B D170-C; do run_policy "$family" "$v" "$family-choice"; done
done
status=0
python3 "$scratch/analyze.py" "$out" || status=4
printf 'Analysis status: %s\n' "$status" >"$out/result-status.txt"
(cd "$out"; find . -type f ! -name runner.log ! -name checksums.sha256 -print0 | sort -z | xargs -0 sha256sum >checksums.sha256)
archive="$out.tar.gz"
tar -czf "$archive" -C "$(dirname "$out")" "$(basename "$out")"
echo "Evidence: $archive"
echo "Summary: $out/summary.txt"
echo "Analysis status: $status"
exit "$status"
