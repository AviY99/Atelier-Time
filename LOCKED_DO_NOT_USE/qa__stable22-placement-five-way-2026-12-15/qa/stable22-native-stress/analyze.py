#!/usr/bin/env python3
"""Descriptive analysis of actual Kotlin output; never generates engine results."""
import csv, gzip, json, math, statistics, sys
from collections import Counter, defaultdict
from pathlib import Path

out=Path(sys.argv[1])
versions=("D167","D168")
def read(name):
    with gzip.open(out/name,"rt",encoding="utf8") as f:
        for line in f:
            yield json.loads(line)
def key(r): return r["example"],r["run"]
def pct(n,d): return 100*n/d if d else None
def q(xs,p):
    if not xs: return None
    a=sorted(xs); x=(len(a)-1)*p; i=int(x)
    return a[i]+(a[min(i+1,len(a)-1)]-a[i])*(x-i)
def dist(xs):
    return {"n":len(xs),"median":q(xs,.5),"p90":q(xs,.90),"p95":q(xs,.95),"max":max(xs,default=None)}
def write_csv(name,rows):
    keys=list(dict.fromkeys(k for r in rows for k in r))
    with (out/name).open("w",encoding="utf8",newline="") as f:
        w=csv.DictWriter(f,fieldnames=keys)
        w.writeheader()
        for r in rows:
            w.writerow({k:json.dumps(v,ensure_ascii=False) if isinstance(v,(dict,list)) else v for k,v in r.items()})
runlist=[]; actions=[]; failures=[]; fixture={}
for v in versions:
    rr=list(read(v+"-runs.jsonl.gz"))
    runlist.extend(rr)
    with (out/(v+"-fixtures.jsonl")).open(encoding="utf8") as f:
        for line in f:
            item=json.loads(line);fixture[(v,item["example"])]=item
    for e in read(v+"-events.jsonl.gz"):
        if e["type"] in ("fault","violation"): failures.append(e)
        if e["type"]!="action": continue
        b=e.get("before") or {}; a=e.get("after") or {}
        m=e.get("movement") or {}; i=e["input"]
        row={k:e.get(k) for k in ("version","example","run","profile","seed","first_policy","sequence","physical_ms")}
        row.update(action=i["action"],origin=i["origin"],planned_ms=i["at_ms"],
            pause_ms=i["pause_ms"],approve=i["approve_warning"],
            before_status=b.get("status"),after_status=a.get("status"),
            before_kind=(b.get("phase") or {}).get("kind"),before_phase=(b.get("phase") or {}).get("id"),
            before_remaining_ms=b.get("remaining_ms"),after_phase=(a.get("phase") or {}).get("id"),
            target_kind=(e.get("target") or {}).get("kind"),target_id=(e.get("target") or {}).get("id"),
            outcome=e["outcome"],warning=e.get("warning"),consent=e.get("consent"),
            error=e.get("error"),fallback=e.get("fallback",False),ending_s=a.get("ending_s"),
            before_special=(b.get("special") or {}).get("id"),after_special=(a.get("special") or {}).get("id"),
            pause_episode_delta_s=((e["pause_episode"]["forecast_delta_ms"]/1000) if e.get("pause_episode") else None))
        row.update(m)
        if m: row["forecast_delta_s"]=m["forecast_delta_ms"]/1000
        actions.append(row)
write_csv("runs.csv",runlist);write_csv("actions.csv",actions)
with (out/"violations-and-faults.jsonl").open("w",encoding="utf8") as f:
    for r in failures: f.write(json.dumps(r,ensure_ascii=False)+"\n")
main=[r for r in runlist if r["profile"]!="targeted"]
indexed={v:{key(r):r for r in main if r["version"]==v} for v in versions}
expected={(e,e+"-"+str(i).zfill(4)) for e in ("A","B") for i in range(1000)}
integrity=[]
for v in versions:
    if len(indexed[v])!=2000 or set(indexed[v])!=expected or len([r for r in main if r["version"]==v])!=2000:
        integrity.append(v+" missing or duplicated main runs")
for k in expected & set(indexed["D167"]) & set(indexed["D168"]):
    a,b=indexed["D167"][k],indexed["D168"][k]
    if any(a.get(x)!=b.get(x) for x in ("opportunities","seed","profile","first_policy")):
        integrity.append("script mismatch "+str(k))
for e in ("A","B"):
    if fixture[("D167",e)]["phases"]!=fixture[("D168",e)]["phases"]:
        integrity.append("initial fixture mismatch "+e)
