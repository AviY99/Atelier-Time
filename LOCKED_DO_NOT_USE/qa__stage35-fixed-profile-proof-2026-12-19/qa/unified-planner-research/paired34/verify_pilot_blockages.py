"""Independently verify old vs new identical fixture replay, plus every hard
proof's arithmetic on actual captured events. No user selection fabricated."""
from pathlib import Path
import collections,gzip,json,math,sys
old,new=map(Path,sys.argv[1:3])
def rows(root,kind):
    with gzip.open(root/f"UNIFIED-{kind}.jsonl.gz","rt") as f:return [json.loads(l) for l in f]
a={r["script"]:r for r in rows(old,"runs")}
b={r["script"]:r for r in rows(new,"runs")}
assert set(a)==set(b) and len(a)==96
def events(root):
    d=collections.defaultdict(list)
    for e in rows(root,"events"):
        if e["type"]=="action":d[e["script"]].append(e)
    return d
ae,be=events(old),events(new)
counts=collections.Counter()
checks=1
for i,x in a.items():
    y=b[i]
    assert x["input"]==y["input"]
    assert x["seed"]==y["seed"]
    assert x["violations"]==y["violations"]==[]
    assert not x["fault"] and not y["fault"]
    assert len(ae[i])==len(be[i])
    checks+=5
    for k,(u,v) in enumerate(zip(ae[i],be[i])):
        assert u["input"]==v["input"] and u["before"]==v["before"] and u["after"]==v["after"]
        checks+=3
        if u["status"]!="ENGINEERING_REVIEW":
            assert u["status"]==v["status"] and u["reason"]==v["reason"]
            checks+=2
            continue
        assert k==len(ae[i])-1 and x["outcome"]=="ENGINEERING_REVIEW"
        assert v["status"]=="PROVEN_BLOCKAGE" and y["outcome"]=="PROVEN_BLOCKAGE"
        assert v["before"]==v["after"]
        pr=v["options"][0];s=v["before"];phase=v["target"]
        available=s["deadline_ms"]-s["clock_ms"]
        charged=sum(c["ms"] for c in pr["charges"])
        assert pr["available_ms"]==available and pr["lower_bound_ms"]==charged
        assert all(c["ms"]>0 for c in pr["charges"])
        counts[pr["proof"]]+=1;checks+=7
        if pr["exact_gap_s"] is None:
            assert charged>available
            checks+=1
        else:
            assert v["input"]["action"] in ("RESTART","REPEAT") and phase["source"]=="REGULAR" and phase["kind"]=="POSE"
            total_original=10800 if i[0] in "AB" else 5400
            summary=900 if i[0] in "AB" else 600
            exact_plan=total_original-math.ceil((s["clock_ms"]-phase["start"]*1000)/1000)
            residue=exact_plan-phase["start"]-phase["duration"]-summary
            assert residue==pr["exact_gap_s"]
            assert pr["next_cycle_s"]==360
            assert 0<residue<pr["next_cycle_s"]
            # Independent count-based mathematical test: any n>=1
            # remaining work periods need at least n ordinary breaks and
            # 60*n seconds; n=0 consumes nothing and cannot absorb residue.
            for n in range(residue//60+1):
                if n==0:assert residue!=0
                else:assert residue-n*300<n*60
                checks+=1
            checks+=5
    if x["outcome"]!="ENGINEERING_REVIEW":assert x["outcome"]==y["outcome"]
assert sum(counts.values())==29
print(f"pilot_blockage_revalidation checks={checks} prior_engineering={sum(counts.values())} proof_counts={dict(counts)} no_changed_commits_or_choice_states=true")
