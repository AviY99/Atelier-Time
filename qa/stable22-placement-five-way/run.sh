#!/usr/bin/env bash
# QA only: extract immutable commit files into scratch, overlay placement policy,
# compile with the phone's local JVM, compare identical 2000 scripts five ways.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
cd "$root"
qa="$(git rev-parse "$1")"
d167=3d488e3bbad9b5d1789f0b5e772c79eb3abc538a
d168=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
prev=4493165746058181a3eb0a284c3237c02a37ca1a
git cat-file -e "$d167^{commit}"
git cat-file -e "$d168^{commit}"
git cat-file -e "$prev^{commit}"
if git diff --name-only "$d168" "$qa" | grep -vE '^qa/(stable22-native-stress|stable22-placement-five-way)/' | grep -q .; then
  echo "STOP: non-QA branch changes"; exit 2
fi
base="/storage/emulated/0/Download"
if [[ ! -d "$base" ]]; then base="$HOME"; fi
out="$base/Atelier-Time-Placement-5Way-$(date +%Y%m%d-%H%M%S)"
mkdir "$out"
scratch="$(mktemp -d "$HOME/atelier-placement-qa.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
exec > >(tee "$out/runner.log") 2>&1
echo "Output: $out"
echo "QA commit: $qa"
printf 'QA=%s\nPREVIOUS_QA=%s\nD167=%s\nD168=%s\n' "$qa" "$prev" "$d167" "$d168" > "$out/source-manifest.txt"
git show "$prev:qa/stable22-native-stress/NativeStress.kt" > "$scratch/NativeStress-original.kt"
for f in prepare.py analyze.py; do
    git show "$qa:qa/stable22-placement-five-way/$f" > "$scratch/$f"
done
python3 -m py_compile "$scratch/prepare.py" "$scratch/analyze.py"
sha256sum "$scratch/NativeStress-original.kt" "$scratch/prepare.py" "$scratch/analyze.py" >> "$out/source-manifest.txt"
java -version 2>&1 | tee -a "$out/source-manifest.txt"
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
lib="$(dirname "$(dirname "$gradle")")/lib"
domain="android-native/app/src/main/java/com/ateliertime/domain"
editor="android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt"
for v in D167 D168 D168-Net D168-Gross D168-Hybrid; do
    if [[ "$v" == D167 ]]; then sha="$d167"; else sha="$d168"; fi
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
    python3 "$scratch/prepare.py" "$src" "$v" "$src/NativeStress.kt"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        printf 'COMPILED %s %s %s\n' "$v" "$(git hash-object "$f")" "$rel" >> "$out/source-manifest.txt"
    done < <(find "$src" -type f -print0)
    mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
    files+=("$src/$editor" "$src/NativeStress.kt")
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
    java -Xmx512m -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$v" "$out" | tee "$out/$v-run.log"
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
echo "Analysis exit status: $status"
exit "$status"