byrun=defaultdict(list)
for a in actions: byrun[(a["version"],a["example"],a["run"])].append(a)
def run_actions(r):return byrun[(r["version"],r["example"],r["run"])]
def eligible(a):return a.get("coordinate_delta_s") is not None
def normal(r):return r["outcome"] in ("normal","running_deadline")
def group_stats(rs):
    aa=[a for r in rs for a in run_actions(r)]
    moves=[a for a in aa if eligible(a)]
    changed=[a for a in moves if a["slot_changed"]]
    attempts=[a for a in aa if a["outcome"] in ("accepted","rejected","declined")]
    info={"runs":len(rs),"outcomes":dict(Counter(r["outcome"] for r in rs)),
        "runs_with_violations":sum(bool(r.get("violations")) for r in rs),
        "violations":sum(r.get("violations",0) for r in rs),
        "recovery_runs":sum(bool(r.get("recoveries")) for r in rs),
        "recoveries":sum(r.get("recoveries",0) for r in rs),
        "action_outcomes":dict(Counter(a["outcome"] for a in aa)),
        "attempts":len(attempts),"warnings":sum(a.get("warning") is True for a in attempts),
        "consent":dict(Counter(a.get("consent") for a in attempts)),
        "fallback_actions":sum(bool(a.get("fallback")) for a in aa),
        "fallback_runs":sum(any(a.get("fallback") for a in run_actions(r)) for r in rs),
        "eligible_operations":len(moves),"slot_change_operations":len(changed),
        "slot_change_runs":sum(any(a.get("slot_changed") for a in run_actions(r)) for r in rs),
        "slot_change_operation_pct":pct(len(changed),len(moves)),
        "slot_change_run_pct":pct(sum(any(a.get("slot_changed") for a in run_actions(r)) for r in rs),len(rs)),
        "runs_with_no_opportunities":sum(not r.get("opportunities") for r in rs)}
    for metric in ("coordinate_delta_s","target_delta_s","forecast_delta_s"):
        d={"absolute":dist([abs(a[metric]) for a in moves]),
            "changed_slot_only":dist([abs(a[metric]) for a in changed])}
        for sec in (300,600,1200):
            n=sum(abs(a[metric])>=sec for a in moves)
            nr=sum(any(eligible(a) and abs(a[metric])>=sec for a in run_actions(r)) for r in rs)
            n_changed=sum(abs(a[metric])>=sec for a in changed)
            nr_changed=sum(any(eligible(a) and a["slot_changed"] and abs(a[metric])>=sec for a in run_actions(r)) for r in rs)
            d[str(sec)]={"operations":n,"runs":nr,"operation_pct":pct(n,len(moves)),
                "run_pct":pct(nr,len(rs)),"changed_slot_operations":n_changed,"changed_slot_runs":nr_changed}
        info[metric]=d
    improvements=[a["improvement_vs_prior_legal_s"] for a in moves if a.get("improvement_vs_prior_legal_s") is not None]
    info["improvement_vs_prior_legal_s"]=dict(dist(improvements),negative=sum(x<0 for x in improvements))
    info["pause_episode_forecast_abs_s"]=dist([abs(a["pause_episode_delta_s"]) for a in aa if a.get("pause_episode_delta_s") is not None])
    info["fallback_eligible_operations"]=sum(bool(a["fallback"]) for a in moves)
    info["fallback_slot_moves"]=sum(bool(a["fallback"]) for a in changed)
    for metric in ("coordinate_delta_s","forecast_delta_s"):
        info["fallback_"+metric]={str(sec):sum(a["fallback"] and abs(a[metric])>=sec for a in moves) for sec in (300,600,1200)}
    rev=ret=0
    for r in rs:
        mm=[a for a in run_actions(r) if a.get("slot_changed")]
        for a,b in zip(mm,mm[1:]):
            rev+=a["coordinate_delta_s"]*b["coordinate_delta_s"]<0
            ret+=a["before_special"]==b["after_special"]
    info["coordinate_reversals"]=rev;info["slot_returns"]=ret
    return info
def pair_stats(keys):
    stats={}
    for metric in ("coordinate_delta_s","forecast_delta_s","target_delta_s"):
        for sec in (300,600,1200):
            def hit(v,k):
                return any(eligible(a) and abs(a[metric])>=sec for a in run_actions(indexed[v][k]))
            pairs=[(hit("D167",k),hit("D168",k)) for k in keys]
            c=Counter(pairs);n=len(pairs);new=c[(False,True)];removed=c[(True,False)]
            delta=[int(b)-int(a) for a,b in pairs];mean=statistics.mean(delta) if n else 0
            se=statistics.stdev(delta)/math.sqrt(n) if n>1 else 0
            stats[metric+"_"+str(sec)]={"n":n,"both":c[(True,True)],"neither":c[(False,False)],
                "D168_only":new,"D167_only":removed,"D168_minus_D167_pp":mean*100,
                "approx_paired_95pct_interval_pp":[(mean-1.96*se)*100,(mean+1.96*se)*100]}
    return stats
