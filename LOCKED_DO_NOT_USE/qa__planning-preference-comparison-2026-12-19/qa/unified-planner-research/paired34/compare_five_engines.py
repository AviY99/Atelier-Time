"""Compare four archived actual JVM engines with the fifth actual JVM strategy.
Verify new optimized control is byte/record-identical to historic optimized before
combining. No inferred choices, no simulated timer decisions, no Android claims.
"""
from pathlib import Path
from collections import Counter,defaultdict
from itertools import combinations
from statistics import median
import gzip,json,hashlib,sys
OLD=Path(sys.argv[1]);NEW=Path(sys.argv[2]);OUT=Path(sys.argv[3])
OUT.mkdir(parents=True,exist_ok=True)
SHARDS=tuple(map(int,sys.argv[4].split(','))) if len(sys.argv)>4 else tuple(range(4))
assert SHARDS and len(set(SHARDS))==len(SHARDS) and all(n in range(4) for n in SHARDS)
V=('D168','D169','QUARTIC','LINEAR','PRESERVE')
def file(n,v,kind):
 old=OLD/f'utility-four-engine-shard-{n}'
 new=NEW/f'planning-preference-shard-{n}'
 if v=='PRESERVE':return new/'preserve'/f'UNIFIED-{kind}.jsonl.gz'
 if v=='CONTROL':return new/'optimized'/f'UNIFIED-{kind}.jsonl.gz'
 if v=='QUARTIC':return old/f'UNIFIED-{kind}.jsonl.gz'
 if v=='LINEAR':return old/'linear'/f'UNIFIED-{kind}.jsonl.gz'
 return old/f'{v}-{kind}.jsonl.gz'
def read(n,v,k):
 with gzip.open(file(n,v,k),'rt') as f:
  for l in f:yield json.loads(l)
def digest(x):return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).hexdigest()
def decomp_sha(f):
 h=hashlib.sha256()
 with gzip.open(f,'rb') as g:
  for b in iter(lambda:g.read(1<<20),b''):h.update(b)
 return h.hexdigest()
def reg(p):return p['kind']=='POSE' and p.get('source')=='REGULAR'
def shape(s):return tuple((p['kind'],p['duration'],p.get('source'),p.get('group'),p.get('ordinal')) for p in s['phases'])
def timeline_summary(e):
 s=e['after'];target=(e.get('target') or {}).get('id')
 i=next((i for i,p in enumerate(s['phases']) if p['id']==target),None)
 suffix=s['phases'][i:] if i is not None else []
 rd=[p['duration'] for p in suffix if reg(p)]
 upcoming=[p['duration'] for p in suffix if reg(p) and p['start']*1000>=s['cursor_ms']]
 structure=[(p['kind'],p.get('source'),p.get('group'),p.get('ordinal'),p['id'] if p['kind']=='SPECIAL_BREAK' else None,None if reg(p) else p['duration']) for p in suffix]
 return (target,rd,upcoming,structure,sum(p['kind']=='SHORT_BREAK' and p.get('group') is None for p in suffix))
def ev(n,v):
 es={};occ=Counter()
 for e in read(n,v,'events'):
  if e['type']!='action' or e['input']['action']=='PAUSE':continue
  k=(e['script'],digest(e['input']));occ[k]+=1;k+=(occ[k],)
  es[k]={'pre':digest(e['before']),'status':e['status'],'post':digest(e['after']),'act':e['input']['action'],'physical':e['physical_ms'],'timeline':shape(e['after']),'plan':timeline_summary(e)}
 return es
def qnum(P,ds):return sum(4*x**3*P-3*x**4 for d in ds for x in [max(0,P-abs(d-P))])
def prefix(P,ds):
 n=0
 for d in ds:
  if d!=P:break
  n+=1
 return n
def describe(P,e,b):
 ti,rd,up,structure,rest=e['plan'];bt,bdr,bup,bst,brest=b['plan']
 q=qnum(P,rd);other=qnum(P,bdr)
 return {'same_target':ti==bt,'same_structure':structure==bst,'work_delta_s':sum(rd)-sum(bdr),
         'ordinary_delta':rest-brest,'prefix_delta':prefix(P,up)-prefix(P,bup),'first_full_nominal_delta':(int(up[0]==P) if up else 0)-(int(bup[0]==P) if bup else 0),
         'quarter_score_delta_pp':100*(q-other)/P**4,'quarter_score_delta_relative_pct':100*(q-other)/other if other else None,
         'first_duration':up[0] if up else None,'b_first_duration':bup[0] if bup else None,'plans':[rd,bdr]}
