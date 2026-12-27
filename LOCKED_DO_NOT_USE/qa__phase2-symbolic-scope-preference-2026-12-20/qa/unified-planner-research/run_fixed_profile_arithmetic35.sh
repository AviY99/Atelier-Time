#!/usr/bin/env bash
set -euo pipefail
R=qa/unified-planner-research
WORK=$(mktemp -d);trap 'rm -rf "$WORK"' EXIT
echo "source=$(git rev-parse HEAD)"
kotlinc -version
kotlinc -J-Xmx1g "$R/ScopedConsent.kt" "$R/ScopedFeasibility.kt" "$R/ExactExposure33.kt" "$R/FixedPrefixFeasibility35.kt" "$R/IndependentAllocation.kt" "$R/PrefixFlow.kt" "$R/UnifiedSearch.kt" "$R/AlternatingDomain.kt" "$R/CleanDomain35.kt" "$R/VerifyFixedProfileArithmetic35.kt" -include-runtime -d "$WORK/fixedprofile.jar"
java -Xmx512m -Datelier.research.fixedSlots35=true -cp "$WORK/fixedprofile.jar" atelier.research.unified.VerifyFixedProfileArithmetic35Kt
