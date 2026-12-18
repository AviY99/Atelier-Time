"""Report actual executed native outcomes; no ranking or extrapolation."""
import collections,gzip,json,pathlib,sys
root=pathlib.Path(sys.argv[1])
mode=sys.argv[2]
variants=("D168","D169","UNIFIED")
expected=22 if mode=="review" else None if mode=="targeted" else 96 if mode=="pilot" else 1000 if mode.startswith("shard-") else 4000
allruns={}
for v in variants:
    with gzip.open(root/f"{v}-runs.jsonl.gz","rt") as f:
        rows=[json.loads(l) for l in f]
    assert (expected is None or len(rows)==expected) and len({r["script"] for r in rows})==len(rows)
    assert all(r["variant"]==v for r in rows)
    allruns[v]={r["script"]:r for r in rows}
    outcomes=collections.Counter(r["outcome"] for r in rows)
    actions=collections.Counter()
    reasons=collections.Counter()
    violations=collections.Counter()
    faults=[]
    for r in rows:
        actions.update(r["action_counts"]);violations.update(r["violations"])
        if r["reason"]:reasons[r["reason"]]+=1
        if r["fault"]:faults.append({"script":r["script"],"fault":r["fault"]})
    print(v,"runs",len(rows),"outcomes",dict(outcomes),"actions",dict(actions),"violations",dict(violations),"faults",len(faults),"stop_reasons",dict(reasons))
    (root/f"{v}-summary.json").write_text(json.dumps({"outcomes":outcomes,"actions":actions,"violations":violations,"faults":faults,"stop_reasons":reasons},indent=2))
    if faults:print("first_fault",v,faults[0]["script"],faults[0]["fault"][:600].replace("\n"," | "))
ids=set(allruns["D168"])
assert all(set(x)==ids for x in allruns.values())
for i in ids:
    vs=[allruns[v][i] for v in variants]
    assert all(r["input"]==vs[0]["input"] and r["seed"]==vs[0]["seed"] for r in vs)
both_complete=[i for i in ids if all(allruns[v][i]["outcome"]=="FINISHED" for v in variants)]
print(f"native_replay_paired scripts={len(ids)} all_three_finished={len(both_complete)}")
print("Actual native runs under identical input opportunities. A stopped choice or engineering state is not a completed timer or a product blockage.")
faultsum=sum(bool(r["fault"]) for v in variants for r in allruns[v].values())
violationsum=sum(len(r["violations"]) for v in variants for r in allruns[v].values())
print(f"native_replay_report faults={faultsum} invariant_violations={violationsum}")
# Do not suppress artifacts on anomalies; report nonzero after they are saved.
sys.exit(1 if faultsum or violationsum else 0)
