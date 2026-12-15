#!/usr/bin/env python3
"""Independent audit of actual Kotlin proposals, user decisions and commits."""
import sys,json,gzip,csv,hashlib,statistics,math
from pathlib import Path
from collections import Counter,defaultdict
root=Path(sys.argv[1])
versions=["D168","D169","D170-A","D170-B","D170-C"]
errors=[];rows=[];details=[];indexes={};trace={};targeted=[]
def read(f):
    with gzip.open(f,"rt",encoding="utf8") as s:
        for l in s:yield json.loads(l)
def exc(p,nominal,special_long=True):
    out=set()
    for i,q in enumerate(p):
        if q["kind"]!="POSE" or q.get("source")!="REGULAR" or q["duration"]>=nominal:continue
        for later in p[i+1:]:
            if later["kind"]=="SPECIAL_BREAK" and special_long:
                out.add(f"A:{q['id']}:{q['duration']}:{later['id']}")
            if later["kind"]=="POSE" and later.get("source")=="REGULAR" and later["duration"]>=nominal:
                out.add(f"B:{q['id']}:{q['duration']}:{later['id']}:{later['duration']}")
    return out
def shape(p):
    return [tuple(q.get(k) for k in ("id","kind","duration","start","end","source","group")) for q in p]
def mean(x):return statistics.mean(x) if x else None
def quant(x,p):
    if not x:return None
    x=sorted(x);i=(len(x)-1)*p;j=int(i);return x[j]+(x[min(j+1,len(x)-1)]-x[j])*(i-j)
def normal(r):return r["outcome"] in ("normal","running_deadline")
def csvwrite(p,data):
    if not data:return
    fields=sorted(set().union(*(r.keys() for r in data)))
    with p.open("w",newline="",encoding="utf8") as f:
        w=csv.DictWriter(f,fieldnames=fields);w.writeheader();w.writerows(data)
def digest(h,e):
    e={k:v for k,v in e.items() if k not in ("version","exception_choice")}
    h.update((json.dumps(e,sort_keys=True,separators=(",",":"),ensure_ascii=True)+"\n").encode())
def bad(msg):
    errors.append(msg)
