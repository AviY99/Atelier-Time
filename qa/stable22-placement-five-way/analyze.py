#!/usr/bin/env python3
"""Five-way comparative analysis of actual native Kotlin runs, not a simulator."""
import sys, json, gzip, csv, math, statistics
from pathlib import Path
from collections import Counter, defaultdict
out=Path(sys.argv[1])
versions=("D167","D168","D168-Net","D168-Gross","D168-Hybrid")
def read(v,kind):
    with gzip.open(out/(v+"-"+kind+".jsonl.gz"),"rt",encoding="utf8") as f:
        for line in f: yield json.loads(line)
def quant(a,p):
    if not a:return None
    s=sorted(a); x=(len(s)-1)*p;i=int(x)
    return s[i]+(s[min(i+1,len(s)-1)]-s[i])*(x-i)
def dist(a):
    return dict(n=len(a),mean=statistics.mean(a) if a else None,median=quant(a,.5),p90=quant(a,.9),p95=quant(a,.95),max=max(a,default=None))
def csvout(name,rows):
    if not rows:return
    fields=list(dict.fromkeys(k for row in rows for k in row))
    with (out/name).open("w",encoding="utf8",newline="") as f:
        w=csv.DictWriter(f,fieldnames=fields);w.writeheader()
        for row in rows:w.writerow({k:json.dumps(v,ensure_ascii=False) if isinstance(v,(list,dict)) else v for k,v in row.items()})
def key(r):return r["example"],r["run"]
def normal(r):return r["outcome"] in ("normal","running_deadline")
runs={};fixtures={};acts=defaultdict(list);entry=defaultdict(list);fail=[];actions=[]
integrity=[]
for v in versions:
    runs[v]=list(read(v,"runs"))
    with (out/(v+"-fixtures.jsonl")).open(encoding="utf8") as f:
        fixtures[v]={r["example"]:r for r in map(json.loads,f)}
    for e in read(v,"events"):
        k=(v,*key(e))
        typ=e["type"]
        if typ in ("fault","violation"):fail.append(e)
        if typ=="special_entry":entry[k].append(e)
        if typ!="action":continue
        b=e.get("before") or {};a=e.get("after") or {}
        m=e.get("movement") or {};inp=e["input"]
        row={f:e.get(f) for f in ("version","example","run","profile","seed","first_policy","physical_ms","sequence")}
        row.update(action=inp["action"],origin=inp["origin"],outcome=e["outcome"],warning=e.get("warning"),
            consent=e.get("consent"),fallback=e.get("fallback",False),error=e.get("error"),
            before_status=b.get("status"),after_status=a.get("status"),
            before_kind=(b.get("phase") or {}).get("kind"),target_kind=(e.get("target") or {}).get("kind"),
            before_special=(b.get("special") or {}).get("id"),after_special=(a.get("special") or {}).get("id"),
            after_ending=a.get("ending_s"),pause_episode_delta_s=(e.get("pause_episode") or {}).get("forecast_delta_ms"))
        if row["pause_episode_delta_s"] is not None:row["pause_episode_delta_s"]/=1000
        row.update(m)
        if m:row["forecast_delta_s"]=m["forecast_delta_ms"]/1000
        for label,c in (("before",b),("after",a)):
            s=c.get("special")
            if s and s["total_work_s"]>0:
                row[label+"_net_error_pct"]=abs(s["coordinate_s"]/s["total_work_s"]-.5)*100
                row[label+"_gross_error_pct"]=abs((s["forecast_ms"]+450000)/9900000-.5)*100
                row[label+"_hybrid_error_pct"]=(row[label+"_net_error_pct"]+row[label+"_gross_error_pct"])/2
        acts[k].append(row);actions.append(row)
main={v:{key(r):r for r in runs[v] if r["profile"]!="targeted"} for v in versions}
expected={(e,e+"-"+str(i).zfill(4)) for e in ("A","B") for i in range(1000)}
for v in versions:
    actual=[r for r in runs[v] if r["profile"]!="targeted"]
    if len(actual)!=2000 or set(main[v])!=expected:integrity.append(v+": missing or duplicate main records")
    for k in expected & set(main[v]) & set(main["D168"]):
        if any(main[v][k].get(f)!=main["D168"][k].get(f) for f in ("opportunities","seed","profile","first_policy")):
            integrity.append(v+": input mismatch "+str(k))
