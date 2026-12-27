"""Compare four actual native JVM executions of exactly the same historical input.
No simulated decisions; stop states remain unresolved user-choice/blockage outcomes.
All counts based on matched action input/occurrence and exact recorded prior state.
"""
from pathlib import Path
import sys,gzip,json,collections,itertools,hashlib
root=Path(sys.argv[1])
V=('D168','D169','QUARTIC','LINEAR')
def file(v,s):
    if v=='LINEAR':return root/'linear'/('UNIFIED-'+s+'.jsonl.gz')
    if v=='QUARTIC':return root/('UNIFIED-'+s+'.jsonl.gz')
    return root/(v+'-'+s+'.jsonl.gz')
def digest(x):return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).hexdigest()
def read(v,s):
    with gzip.open(file(v,s),'rt') as f:
        for l in f:yield json.loads(l)
def shape(s):return tuple((p['kind'],p['duration'],p.get('source'),p.get('group'),p.get('ordinal')) for p in s['phases'])
runs={v:{r['script']:r for r in read(v,'runs')} for v in V}
ids=set(runs[V[0]])
assert len(ids)==1000 and all(set(runs[v])==ids for v in V)
for i in ids:
    a=runs[V[0]][i]
    for v in V:
        b=runs[v][i]
        assert all(a[k]==b[k] for k in ('seed','profile','example','input'))
        assert not b.get('fault') and isinstance(b.get('violations'),list) and not b['violations'], (v,i,b.get('fault'),b.get('violations'))
events={};initial={}
for v in V:
    occur=collections.Counter();es={};start={}
    for e in read(v,'events'):
        if e['type']=='initial':start[e['script']]=digest(e['state'])
        if e['type']!='action':continue
        q=(e['script'],digest(e['input']));k=q+(occur[q],);occur[q]+=1
        es[k]={'before':digest(e['before']),'after':digest(e['after']),'timeline':shape(e['after']),'status':e['status'],'action':e['input']['action'],'reason':e['reason']}
    events[v]=es
    initial[v]=start
pairs={}
for pv in list(itertools.combinations(V,2))+[V]:
    keys=set.intersection(*(set(events[v]) for v in pv));counts=collections.Counter();actions=collections.defaultdict(collections.Counter);transitions=collections.Counter()
    for k in keys:
        es=[events[v][k] for v in pv];act=es[0]['action'];assert all(e['action']==act for e in es)
        def add(x):counts[x]+=1;actions[act][x]+=1
        def same(k):return all(e[k]==es[0][k] for e in es)
        add('matched')
        if not same('before'):continue
        add('same_pre')
        transitions[(act,)+tuple(e['status'] for e in es)]+=1
        if not same('status'):
            add('different_status')
        elif same('after'):
            add('exact_same_result')
            if es[0]['status']=='ACCEPTED':add('accepted_exact_same')
        else:
            add('same_status_different_state')
            if es[0]['status']=='ACCEPTED':add('accepted_different_state')
            if not same('timeline'):add('different_timeline')
    fin=collections.Counter()
    for i in ids:
        rs=[runs[v][i] for v in pv]
        if all(r['outcome']==rs[0]['outcome'] for r in rs):fin['same_outcome']+=1
        if all(r['outcome']=='FINISHED' for r in rs):
            fin['common_finished']+=1
            if all(r['final']['observed_work_s']==rs[0]['final']['observed_work_s'] for r in rs):fin['same_actual_work']+=1
            if all(shape(r['final'])==shape(rs[0]['final']) for r in rs):fin['same_final_timeline']+=1
    key='__'.join(pv)
    pairs[key]={'counts':dict(counts),'by_action':{a:dict(c) for a,c in actions.items()},
                'outcomes':dict(fin),'same_initial':sum(all(initial[v][i]==initial[pv[0]][i] for v in pv) for i in ids),
                'status_transitions':[{'action':k[0],'statuses':k[1:],'n':n} for k,n in sorted(transitions.items())]}
    print(key,dict(counts),dict(fin))
outcomes={v:dict(collections.Counter(r['outcome'] for r in runs[v].values())) for v in V}
print('outcomes',outcomes,'scripts_per_variant',len(ids),'native_runs',len(ids)*len(V))
(root/'utility-comparison.json').write_text(json.dumps({'scripts_per_variant':len(ids),'native_runs':len(ids)*len(V),'outcomes':outcomes,'pairs':pairs},indent=2))