for family,examples,nominal,budget,full in (
    ("long",("A","B"),1500,9900000,898),("short",("C","D"),840,4800000,598)):
    ref_inputs=None
    for v in versions:
        print("Audit",family,v,flush=True)
        d=root/family
        runs=list(read(d/(v+"-runs.jsonl.gz")))
        mains=[r for r in runs if r["profile"]!="targeted"]
        keys={(r["example"],r["run"]) for r in mains}
        expected={(e,f"{e}-{i:04d}") for e in examples for i in range(1000)}
        if len(mains)!=2000 or keys!=expected:bad(f"{family}/{v} missing or duplicate primary run")
        inputs={(r["example"],r["run"]):(r["seed"],r["profile"],r["opportunities"]) for r in mains}
        if ref_inputs is None:ref_inputs=inputs
        elif inputs!=ref_inputs:bad(f"{family}/{v} unpaired inputs")
        h=hashlib.sha256();hr=hashlib.sha256()
        for r in runs:
            digest(hr,r)
            if r.get("violations") or r["outcome"]=="harness_fault":bad(f"{family}/{v}/{r['run']} native fault/violation")
        accum=defaultdict(Counter);entry={};deltas=defaultdict(list);prompt_ord=Counter()
        for e in read(d/(v+"-events.jsonl.gz")):
            digest(h,e)
            k=(e["example"],e["run"]);a=accum[k];tag=e["type"]
            where=f"{family}/{v}/{e['run']}/{e['sequence']}"
            if tag in ("violation","fault"):bad(where+" "+str(e.get("code",tag)))
            if tag=="initial":
                old=exc(e["fixture"]["phases"],nominal)
                a["initial_exception"]=int(bool(old))
            if tag=="special_entry":entry.setdefault(k,[]).append(e)
            if tag!="action":continue
            action=e["input"]["action"]
            a["actions"]+=1;a[e["outcome"]]+=1
            a["warnings"]+=int(e.get("warning") is True)
            if e.get("warning") is True and action=="NEXT":a["next_warnings"]+=1
            a["fallback"]+=int(bool(e.get("fallback")))
            before=(e.get("before") or {}).get("phases",[])
            after=(e.get("after") or {}).get("phases",[])
            old=exc(before,nominal);new=exc(after,nominal)-old if after else set()
            c=e.get("exception_choice")
            accepted=e["outcome"]=="accepted"
            if accepted:
                a["accepted_with_exception"]+=int(bool(exc(after,nominal)))
                a["new_exception"]+=int(bool(new))
                for kind in ("A","B"):
                    a["new_"+kind]+=int(any(s.startswith(kind+":") for s in new))
            if v.startswith("D170") and accepted and new and not(c and c["response"]=="approve"):
                bad(where+" unapproved new exception")
            if c:
                a["prompts"]+=1;a["prompt_"+action]+=1
                if c["ordinal"]!=prompt_ord[k]:bad(where+" duplicate or skipped ordinal")
                prompt_ord[k]+=1
                wanted="approve" if v=="D170-A" or v=="D170-C" and c["ordinal"]%2==0 else "decline"
                if c["response"]!=wanted:bad(where+" wrong simulated answer")
                preferred=c["preferred"];alt=c["alternative"];intro=exc(preferred,nominal)-old
                if not intro or intro!=set(c["introduced"]) or old!=set(c["prior_exceptions"]):
                    bad(where+" prompt identity mismatch")
                if set(c["preferred_exceptions"])!=exc(preferred,nominal):bad(where+" preferred identity mismatch")
                for kind in ("A","B"):
                    a["prompt_"+kind]+=int(any(s.startswith(kind+":") for s in intro))
                a["prompt_both"]+=int(any(s.startswith("A:") for s in intro) and any(s.startswith("B:") for s in intro))
                a["approve"]+=int(wanted=="approve");a["decline"]+=int(wanted=="decline")
                a["alternative_available"]+=int(alt is not None);a["no_alternative"]+=int(alt is None)
                a["decline_no_alternative"]+=int(wanted=="decline" and alt is None)
                a["decline_accepted"]+=int(wanted=="decline" and accepted)
                a["approve_accepted"]+=int(wanted=="approve" and accepted)
                a["prompt_other_rejection"]+=int(not accepted and (wanted=="approve" or alt is not None))
                if alt is not None:
                    alt_exc=exc(alt,nominal)
                    if alt_exc-old or alt_exc!=set(c["alternative_exceptions"]):bad(where+" illegal alternative")
                    if [p["id"] for p in alt]!=[p["id"] for p in preferred] or alt[-1]["end"]!=preferred[-1]["end"]:
                        bad(where+" alternative topology/deadline")
                    if shape(alt[:c["entered"]+1])!=shape(preferred[:c["entered"]+1]):
                        bad(where+" alternative rewrites entered/past")
                    if any(q["duration"]<60 for q in alt if q["kind"]=="POSE"):
                        bad(where+" alternative minimum work")
                    if any(q["end"]!=n["start"] for q,n in zip(alt,alt[1:])):
                        bad(where+" alternative gap")
                    if [q["duration"] for q in alt if q["kind"]=="SPECIAL_BREAK"]!=[q["duration"] for q in preferred if q["kind"]=="SPECIAL_BREAK"]:
                        bad(where+" alternative special count/duration")
                if wanted=="decline" and alt is None and accepted:bad(where+" refusal accepted")
                if accepted and shape(after)!=shape(preferred if wanted=="approve" else alt or []):
                    bad(where+" committed plan differs from choice")
                if not accepted and after and shape(after)!=shape(before):
                    bad(where+" rejected decision mutated plan")
                d1=c["preferred_forecast_ms"];d2=c["alternative_forecast_ms"]
                details.append(dict(family=family,version=v,example=e["example"],run=e["run"],profile=e["profile"],
                    action=action,time_ms=e["physical_ms"],response=wanted,accepted=accepted,
                    anomalies=";".join(sorted(intro)),alternative=alt is not None,
                    candidates=c["candidate_count"],legal=c["legal_count"],
                    preferred_forecast_ms=d1,alternative_forecast_ms=d2,
                    difference_min=abs(d2-d1)/60000 if d1 is not None and d2 is not None else None,
                    preferred_balance_pp=c["preferred_balance_pp"],alternative_balance_pp=c["alternative_balance_pp"],
                    preferred_ending_s=str([p["duration"] for p in preferred if p.get("source")=="REGULAR"][-4:]),
                    alternative_ending_s=str([p["duration"] for p in alt if p.get("source")=="REGULAR"][-4:]) if alt else None))
            m=e.get("movement")
            if m:
                deltas[k].append(abs(m["forecast_delta_ms"])/1000)
                a["slot_moves"]+=int(m["slot_changed"])
        trace[(family,v)]=(h.hexdigest(),hr.hexdigest())
        rr=[]
        for r in runs:
            k=(r["example"],r["run"]);a=accum[k];ds=deltas[k]
            row={**{f:r.get(f) for f in ("example","run","profile","outcome","recoveries","actual_special_s","actual_work_s")},
                "family":family,"version":v,**dict(a),"max_delta_s":max(ds,default=0),
                "sum_delta_s":sum(ds),"comparable_actions":len(ds),"full_special":int(r.get("actual_special_s",0)>=full)}
            ee=entry.get(k,[])
            if r.get("specials")==1 and len(ee)==1:
                en=ee[0]
                g=abs((en["start_ms"]+en["planned_duration_s"]*500)/budget-.5)*100
                row["gross_entry_pp"]=g
                if en["planned_total_work_s"]>0:
                    n=abs(en["observed_work_s"]/en["planned_total_work_s"]-.5)*100
                    row["net_entry_pp"]=n;row["joint_entry_pp"]=(g+n)/2
                if r.get("actual_work_s",0)>0:
                    n=abs(en["observed_work_s"]/r["actual_work_s"]-.5)*100
                    row["net_realized_pp"]=n;row["joint_realized_pp"]=(g+n)/2
            if r["profile"]=="targeted":targeted.append(row)
            else:rr.append(row)
        indexes[(family,v)]={(r["example"],r["run"]):r for r in rr}
        rows.extend(rr)
    if trace[(family,"D169")]!=trace[(family,"D170-A")]:
        bad(f"{family}: always approve changed native D169 trace")
