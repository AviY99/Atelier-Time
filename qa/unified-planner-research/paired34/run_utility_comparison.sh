#!/usr/bin/env bash
set -euo pipefail
R=qa/unified-planner-research
P="$R/paired34"
STABLE=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
D169=c2be91e4ef0e39fd2b32e2aeb1c6b94e2305d886
NATIVE=android-native/app/src/main/java/com/ateliertime/domain
EDITOR=android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt
MODE="${1:-pilot}"
WORK="$(mktemp -d)";trap 'rm -rf "$WORK"' EXIT
OUT="$PWD/paired-replay-evidence";mkdir -p "$OUT"
printf 'research=%s\nD168=%s\nD169=%s\nmode=%s\n' "$(git rev-parse HEAD)" "$STABLE" "$D169" "$MODE" | tee "$OUT/source-manifest.txt"
command -v kotlinc;kotlinc -version;java -version
# Expose exact generated input declarations without changing any logic.
sed -e 's/^private fun /internal fun /' -e 's/^private data class /internal data class /' "$P/HistoricalInputs34.kt" > "$WORK/HistoricalInputs34.kt"
for version in D168 D169; do
  sha="$STABLE";[[ "$version" != D169 ]] || sha="$D169"
  dir="$WORK/$version";mkdir -p "$dir"
  git archive "$sha" "$NATIVE" "$EDITOR" | tar -xf - -C "$dir"
  while IFS= read -r -d '' f;do
    rel="${f#"$dir"/}";actual="$(git hash-object "$f")"
    test "$actual" = "$(git rev-parse "$sha:$rel")"
    printf '%s %s %s\n' "$version" "$actual" "$rel" >> "$OUT/source-manifest.txt"
  done < <(find "$dir" -type f -print0)
  mapfile -t native < <(find "$dir/$NATIVE" -name '*.kt' | sort)
  kotlinc -J-Xmx2g -jvm-target 17 -include-runtime -d "$WORK/$version.jar" "${native[@]}" "$dir/$EDITOR" "$WORK/HistoricalInputs34.kt" "$P/NativeReplay34.kt" "$P/TargetedInputs34.kt" "$P/FrozenReplayRoute34.kt"
  java -Xmx768m -cp "$WORK/$version.jar" atelier.research.paired34.HistoricalInputs34Kt "$WORK/$version-input.jsonl"
  test "$(sha256sum "$WORK/$version-input.jsonl" | cut -d' ' -f1)" = 6a7cb670c3e16793075ae543c9e70f579b51f11016dd3d50f3cd433bb1a673d2
  java -Xmx768m -cp "$WORK/$version.jar" atelier.research.paired34.NativeReplay34Kt "$version" "$OUT" "$MODE"
done
mkdir -p "$WORK/frozen" "$WORK/normalized"
# Same exact native sources and owner instrumentation as verified regression.
for file in Models ScheduleEngine Presets RunEndTimePlanner PlanRestRisk RuntimeTimeline ConstraintFuturePlanner FinalPairCompensation SpecialBreakRebalancer MonotonicSessionTimer; do
  git show "$STABLE:$NATIVE/$file.kt" > "$WORK/frozen/$file.kt"
  test "$(git hash-object "$WORK/frozen/$file.kt")" = "$(git rev-parse "$STABLE:$NATIVE/$file.kt")"
done
python3 - "$WORK" <<'PY'
from pathlib import Path
import sys,re
w=Path(sys.argv[1])
for p in (w/'frozen').glob('*.kt'):
    s=p.read_text()
    if p.name=='MonotonicSessionTimer.kt':s=re.sub(r'^    fun ','fun ',s,flags=re.M)
    (w/'normalized'/p.name).write_text(s)
PY
python3 "$R/build_timer_owner31d.py" "$WORK/normalized" "$WORK/owner"
mapfile -t sources < <(find "$R" -maxdepth 1 -name '*.kt' ! -name 'Verify*.kt' -print | sort)
kotlinc -J-Xmx2g -jvm-target 17 "$WORK"/owner/*.kt "${sources[@]}" "$WORK/D168/$EDITOR" "$WORK/HistoricalInputs34.kt" "$P/NativeReplay34.kt" "$P/TargetedInputs34.kt" "$P/UnifiedReplayRoute34.kt" "$P/UtilityComparisonProbe34.kt" -include-runtime -d "$WORK/UNIFIED.jar"
java -Xmx768m -cp "$WORK/UNIFIED.jar" atelier.research.paired34.HistoricalInputs34Kt "$WORK/UNIFIED-input.jsonl"
test "$(sha256sum "$WORK/UNIFIED-input.jsonl" | cut -d' ' -f1)" = 6a7cb670c3e16793075ae543c9e70f579b51f11016dd3d50f3cd433bb1a673d2
# The same compiled unified JVM executes twice; input hash, native owner, rules,
# risk/consent, timeline history and proof logic are identical.
java -Datelier.research.utility=quartic -cp "$WORK/UNIFIED.jar" atelier.research.paired34.UtilityComparisonProbe34Kt quartic | tee "$OUT/quartic-probe.txt"
java -Datelier.research.utility=linear-symmetric -cp "$WORK/UNIFIED.jar" atelier.research.paired34.UtilityComparisonProbe34Kt linear-symmetric | tee "$OUT/linear-probe.txt"
java -Xmx768m -Datelier.research.utility=quartic -cp "$WORK/UNIFIED.jar" atelier.research.paired34.NativeReplay34Kt UNIFIED "$OUT" "$MODE"
mkdir -p "$OUT/linear"
printf 'source=%s\nmodel=linear-symmetric\ninput_sha256=6a7cb670c3e16793075ae543c9e70f579b51f11016dd3d50f3cd433bb1a673d2\n' "$(git rev-parse HEAD)" > "$OUT/linear/source-manifest.txt"
java -Xmx768m -Datelier.research.utility=linear-symmetric -cp "$WORK/UNIFIED.jar" atelier.research.paired34.NativeReplay34Kt UNIFIED "$OUT/linear" "$MODE"
status=0
python3 "$P/analyze_native_replay.py" "$OUT" "$MODE" | tee "$OUT/summary.txt" || status=$?
python3 "$P/compare_native_replay.py" "$OUT" | tee "$OUT/paired-summary.txt"
python3 "$P/compare_utility_variants.py" "$OUT" | tee "$OUT/utility-summary.txt"
exit "$status"
