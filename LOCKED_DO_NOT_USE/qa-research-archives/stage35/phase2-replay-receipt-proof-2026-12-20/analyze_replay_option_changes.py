import zipfile,gzip,json,collections
def rows(z,v):
 return (json.loads(x) for x in gzip.decompress(z.read(f'preference-replay-evidence/{v}/UNIFIED-events.jsonl.gz')).splitlines())
def opt(e):
 return [dict((k,v) for k,v in x.items() if k!='id') for x in e.get('options') or []]
summary=collections.defaultdict(collections.Counter)
examples={}
for s in range(4):
 with zipfile.ZipFile(f'phase2-evidence/final-phase2-strategy-replay-shard-{s}.zip') as a,zipfile.ZipFile(f'phase2-evidence/phase2-replay-receipt-proof-shard-{s}.zip') as b:
  for v in ['optimized','preserve']:
   x,y=([e for e in rows(z,v) if e['type']=='action'] for z in (a,b))
   assert len(x)==len(y)
   for u,w in zip(x,y):
    assert (u['script'],u['sequence'],u['before'],u['after'],u['status'])==(w['script'],w['sequence'],w['before'],w['after'],w['status'])
    o,p=opt(u),opt(w)
    if o==p:continue
    c=summary[v]
    c['total']+=1;c['action='+u['input']['action']]+=1
    c['status='+u['status']]+=1
    c['old_count='+str(len(o))+' new_count='+str(len(p))]+=1
    if collections.Counter(map(lambda z:json.dumps(z,sort_keys=True),o))==collections.Counter(map(lambda z:json.dumps(z,sort_keys=True),p)):c['order_only']+=1
    else:c['membership_or_payload_changed']+=1
    scopes=lambda z:tuple(sorted(collections.Counter(t.get('scope','PROOF') for t in z).items()))
    key=str((scopes(o),scopes(p)));c['scope_counts='+key]+=1
    if key not in examples:examples[key]={'strategy':v,'script':u['script'],'sequence':u['sequence'],'old':o,'new':p}
with open('phase2-evidence/option-change-examples.json','w') as f:json.dump(examples,f,indent=2)
print(json.dumps({v:dict(c) for v,c in summary.items()},indent=2))
