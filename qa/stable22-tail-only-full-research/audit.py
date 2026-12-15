#!/usr/bin/env python3
"""Independent raw-evidence audit, including the targeted cases that exposed D168.
Does not call TailOnlyRule or use its decisions to determine legality."""
import collections,csv,gzip,json,sys
from pathlib import Path
root=Path(sys.argv[1])
expected={
 "five": ["D167","D168","D168-Net","D168-Gross","D168-Hybrid"],
 "long": ["D168"]+[f"S{s}-T{t}" for s in ("5","10","15","20","25","R") for t in (1,2,4)],
 "short":["D168"]+[f"{s}-T{t}" for s in ("S20","P100","P80","P50") for t in (1,2,4)]
}
def records(p):
    with gzip.open(p,"rt",encoding="utf8") as f:
        for l in f: yield json.loads(l)
def phases_bad(phases,nominal):
    # The configured regular length, NOT the observed/skipped fragment,
    # and the WHOLE planned timeline, NOT just the immediately previous pose.
    last_special=max((i for i,p in enumerate(phases) if p["kind"]=="SPECIAL_BREAK"),default=-1)
    return [p for p in phases[:max(0,last_special)] if
        p["kind"]=="POSE" and p.get("source")=="REGULAR" and p["duration"]<nominal]
def later_full(phases,nominal):
    # Diagnostic only: distinguish the stronger 'contiguous tail' question.
    seen=False
    for p in phases:
        if p["kind"]=="POSE" and p.get("source")=="REGULAR":
            if p["duration"]<nominal:seen=True
            elif seen:return True
    return False
def percentile(values,q):
    if not values:return None
    v=sorted(values);return v[min(len(v)-1,int(q*(len(v)-1)))]
rows=[];details=[];fail=[];primary_keys={};all_ids=set()
for family,versions in expected.items():
    nominal=840 if family=="short" else 1500
    fixtures=("C","D") if family=="short" else ("A","B")
    for v in versions:
        runs=list(records(root/family/(v+"-runs.jsonl.gz")))
        mains=[r for r in runs if r["profile"]!="targeted"]
        keys={(r["example"],r["run"]) for r in mains}
        want={(ex,f"{ex}-{i:04d}") for ex in fixtures for i in range(1000)}
        if len(mains)!=2000 or keys!=want:fail.append(f"{family}/{v}: missing/duplicate primary runs")
        baseline={ (r["example"],r["run"]):(r.get("seed"),r.get("opportunities"),r.get("profile")) for r in mains}
        if v=="D168":primary_keys[family]=baseline
        for r in runs:
            if r.get("violations",0) or r["outcome"]=="harness_fault":
                fail.append(f"{family}/{v}/{r['run']}: harness fault or violation")
        # Store first-failure and aggregate counts, not all event arrays.
        c=collections.Counter();sets=collections.defaultdict(set);delta=[];rapid=[]
        for e in records(root/family/(v+"-events.jsonl.gz")):
            scope="targeted" if e["profile"]=="targeted" else "main"
            k=e["run"];typ=e["type"]
            if typ in ("fault","violation"):
                fail.append(f"{family}/{v}/{k}: {e.get('code',typ)}")
            if typ=="initial":a=e["fixture"]
            elif typ=="action" and e.get("outcome")=="accepted":a=e.get("after")
            else:a=None
            if a and a.get("phases"):
                ps=a["phases"];bad=phases_bad(ps,nominal)
                if bad:
                    c[scope+"_illegal_snapshots"]+=1;sets[scope+"_illegal_runs"].add(k)
                    if len(details)<200:
                        details.append({"family":family,"version":v,"run":k,"physical_ms":e["physical_ms"],
                            "event":typ,"bad":[[p["id"],p["duration"]] for p in bad]})
                if later_full(ps,nominal):sets[scope+"_noncontiguous_tail_runs"].add(k)
            if typ!="action":continue
            c[scope+"_actions"]+=1
            c[scope+"_accepted"]+=int(e.get("outcome")=="accepted")
            c[scope+"_rejected"]+=int(e.get("outcome")=="rejected")
            c[scope+"_declined"]+=int(e.get("outcome")=="declined")
            c[scope+"_warnings"]+=int(e.get("warning") is True)
            tr=e.get("tail_rule") or {}
            for name in ("native_filtered","control_filtered","refused"):
                c[scope+"_"+name]+=tr.get(name,0)
            if tr.get("refused"):
                sets[scope+"_guard_refused_runs"].add(k)
                if len(details)<200:
                    details.append({"family":family,"version":v,"run":k,"physical_ms":e["physical_ms"],
                        "action":e.get("input",{}).get("action"),"outcome":e["outcome"],"guard":tr})
            ctl=e.get("control")
            if ctl and ctl.get("triggered"):
                c[scope+"_triggered"]+=1;c[scope+"_intervened"]+=int(ctl.get("changed",False))
                # Independently check even the unselected scored candidates.
                ps=(e.get("after") or {}).get("phases",[])
                ids={p["id"]:i for i,p in enumerate(ps)}
                cut=next((i for i,p in enumerate(ps) if p.get("source")=="REGULAR" and p["kind"]=="POSE" and p["duration"]<nominal),len(ps))
                for cand in ctl.get("candidates",[]):
                    if cand["id"] not in ids or ids[cand["id"]]>=cut:
                        c[scope+"_illegal_scored_candidates"]+=1
            m=e.get("movement")
            if scope=="main" and m:
                d=abs(m["forecast_delta_ms"])/1000;delta.append(d)
                for t in (300,420,600,672,840,900,1200,1500):
                    if d>=t:sets["delta_ge_"+str(t)].add(k)
            if scope=="targeted" and ("eight-next" in k or "tail-dense-next" in k):
                rapid.append({"run":k,"time_ms":e["physical_ms"],"outcome":e["outcome"],
                    "guard":tr,"illegal":bool(a and phases_bad(a.get("phases",[]),nominal))})
        for scope in ("main","targeted"):
            if c[scope+"_illegal_snapshots"] or c[scope+"_illegal_scored_candidates"]:
                fail.append(f"{family}/{v}: {scope} hard-rule violation")
        # Count only executed distinct scenarios; long comparator is shared.
        if not(family=="long" and v=="D168"):
            all_ids.update((family,v,*k) for k in keys)
        row={"family":family,"version":v,"main":len(mains),
             "main_normal":sum(r["outcome"] in ("normal","running_deadline") for r in mains),
             "main_paused":sum(r["outcome"]=="paused_deadline" for r in mains),
             "main_recoveries":sum(r.get("recoveries",0) for r in mains),
             "main_full_special":sum(r.get("actual_special_s",0)>=(598 if family=="short" else 898) for r in mains),
             "targeted_records":len(runs)-len(mains),
             "targeted_fixture_errors":sum(r["outcome"]=="fixture_error" for r in runs),
             **dict(c),**{k:len(x) for k,x in sets.items()},
             "mean_delta_s":sum(delta)/len(delta) if delta else None,
             "p95_delta_s":percentile(delta,.95),
             "max_delta_s":max(delta,default=None)}
        rows.append(row)
        (root/family/(v+"-tail-audit.json")).write_text(json.dumps({"metrics":row,"rapid":rapid},indent=2))
        print(f"{family}/{v}: primary={len(mains)}, illegal main/targeted={c['main_illegal_snapshots']}/{c['targeted_illegal_snapshots']}, filtered native/control={c['main_native_filtered']}/{c['main_control_filtered']}, refused={c['main_refused']}, >=20min={len(sets['delta_ge_1200'])}",flush=True)
    # Verify all input scripts in this family, even when baseline not first.
    for v in versions:
        current={(r["example"],r["run"]):(r.get("seed"),r.get("opportunities"),r.get("profile"))
                 for r in records(root/family/(v+"-runs.jsonl.gz")) if r["profile"]!="targeted"}
        if current!=primary_keys[family]:fail.append(f"{family}/{v}: paired input mismatch")