def aggregate(rs):
    out={"runs":len(rs),"normal":sum(normal(r) for r in rs),"paused":sum(r["outcome"]=="paused_deadline" for r in rs)}
    for k in ("prompts","prompt_A","prompt_B","prompt_both","prompt_NEXT","prompt_RESTART","prompt_REPEAT","prompt_RESUME",
              "approve","decline","alternative_available","no_alternative","decline_no_alternative","decline_accepted",
              "approve_accepted","prompt_other_rejection","new_exception","new_A","new_B","accepted_with_exception",
              "accepted","rejected","declined","warnings","next_warnings","fallback","recoveries","full_special","slot_moves","initial_exception"):
        out[k]=sum(r.get(k) or 0 for r in rs)
    for k in ("prompts","new_exception","new_A","new_B","decline_no_alternative"):
        out[k+"_runs"]=sum(bool(r.get(k)) for r in rs)
    out["prompts_p95_per_run"]=quant([r.get("prompts",0) for r in rs],.95)
    out["prompts_max_per_run"]=max((r.get("prompts",0) for r in rs),default=0)
    for t in (300,420,600,672,840,900,1200,1500):
        out["delta_ge_"+str(t)]=sum(r["max_delta_s"]>=t for r in rs)
    total=sum(r["comparable_actions"] for r in rs)
    out["mean_delta_s"]=sum(r["sum_delta_s"] for r in rs)/total if total else None
    for k in ("gross_entry_pp","net_entry_pp","joint_entry_pp","net_realized_pp","joint_realized_pp"):
        out[k]=mean([r[k] for r in rs if r.get(k) is not None])
    return out
