#!/usr/bin/env bash
# Full paired research, QA ONLY; never check out or modify Android source.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
cd "$root"
qa="$(git rev-parse "$1")"
d167=3d488e3bbad9b5d1789f0b5e772c79eb3abc538a
d168=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
prior=e5ec06a7a7ecfaf471f96ff85dedc49dc688a0fb
qadir=qa/stable22-tail-only-full-research
for ref in "$d167" "$d168" "$prior" "$qa"; do git cat-file -e "$ref^{commit}"; done
if git diff --name-only "$d168" "$qa" | grep -vE '^qa/' | grep -q .; then
  echo "STOP: QA branch contains non-QA changes"; exit 2
fi
base="/storage/emulated/0/Download"
if [[ ! -d "$base" ]]; then base="$HOME"; fi
out="$base/Atelier-Time-Tail-Only-Research-$(date +%Y%m%d-%H%M%S)"
mkdir "$out"
scratch="$(mktemp -d "$HOME/atelier-tail-qa.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
exec > >(tee "$out/runner.log") 2>&1
echo "Output: $out"
printf 'QA=%s\nD167=%s\nD168=%s\nPRIOR_QA=%s\n' "$qa" "$d167" "$d168" "$prior" >"$out/source-manifest.txt"
git show "$prior:qa/stable22-native-stress/NativeStress.kt" >"$scratch/original.kt"
for family in five control short; do
    if [[ "$family" == five ]]; then sub=five-way; else sub="$family"; fi
    for script in prepare analyze; do
        git show "$prior:qa/stable22-placement-$sub/$script.py" >"$scratch/$script-$family.py"
    done
done
git show "$prior:qa/stable22-placement-short/QaPlacementControl.kt" >"$scratch/QaPlacementControl.kt"
for f in prepare.py TailOnlyRule.kt audit.py; do
    git show "$qa:$qadir/$f" >"$scratch/$f"
done
# Preserve the old analyzers; expand only short policy matrix and counts.
python3 - "$scratch/analyze-short.py" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1]);s=p.read_text()
old='versions=["D168","S20-T4","P100-T4","P80-T4","P50-T4"]'
assert s.count(old)==1
s=s.replace(old,'versions=["D168"]+[f"{p}-T{t}" for p in ("S20","P100","P80","P50") for t in (1,2,4)]')
s=s.replace("10000","26000")
p.write_text(s)
PY
python3 -m py_compile "$scratch/"*.py
sha256sum "$scratch/"*.py "$scratch/"*.kt >> "$out/source-manifest.txt"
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
    cp "$scratch/TailOnlyRule.kt" "$src/TailOnlyRule.kt"
    if [[ "$family" != five ]]; then cp "$scratch/QaPlacementControl.kt" "$src/QaPlacementControl.kt"; fi
    python3 "$scratch/prepare.py" "$src" "$family" "$mode" "$src/NativeStress.kt" "$scratch"
    while IFS= read -r -d '' f; do
        rel="$(realpath --relative-to="$src" "$f")"
        printf 'COMPILED %s %s %s\n' "$name" "$(git hash-object "$f")" "$rel" >>"$out/source-manifest.txt"
    done < <(find "$src" -type f -print0)
    local -a files
    mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
    files+=("$src/$editor" "$src/NativeStress.kt" "$src/TailOnlyRule.kt")
    if [[ -f "$src/QaPlacementControl.kt" ]]; then files+=("$src/QaPlacementControl.kt"); fi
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
    local dir="$1" v="$2" jar="$3" threshold="$4" tolerance="$5" cp_path
    cp_path="$(cat "$scratch/$jar-classpath")"
    echo "Running $dir $v ($threshold, $tolerance)"
    java -Xmx512m -Datelier.qa.threshold="$threshold" -Datelier.qa.tolerance="$tolerance" \
      -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$v" "$out/$dir" | tee "$out/$dir/$v-run.log"
    for f in "$v-events.jsonl.gz" "$v-runs.jsonl.gz" "$v-fixtures.jsonl"; do
      [[ -s "$out/$dir/$f" ]] || { echo "STOP: missing $f"; exit 3; }
    done
}
mkdir "$out/five" "$out/long" "$out/short"
for v in D167 D168 D168-Net D168-Gross D168-Hybrid; do
    sha="$d168"; if [[ "$v" == D167 ]]; then sha="$d167"; fi
    compile "$v" "$sha" five "$v"
    run_policy five "$v" "$v" off 0
done
# Same long D168 raw comparator shared across both analyses, not counted twice.
for f in D168-events.jsonl.gz D168-runs.jsonl.gz D168-fixtures.jsonl; do
    cp "$out/five/$f" "$out/long/$f"
done
compile long-control "$d168" long control
for s in 5 10 15 20 25 R; do
    threshold="$s"; if [[ "$s" == R ]]; then threshold=relative; fi
    for t in 1 2 4; do run_policy long "S$s-T$t" long-control "$threshold" "$t"; done
done
compile short-base "$d168" short baseline
run_policy short D168 short-base off 0
compile short-control "$d168" short control
for s in S20 P100 P80 P50; do
    case "$s" in S20) threshold=20;; P100) threshold=pct100;; P80) threshold=pct80;; P50) threshold=relative;; esac
    for t in 1 2 4; do run_policy short "$s-T$t" short-control "$threshold" "$t"; done
done
# Independent hard-rule audit and existing full statistical analyzers.
status=0
python3 "$scratch/audit.py" "$out" || status=4
for d in five long short; do
    python3 "$scratch/analyze-$([ "$d" == long ] && echo control || echo "$d").py" "$out/$d" || status=4
done
printf 'Analysis status: %s\n' "$status" >"$out/result-status.txt"
(
    cd "$out"
    find . -type f ! -name 'runner.log' ! -name 'checksums.sha256' -print0 | sort -z | xargs -0 sha256sum >checksums.sha256
)
archive="$out.tar.gz"
tar -czf "$archive" -C "$(dirname "$out")" "$(basename "$out")"
echo "Evidence: $archive"
echo "Hard-rule audit: $out/tail-summary.txt"
echo "Analysis status: $status"
exit "$status"
