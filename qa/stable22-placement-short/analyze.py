#!/usr/bin/env python3
"""Actual native evidence only. Compare the same scripts, both balance and stability."""
import sys,json,gzip,csv,math,statistics
from collections import Counter,defaultdict
from pathlib import Path
out=Path(sys.argv[1])
versions=["D168","S20-T4","P100-T4","P80-T4","P50-T4"]
def read(v,k):
    with gzip.open(out/f"{v}-{k}.jsonl.gz","rt",encoding="utf8") as f:
        for l in f:yield json.loads(l)
def key(r):return r["example"],r["run"]
def normal(r):return r["outcome"] in ("normal","running_deadline")
def avg(a):return statistics.mean(a) if a else None
def quant(a,p):
    if not a:return None
    a=sorted(a);x=(len(a)-1)*p;i=int(x)
    return a[i]+(a[min(i+1,len(a)-1)]-a[i])*(x-i)
def distribution(a):return dict(n=len(a),mean=avg(a),p90=quant(a,.9),p95=quant(a,.95),max=max(a,default=None))
def csvwrite(name,rows):
    if not rows:return
    fields=list(dict.fromkeys(k for r in rows for k in r))
    with (out/name).open("w",encoding="utf8",newline="") as f:
        w=csv.DictWriter(f,fieldnames=fields);w.writeheader()
        for r in rows:w.writerow({k:json.dumps(v,ensure_ascii=False) if isinstance(v,(dict,list)) else v for k,v in r.items()})
expected={(e,f"{e}-{i:04d}") for e in ("C","D") for i in range(1000)}
integrity=[];index={};groups={};targeted={};fixtures={};allrows=[];decisions=[];worst={};regression={};fault_counts=Counter()
def stats(rs):
    o=Counter(r["outcome"] for r in rs)
    g=dict(runs=len(rs),outcomes=dict(o),normal=sum(normal(r) for r in rs),
        warnings=sum(r["warnings"] for r in rs),next_warnings=sum(r["next_warnings"] for r in rs),
        recoveries=sum(r.get("recoveries",0) for r in rs),
        fallback_actions=sum(r["fallback_actions"] for r in rs),
        violations=sum(r.get("violations",0) for r in rs),
        full_breaks=sum(r.get("actual_special_s",0)>=598 for r in rs),
        no_entry=sum(r["entries"]==0 for r in rs),
        trigger_runs=sum(r["triggers"]>0 for r in rs),trigger_actions=sum(r["triggers"] for r in rs),
        intervention_runs=sum(r["interventions"]>0 for r in rs),intervention_actions=sum(r["interventions"] for r in rs),
        no_better_actions=sum(r["triggers"]-r["interventions"] for r in rs),
        remaining_over_threshold=sum(r["remaining_over_threshold"] for r in rs),
        changed_slot_runs=sum(r["slot_changes"]>0 for r in rs),slot_changes=sum(r["slot_changes"] for r in rs),
        slot_returns=sum(r["slot_returns"] for r in rs),direction_reversals=sum(r["reversals"] for r in rs),
        comparable_actions=sum(r["comparable_actions"] for r in rs))
    for m in ("max_delta_s","max_slot_delta_s","max_drift_s","cumulative_shift_s","max_pause_episode_delta_s"):
        g[m]=distribution([r[m] for r in rs])
        for t in (300,420,600,672,840,900,1140,1200,1500):g[m][str(t)]=sum(r[m]>=t for r in rs)
    g["mean_action_delta_s"]=sum(r["cumulative_shift_s"] for r in rs)/g["comparable_actions"] if g["comparable_actions"] else None
    for m in ("gross_entry_pp","net_entry_pp","joint_entry_pp","net_realized_pp","joint_realized_pp","entry_drift_s"):
        g[m]=distribution([r[m] for r in rs if r.get(m) is not None])
    return g
