"""Active opt-in config; assess actual safety and report changed/unknown outcomes; do not claim historical byte identity."""
import collections,gzip,json,sys
from pathlib import Path
r=Path(sys.argv[1])
def read(v,n):
 with gzip.open(r/v/f'UNIFIED-{n}.jsonl.gz','rt') as f:
  for l in f:yield json.loads(l)
runs={v:{x['script']:x for x in read(v,'runs')} for v in ('optimized','preserve')}
a,b=runs.values()
assert len(a)==len(b)==1000 and set(a)==set(b)
result={}
for k,x in a.items():
 assert all(x[f]==b[k][f] for f in ('seed','profile','example','input'))
for v,rs in runs.items():
 counts=collections.Counter(z['outcome'] for z in rs.values())
 faults=[k for k,z in rs.items() if z.get('fault')]
 violations=[k for k,z in rs.items() if z.get('violations')]
 unknown=[(k,z['outcome'],z.get('reason')) for k,z in rs.items() if z['outcome'] not in {'FINISHED','USER_CHOICE_REQUIRED','PROVEN_BLOCKAGE'}]
 es=list(read(v,'events'))
 result[v]={'runs':len(rs),'events':len(es),'outcomes':dict(counts),'fault_count':len(faults),'violation_count':len(violations),'unknown_count':len(unknown),'faults':faults,'violations':violations,'unknown':unknown}
(r/'active-replay-summary.json').write_text(json.dumps(result,indent=2))
print(json.dumps({v:{k:n for k,n in z.items() if k not in ('unknown','faults','violations')} for v,z in result.items()},indent=2))
assert all(z['fault_count']==0 and z['violation_count']==0 for z in result.values()), 'native invariant/exception failure; see raw logs'
assert all(z['unknown_count']==0 for z in result.values()), 'unresolved active configuration route; see raw logs'