# Baseline schedules must remain unchanged; variants may legitimately differ.
for ex in ("A","B"):
    if fixtures["D167"][ex]["phases"]!=fixtures["D168"][ex]["phases"]:
        integrity.append("baseline fixture mismatch "+ex)
rows=[]
for v in versions:
    for r in runs[v]:
        k=(v,*key(r));ee=entry[k];aa=acts[k];one=r.get("specials")==1
        rr=dict(r);rr["special_entries"]=len(ee)
        rr["slot_moves"]=sum(bool(a.get("slot_changed")) for a in aa)
        rr["warnings"]=sum(a.get("warning") is True for a in aa)
        rr["fallback_actions"]=sum(bool(a.get("fallback")) for a in aa)
        mm=[a for a in aa if a.get("forecast_delta_s") is not None]
        for metric in ("forecast_delta_s","coordinate_delta_s","target_delta_s"):
            rr["max_abs_"+metric]=max((abs(a[metric]) for a in mm),default=0)
        changed=[a for a in mm if a["slot_changed"]]
        rr["max_changed_slot_forecast_s"]=max((abs(a["forecast_delta_s"]) for a in changed),default=0)
        rr["slot_returns"]=sum(a["before_special"]==b["after_special"] for a,b in zip(changed,changed[1:]))
        rr["coordinate_reversals"]=sum(a["coordinate_delta_s"]*b["coordinate_delta_s"]<0 for a,b in zip(changed,changed[1:]))
        if one and len(ee)==1:
            e=ee[0];rr["special_start_ms"]=e["start_ms"];rr["work_before_special_s"]=e["observed_work_s"]
            rr["gross_entry_error_pct"]=abs((e["start_ms"]+e["planned_duration_s"]*500)/9900000-.5)*100
            if e["planned_total_work_s"]>0:
                rr["net_entry_forecast_error_pct"]=abs(e["observed_work_s"]/e["planned_total_work_s"]-.5)*100
                rr["hybrid_entry_forecast_error_pct"]=(rr["gross_entry_error_pct"]+rr["net_entry_forecast_error_pct"])/2
            if r.get("actual_work_s",0)>0:
                rr["net_realized_error_pct"]=abs(e["observed_work_s"]/r["actual_work_s"]-.5)*100
                rr["hybrid_realized_error_pct"]=(rr["gross_entry_error_pct"]+rr["net_realized_error_pct"])/2
        rows.append(rr)
csvout("runs.csv",rows);csvout("actions.csv",actions)
with (out/"violations-and-faults.jsonl").open("w",encoding="utf8") as f:
    for e in fail:f.write(json.dumps(e,ensure_ascii=False)+"\n")
