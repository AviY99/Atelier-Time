#!/usr/bin/env bash
set -euo pipefail
R=qa/unified-planner-research
P="$R/paired34"
STABLE=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
NATIVE=android-native/app/src/main/java/com/ateliertime/domain
EDITOR=android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt
MODE="${1:-pilot}"
WORK="$(mktemp -d)";trap 'rm -rf "$WORK"' EXIT
OUT="$PWD/preference-replay-evidence";mkdir -p "$OUT/optimized" "$OUT/preserve"
printf 'research=%s\nD168=%s\nmode=%s\n' "$(git rev-parse HEAD)" "$STABLE" "$MODE" | tee "$OUT/source-manifest.txt"
command -v kotlinc;kotlinc -version;java -version
sed -e 's/^private fun /internal fun /' -e 's/^private data class /internal data class /' "$P/HistoricalInputs34.kt" > "$WORK/HistoricalInputs34.kt"
mkdir -p "$WORK/D168/$(dirname "$EDITOR")"
git show "$STABLE:$EDITOR" > "$WORK/D168/$EDITOR"
test "$(git hash-object "$WORK/D168/$EDITOR")" = "$(git rev-parse "$STABLE:$EDITOR")"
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
kotlinc -J-Xmx2g -jvm-target 17 "$WORK"/owner/*.kt "${sources[@]}" "$WORK/D168/$EDITOR" "$WORK/HistoricalInputs34.kt" "$P/NativeReplay34.kt" "$P/TargetedInputs34.kt" "$P/UnifiedReplayRoute34.kt" "$P/PlanningPreferenceProbe34.kt" "$R/VerifyReceiptScopeDP35.kt" -include-runtime -d "$WORK/UNIFIED.jar"
java -Xmx512m -cp "$WORK/UNIFIED.jar" atelier.research.unified.VerifyReceiptScopeDP35Kt
java -Xmx768m -cp "$WORK/UNIFIED.jar" atelier.research.paired34.HistoricalInputs34Kt "$WORK/UNIFIED-input.jsonl"
test "$(sha256sum "$WORK/UNIFIED-input.jsonl" | cut -d' ' -f1)" = 6a7cb670c3e16793075ae543c9e70f579b51f11016dd3d50f3cd433bb1a673d2
# The same compiled unified JVM executes twice; input hash, native owner, rules,
# risk/consent, timeline history and proof logic are identical.

for m in optimized preserve-prefix; do
 java -Datelier.research.utility=quartic -Datelier.research.planning="$m" -cp "$WORK/UNIFIED.jar" atelier.research.paired34.PlanningPreferenceProbe34Kt "$m" | tee "$OUT/$m-probe.txt"
 dest="$OUT/optimized";[[ "$m" != preserve-prefix ]] || dest="$OUT/preserve"
 printf 'model=quartic strategy=%s\ninput_sha256=6a7cb670c3e16793075ae543c9e70f579b51f11016dd3d50f3cd433bb1a673d2\n' "$m" > "$dest/source-manifest.txt"
 java -Xmx768m -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.utility=quartic -Datelier.research.planning="$m" -Datelier.research.replayDecisionResearch35=true -Datelier.research.compactRepeatLast35=true -Datelier.research.cleanDomain=true -Datelier.research.cleanPlacementBatch=true -Datelier.research.cleanMaterialMemo=true -Datelier.research.directProfiles=true -Datelier.research.exactProfileCounts=true -Datelier.research.cleanSlotDP=true -Datelier.research.preserveCompact35=true -Datelier.research.mathFirst35=true -Datelier.research.compactRemainder35=true -Datelier.research.fixedSlots35=true -Datelier.research.materialTopologyRefresh=true -Datelier.research.structuralQuotient=true -Datelier.research.utilityProfileMemo=true -cp "$WORK/UNIFIED.jar" atelier.research.paired34.NativeReplay34Kt UNIFIED "$dest" "$MODE"
done
python3 "$P/verify_active_replay35.py" "$OUT" | tee "$OUT/active-replay-summary.log"

