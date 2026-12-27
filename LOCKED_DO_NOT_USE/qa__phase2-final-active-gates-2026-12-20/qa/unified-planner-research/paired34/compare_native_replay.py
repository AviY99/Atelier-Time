"""Read actual native records; compare the same pre-action state separately
from identical input opportunities after the histories have diverged.
No preference score, product rule, or imputed choice is introduced."""
import collections,gzip,json,math,pathlib,statistics,sys
root=pathlib.Path(sys.argv[1]);variants=("D168","D169","UNIFIED")
def load(v,kind):
    with gzip.open(root/f"{v}-{kind}.jsonl.gz","rt") as f:
        for line in f:yield json.loads(line)
def normalized_event(e):
    b=e["before"]
    return (b["status"],b["clock_ms"],b["cursor_ms"],b["deadline_ms"],b["phase"],b["phases"],b["fragments"])
def key(e):
    return e["script"],json.dumps(e["input"],sort_keys=True)
def slot_error(e,ex):
    state=e["after"];s=state.get("forecast_special")
    if not s or s["net_before_s"] is None or not s["total_work_s"]:return None
    special_s=900 if ex in "AB" else 600
    gross_s=9900 if ex in "AB" else 4800
    return {"net_pp":abs(s["net_before_s"]/s["total_work_s"]-.5)*100,
            "gross_pp":abs((s["start_ms"]/1000+special_s/2)/gross_s-.5)*100,
            "start_shift_s":abs(s["start_ms"]-e["before"]["forecast_special"]["start_ms"])/1000 if e["before"].get("forecast_special") else None}
def stats(values):
    values=[x for x in values if x is not None]
    return {"n":len(values),"mean":round(statistics.mean(values),3),"median":round(statistics.median(values),3),"max":round(max(values),3)} if values else {"n":0}
runs={v:{r["script"]:r for r in load(v,"runs")} for v in variants}
common=set(runs["D168"])
assert all(set(runs[v])==common for v in variants)
actions={};initial={};terminal_details={}
for v in variants:
    d=collections.defaultdict(list);init={};stops=collections.Counter()
    for e in load(v,"events"):
        if e["type"]=="action":d[key(e)].append(e)
        elif e["type"]=="initial":init[e["script"]]=e["state"]
    actions[v]=d;initial[v]=init
    for r in runs[v].values():
        if r["outcome"]!="FINISHED":stops[(r["example"],r["outcome"],r.get("reason") or "")]+=1
    terminal_details[v]=[{"example":x,"outcome":y,"reason":z,"n":n} for (x,y,z),n in sorted(stops.items())]
summary={"scripts":len(common),"variants":{},"paired_actions":{},"initial_exact_matches":{},"terminal_details":terminal_details}
complete=[i for i in common if all(runs[v][i]["outcome"]=="FINISHED" for v in variants)]
summary["common_finished"]=len(complete)
for v in variants:
    rs=runs[v];outcomes=collections.Counter(r["outcome"] for r in rs.values())
    by_action=collections.Counter((e["input"]["action"],e["status"]) for es in actions[v].values() for e in es)
    work=[rs[i]["final"]["observed_work_s"] for i in complete if rs[i].get("final") is not None]
    summary["variants"][v]={"outcomes":outcomes,"actions":[{"action":a,"status":s,"n":n} for (a,s),n in sorted(by_action.items())],
        "common_finished_observed_work_s":stats(work),"faults":sum(bool(r["fault"]) for r in rs.values()),"violations":sum(len(r["violations"]) for r in rs.values())}
for a,b in (("D168","D169"),("D168","UNIFIED"),("D169","UNIFIED")):
    label=a+"__"+b
    paired=0;exact=0;status_agree=0;both_accepted=0;exact_both_accepted=0
    exact_action_status=collections.Counter();movement={v:collections.defaultdict(list) for v in (a,b)}
    for k in actions[a].keys()&actions[b].keys():
        # If an identical recovery opportunity repeats, align occurrences in chronology.
        for x,y in zip(actions[a][k],actions[b][k]):
            paired+=1
            same=normalized_event(x)==normalized_event(y)
            if same:exact+=1;exact_action_status[(x["input"]["action"],x["status"],y["status"])]+=1
            if x["status"]==y["status"]:status_agree+=1
            if x["status"]==y["status"]=="ACCEPTED":
                both_accepted+=1
                if same:
                    exact_both_accepted+=1
                    for v,e in ((a,x),(b,y)):
                        if e["input"]["action"] not in ("NEXT","RESTART","REPEAT","RESUME"):continue
                        err=slot_error(e,k[0][0])
                        if err:
                            for m,value in err.items():movement[v][m].append(value)
    summary["paired_actions"][label]={"common_opportunity_occurrences":paired,"same_prestate":exact,"same_outcome":status_agree,
        "both_accepted":both_accepted,"both_accepted_same_prestate":exact_both_accepted,
        "same_prestate_statuses":[{"action":x,"a_status":y,"b_status":z,"n":n} for (x,y,z),n in sorted(exact_action_status.items())],
        "placement_on_same_prestate_both_accepted":{v:{m:stats(values) for m,values in mm.items()} for v,mm in movement.items()}}
    summary["initial_exact_matches"][label]=sum(initial[a].get(i)==initial[b].get(i) for i in initial[a].keys()&initial[b].keys())
(root/"paired-comparison.json").write_text(json.dumps(summary,indent=2))
for v in variants:
    print(v,summary["variants"][v]["outcomes"],"same-completed work",summary["variants"][v]["common_finished_observed_work_s"])
for k,v in summary["paired_actions"].items():
    print(k,"common opportunities",v["common_opportunity_occurrences"],"identical prior state",v["same_prestate"],"both accepted exact",v["both_accepted_same_prestate"])
print("Comparison only: exact prior state and common completed cohort; no missing choice inferred.")