mainrows=[r for r in rows if r["profile"]!="targeted"]
mainindex={v:{key(r):r for r in mainrows if r["version"]==v} for v in versions}
def stats(rs):
    aa=[a for r in rs for a in acts[(r["version"],*key(r))]]
    mm=[a for a in aa if a.get("forecast_delta_s") is not None]
    changed=[a for a in mm if a["slot_changed"]]
    result=dict(runs=len(rs),outcomes=dict(Counter(r["outcome"] for r in rs)),
        violations=sum(r.get("violations",0) for r in rs),recovery_runs=sum(bool(r.get("recoveries")) for r in rs),
        recovery_events=sum(r.get("recoveries",0) for r in rs),action_outcomes=dict(Counter(a["outcome"] for a in aa)),
        warnings=sum(r["warnings"] for r in rs),next_warnings=sum(a.get("warning") is True and a["action"]=="NEXT" for a in aa),
        fallback_runs=sum(r["fallback_actions"]>0 for r in rs),fallback_actions=sum(r["fallback_actions"] for r in rs),
        eligible_actions=len(mm),slot_move_actions=len(changed),slot_move_runs=sum(r["slot_moves"]>0 for r in rs),
        slot_returns=sum(r["slot_returns"] for r in rs),coordinate_reversals=sum(r["coordinate_reversals"] for r in rs),
        entered_one_special=sum(r["special_entries"]==1 for r in rs),
        full_special_runs=sum(r.get("actual_special_s",0)>=898 for r in rs))
    for metric in ("forecast_delta_s","coordinate_delta_s","target_delta_s"):
        result[metric]={"absolute":dist([abs(a[metric]) for a in mm]),"changed_slot_only":dist([abs(a[metric]) for a in changed])}
        for t in (300,600,1200):
            result[metric][str(t)]=dict(actions=sum(abs(a[metric])>=t for a in mm),
                runs=sum(r["max_abs_"+metric]>=t for r in rs),
                changed_slot_actions=sum(abs(a[metric])>=t for a in changed),
                changed_slot_runs=sum(any(abs(a[metric])>=t and a["slot_changed"] for a in acts[(r["version"],*key(r))] if a.get(metric) is not None) for r in rs))
    for metric in ("gross_entry_error_pct","net_entry_forecast_error_pct","hybrid_entry_forecast_error_pct","net_realized_error_pct","hybrid_realized_error_pct"):
        result[metric]=dist([r[metric] for r in rs if metric in r])
    for metric in ("after_gross_error_pct","after_net_error_pct","after_hybrid_error_pct"):
        rec=[a[metric] for a in aa if metric in a and a["outcome"]=="accepted" and a["action"] in ("NEXT","RESTART","REPEAT")]
        result[metric]=dist(rec)
    return result
groups={}
for v in versions:
    r=[x for x in mainrows if x["version"]==v]
    groups[v+"/all"]=stats(r)
    groups[v+"/completed"]=stats([x for x in r if normal(x)])
    groups[v+"/completed_full_special"]=stats([x for x in r if normal(x) and x.get("actual_special_s",0)>=898])
    for ex in ("A","B"):
        er=[x for x in r if x["example"]==ex]
        groups[v+"/"+ex]=stats(er)
        for p in ("natural","mixed","intensive"):
            groups[v+"/"+ex+"/"+p]=stats([x for x in er if x["profile"]==p])
        for f in ("early","30m","60m","90m","120m","middle","late","unrestricted"):
            groups[v+"/"+ex+"/first_"+f]=stats([x for x in er if x["first_policy"]==f and x.get("opportunities")])
        groups[v+"/"+ex+"/completed"]=stats([x for x in er if normal(x)])
        groups[v+"/"+ex+"/completed_full_special"]=stats([x for x in er if normal(x) and x.get("actual_special_s",0)>=898])
        groups[v+"/"+ex+"/paused_deadline"]=stats([x for x in er if x["outcome"]=="paused_deadline"])
        groups[v+"/"+ex+"/recovered"]=stats([x for x in er if x.get("recoveries")])
        groups[v+"/"+ex+"/fallback"]=stats([x for x in er if x["fallback_actions"]])
def paired_metric(v,keys,metric,threshold=None):
    a=[];b=[]
    for k in keys:
        x=mainindex["D168"][k].get(metric);y=mainindex[v][k].get(metric)
        if x is None or y is None:continue
        a.append(int(x>=threshold) if threshold is not None else x)
        b.append(int(y>=threshold) if threshold is not None else y)
    d=[y-x for x,y in zip(a,b)]
    n=len(d);mean=statistics.mean(d) if n else None
    se=statistics.stdev(d)/math.sqrt(n) if n>1 else 0
    result=dict(n=n,base_mean=statistics.mean(a) if n else None,variant_mean=statistics.mean(b) if n else None,
        difference=mean,approx_paired_95pct_interval=[mean-1.96*se,mean+1.96*se] if n else None)
    if threshold is not None:
        result.update(base_only=sum(x==1 and y==0 for x,y in zip(a,b)),variant_only=sum(x==0 and y==1 for x,y in zip(a,b)),
            both=sum(x==1 and y==1 for x,y in zip(a,b)))
    return result
