#!/usr/bin/env bash
# QA only: extract immutable commit files into scratch, overlay placement policy,
# compile two isolated jars and compare five policies on identical 2000 C/D scripts.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
cd "$root"
qa="$(git rev-parse "$1")"
d167=3d488e3bbad9b5d1789f0b5e772c79eb3abc538a
d168=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
prev=4493165746058181a3eb0a284c3237c02a37ca1a
five=d42d6bb38a890181e9e964fa181ef459048f2c7d
control=794f2f4bc702507fdf8304b5157f578268965d4e
git cat-file -e "$d167^{commit}"
git cat-file -e "$d168^{commit}"
git cat-file -e "$prev^{commit}"
git cat-file -e "$five^{commit}"
git cat-file -e "$control^{commit}"
if git diff --name-only "$d168" "$qa" | grep -vE '^qa/(stable22-native-stress|stable22-placement-five-way|stable22-placement-control|stable22-placement-short)/' | grep -q .; then
  echo "STOP: non-QA branch changes"; exit 2
fi
base="/storage/emulated/0/Download"
if [[ ! -d "$base" ]]; then base="$HOME"; fi
out="$base/Atelier-Time-Placement-Short-$(date +%Y%m%d-%H%M%S)"
mkdir "$out"
scratch="$(mktemp -d "$HOME/atelier-placement-qa.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
exec > >(tee "$out/runner.log") 2>&1
echo "Output: $out"
echo "QA commit: $qa"
printf 'QA=%s\nPREVIOUS_QA=%s\nD167=%s\nD168=%s\n' "$qa" "$prev" "$d167" "$d168" > "$out/source-manifest.txt"
git show "$prev:qa/stable22-native-stress/NativeStress.kt" > "$scratch/NativeStress-original.kt"
git show "$five:qa/stable22-placement-five-way/prepare.py" > "$scratch/prepare-five.py"
git show "$control:qa/stable22-placement-control/prepare.py" > "$scratch/prepare-control.py"
for f in prepare.py analyze.py QaPlacementControl.kt; do
    git show "$qa:qa/stable22-placement-short/$f" > "$scratch/$f"
done
python3 -m py_compile "$scratch/prepare.py" "$scratch/analyze.py" "$scratch/prepare-five.py" "$scratch/prepare-control.py"
sha256sum "$scratch/NativeStress-original.kt" "$scratch/prepare.py" "$scratch/analyze.py" "$scratch/prepare-five.py" "$scratch/prepare-control.py" "$scratch/QaPlacementControl.kt" >> "$out/source-manifest.txt"
java -version 2>&1 | tee -a "$out/source-manifest.txt"
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
lib="$(dirname "$(dirname "$gradle")")/lib"
domain="android-native/app/src/main/java/com/ateliertime/domain"
editor="android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt"
for v in baseline control; do
    sha="$d168"
    src="$scratch/$v"; mkdir "$src"
    git archive "$sha" "$domain" "$editor" | tar -xf - -C "$src"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        actual="$(git hash-object "$f")"
        expected="$(git rev-parse "$sha:$rel")"
        [[ "$actual" == "$expected" ]] || { echo "STOP: original source mismatch $v/$rel"; exit 2; }
        printf 'BASE %s %s %s\n' "$v" "$actual" "$rel" >> "$out/source-manifest.txt"
    done < <(find "$src" -type f -print0)
    cp "$scratch/NativeStress-original.kt" "$src/NativeStress.kt"
    cp "$scratch/QaPlacementControl.kt" "$src/QaPlacementControl.kt"
    python3 "$scratch/prepare.py" "$src" "$v" "$src/NativeStress.kt" "$scratch/prepare-five.py" "$scratch/prepare-control.py"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        printf 'COMPILED %s %s %s\n' "$v" "$(git hash-object "$f")" "$rel" >> "$out/source-manifest.txt"
    done < <(find "$src" -type f -print0)
    mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
    files+=("$src/$editor" "$src/NativeStress.kt" "$src/QaPlacementControl.kt")
    jar="$scratch/$v.jar"
    echo "Compiling $v with pinned base $sha"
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
    if [[ "$compiled" != yes ]]; then
        echo "STOP: $v compilation failed. Logs: $out"
        if [[ -f "$out/$v-compile.log" ]]; then tail -80 "$out/$v-compile.log"; fi
        exit 3
    fi
    printf '%s\n' "$cp_path" > "$scratch/$v-classpath"
done

run_policy() {
    local v="$1" mode="$2" threshold="$3" tolerance="$4"
    local cp_path
    cp_path="$(cat "$scratch/$mode-classpath")"
    echo "Running $v threshold=$threshold tolerance=$tolerance"
    java -Xmx512m -Datelier.qa.threshold="$threshold" -Datelier.qa.tolerance="$tolerance" \
        -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$v" "$out" | tee "$out/$v-run.log"
    for f in "$v-events.jsonl.gz" "$v-runs.jsonl.gz" "$v-fixtures.jsonl"; do
        [[ -s "$out/$f" ]] || { echo "STOP: missing $f"; exit 3; }
    done
}
run_policy D168 baseline off 0
run_policy S20-T4 control 20 4
run_policy P100-T4 control pct100 4
run_policy P80-T4 control pct80 4
run_policy P50-T4 control relative 4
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
echo "Analysis exit status: $status"
exit "$status"