groups={}
for v in versions:
    rr=[r for r in main if r["version"]==v]
    groups[v+"/all"]=group_stats(rr)
    for e in ("A","B"):
        er=[r for r in rr if r["example"]==e]
        groups[v+"/"+e]=group_stats(er)
        for p in ("natural","mixed","intensive"):
            groups[v+"/"+e+"/"+p]=group_stats([r for r in er if r["profile"]==p])
        for f in ("early","30m","60m","90m","120m","middle","late","unrestricted"):
            groups[v+"/"+e+"/first_"+f]=group_stats([r for r in er if r["first_policy"]==f and r.get("opportunities")])
        for cohort,selected in (("completed",[r for r in er if normal(r)]),
                                ("paused_deadline",[r for r in er if r["outcome"]=="paused_deadline"]),
                                ("recovered",[r for r in er if r.get("recoveries")]),
                                ("fallback_runs",[r for r in er if any(a.get("fallback") for a in run_actions(r))])):
            groups[v+"/"+e+"/"+cohort]=group_stats(selected)
keys=sorted(set(indexed["D167"]) & set(indexed["D168"]))
paired={"all":pair_stats(keys),
        "both_completed":pair_stats([k for k in keys if normal(indexed["D167"][k]) and normal(indexed["D168"][k])])}
for e in ("A","B"):
    paired[e]=pair_stats([k for k in keys if k[0]==e])
    for p in ("natural","mixed","intensive"):
        paired[e+"/"+p]=pair_stats([k for k in keys if k[0]==e and indexed["D167"][k]["profile"]==p])
by_action={}
for v in versions:
    for e in ("A","B"):
        for action in ("NEXT","RESTART","REPEAT","PAUSE","RESUME"):
            aa=[a for a in actions if a["version"]==v and a["example"]==e and a["profile"]!="targeted" and a["action"]==action]
            mm=[a for a in aa if eligible(a)]
            by_action[v+"/"+e+"/"+action]={"attempt_outcomes":dict(Counter(a["outcome"] for a in aa)),
                "warnings":sum(a.get("warning") is True for a in aa),"eligible":len(mm),
                "slot_moves":sum(a["slot_changed"] for a in mm),
                "coordinate_abs_s":dist([abs(a["coordinate_delta_s"]) for a in mm]),
                "forecast_abs_s":dist([abs(a["forecast_delta_s"]) for a in mm]),
                "coordinate_thresholds":{str(s):sum(abs(a["coordinate_delta_s"])>=s for a in mm) for s in (300,600,1200)},
                "forecast_thresholds":{str(s):sum(abs(a["forecast_delta_s"])>=s for a in mm) for s in (300,600,1200)}}
# Observe subsequent actions after a fallback, distinct from the triggering action.
later={}
for v in versions:
    aa=[]
    for r in main:
        if r["version"]!=v: continue
        had=False
        for a in run_actions(r):
            if had and eligible(a) and not a.get("fallback"): aa.append(a)
            if a.get("fallback"): had=True
    later[v]={"eligible":len(aa),"slot_moves":sum(a["slot_changed"] for a in aa),
        "coordinate_600":sum(abs(a["coordinate_delta_s"])>=600 for a in aa),
        "coordinate_1200":sum(abs(a["coordinate_delta_s"])>=1200 for a in aa),
        "forecast_600":sum(abs(a["forecast_delta_s"])>=600 for a in aa)}
targeted=[r for r in runlist if r["profile"]=="targeted"]
targets=[]
for r in targeted:
    aa=run_actions(r)
    targets.append({"version":r["version"],"example":r["example"],"run":r["run"],
        "outcome":r["outcome"],"violations":r.get("violations"),"fault":r.get("fault"),
        "actions":[{k:a.get(k) for k in ("action","physical_ms","outcome","warning","fallback","ending_s","error",
            "before_special","after_special","coordinate_delta_s","forecast_delta_s")} for a in aa]})
def credit(v,approve):
    name="B-target-credit-1492-"+str(approve).lower()
    aa=byrun.get((v,"B",name),[])
    return next((a for a in aa if a["action"]=="NEXT"),{})
