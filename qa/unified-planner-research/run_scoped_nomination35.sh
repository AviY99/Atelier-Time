#!/usr/bin/env bash
set -euo pipefail
R=qa/unified-planner-research
NATIVE=android-native/app/src/main/java/com/ateliertime/domain
STABLE=07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd
WORK=$(mktemp -d);trap 'rm -rf "$WORK"' EXIT
echo "research=$(git rev-parse HEAD) stable=$STABLE"
mkdir -p "$WORK/frozen" "$WORK/normalized"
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
kotlinc -J-Xmx2g "$WORK"/owner/*.kt "${sources[@]}" "$R/VerifyReceiptGraphIndex35.kt" "$R/VerifyResetGraphNativeScopes35.kt" "$R/VerifyLargeKnownReceipt35.kt" -include-runtime -d "$WORK/focused.jar"
java -Xmx768m -Xss8m -cp "$WORK/focused.jar" atelier.research.unified.VerifyReceiptGraphIndex35Kt
java -Xmx768m -Xss8m -cp "$WORK/focused.jar" atelier.research.nativebridge.VerifyResetGraphNativeScopes35Kt
java -Xmx768m -Xss8m -Datelier.research.planning=preserve-prefix -Datelier.research.preserveCompact35=true -cp "$WORK/focused.jar" atelier.research.nativebridge.VerifyResetGraphNativeScopes35Kt
java -Xmx768m -Xss8m -Datelier.research.directProfiles=true -cp "$WORK/focused.jar" atelier.research.nativebridge.VerifyLargeKnownReceipt35Kt
java -Xmx768m -Xss8m -Datelier.research.directProfiles=true -Datelier.research.planning=preserve-prefix -Datelier.research.preserveCompact35=true -cp "$WORK/focused.jar" atelier.research.nativebridge.VerifyLargeKnownReceipt35Kt