for v in versions:
    print("Analyzing",v,flush=True)
    with (out/f"{v}-fixtures.jsonl").open() as f:fixtures[v]={r["example"]:r["phases"] for r in map(json.loads,f)}
    if v!="D168" and fixtures[v]!=fixtures["D168"]:integrity.append(v+": initial schedule mismatch")
    initial={e:next(p["start"] for p in phases if p["kind"]=="SPECIAL_BREAK") for e,phases in fixtures[v].items()}
    data=list(read(v,"runs"));main=[r for r in data if r["profile"]!="targeted"]
    index[v]={key(r):r for r in main}
    if len(main)!=2000 or set(index[v])!=expected:integrity.append(v+": missing or duplicate run")
    if v!="D168":
        for k in expected & set(index[v]) & set(index["D168"]):
            if any(index[v][k].get(f)!=index["D168"][k].get(f) for f in ("opportunities","seed","profile","first_policy")):
                integrity.append(v+": script mismatch "+str(k))
    for i in range(1000):
        a=index[v].get(("C",f"C-{i:04d}"));b=index[v].get(("D",f"D-{i:04d}"))
        if a and b and any(a.get(k)!=b.get(k) for k in ("seed","opportunities","profile","first_policy")):
            integrity.append(v+": C/D input mismatch "+str(i))
    acc={}
    def fresh():return dict(warnings=0,next_warnings=0,fallback_actions=0,triggers=0,interventions=0,
        remaining_over_threshold=0,entries=0,max_delta_s=0,max_slot_delta_s=0,max_drift_s=0,cumulative_shift_s=0,
        comparable_actions=0,slot_changes=0,slot_returns=0,reversals=0,max_pause_episode_delta_s=0,
        last_change_from=None,last_direction=0)
    faults=[];heavy=[];targetacts=[];credit={}
    for e in read(v,"events"):
        k=key(e);a=acc.setdefault(k,fresh());kind=e["type"]
        if kind in ("fault","violation"):
            faults.append(e);fault_counts[(v,e.get("code","harness_fault"))]+=1
        if kind=="special_entry":
            a["entries"]+=1
            a["entry"]=e
        if kind!="action":continue
        action=e["input"]["action"]
        a["warnings"]+=int(e.get("warning") is True)
        a["next_warnings"]+=int(e.get("warning") is True and action=="NEXT")
        a["fallback_actions"]+=int(bool(e.get("fallback")))
        c=e.get("control")
        if c and e["outcome"]=="accepted":
            if c["triggered"]:
                a["triggers"]+=1;a["interventions"]+=int(c["changed"])
                a["remaining_over_threshold"]+=int(c["chosen"]["delta_ms"]>=c["threshold_ms"])
                row=dict(version=v,example=e["example"],run=e["run"],profile=e["profile"],action=action,physical_ms=e["physical_ms"],
                    threshold_ms=c["threshold_ms"],tolerance_pp=c["tolerance_pp"],changed=c["changed"],
                    old_forecast_ms=c["old_forecast_ms"],baseline=c["baseline"],chosen=c["chosen"],best_balance_pp=c["best_balance_pp"],
                    candidate_count=c["candidate_count"],eligible_count=c["eligible_count"],
                    saved_shift_s=(c["baseline"]["delta_ms"]-c["chosen"]["delta_ms"])/1000,
                    net_cost_pp=c["chosen"]["net_error_pp"]-c["baseline"]["net_error_pp"],
                    gross_cost_pp=c["chosen"]["gross_error_pp"]-c["baseline"]["gross_error_pp"])
                decisions.append(row)
        m=e.get("movement")
        if m:
            d=abs(m["forecast_delta_ms"])/1000;a["comparable_actions"]+=1;a["cumulative_shift_s"]+=d
            a["max_delta_s"]=max(a["max_delta_s"],d)
            if d>=1200 and e["profile"]!="targeted":
                heavy.append(dict(example=e["example"],run=e["run"],action=action,physical_ms=e["physical_ms"],
                    movement=m,control=c,before=(e.get("before") or {}).get("special"),after=(e.get("after") or {}).get("special")))
            if m["slot_changed"]:
                a["slot_changes"]+=1;a["max_slot_delta_s"]=max(a["max_slot_delta_s"],d)
                before=e["before"]["special"]["id"];after=e["after"]["special"]["id"]
                if a["last_change_from"]==after:a["slot_returns"]+=1
                a["last_change_from"]=before
                sign=(m["coordinate_delta_s"]>0)-(m["coordinate_delta_s"]<0)
                if sign*a["last_direction"]<0:a["reversals"]+=1
                a["last_direction"]=sign
        if e.get("pause_episode"):
            a["max_pause_episode_delta_s"]=max(a["max_pause_episode_delta_s"],abs(e["pause_episode"]["forecast_delta_ms"])/1000)
        if e["outcome"]=="accepted" and e["profile"]!="targeted":
            s=(e.get("after") or {}).get("special")
            if s:a["max_drift_s"]=max(a["max_drift_s"],abs(s["forecast_ms"]/1000-initial[e["example"]]))
        if e["profile"]=="targeted":
            targetacts.append(dict(run=e["run"],action=action,warning=e.get("warning"),outcome=e["outcome"],movement=m,control=c))
            if "credit-1492-" in e["run"] and action=="NEXT":
                credit[e["run"]]=dict(outcome=e["outcome"],warning=e.get("warning"),fallback=e.get("fallback"),ending_s=(e.get("after") or {}).get("ending_s"))
    # Validate natural baseline separately for each fixture; old A/B credit case does not apply.
    regression[v]={}
    for ex in ("C","D"):
        r=next((r for r in data if r["run"]==ex+"-target-baseline"),None)
        a=acc.get((ex,ex+"-target-baseline"),fresh())
        ent=a.get("entry")
        ok=bool(r and normal(r) and r.get("violations",0)==0 and r.get("actual_special_s",0)>=598 and
            a["entries"]==1 and ent and ent["start_ms"]==initial[ex]*1000)
        regression[v][ex]=ok
        if not ok:integrity.append(v+": natural baseline failure "+ex)
    rows=[]
    for r in data:
        a=acc.get(key(r),fresh());entry=a.get("entry")
        rr={**r,**{k:x for k,x in a.items() if k not in ("entry","last_change_from","last_direction")}}
        if r.get("specials")==1 and a["entries"]==1 and entry:
            rr["entry_drift_s"]=abs(entry["start_ms"]/1000-initial[r["example"]])
            rr["gross_entry_pp"]=abs((entry["start_ms"]+entry["planned_duration_s"]*500)/4800000-.5)*100
            if entry["planned_total_work_s"]>0:
                rr["net_entry_pp"]=abs(entry["observed_work_s"]/entry["planned_total_work_s"]-.5)*100
                rr["joint_entry_pp"]=(rr["gross_entry_pp"]+rr["net_entry_pp"])/2
            if r.get("actual_work_s",0)>0:
                rr["net_realized_pp"]=abs(entry["observed_work_s"]/r["actual_work_s"]-.5)*100
                rr["joint_realized_pp"]=(rr["gross_entry_pp"]+rr["net_realized_pp"])/2
        rows.append(rr)
    target=[r for r in rows if r["profile"]=="targeted"];targeted[v]=dict(runs=target,actions=targetacts)
    rr=[r for r in rows if r["profile"]!="targeted"];index[v]={key(r):r for r in rr};allrows.extend(rr)
    groups[v]={"all":stats(rr),"completed":stats([r for r in rr if normal(r)]),
        "completed_full_break":stats([r for r in rr if normal(r) and r.get("actual_special_s",0)>=598])}
    for ex in ("C","D"):
        er=[r for r in rr if r["example"]==ex];groups[v][ex]=stats(er)
        for p in ("natural","mixed","intensive"):groups[v][ex+"/"+p]=stats([r for r in er if r["profile"]==p])
    worst[v]=sorted(heavy,key=lambda r:abs(r["movement"]["forecast_delta_ms"]),reverse=True)[:12]
    with (out/"violations-and-faults.jsonl").open("a" if v!="D168" else "w",encoding="utf8") as f:
        for e in faults:f.write(json.dumps(e,ensure_ascii=False)+"\n")
    if groups[v]["all"]["violations"] or groups[v]["all"]["outcomes"].get("harness_fault",0):
        integrity.append(v+": native harness violation or fault")