if len(all_ids)!=72000:fail.append("unique primary count "+str(len(all_ids)))
fields=sorted(set().union(*(r.keys() for r in rows)))
with (root/"tail-metrics.csv").open("w",newline="",encoding="utf8") as f:
    w=csv.DictWriter(f,fieldnames=fields);w.writeheader();w.writerows(rows)
(root/"tail-audit.json").write_text(json.dumps({"unique_primary_runs":len(all_ids),"rows":rows,"errors":fail,"examples":details},indent=2))
lines=["ATELIER TIME — HARD TAIL RULE, ACTUAL NATIVE KOTLIN","Distinct primary runs: "+str(len(all_ids))+"/72000",
    "Integrity: "+("PASS" if not fail else "FAIL — "+str(len(fail))+" errors"),
    "family/version | main normal/paused | warnings | guard refusals main/targeted | illegal snapshots main/targeted | >=10/20/25 min | full special | recovery"]
for r in rows:
    g=lambda k:r.get(k,0)
    lines.append(f"{r['family']}/{r['version']} | {g('main_normal')}/{g('main_paused')} | {g('main_warnings')} | {g('main_refused')}/{g('targeted_refused')} | {g('main_illegal_snapshots')}/{g('targeted_illegal_snapshots')} | {g('delta_ge_600')}/{g('delta_ge_1200')}/{g('delta_ge_1500')} | {g('main_full_special')} | {g('main_recoveries')}")
lines+=["","See family summary.json for balance, drift and paired comparisons; tail-audit.json for guard diagnostics, targeted fixture errors and failures.",
        "No guard refusal is called successful correction. No production or stable change."]
(root/"tail-summary.txt").write_text("\n".join(lines)+"\n")
print("\n".join(lines))
if fail:sys.exit(4)
