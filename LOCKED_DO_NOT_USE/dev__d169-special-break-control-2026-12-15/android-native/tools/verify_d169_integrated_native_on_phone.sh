#!/usr/bin/env bash
# Replay the actual integrated D169 domain; never patch production source.
# Compare full normalized historical native traces, not just aggregate counts.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
cd "$root"
qa=e5ec06a7a7ecfaf471f96ff85dedc49dc688a0fb
git cat-file -e "$qa^{commit}" || { echo "STOP: fetch pinned short QA branch"; exit 2; }
out="$1"
mkdir -p "$out"
out="$(realpath "$out")"
scratch="$(mktemp -d "$HOME/atelier-d169-integrated.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
domain="android-native/app/src/main/java/com/ateliertime/domain"
editor="android-native/app/src/main/java/com/ateliertime/android/EditorInput.kt"
git show "$qa:qa/stable22-native-stress/NativeStress.kt" > "$scratch/original.kt"
for mode in five control short; do
  if [[ "$mode" == five ]]; then sub=five-way; else sub="$mode"; fi
  git show "$qa:qa/stable22-placement-$sub/prepare.py" > "$scratch/prepare-$mode.py"
done
# Baseline preparation changes ONLY harness, no domain overlays.
# QaPlacementControl is needed for the old harness diagnostics API, but the
# actual D169 domain never calls it. Its system-property threshold is off.
git show "$qa:qa/stable22-placement-short/QaPlacementControl.kt" > "$scratch/QaPlacementControl.kt"
gradle="$HOME/.cg/gradle-dists/gradle-9.6.1/bin/gradle"
lib="$(dirname "$(dirname "$gradle")")/lib"
for v in S20-T4 P80-T4; do
  src="$scratch/$v";mkdir "$src"
  git archive HEAD "$domain" "$editor" | tar -xf - -C "$src"
  cp "$scratch/original.kt" "$src/NativeStress.kt"
  if [[ "$v" == S20-T4 ]]; then
    python3 "$scratch/prepare-control.py" "$src" baseline "$src/NativeStress.kt" "$scratch/prepare-five.py"
  else
    python3 "$scratch/prepare-short.py" "$src" baseline "$src/NativeStress.kt" "$scratch/prepare-five.py" "$scratch/prepare-control.py"
  fi
  # The nearest-only D168 oracle cannot apply to the intentionally stabilized
  # choice. All other harness guards remain. The full normalized event trace
  # below is matched to the previously checked independent candidate oracle.
  python3 - "$src/NativeStress.kt" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1]);s=p.read_text()
a='val intervention=control?.get("changed")==true'
assert s.count(a)==1
p.write_text(s.replace(a,'val intervention=true // D169: full historical trace oracle below'))
PY
  while IFS= read -r -d '' f; do
    rel="$(realpath --relative-to="$src" "$f")"
    [[ "$(git hash-object "$f")" == "$(git rev-parse "HEAD:$rel")" ]] ||
      { echo "STOP: integrated source changed in scratch $rel"; exit 2; }
  done < <(find "$src/$domain" "$src/$editor" -type f -print0)
  mapfile -t files < <(find "$src/$domain" -name '*.kt' -type f | sort)
  files+=("$src/$editor" "$src/NativeStress.kt" "$scratch/QaPlacementControl.kt")
  jar="$scratch/$v.jar"
  echo "D169 actual integrated source: compiling replay $v"
  if command -v kotlinc >/dev/null 2>&1; then
    kotlinc -jvm-target 17 -include-runtime -d "$jar" "${files[@]}" >"$out/$v-compile.log" 2>&1 ||
      { tail -80 "$out/$v-compile.log"; exit 3; }
    cp_path="$jar"
  else
    stdlib="$(find "$lib" -maxdepth 1 -name 'kotlin-stdlib-[0-9]*.jar' -print -quit)"
    [[ -n "$stdlib" ]] || { echo "STOP: Kotlin compiler not available"; exit 3; }
    java -Xmx768m -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
      -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib" -d "$jar" "${files[@]}" \
      >"$out/$v-compile.log" 2>&1 || { tail -80 "$out/$v-compile.log"; exit 3; }
    cp_path="$jar:$stdlib"
  fi
  java -Xmx512m -Datelier.qa.threshold=off -cp "$cp_path" com.ateliertime.domain.NativeStressKt "$v" "$out" | tee "$out/$v-run.log"
done
python3 - "$out" <<'PY'
import gzip,hashlib,json,sys
from pathlib import Path
d=Path(sys.argv[1])
# From checksum-verified archives 20261215-122358 / 20261215-123954.
# Canonical json sorted keys, separators comma/colon, ASCII, LF; remove only
# top-level QA control diagnostics (intentionally absent in production).
expected={
("S20-T4","events"):(53218,"6e68df6aa2cbead2f0360b48bd1e5d84d01207fdb16648a9e93df1b13ef21d1e"),
("S20-T4","runs"):(2069,"02d665fa671698136b6cac472eef90dbf25b14030e07fa54695806dfef39d3ec"),
("S20-T4","fixtures"):(2,"35572d81fe79456cf2a402c3bc7300913db214e9e2ee4ebb6eab5b8a63b4c447"),
("P80-T4","events"):(43450,"7dabe4ec24052a8196084f1cc033569f2a75906060a769e9fc743caf7db078d5"),
("P80-T4","runs"):(2136,"2d59e48cf818598550f22f46f6297fb348aa62515a4361ba24856b2841f3a6a8"),
("P80-T4","fixtures"):(2,"9cddcb4c27a9a3caabbccc1bccf1c9a80da5c2d788b8b8aa3313f145a2f0fc7f"),
}
results=[]
for (v,k),(wanted_n,wanted_hash) in expected.items():
    p=d/(v+"-"+k+".jsonl"+(".gz" if k!="fixtures" else ""))
    h=hashlib.sha256();n=0;faults=0;main=0
    with (gzip.open(p,"rt",encoding="utf8") if k!="fixtures" else p.open(encoding="utf8")) as f:
        for line in f:
            r=json.loads(line);r.pop("control",None)
            h.update((json.dumps(r,sort_keys=True,separators=(",",":"),ensure_ascii=True)+"\n").encode("ascii"));n+=1
            if k=="events" and r.get("type") in ("fault","violation"):faults+=1
            if k=="runs" and r.get("profile")!="targeted":
                main+=1;faults+=int(bool(r.get("fault") or r.get("violations")))
    actual=h.hexdigest()
    ok=(n==wanted_n and actual==wanted_hash and faults==0 and (k!="runs" or main==2000))
    results.append(dict(policy=v,kind=k,expected_records=wanted_n,records=n,main=main,faults=faults,expected_sha256=wanted_hash,sha256=actual,pass_=ok))
    print(v,k,"PASS" if ok else "FAIL",n,actual,"faults",faults)
(d/"integrated-replay.json").write_text(json.dumps(results,indent=2)+"\n")
if not all(r["pass_"] for r in results):raise SystemExit("STOP: integrated D169 differs from approved native evidence.")
print("D169 INTEGRATED NATIVE REPLAY PASS: 4000 main + 205 supplemental records; all 6 trace hashes identical.")
PY