csvwrite("run-metrics.csv",allrows);csvwrite("control-decisions.csv",decisions)
paired={}
def pair(v,keys,m,t=None):
    pairs=[]
    for k in keys:
        a=index["D168"][k].get(m);b=index[v][k].get(m)
        if a is None or b is None:continue
        pairs.append((int(a>=t),int(b>=t)) if t is not None else (a,b))
    d=[b-a for a,b in pairs];n=len(d);mean=avg(d);se=statistics.stdev(d)/math.sqrt(n) if n>1 else 0
    result=dict(n=n,baseline_mean=avg([a for a,b in pairs]),variant_mean=avg([b for a,b in pairs]),difference=mean,
        approx_paired_95pct_interval=[mean-1.96*se,mean+1.96*se] if n else None)
    if t is not None:result.update(baseline_only=sum(a==1 and b==0 for a,b in pairs),variant_only=sum(a==0 and b==1 for a,b in pairs))
    return result
for v in versions[1:]:
    kk=sorted(set(index[v])&set(index["D168"]))
    paired[v]={}
    for scope,keys in (("all",kk),("C",[k for k in kk if k[0]=="C"]),("D",[k for k in kk if k[0]=="D"]),
        ("both_completed",[k for k in kk if normal(index[v][k]) and normal(index["D168"][k])]),
        ("both_completed_full_break",[k for k in kk if normal(index[v][k]) and normal(index["D168"][k]) and
            min(index[v][k].get("actual_special_s",0),index["D168"][k].get("actual_special_s",0))>=598])):
        result={}
        for m in ("max_delta_s","max_slot_delta_s","max_drift_s","entry_drift_s"):
            for t in (300,420,600,672,840,900,1140,1200,1500):result[f"{m}_{t}"]=pair(v,keys,m,t)
        for m in ("max_delta_s","max_drift_s","entry_drift_s","gross_entry_pp","net_entry_pp","joint_entry_pp",
            "net_realized_pp","joint_realized_pp","warnings","recoveries","actual_special_s"):
            result[m]=pair(v,keys,m)
        paired[v][scope]=result