paired={}
for v in versions:
    if v=="D168":continue
    keys=sorted(set(mainindex[v])&set(mainindex["D168"]))
    for cohort,kk in (("all",keys),("both_completed",[k for k in keys if normal(mainindex[v][k]) and normal(mainindex["D168"][k])]),
                      ("both_completed_full_special",[k for k in keys if normal(mainindex[v][k]) and normal(mainindex["D168"][k]) and mainindex[v][k].get("actual_special_s",0)>=898 and mainindex["D168"][k].get("actual_special_s",0)>=898]),
                      ("A",[k for k in keys if k[0]=="A"]),("B",[k for k in keys if k[0]=="B"])):
        data={}
        for metric in ("max_abs_forecast_delta_s","max_abs_coordinate_delta_s","max_changed_slot_forecast_s","slot_moves"):
            for t in ((1,) if metric=="slot_moves" else (300,600,1200)):
                data[metric+"_"+str(t)]=paired_metric(v,kk,metric,t)
        for metric in ("gross_entry_error_pct","net_entry_forecast_error_pct","hybrid_entry_forecast_error_pct","net_realized_error_pct","hybrid_realized_error_pct"):
            data[metric]=paired_metric(v,kk,metric)
        paired[v+"/"+cohort]=data
# Baselines must retain their original input/output behavior. Net-only Editor on A/B should match D168
# when initial schedules match. This is a check, not an assumption.
net_equivalence={}
for ex in ("A","B"):
    equal=fixtures["D168"][ex]["phases"]==fixtures["D168-Net"][ex]["phases"]
    rr=[k for k in expected if k[0]==ex and k in mainindex["D168"] and k in mainindex["D168-Net"]]
    mismatches=0
    for k in rr:
        def normalized(v):
            return [{x:y for x,y in a.items() if x!="version"} for a in acts[(v,*k)]]
        if normalized("D168")!=normalized("D168-Net"):mismatches+=1
    net_equivalence[ex]={"same_fixture":equal,"different_action_trace_runs":mismatches,"compared_runs":len(rr)}
    if equal and mismatches:integrity.append("Net variant action divergence despite same fixture "+ex)
fixture_summary={}
for v in versions:
    fixture_summary[v]={}
    for ex,f in fixtures[v].items():
        p=f["phases"];s=next(x for x in p if x["kind"]=="SPECIAL_BREAK")
        work=sum(x["duration"] for x in p if x["kind"]=="POSE")
        before=sum(x["duration"] for x in p if x["kind"]=="POSE" and x["end"]<=s["start"])
        fixture_summary[v][ex]=dict(id=s["id"],start_s=s["start"],center_s=s["start"]+s["duration"]/2,
            net_before_s=before,net_total_s=work,gross_error_pct=abs((s["start"]+s["duration"]/2)/9900-.5)*100,
            net_error_pct=abs(before/work-.5)*100)
by_action={}
for v in versions:
    for ex in ("A","B"):
        for action in ("NEXT","RESTART","REPEAT","PAUSE","RESUME"):
            aa=[a for a in actions if a["version"]==v and a["example"]==ex and a["action"]==action and a["profile"]!="targeted"]
            mm=[a for a in aa if a.get("forecast_delta_s") is not None]
            by_action[v+"/"+ex+"/"+action]=dict(attempt_outcomes=dict(Counter(a["outcome"] for a in aa)),
                warnings=sum(a.get("warning") is True for a in aa),eligible=len(mm),
                slot_moves=sum(bool(a.get("slot_changed")) for a in mm),forecast_abs_s=dist([abs(a["forecast_delta_s"]) for a in mm]),
                forecast_thresholds={str(t):sum(abs(a["forecast_delta_s"])>=t for a in mm) for t in (300,600,1200)})
worst={}
for v in versions:
    mm=[a for a in actions if a["version"]==v and a["profile"]!="targeted" and a.get("forecast_delta_s") is not None]
    worst[v]=sorted(mm,key=lambda a:abs(a["forecast_delta_s"]),reverse=True)[:20]
