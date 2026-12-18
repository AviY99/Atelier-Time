"""Reconcile full actual replay shards against the independently generated
historical opportunity manifest. Stop states are not timer completions.
Report evidence, not a new ranking or product permission."""
import collections,gzip,json,pathlib,statistics,sys,math
manifest=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);dirs=list(map(pathlib.Path,sys.argv[3:]))
variants=("D168","D169","UNIFIED")
expected={x["id"]:x for x in (json.loads(l) for l in manifest.read_text().splitlines())}
assert len(expected)==4000
allruns={v:{} for v in variants}
checks=0
for path in dirs:
    for v in variants:
        with gzip.open(path/f"{v}-runs.jsonl.gz","rt") as f:
            for line in f:
                r=json.loads(line);i=r["script"]
                assert i not in allruns[v] and i in expected and r["variant"]==v
                x=expected[i]
                assert r["seed"]==x["seed"] and r["profile"]==x["profile"] and r["example"]==x["example"] and r["input"]==x["opportunities"]
                allruns[v][i]=r;checks+=7
for v in variants:assert set(allruns[v])==set(expected)
common_finished=[i for i in expected if all(allruns[v][i]["outcome"]=="FINISHED" for v in variants)]
summary={"scripts_per_variant":4000,"actual_runs":12000,"independent_manifest_checks":checks,"common_finished":len(common_finished),"variants":{}}
proofs=collections.Counter()
proof_checks=0
engineering=[]
def stats(seq):
    return {"n":len(seq),"mean":round(statistics.mean(seq),3),"median":round(statistics.median(seq),3),"min":min(seq),"max":max(seq)} if seq else {"n":0}
for v in variants:
    rs=allruns[v];outcome=collections.Counter(x["outcome"] for x in rs.values());groups=collections.Counter((x["example"],x["profile"],x["outcome"]) for x in rs.values())
    action=collections.Counter();reasons=collections.Counter();faults=[];violations=collections.Counter();accepted_by=collections.Counter()
    for r in rs.values():
        action.update(r["action_counts"]);violations.update(r["violations"])
        if r.get("reason"):reasons[r["reason"]]+=1
        if r.get("fault"):faults.append({"script":r["script"],"fault":r["fault"]})
    for path in dirs:
        with gzip.open(path/f"{v}-events.jsonl.gz","rt") as f:
            for l in f:
                e=json.loads(l)
                if e.get("type")!="action":continue
                if e["status"]=="ACCEPTED":accepted_by[e["input"]["action"]]+=1
                if v!="UNIFIED":continue
                if e["status"]=="ENGINEERING_REVIEW":
                    engineering.append({"script":e["script"],"input":e["input"],"state":e["before"]["status"],"phase":e["before"]["phase"],"target":e["target"],"reason":e["reason"],"physical_remaining_ms":e["before"]["deadline_ms"]-e["physical_ms"]})
                if e["status"]!="PROVEN_BLOCKAGE":continue
                pr=e["options"][0];b=e["before"];t=e["target"];available=b["deadline_ms"]-b["clock_ms"]
                assert pr["available_ms"]==available and pr["lower_bound_ms"]==sum(x["ms"] for x in pr["charges"])
                assert all(x["ms"]>0 for x in pr["charges"]) and b==e["after"]
                proof_checks+=4
                if pr["exact_gap_s"] is None:
                    assert pr["lower_bound_ms"]>available;proof_checks+=1
                    if any(x['rule']=='ALTERNATING_REQUIRED_REST_WORK' for x in pr['charges']):
                        phases=b['phases'];target_index=next(i for i,p in enumerate(phases) if p['id']==t['id']);future=phases[target_index+1:]
                        specials=[p for p in future if p['kind']=='SPECIAL_BREAK'];assert specials
                        preceding=phases[:target_index+1];prior=max((p['ordinal'] or 0 for p in preceding),default=0)
                        slots=specials[-1]['ordinal']-prior if e['input']['action']=='RESUME' else len(specials)
                        assert slots>=len(specials)>0
                        assert next(x['ms'] for x in pr['charges'] if x['rule']=='ALTERNATING_REQUIRED_REST_WORK')==slots*60000
                        assert sum(x['ms'] for x in pr['charges'] if x['rule']=='RESUME_FIXED_SPECIAL_ORDINAL')==(slots-len(specials))*300000
                        proof_checks+=4
                else:
                    ex=e["script"][0];assert t["source"]=="REGULAR" and e["input"]["action"] in ("RESTART","REPEAT","RESUME")
                    original=10800 if ex in "AB" else 5400;summary_s=900 if ex in "AB" else 600
                    cursor=b["cursor_ms"] if e["input"]["action"]=="RESUME" else t["start"]*1000
                    total=original-math.ceil((b["clock_ms"]-cursor)/1000)
                    residue=total-t["start"]-t["duration"]-summary_s
                    assert residue==pr["exact_gap_s"] and 0<residue<pr["next_cycle_s"]==360
                    proof_checks+=3
                proofs[pr["proof"]]+=1
    work=[rs[i]["final"]["observed_work_s"] for i in common_finished if rs[i].get("final") is not None]
    summary["variants"][v]={"outcomes":outcome,"by_example_profile":[{"example":a,"profile":b,"outcome":c,"n":n} for (a,b,c),n in sorted(groups.items())],
        "action_counts":action,"accepted_by_action":accepted_by,"reasons":reasons,"faults":faults,"invariant_violations":violations,"common_completed_observed_pose_seconds":stats(work)}
    print(v,"outcomes",dict(outcome),"accepted",dict(accepted_by),"faults",len(faults),"violations",dict(violations))
summary["hard_blockage_proofs"]=proofs
summary["independent_proof_checks"]=proof_checks
summary["engineering_details"]=engineering
out.mkdir(parents=True,exist_ok=True)
(out/"full-replay-summary.json").write_text(json.dumps(summary,indent=2))
print("paired complete cohort",len(common_finished),"manifest checks",checks,"proof checks",proof_checks,"proofs",dict(proofs),"engineering",len(engineering))
# No stopped plan is counted as a completed timer, and no cohort is imputed.