summary=dict(main_runs=len(allrows),expected_main_runs=10000,integrity_errors=integrity,groups=groups,paired_vs_D168=paired,
    natural_baseline_regression=regression,targeted=targeted,worst=worst,faults={v+"/"+c:n for (v,c),n in fault_counts.items()},
    notes=["Exact D168 Editor and Kotlin engine. Baseline original; experimental controller scratch-only. C/D 90 minutes, 14-minute regular poses, one 10-minute special, 10-minute Summary.",
        "Trigger is inclusive absolute change in physical predicted break start vs forecast immediately before Next/Restart/Repeat, not vs initial slot.",
        "Only single genuine automatic future special; no changes to Pause/Resume, manual placement, multiple specials, current or consumed breaks.",
        "Tolerance is percentage POINTS of normalized gross/net errors, not minutes. Alternative must improve delta, preserve safety, be within tolerance of best joint balance and neither axis may worsen by more than tolerance relative to native D168 proposal.",
        "Relative thresholds are 100%, 80%, 50% of configured regular Pose (14,11.2,7 minutes); no generalization beyond fixtures.",
        "Drift from initial time is diagnostic only; NOT a selection criterion. Drift measurements are conditional on a forecast or entry existing.",
        "Entry gross uses actual entry + half configured duration, not actual center if cut short; net realized uses observed work by class end.",
        "Paired cohorts reduce selection bias but scenarios are synthetic and limited to C/D. No automatic promotion."])
(out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding="utf8")
def fmt(n):return "NA" if n is None else f"{n:.3f}"
lines=["ATELIER TIME: CONDITIONAL PLACEMENT CONTROL, NATIVE KOTLIN",
    f"Main: {len(allrows)} / 10000; supplemental: {sum(len(x['runs']) for x in targeted.values())}",
    "Integrity: "+("PASS" if not integrity else "FAIL "+str(integrity)),
    "Variant | normal / paused / fault | warnings | trigger / changed actions | >=5 /7 /10 /11.2 /14 /15 /19 /20 /25m runs | mean delta min | gross / net / joint entry pp | full breaks | mean entry drift min"]
for v in versions:
    g=groups[v]["all"];d=g["max_delta_s"];o=g["outcomes"]
    lines.append(f"{v} | {g['normal']}/{o.get('paused_deadline',0)}/{o.get('harness_fault',0)} | {g['warnings']} | {g['trigger_actions']}/{g['intervention_actions']} | "+
        "/".join(str(d[str(t)]) for t in (300,420,600,672,840,900,1140,1200,1500))+
        f" | {fmt(g['mean_action_delta_s']/60 if g['mean_action_delta_s'] is not None else None)} | "+
        "/".join(fmt(g[m]["mean"]) for m in ("gross_entry_pp","net_entry_pp","joint_entry_pp"))+
        f" | {g['full_breaks']} | {fmt(g['entry_drift_s']['mean']/60 if g['entry_drift_s']['mean'] is not None else None)}")
lines+=["","C/D: >=14 minute runs and joint entry error pp"]
for v in versions:
    lines.append(v+" | "+" | ".join(f"{ex}: {groups[v][ex]['max_delta_s']['840']} / {fmt(groups[v][ex]['joint_entry_pp']['mean'])}" for ex in ("C","D")))
lines+=["","Faults: "+str(summary["faults"]),"Full paired results, decision logs and drift metrics: summary.json / run-metrics.csv / control-decisions.csv.",
        "No source change to stable or APK/AAB build."]
(out/"summary.txt").write_text("\n".join(lines)+"\n",encoding="utf8")
print("\n".join(lines))
if integrity or len(allrows)!=10000:sys.exit(4)