targeted=[r for r in rows if r["profile"]=="targeted"]
regression={}
for v in versions:
    def first(ack):
        return next((a for a in acts[(v,"B","B-target-credit-1492-"+str(ack).lower())] if a["action"]=="NEXT"),{})
    yes,no=first(True),first(False)
    regression[v]={"approved":yes,"declined":no,"expected_tail":yes.get("after_ending",[])[-2:]==[1646,1646] if v=="D167" else yes.get("after_ending")==[997,997,998]}
summary=dict(main_runs=len(mainrows),targeted_runs=len(targeted),integrity_errors=integrity,
    groups=groups,paired_vs_D168=paired,fixture_summary=fixture_summary,net_equivalence=net_equivalence,
    by_action=by_action,worst=worst,credit_regression=regression,targeted=targeted,
    violations=dict(Counter(e.get("code") or "harness_fault" for e in fail)),
    notes=["All five replay identical physical opportunity scripts; variants execute real Kotlin, not a re-score of old action traces.",
        "Gross target is center of break on physical wall clock, from actual start to approved end minus Summary. Net target is cumulative Pose time.",
        "Hybrid score = average normalized absolute gross and net errors, no hysteresis. One-special oracle checked after recenter.",
        "Entry gross metric uses actual entry plus half configured break duration (not measured actual midpoint if shortened). Net realized metric uses eventual observed work, which includes later actions. Interpret completed and all-entry cohorts separately.",
        "No-entry runs remain in run/attrition metrics; balance metrics conditional on exactly one entry. Full special cohort uses observed break >=898s (integer fragment rounding tolerance). Synthetic sample is not real usage prevalence.",
        "Fixed physical deadline A/B; no pre-start finish-time correction campaign. Supplemental multi-special fixture failures separately reported."])
(out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding="utf8")
lines=["ATELIER TIME: FIVE-WAY NATIVE KOTLIN PLACEMENT","Main: "+str(len(mainrows))+" / 10000; supplemental: "+str(len(targeted)),
       "Integrity: "+("PASS" if not integrity else "FAIL "+str(integrity)),
       "Version/scope | Runs | Normal | Paused deadline | Fault | Warnings | Slot-move runs | Forecast >=10m / >=20m runs | Entered | Gross / net planned / hybrid planned mean error % points"]
def fmt(d):return "NA" if d["mean"] is None else f'{d["mean"]:.3f}'
for v in versions:
    for scope in ("all","A","A/natural","A/mixed","A/intensive","B","B/natural","B/mixed","B/intensive","completed","completed_full_special"):
        g=groups[v+"/"+scope];o=g["outcomes"];f=g["forecast_delta_s"]
        lines.append(f'{v}/{scope} | {g["runs"]} | {o.get("normal",0)+o.get("running_deadline",0)} | {o.get("paused_deadline",0)} | {o.get("harness_fault",0)} | {g["warnings"]} | {g["slot_move_runs"]} | {f["600"]["runs"]}/{f["1200"]["runs"]} | {g["entered_one_special"]} | {fmt(g["gross_entry_error_pct"])}/{fmt(g["net_entry_forecast_error_pct"])}/{fmt(g["hybrid_entry_forecast_error_pct"])}')
lines+=["","Initial fixtures: "+str(fixture_summary),"Net equivalence: "+str(net_equivalence),"Violations/faults: "+str(summary["violations"]),
    "Targeted outcomes: "+str(dict(Counter(r["outcome"] for r in targeted))),"Credit regression: "+str({v:r["expected_tail"] for v,r in regression.items()}),
    "Read summary.json and raw records for paired uncertainty, realized work, completion bias, worst cases and policy-specific findings.",
    "No production code or stable branch changed; experimental overlays are scratch-only."]
(out/"summary.txt").write_text("\n".join(lines)+"\n",encoding="utf8")
print("\n".join(lines))
if integrity or len(mainrows)!=10000:sys.exit(4)