groups={};paired={}
for family in ("long","short"):
    for v in versions:
        ix=indexes[(family,v)]
        rr=list(ix.values())
        groups[family+"/"+v]={"all":aggregate(rr)}
        for e in sorted({r["example"] for r in rr}):
            groups[family+"/"+v][e]=aggregate([r for r in rr if r["example"]==e])
        for p in ("natural","mixed","intensive"):
            groups[family+"/"+v][p]=aggregate([r for r in rr if r["profile"]==p])
        groups[family+"/"+v]["targeted"]=aggregate([r for r in targeted if r["family"]==family and r["version"]==v])
        if v=="D169":continue
        base=indexes[(family,"D169")]
        comp={}
        for scope,ks in (("all",list(ix)),("both_completed_full_break",[k for k in ix if normal(ix[k]) and normal(base[k]) and ix[k]["full_special"] and base[k]["full_special"]])):
            dd={}
            for metric in ("max_delta_s","joint_entry_pp","joint_realized_pp","warnings","accepted","rejected","recoveries","full_special"):
                pairs=[(base[k].get(metric,0),ix[k].get(metric,0)) for k in ks if
                       metric not in ("joint_entry_pp","joint_realized_pp") or base[k].get(metric) is not None and ix[k].get(metric) is not None]
                diff=[b-a for a,b in pairs];m=mean(diff);se=statistics.stdev(diff)/math.sqrt(len(diff)) if len(diff)>1 else 0
                dd[metric]={"n":len(diff),"mean_difference":m,"approx_95pct_interval":[m-1.96*se,m+1.96*se] if m is not None else None}
            for t in (840,1200,1500):
                dd["delta_ge_"+str(t)]={"baseline_only":sum(base[k]["max_delta_s"]>=t>ix[k]["max_delta_s"] for k in ks),
                    "variant_only":sum(ix[k]["max_delta_s"]>=t>base[k]["max_delta_s"] for k in ks)}
            comp[scope]=dd
        paired[family+"/"+v]=comp
if len(rows)!=20000:bad("incorrect primary count "+str(len(rows)))
csvwrite(root/"run-metrics.csv",rows);csvwrite(root/"choice-decisions.csv",details);csvwrite(root/"targeted-metrics.csv",targeted)
summary=dict(primary_runs=len(rows),supplemental_records=len(targeted),errors=errors,groups=groups,paired_vs_D169=paired,
    normalized_trace_hashes={f+"/"+v:x for (f,v),x in trace.items()},
    notes=["D168 and D169 exact native source; D170 QA overlays only. All-approve traces must equal D169 excluding decision diagnostics.",
           "Prompt counts are simulated per action, not measured human UI burden. Initial approved Editor exceptions are separately recorded, not prompted in this runtime-only research.",
           "Decline alternative search is fixed-topology, editable regular suffix and single future automatic genuine Special relocation on Next/Restart/Repeat; no relocation on Resume. No alternative means none found in this bounded search, not mathematical impossibility.",
           "Unchanged earlier exceptions persist; no new or changed exception on decline. Existing 25/5 checks preserved; alternatives must not increase planned risk vs either old or preferred plan.",
           "Synthetic Even examples A/B/C/D; no general claim for all editor modes or multiple Specials."])
(root/"summary.json").write_text(json.dumps(summary,indent=2,ensure_ascii=False),encoding="utf8")
lines=["ATELIER TIME — USER CHOICE NATIVE QA","Main: "+str(len(rows))+"/20000; supplemental: "+str(len(targeted)),
       "Integrity: "+("PASS" if not errors else "FAIL: "+str(len(errors))),
       "Family/variant | normal/paused | prompt runs/actions | A/B prompts | alternative/no alternative | decline accepted/no alternative | warnings | >=14m/20m/25m | joint error pp"]
for family in ("long","short"):
    for v in versions:
        g=groups[family+"/"+v]["all"];j=g["joint_entry_pp"]
        lines.append(f"{family}/{v} | {g['normal']}/{g['paused']} | {g['prompts_runs']}/{g['prompts']} | {g['prompt_A']}/{g['prompt_B']} | {g['alternative_available']}/{g['no_alternative']} | {g['decline_accepted']}/{g['decline_no_alternative']} | {g['warnings']} | {g['delta_ge_840']}/{g['delta_ge_1200']}/{g['delta_ge_1500']} | "+("NA" if j is None else f"{j:.3f}"))
lines+=["","D170-A exact D169 trace equivalence: "+str({f:trace[(f,"D169")]==trace[(f,"D170-A")] for f in ("long","short")}),
        "Inspect summary.json, choice-decisions.csv and raw events for details.","No production changes or build."]
(root/"summary.txt").write_text("\n".join(lines)+"\n",encoding="utf8")
print("\n".join(lines))
if errors:sys.exit(4)