counts=defaultdict(Counter);by_action=defaultdict(lambda:defaultdict(Counter));ends=defaultdict(Counter);outcomes=defaultdict(Counter);matrix=Counter();control=[];changes=[];metric_rows=[]; common5=Counter()
valid={'FINISHED','USER_CHOICE_REQUIRED','PROVEN_BLOCKAGE'}
for n in SHARDS:
 # Check reference equivalence strictly; do not aggregate if actual optimized drifted.
 audit={'shard':n}
 for kind in ('runs','events'):
  a,b=file(n,'QUARTIC',kind),file(n,'CONTROL',kind)
  sha1,sha2=decomp_sha(a),decomp_sha(b)
  same=sha1==sha2
  if not same:
   sentinel=object()
   from itertools import zip_longest
   same=all(x==y for x,y in zip_longest(read(n,'QUARTIC',kind),read(n,'CONTROL',kind),fillvalue=sentinel))
  audit[kind]={'old_uncompressed_sha256':sha1,'new_uncompressed_sha256':sha2,'identical_records':same}
  if not same:
   (OUT/'baseline-control-mismatch.json').write_text(json.dumps(control+[audit],indent=2))
   raise AssertionError(f'Default optimized drifted, shard {n} {kind}; do not combine')
 control.append(audit)
 runs={v:{r['script']:r for r in read(n,v,'runs')} for v in V}
 ids=set(runs[V[0]])
 assert len(ids)==1000 and all(set(runs[v])==ids for v in V)
 for k in ids:
  a=runs[V[0]][k]
  for v in V:
   b=runs[v][k]
   assert all(a[x]==b[x] for x in ('seed','profile','example','input'))
   assert not b.get('fault') and isinstance(b.get('violations'),list) and not b['violations']
   assert b['outcome'] in valid,(v,k,b['outcome'])
   outcomes[v][b['outcome']]+=1
  matrix[runs['QUARTIC'][k]['outcome'],runs['PRESERVE'][k]['outcome']]+=1
 events={v:ev(n,v) for v in V}
 for pv in list(combinations(V,2))+[V]:
  key='__'.join(pv);c=counts[key]
  for k in set.intersection(*(set(events[v]) for v in pv)):
   es=[events[v][k] for v in pv];a=es[0]
   def add(k):c[k]+=1;by_action[key][a['act']][k]+=1
   add('matched')
   if len(set(e['pre'] for e in es))!=1:continue
   add('same_pre')
   if len(set(e['status'] for e in es))!=1:add('different_status')
   elif len(set(e['post'] for e in es))==1:
    add('exact_same_result')
    if a['status']=='ACCEPTED':add('accepted_exact_same')
   else:
    add('same_status_different_state')
    if a['status']=='ACCEPTED':add('accepted_different_state')
    if len(set(e['timeline'] for e in es))!=1:add('different_timeline')
   if 'PRESERVE' in pv and len(pv)==2 and all(e['status']=='ACCEPTED' for e in es) and a['post']!=es[1]['post']:
    p=1500 if k[0][0] in 'AB' else 840
    d=describe(p,es[1],es[0]);d.update(pair=key,script=k[0],occurrence=k[-1],action=a['act'],physical_ms=a['physical'])
    metric_rows.append(d)
   if pv==V and all(e['status']=='ACCEPTED' for e in es):
    sigs=[];pat=''
    for e in es:
     if e['post'] not in sigs:sigs.append(e['post'])
     pat+=str(sigs.index(e['post']))
    common5[pat]+=1
  for k in ids:
   rs=[runs[v][k] for v in pv]
   if len(set(r['outcome'] for r in rs))==1:ends[key]['same_outcome']+=1
   if all(r['outcome']=='FINISHED' for r in rs):
    ends[key]['common_finished']+=1
    if len(set(r['final']['observed_work_s'] for r in rs))==1:ends[key]['same_actual_work']+=1
    if len(set(shape(r['final']) for r in rs))==1:ends[key]['same_final_timeline']+=1
 print('verified shard',n,flush=True)
def sig(x):return 'positive' if x>0 else 'negative' if x<0 else 'zero'
metrics={}
for b in V[:-1]:
 k=b+'__PRESERVE';rows=[r for r in metric_rows if r['pair']==k];s=[r for r in rows if r['same_structure'] and r['same_target'] and r['work_delta_s']==0]
 metrics[k]={'changed_accepted':len(rows),'same_structure_work':len(s),'prefix_direction_all':dict(Counter(sig(r['prefix_delta']) for r in rows)),
             'prefix_direction_same_structure':dict(Counter(sig(r['prefix_delta']) for r in s)),
             'work_direction_all':dict(Counter(sig(r['work_delta_s']) for r in rows)),
             'ordinary_direction_all':dict(Counter(sig(r['ordinary_delta']) for r in rows)),
             'quartic_score_direction_same_structure':dict(Counter(sig(r['quarter_score_delta_pp']) for r in s)),
             'median_relative_quartic_score_delta_same_structure':median(x) if (x:=[r['quarter_score_delta_relative_pct'] for r in s if r['quarter_score_delta_relative_pct'] is not None]) else None}
result={'historical_run':50463737678,'current_native_runs':2000*len(SHARDS),'historical_actual_runs':4000*len(SHARDS),'new_strategy_actual_runs':1000*len(SHARDS),'shards':SHARDS,'historical_optimized_control_audit':control,
        'scripts_per_variant':1000*len(SHARDS),'outcomes':outcomes,'pairs':{k:{'counts':c,'by_action':by_action[k],'outcomes':ends[k]} for k,c in counts.items()},
        'quartic_to_preserve_outcomes':[{'optimized':a,'preserve':b,'n':n} for (a,b),n in sorted(matrix.items())],
        'accepted_common_five_patterns':common5,'changed_plan_metrics':metrics}
(OUT/'five-engine-results.json').write_text(json.dumps(result,indent=2))
with gzip.open(OUT/'changed-accepted-plan-metrics.json.gz','wt') as f:json.dump(metric_rows,f,separators=(',',':'))
print(json.dumps({'outcomes':outcomes,'changed_plan_metrics':metrics,'control_verified':len(control)},indent=2))
