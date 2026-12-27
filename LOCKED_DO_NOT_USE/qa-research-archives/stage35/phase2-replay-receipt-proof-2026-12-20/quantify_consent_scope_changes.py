import zipfile,gzip,json,collections,re
def rows(z,v):
 return (json.loads(x) for x in gzip.decompress(z.read(f'preference-replay-evidence/{v}/UNIFIED-events.jsonl.gz')).splitlines())
def norm(e):
 return [dict((k,v) for k,v in x.items() if k!='id') for x in e.get('options') or []]
def tally(options,c):
 c['total']+=len(options)
 for o in options:
  req=o.get('required')
  if req is None:c['compact_or_nonmaterialized']+=1;continue
  c['materialized']+=1
  if 'replay=true' in req:c['replay']+=1
  if 'risk={}' not in req:c['additional_risk']+=1
  if 'relations=[]' not in req:c['additional_relation']+=1
  if 'reentry=true' in req:c['additional_reentry']+=1
  if o.get('mode')!='EVEN':c['different_ending_mode']+=1
  if 'replay=true' in req and 'risk={}' in req and 'relations=[]' in req and 'reentry=false' in req:c['replay_only']+=1
counts={v:{'old':collections.Counter(),'new':collections.Counter(),'retained_plan_membership':collections.Counter()} for v in ('optimized','preserve')}
for s in range(4):
 with zipfile.ZipFile(f'phase2-evidence/final-phase2-strategy-replay-shard-{s}.zip') as a,zipfile.ZipFile(f'phase2-evidence/phase2-replay-receipt-proof-shard-{s}.zip') as b:
  for v in counts:
   x,y=([e for e in rows(z,v) if e['type']=='action'] for z in (a,b))
   for u,w in zip(x,y):
    if norm(u)==norm(w):continue
    old,new=norm(u),norm(w)
    tally(old,counts[v]['old']);tally(new,counts[v]['new'])
    counts[v]['retained_plan_membership']['in_old_norm']+=sum(t in old for t in new)
    counts[v]['retained_plan_membership']['not_in_old_norm']+=sum(t not in old for t in new)
print(json.dumps(counts,indent=2))
