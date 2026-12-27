#!/usr/bin/env bash
set -euo pipefail
R=qa/unified-planner-research/paired34
W="$(mktemp -d)"
trap 'rm -rf "$W"' EXIT
echo "research=$(git rev-parse HEAD)"
git show 4493165746058181a3eb0a284c3237c02a37ca1a:qa/stable22-native-stress/NativeStress.kt > "$W/original.kt"
git show e5ec06a7a7ecfaf471f96ff85dedc49dc688a0fb:qa/stable22-placement-short/prepare.py > "$W/short.py"
python3 "$R/generate_paired_inputs.py" "$W/original.kt" "$W/short.py" "$W/HistoricalInputs34.kt"
cmp "$W/HistoricalInputs34.kt" "$R/HistoricalInputs34.kt"
kotlinc -jvm-target 17 -include-runtime -d "$W/inputs.jar" "$W/HistoricalInputs34.kt"
mkdir -p paired-input-evidence
java -Xmx512m -jar "$W/inputs.jar" paired-input-evidence/historical-inputs.jsonl
python3 "$R/verify_inputs.py" paired-input-evidence/historical-inputs.jsonl | tee paired-input-evidence/summary.txt
gzip -n -9 paired-input-evidence/historical-inputs.jsonl
sha256sum paired-input-evidence/* 
