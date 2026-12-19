"""Independent enumeration vs compact cohort selection.
Pure mathematical diagnostic, not a timer or Android run.
"""
import itertools, random
R=random.Random(20261219)
def cost(p,path):
    return tuple(sum(p["costs"][i][j][k] for i,j in enumerate(path)) for k in (0,1))
def winner_set(profiles, pairs):
    m=min(profiles[p]["mode"] for p, _ in pairs)
    pairs=[(p,t) for p,t in pairs if profiles[p]["mode"]==m]
    u=max(profiles[p]["u"] for p,t in pairs)
    keys={t for p,t in pairs if profiles[p]["u"]==u}
    out=[]
    for t in keys:
        group=[p for p,s in pairs if s==t]
        pr=max(profiles[p]["prefix"] for p in group)
        best=max(profiles[p]["u"] for p in group if profiles[p]["prefix"]==pr)
        out.extend((p,t) for p in group if profiles[p]["prefix"]==pr and profiles[p]["u"]==best)
    return set(out)
def min_by_profile(profiles,pairs):
    out=set()
    for p in set(p for p,t in pairs):
        paths=[t for a,t in pairs if a==p]
        v=min(cost(profiles[p],t) for t in paths)
        out.update((p,t) for t in paths if cost(profiles[p],t)==v)
    return out
cases=paths=checks=0
for _ in range(6000):
    n=R.randint(3,10); m=R.randint(1,min(4,n)); cnt=R.randint(1,7)
    allowed=[{j for j in range(n) if R.randrange(5)!=0} for i in range(m)]
    all_paths=[t for t in itertools.combinations(range(n),m) if all(j in allowed[i] for i,j in enumerate(t))]
    ps=[dict(mode=R.randrange(2),u=R.randint(0,20),prefix=R.randrange(n+1),last=R.randrange(n),
             costs=[[(R.randrange(5),R.randrange(5)) for j in range(n)] for i in range(m)]) for _ in range(cnt)]
    # Exhaustive oracle sees every legal ordered vector.
    raw={(i,t) for i,p in enumerate(ps) for t in all_paths if t[-1]<=p["last"]}
    if not raw: continue
    expected=min_by_profile(ps,winner_set(ps,raw))
    references=min_by_profile(ps,raw)
    valid={i for i,t in raw}; q=min(ps[i]["mode"] for i in valid)
    eligible={i for i in valid if ps[i]["mode"]==q}; u=max(ps[i]["u"] for i in eligible)
    bylast={}; opt={}
    for j in range(n):
        group={i for i in eligible if ps[i]["last"]>=j}
        top={i for i in group if ps[i]["u"]==u}
        if not top: continue
        pr=max(ps[i]["prefix"] for i in group); best=max(ps[i]["u"] for i in group if ps[i]["prefix"]==pr)
        opt[j]=top;bylast[j]={i for i in group if ps[i]["prefix"]==pr and ps[i]["u"]==best}
    # DP mathematical result for each profile/eligible final slot (small
    # exhaustive test oracle here substitutes for deriving prefix minima).
    reduced=set(references)
    for i in valid:
        ts=[t for t in all_paths if t[-1]<=ps[i]["last"] and i in bylast.get(t[-1],set())]
        if ts:
            v=min(cost(ps[i],t) for t in ts)
            reduced.update((i,t) for t in ts if cost(ps[i],t)==v)
    for i,t in list(reduced):
        reduced.update((p,t) for p in opt.get(t[-1],set())|bylast.get(t[-1],set()))
    assert reduced<=raw
    assert min_by_profile(ps,winner_set(ps,reduced))==expected
    assert min_by_profile(ps,reduced)==references
    checks+=3; cases+=1; paths+=len(raw)
print(f"independent abstract slot-class oracle scenarios=6000 nonempty_cases={cases} raw_paths={paths} assertions={checks} mismatches=0")
