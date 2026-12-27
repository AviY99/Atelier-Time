from pathlib import Path
import gzip,json,collections,itertools,hashlib
V=('D168','D169','QUARTIC','LINEAR')
def digest(o):return hashlib.sha256(json.dumps(o,sort_keys=True,separators=(',',':')).encode()).hexdigest()
def signature(e):return (e['status'],digest(e['after']))
def timeline(s):
 return tuple((p['kind'],p['duration'],p.get('source'),p.get('group'),p.get('ordinal')) for p in s['phases'])
def read(root,v):
 p=root/('linear/UNIFIED-events.jsonl.gz' if v=='LINEAR' else 'UNIFIED-events.jsonl.gz' if v=='QUARTIC' else v+'-events.jsonl.gz')
 occ=collections.Counter();es={}
 with gzip.open(p,'rt') as f:
  for l in f:
   e=json.loads(l)
   if e['type']!='action' or e['input']['action']=='PAUSE':continue
   q=(e['script'],digest(e['input']));k=q+(occ[q],);occ[q]+=1
   # retain compact summaries
   def suffix(s):
    return [(p['kind'],p['duration']) for p in s['phases'] if p['end']*1000>s['cursor_ms']]
   options=[{k:x for k,x in o.items() if k!='id'} for o in e['options']]
   es[k]=dict(pre=digest(e['before']),sig=signature(e),plan=(e['status'],timeline(e['after'])),act=e['input']['action'],input=e['input'],status=e['status'],reason=e['reason'],before=suffix(e['before']),after=suffix(e['after']),options=options if e['status']=='USER_CHOICE_REQUIRED' else [],clock=e['before']['clock_ms'],phase=e['before']['phase'],physical_ms=e['physical_ms'])
 return es
groups=collections.Counter();plan_groups=collections.Counter();plan_accepted=collections.Counter();ac=collections.defaultdict(collections.Counter);accepted=collections.Counter();examples=collections.defaultdict(list)
qloptions=collections.Counter();qltrans=collections.Counter()
for n in range(4):
 root=Path(f'utility-four-engine-shard-{n}')
 es={v:read(root,v) for v in V}
 for k in set.intersection(*(set(es[v]) for v in V)):
  ee=[es[v][k] for v in V]
  if len(set(e['pre'] for e in ee))!=1:continue
  pattern=[]; sigs=[]
  for e in ee:
   if e['sig'] not in sigs:sigs.append(e['sig'])
   pattern.append(str(sigs.index(e['sig'])))
  plan=[]
  plan_sigs=[]
  for e in ee:
   if e['plan'] not in plan_sigs:plan_sigs.append(e['plan'])
   plan.append(str(plan_sigs.index(e['plan'])))
  plan_pat=''.join(plan)
  plan_groups[plan_pat]+=1
  if all(e['status']=='ACCEPTED' for e in ee):plan_accepted[plan_pat]+=1
  pat=''.join(pattern);groups[pat]+=1;ac[pat][ee[0]['act']]+=1
  if all(e['status']=='ACCEPTED' for e in ee):accepted[pat]+=1
  if len(examples[pat])<25 or k[0]=='B-0063':
   examples[pat].append((k[0],ee))
 for k in es['QUARTIC'].keys()&es['LINEAR'].keys():
  q,l=[es[v][k] for v in ('QUARTIC','LINEAR')]
  if q['pre']!=l['pre']:continue
  qltrans[(q['status'],l['status'])]+=1
  if q['status']==l['status']=='USER_CHOICE_REQUIRED':
   def opts(e):return sorted(digest(x) for x in e['options'])
   qloptions['both_choice']+=1
   qloptions['same_option_sets' if opts(q)==opts(l) else 'different_option_sets']+=1
   if q['sig']==l['sig']:qloptions['same_post']+=1
 print('shard',n,flush=True)
print('TIMELINE',plan_groups,'ACCEPTED TIMELINE',plan_accepted);print('GROUPS',groups,'ACCEPTED',accepted,'BY_ACTION',dict(ac));print('QL OPTIONS',qloptions,'TRANS',qltrans)
json.dump({'groups':groups,'accepted':accepted,'plan_groups':plan_groups,'plan_accepted':plan_accepted,'by_action':dict(ac),'examples':examples,'qloptions':qloptions},open('same-pre-patterns.json','w'))
