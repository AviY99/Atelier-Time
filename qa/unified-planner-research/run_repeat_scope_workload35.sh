#!/usr/bin/env bash
set -euo pipefail
ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT"
R="$ROOT/qa/unified-planner-research"
STABLE=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
echo "research=$(git rev-parse HEAD)"
echo "stable=$STABLE"
command -v kotlinc
kotlinc -version
java -version
NATIVE=android-native/app/src/main/java/com/ateliertime/domain
mkdir -p "$WORK/frozen" "$WORK/normalized"
for file in Models ScheduleEngine Presets RunEndTimePlanner PlanRestRisk RuntimeTimeline ConstraintFuturePlanner FinalPairCompensation SpecialBreakRebalancer MonotonicSessionTimer; do
  git show "$STABLE:$NATIVE/$file.kt" > "$WORK/frozen/$file.kt"
  test "$(git hash-object "$WORK/frozen/$file.kt")" = "$(git rev-parse "$STABLE:$NATIVE/$file.kt")"
done
# The owner generator expects public members at column zero. Only whitespace
# is normalized before injection; preserve native function bodies.
python3 - "$WORK" <<'PY'
from pathlib import Path
import sys,re
w=Path(sys.argv[1])
for p in (w/'frozen').glob('*.kt'):
    s=p.read_text()
    if p.name=='MonotonicSessionTimer.kt':
        s=re.sub(r'^    fun ', 'fun ', s, flags=re.M)
    (w/'normalized'/p.name).write_text(s)
PY
python3 "$R/build_timer_owner31d.py" "$WORK/normalized" "$WORK/owner"
mapfile -t sources < <(find "$R" -maxdepth 1 -name '*.kt' ! -name 'Verify*.kt' -print | sort)
kotlinc -J-Xmx2g "$WORK"/owner/*.kt "${sources[@]}" -include-runtime -d "$WORK/timer31.jar"
echo "FULL_NATIVE_COMPILE_OK"
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyFixedPrefix35.kt" -d "$WORK/VerifyFixedPrefix35.jar"
java -Xmx512m -cp "$WORK/VerifyFixedPrefix35.jar:$WORK/timer31.jar" atelier.research.unified.VerifyFixedPrefix35Kt
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyCleanDomain35.kt" -d "$WORK/VerifyCleanDomain35.jar"
java -Datelier.research.fixedFlow=true -Xmx768m -cp "$WORK/VerifyCleanDomain35.jar:$WORK/timer31.jar" atelier.research.unified.VerifyCleanDomain35Kt
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyDirectProfiles35.kt" -d "$WORK/VerifyDirectProfiles35.jar"
java -Datelier.research.fixedFlow=true -Xmx768m -cp "$WORK/VerifyDirectProfiles35.jar:$WORK/timer31.jar" atelier.research.unified.VerifyDirectProfiles35Kt
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyExactCounts35.kt" -d "$WORK/VerifyExactCounts35.jar"
java -Datelier.research.fixedFlow=true -Xmx768m -cp "$WORK/VerifyExactCounts35.jar:$WORK/timer31.jar" atelier.research.unified.VerifyExactCounts35Kt
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyCleanSlotDP35.kt" -d "$WORK/VerifyCleanSlotDP35.jar"
java -Datelier.research.fixedFlow=true -Xmx768m -cp "$WORK/VerifyCleanSlotDP35.jar:$WORK/timer31.jar" atelier.research.unified.VerifyCleanSlotDP35Kt
suite=VerifyWorkload35
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/$suite.kt" -d "$WORK/$suite.jar"
/usr/bin/time -v java -Datelier.research.stage35Timing=true -Datelier.research.fixedFlow=true -Datelier.research.placementBatch="${PLACEMENT_BATCH:-true}" -Datelier.research.placementBatchVerify=false -Datelier.research.cleanDomain=true -Datelier.research.cleanDomainVerify=false -Datelier.research.cleanPlacementBatch=true -Datelier.research.cleanPlacementBatchVerify="${CLEAN_BATCH_SHADOW:-false}" -Datelier.research.cleanMaterialMemo=true -Datelier.research.directProfiles=true -Datelier.research.exactProfileCounts=true -Datelier.research.cleanSlotDP=true -Datelier.research.compactRepeatLast35=true -Datelier.research.cleanSlotDPVerify=true -Datelier.research.materialTopologyRefresh=true -Datelier.research.materialTopologyRefreshVerify=true -Datelier.research.structuralQuotient=true -Datelier.research.utilityProfileMemo=true -Datelier.research.structuralQuotientVerify="${STRUCTURAL_SHADOW:-false}" -Datelier.research.workloadEvidence="$ROOT/workload35-evidence" -Xmx768m -cp "$WORK/$suite.jar:$WORK/timer31.jar" atelier.research.nativebridge.${suite}Kt "$1"

