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
python3 "$R/build_exact_d142_33.py" "$WORK/frozen/ScheduleEngine.kt" "$WORK/ExactD142Template33.kt"
cmp "$WORK/ExactD142Template33.kt" "$R/ExactD142Template33.kt"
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
for test in VerifyEditorGrid32 VerifyNativeEditor32 VerifyNativeInitialFinish32 VerifyNativeEditorPrecision33; do
  kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/$test.kt" -d "$WORK/$test.jar"
  package=atelier.research.nativebridge
  if [ "$test" = VerifyEditorGrid32 ]; then package=atelier.research.unified; fi
  java -Xmx768m -cp "$WORK/$test.jar:$WORK/timer31.jar" "$package.${test}Kt"
done
echo "EDITOR_PRECISION_RESEARCH_GATE_OK"