c167=credit("D167",True);c168=credit("D168",True);d167=credit("D167",False);d168=credit("D168",False)
regression={"D167_approved":c167,"D168_approved":c168,"D167_declined":d167,"D168_declined":d168,
    "passed":c167.get("ending_s",[])[-2:]==[1646,1646] and c167.get("warning") is True and
        c168.get("ending_s")==[997,997,998] and c168.get("fallback") is True and c168.get("warning") is False and
        d167.get("outcome")=="declined" and d168.get("outcome")=="accepted"}
worst={}
for v in versions:
    for metric in ("coordinate_delta_s","forecast_delta_s"):
        aa=[a for a in actions if a["version"]==v and a["profile"]!="targeted" and eligible(a)]
        worst[v+"/"+metric]=sorted(aa,key=lambda a:abs(a[metric]),reverse=True)[:20]
summary={"scope":"Actual Kotlin engine records; synthetic script weighting, not measured user prevalence.",
    "integrity_errors":integrity,"main_runs":len(main),"targeted_runs":len(targeted),
    "groups":groups,"paired":paired,"by_action":by_action,"after_prior_fallback":later,
    "targeted":targets,"credit_regression":regression,"worst_cases":worst,
    "violations":dict(Counter((e.get("code") or "harness_fault") for e in failures)),
    "notes":["One-special nearest-slot oracle only for Next/Restart/Repeat; ties by nearest distance, not independently proven source tie-break.",
        "Before a paused action forecast assumes immediate continuation; full pause episode shift is separate.",
        "Eight Next case uses approximate timings, not the unavailable exact private report.",
        "D168 fallback classified by new cycle, retained final pair IDs, and equal short three-way durations; not ordinary full-length cycle.",
        "Legal rejection, not applicable, paused deadline and harness faults have separate denominators."]}
(out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding="utf8")
lines=["ATELIER TIME — NATIVE KOTLIN STRESS", "Main runs: "+str(len(main))+"; supplemental: "+str(len(targeted)),
       "Integrity: "+("PASS" if not integrity else "FAIL "+str(integrity)),
       "D167 1492s / D168 fallback regression: "+str(regression["passed"]),
       "Synthetic sample — not real-world action prevalence.","",
       "Version / fixture / profile | Runs | Normal / Paused deadline / Fault | Warnings | Fallback runs | Slot-move runs | coordinate >=10m / >=20m runs | forecast >=10m / >=20m runs"]
for v in versions:
    for scope in ("all","A","A/natural","A/mixed","A/intensive","B","B/natural","B/mixed","B/intensive"):
        g=groups[v+"/"+scope];o=g["outcomes"];c=g["coordinate_delta_s"];f=g["forecast_delta_s"]
        lines.append(f'{v}/{scope} | {g["runs"]} | {o.get("normal",0)+o.get("running_deadline",0)}/{o.get("paused_deadline",0)}/{o.get("harness_fault",0)} | {g["warnings"]} | {g["fallback_runs"]} | {g["slot_change_runs"]} | {c["600"]["runs"]}/{c["1200"]["runs"]} | {f["600"]["runs"]}/{f["1200"]["runs"]}')
lines.append("")
for v in versions:
    g=groups[v+"/all"]
    lines.append(v+" outcomes="+str(g["outcomes"])+"; action outcomes="+str(g["action_outcomes"])+"; recovered="+str(g["recoveries"]))
    lines.append(" eligible="+str(g["eligible_operations"])+"; coordinate distribution seconds="+str(g["coordinate_delta_s"]["absolute"])+"; forecast distribution seconds="+str(g["forecast_delta_s"]["absolute"]))
    lines.append(" same-action fallback >=10/20m coordinate="+str(g["fallback_coordinate_delta_s"])+"; forecast="+str(g["fallback_forecast_delta_s"]))
    lines.append(" slot returns="+str(g["slot_returns"])+"; coordinate reversals="+str(g["coordinate_reversals"]))
for cohort,p in paired.items():
    if cohort not in ("all","A","B","both_completed"): continue
    lines.append("Paired "+cohort+" coordinate >=10m: "+str(p["coordinate_delta_s_600"]))
    lines.append("Paired "+cohort+" forecast >=10m: "+str(p["forecast_delta_s_600"]))
lines+=["","Violation/fault counts: "+str(summary["violations"]),
    "Targeted outcomes: "+str(dict(Counter(r["outcome"] for r in targeted))),
    "Inspect summary.json, violations-and-faults.jsonl, worst cases and exact event traces before drawing a recommendation.",
    "No changes to production source or release authorized."]
(out/"summary.txt").write_text("\n".join(lines)+"\n",encoding="utf8")
print("\n".join(lines))
if integrity or len(main)!=4000:sys.exit(4)
