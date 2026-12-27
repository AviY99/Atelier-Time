"""Analyze recorded events only. Does not call the planning model."""
import collections
import json
import pathlib
import sys

events=json.loads(pathlib.Path(sys.argv[1]).read_text())["recording"]["events"]
prefix="atelier/research/math4a/"
def frames(v):
    result=[]
    for f in (v.get("stackTrace") or {}).get("frames") or []:
        m=f.get("method") or {}
        c=(m.get("type") or {}).get("name","").replace(".","/")
        name=m.get("name","?")
        result.append((c,name,f.get("lineNumber",-1)))
    return result

def app_frames(v):
    return [c.replace("/",".")+"."+m+":"+str(line) for c,m,line in frames(v) if c.startswith(prefix)]

def stage(v):
    for c,m,line in frames(v):
        if "StructuralFrontier4A" in c and m in (
            "xSide","ySide","sameK","phaseEquality","sameStructure","dominates",
            "preserveBetter","placementBetter","tieBetter","resolve","chooseWitness"):
            return c.rsplit("/",1)[-1]+"."+m
    for c,m,line in frames(v):
        if "ClosedExtraction4A" in c and m in ("optimize","extremes","legal","S","Q","spanGe","law25"):
            return c.rsplit("/",1)[-1]+"."+m
    return "(other/no stage in sampled stack)"

cpu=collections.Counter()
cpu_stage=collections.Counter()
cpu_stack=collections.Counter()
alloc_type=collections.Counter()
alloc_app=collections.Counter()
alloc_stage=collections.Counter()
alloc_inclusive=collections.Counter()
heaps=[]
gcs=[]
for e in events:
    typ=e["type"];v=e["values"]
    if typ=="jdk.ExecutionSample":
        app=app_frames(v)
        cpu[app[0] if app else "(no model frame)"]+=1
        cpu_stage[stage(v)]+=1
        if app:
            # Repeated recursive Boolean node operations do not inflate counts.
            for key in set(app):cpu_stack[key]+=1
    elif typ=="jdk.ObjectAllocationSample":
        weight=int(v.get("weight") or 0)
        clazz=(v.get("objectClass") or {}).get("name","?")
        alloc_type[clazz]+=weight
        app=app_frames(v)
        alloc_app[app[0] if app else "(no model frame)"]+=weight
        alloc_stage[stage(v)]+=weight
        for key in set(app):alloc_inclusive[key]+=weight
    elif typ=="jdk.GCHeapSummary":
        heaps.append((v.get("when"),int(v.get("heapUsed",0))))
    elif typ=="jdk.GarbageCollection":
        gcs.append((v.get("name"),v.get("duration"),v.get("cause")))
def out(title,c,n=12,mb=False):
    print(title)
    denom=sum(c.values())
    for k,v in c.most_common(n):
        value=f"{v/1048576:.1f} MiB sampled weight" if mb else str(v)
        print(f"  {value:>28}  {k}")
print("JFR event counts",dict(collections.Counter(e["type"] for e in events)))
print("CPU samples",sum(cpu.values()))
out("CPU / nearest application frame",cpu)
out("CPU / nearest model stage",cpu_stage)
out("CPU / inclusive application frame",cpu_stack)
print(f"Allocation sample total weight MiB: {sum(alloc_type.values())/1048576:.1f}")
out("Allocation / object type",alloc_type,mb=True)
out("Allocation / nearest application frame",alloc_app,mb=True)
out("Allocation / nearest model stage",alloc_stage,mb=True)
out("Allocation / inclusive application frame",alloc_inclusive,mb=True)
for when in sorted({str(x[0]) for x in heaps}):
    sample=[v for k,v in heaps if str(k)==when]
    print(f"Heap {when}: events={len(sample)}, max used MiB={max(sample)/1048576:.1f}, last used MiB={sample[-1]/1048576:.1f}")
print("Garbage collections:",len(gcs))
for kind,count in collections.Counter(str(x[0]) for x in gcs).items():print(" ",kind,count)
print("Note: sample weights estimate allocation volume, not live/retained objects; JFR perturbs timing.")
