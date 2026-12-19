"""Check actual native JVM records and compare exact same prior states."""
import collections,gzip,json,sys,hashlib
from pathlib import Path
r=Path(sys.argv[1])
def read(v,n):
 with gzip.open(r/v/f'UNIFIED-{n}.jsonl.gz','rt') as f:
  for l in f:yield json.loads(l)
def sha(x):return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).hexdigest()
runs={v:{x['script']:x for x in read(v,'runs')} for v in ('optimized','preserve')}
a,b=runs.values()
assert len(a)==len(b)==1000 and set(a)==set(b)
valid={'FINISHED','USER_CHOICE_REQUIRED','PROVEN_BLOCKAGE'}
for k,x in a.items():
 y=b[k]
 assert all(x[f]==y[f] for f in ('seed','profile','example','input'))
 for z in (x,y):
  assert not z.get('fault') and isinstance(z.get('violations'),list) and not z['violations'],(k,z.get('fault'),z.get('violations'))
  assert z['outcome'] in valid,(k,z['outcome'],z.get('reason'))
def events(v):
 es={};occ=collections.Counter()
 for e in read(v,'events'):
  if e['type']!='action' or e['input']['action']=='PAUSE':continue
  k=(e['script'],sha(e['input']));occ[k]+=1;k+=(occ[k],)
  es[k]=(sha(e['before']),e['status'],sha(e['after']))
 return es
x,y=events('optimized'),events('preserve')
c=collections.Counter()
for k in x.keys()&y.keys():
 if x[k][0]!=y[k][0]:continue
 c['same_prior']+=1
 if x[k][1:] == y[k][1:]:c['same_result']+=1
 elif x[k][1]!=y[k][1]:c['different_status']+=1
 else:c['same_status_diff_state']+=1
 if x[k][1]==y[k][1]=='ACCEPTED':c['both_accepted']+=1
result={'runs':{v:dict(collections.Counter(z['outcome'] for z in s.values())) for v,s in runs.items()},'comparison':dict(c),'valid_scripts':len(a),'new_actual_runs':2*len(a),'faults':0,'reported_violations':0}
(r/'preference-shard-summary.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))

