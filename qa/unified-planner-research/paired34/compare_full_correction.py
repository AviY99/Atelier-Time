"""Compare full rerun against frozen evidence: exact before/after and inputs.
No outcome assumptions for genuine choice branches; expose unexpected deltas."""
import argparse,collections,gzip,json,pathlib
p=argparse.ArgumentParser();p.add_argument('old',type=pathlib.Path);p.add_argument('new',type=pathlib.Path);p.add_argument('arithmetic',type=pathlib.Path);a=p.parse_args()
expected={r['script']:r for r in json.loads(a.arithmetic.read_text())};checks=0;changes=[];unexpected=[];strengthened=[]
def rows(d,v,k):
 with gzip.open(d/f'{v}-{k}.jsonl.gz','rt') as f:yield from map(json.loads,f)
def events(d,v):
 out=collections.defaultdict(list)
 for x in rows(d,v,'events'):out[x['script']].append(x)
 return out
for v in ('D168','D169','UNIFIED'):
 old={r['script']:r for r in rows(a.old,v,'runs')};new={r['script']:r for r in rows(a.new,v,'runs')};assert old.keys()==new.keys();checks+=1
 oe=events(a.old,v);ne=events(a.new,v)
 for i,x in old.items():
  y=new[i];assert x['input']==y['input'] and x['seed']==y['seed'];checks+=2
  if x==y and oe[i]==ne[i]:checks+=2;continue
  if v=='UNIFIED' and i not in expected and x==y and len(oe[i])==len(ne[i]):
   diff=[(l,r) for l,r in zip(oe[i],ne[i]) if l!=r]
   if len(diff)==1:
    l,r=diff[0]
    if l.get('status')==r.get('status')=='PROVEN_BLOCKAGE' and {k:v for k,v in l.items() if k!='options'}=={k:v for k,v in r.items() if k!='options'}:
     oldpr,newpr=l['options'][0],r['options'][0]
     if oldpr['proof']==newpr['proof']=='FIXED_TIME_MINIMUM_EXCEEDS_PHYSICAL_REMAINING' and oldpr['available_ms']==newpr['available_ms'] and all(c in newpr['charges'] for c in oldpr['charges']):
      extra=[c for c in newpr['charges'] if c not in oldpr['charges']]
      assert all(c['rule'] in ('RESUME_FIXED_SPECIAL_ORDINAL','ALTERNATING_REQUIRED_REST_WORK') for c in extra)
      assert newpr['lower_bound_ms']==oldpr['lower_bound_ms']+sum(c['ms'] for c in extra)>oldpr['lower_bound_ms']>oldpr['available_ms']
      strengthened.append(i);checks+=5;continue
  if v!='UNIFIED' or i not in expected:
   unexpected.append({'variant':v,'id':i,'from':x['outcome'],'to':y['outcome'],'same_run':x==y,'first_changed_event':next((j for j,(l,r) in enumerate(zip(oe[i],ne[i])) if l!=r),None)});continue
  k=next(j for j,r in enumerate(oe[i]) if r.get('status')=='ENGINEERING_REVIEW')
  assert oe[i][:k]==ne[i][:k] and oe[i][k]['before']==ne[i][k]['before'];checks+=2
  prediction='ACCEPTED' if expected[i]['classification']=='EXACT_ZERO' else 'PROVEN_BLOCKAGE'
  assert ne[i][k]['status']==prediction;checks+=1
  changes.append({'id':i,'from':x['outcome'],'to':y['outcome'],'stop_action':prediction})
print('proof_correction_comparison',json.dumps({'checks':checks,'expected_deltas':len(changes),'unexpected_deltas':len(unexpected),'strengthened_proofs':len(strengthened),'strengthened_ids':strengthened,'deltas':changes,'unexpected':unexpected},ensure_ascii=False))
assert not unexpected
assert len(changes)==len(set(expected)&set(old))
