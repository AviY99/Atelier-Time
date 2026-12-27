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
CONFIG="${1:-legacy}"
STRATEGY=optimized
FLAGS=()
if [[ "$CONFIG" == active-* ]]; then
  [[ "$CONFIG" != active-preserve ]] || STRATEGY=preserve-prefix
  FLAGS=(-Datelier.research.replayDecisionResearch35=true -Datelier.research.compactRepeatLast35=true -Datelier.research.cleanDomain=true -Datelier.research.cleanPlacementBatch=true -Datelier.research.cleanMaterialMemo=true -Datelier.research.directProfiles=true -Datelier.research.exactProfileCounts=true -Datelier.research.cleanSlotDP=true -Datelier.research.preserveCompact35=true -Datelier.research.mathFirst35=true -Datelier.research.compactRemainder35=true -Datelier.research.fixedSlots35=true -Datelier.research.materialTopologyRefresh=true -Datelier.research.structuralQuotient=true -Datelier.research.utilityProfileMemo=true)
fi
echo "config=$CONFIG strategy=$STRATEGY flags=${FLAGS[*]}"
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyNativeIdentityIntegration31.kt" -d "$WORK/verify.jar"
java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/verify.jar:$WORK/timer31.jar" atelier.research.nativebridge.VerifyNativeIdentityIntegration31Kt
echo "TRACKED_OWNER_INTEGRATION_OK"
for suite in VerifyFinalMerge31 VerifyIdentityLedger31 VerifyTrackedActions31 VerifyMixedMerge31 VerifyManualGenuine31 VerifyTopology31 VerifyTopologyPreview31 VerifyIdentityPlan31 VerifyIdentityCheckpoint31 VerifyIdentityOwner31; do
  kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/$suite.kt" -d "$WORK/$suite.jar"
  if [ "$suite" = VerifyExactExposure33 ]; then package=atelier.research.unified; else package=atelier.research.nativebridge; fi
  java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/$suite.jar:$WORK/timer31.jar" "$package.${suite}Kt"
done
echo "FINAL_MERGE_AND_LEDGER_GATE_OK"
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyEditorGrid32.kt" -d "$WORK/editor32.jar"
java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/editor32.jar:$WORK/timer31.jar" atelier.research.unified.VerifyEditorGrid32Kt
echo "EDITOR_MINUTE_GRID_GATE_OK"
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyNativeEditor32.kt" -d "$WORK/nativeeditor32.jar"
java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/nativeeditor32.jar:$WORK/timer31.jar" atelier.research.nativebridge.VerifyNativeEditor32Kt
echo "NATIVE_EDITOR_GATE_OK"
kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/VerifyNativeInitialFinish32.kt" -d "$WORK/initialfinish32.jar"
java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/initialfinish32.jar:$WORK/timer31.jar" atelier.research.nativebridge.VerifyNativeInitialFinish32Kt
echo "INITIAL_FINISH_GATE_OK"
# Existing regressions from the exact previously verified Stage30 archive.
git show refs/remotes/origin/qa-research-archives:archives/Atelier-Time-Research-Archives-Stages05-30.zip > "$WORK/archives.zip"
python3 - "$WORK" <<'PY'
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import hashlib,sys
w=Path(sys.argv[1])
outer=(w/'archives.zip').read_bytes()
assert hashlib.sha256(outer).hexdigest()=='56e52efeb34a96e272084d3787d5201e54cb4455fb72a77070f519a35659be61'
with ZipFile(BytesIO(outer)) as z:
    inner=z.read('Atelier-Time-Unified-Planner-Stage30.zip')
assert hashlib.sha256(inner).hexdigest()=='fe1d923b6e91e198e1de9d6aecfd288e288cf55be2e4c712bf5d5d598bb69684'
with ZipFile(BytesIO(inner)) as z:
    for name in ['VerifyTimer26Regression.kt','VerifySpecialClock26Regression.kt','VerifyLifecycle30.kt']:
        (w/name).write_bytes(z.read(name))
PY
for suite in VerifyTimer26Regression VerifySpecialClock26Regression VerifyLifecycle30; do
  kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$WORK/$suite.kt" -d "$WORK/$suite.jar"
  if [[ "$suite" == "VerifyLifecycle30" ]]; then
    mkdir -p "$WORK/lifecycle"
    java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/$suite.jar:$WORK/timer31.jar" "atelier.research.nativebridge.${suite}Kt" "$WORK/lifecycle"
  else
    if [ "$suite" = VerifyExactExposure33 ]; then package=atelier.research.unified; else package=atelier.research.nativebridge; fi
  java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/$suite.jar:$WORK/timer31.jar" "$package.${suite}Kt"
  fi
done
echo "STAGE31_REGRESSION_GATE_OK"






# Run new Stage33 focused research gates on the same compiled exact revision.
for suite in VerifyNativeEditorPrecision33 VerifySpecialDistributionDecision33 VerifyNativeReviewEvidence33 VerifyNativeReviewAuthorization33 VerifyNativeNominalSelection33 VerifyExactExposure33 VerifyReferenceTies33 VerifyNativeCertifiedReference33 VerifyNominalFrontier33 VerifyNextScope33 VerifyStructuralConsent33 VerifyDecisionTree33 VerifyGeneralRatioPolicy33 VerifyExactProfileAuthorization33 VerifyExactConsentProfiles33 VerifyNativeDecisionBridge33 VerifySymmetricWorkEvidence33; do
  kotlinc -J-Xmx1g -classpath "$WORK/timer31.jar" -Xfriend-paths="$WORK/timer31.jar" "$R/$suite.kt" -d "$WORK/$suite.jar"
  if [ "$suite" = VerifyExactExposure33 ]; then package=atelier.research.unified; else package=atelier.research.nativebridge; fi
  java -Datelier.research.fixedFlow=true -Datelier.research.placementBatch=true -Datelier.research.planning="$STRATEGY" "${FLAGS[@]}" -Xmx768m -cp "$WORK/$suite.jar:$WORK/timer31.jar" "$package.${suite}Kt"
done
echo "APPROVED_EFFECTIVE_WORK_INTEGRATION_GATE_OK"
