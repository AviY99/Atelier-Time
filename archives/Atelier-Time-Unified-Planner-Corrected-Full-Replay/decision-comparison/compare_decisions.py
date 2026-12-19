from pathlib import Path
import gzip,json,collections,hashlib,itertools
root=Path('stage34compare')
V=('D168','D169','UNIFIED')
P=[(a,b) for a,b in itertools.combinations(V,2)]+[V]
def dig(x):return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).digest()
def shape(s):return tuple((p['kind'],p['duration'],p.get('source'),p.get('group'),p.get('ordinal')) for p in s['phases'])
def workshape(s):return tuple(p['duration'] for p in s['phases'] if p['kind']=='POSE' and p.get('source')=='REGULAR')
def specials(s):return tuple((p['start'],p['duration']) for p in s['phases'] if p['kind']=='SPECIAL_BREAK')
def info(e):
 a,b=e['before'],e['after']
 return dict(status=e['status'],warning=e['warning'],reason=e['reason'],before=dig(a),after=dig(b),shape=shape(b),work=workshape(b),special=specials(b),target=dig(e['target']),input_action=e['input']['action'],time=e['physical_ms'], options=e.get('options'),example=e['script'])
total={p:collections.Counter() for p in P};by={p:collections.defaultdict(collections.Counter) for p in P};statuses={p:collections.Counter() for p in P};init={p:collections.Counter() for p in P}; initialBy={p:collections.Counter() for p in P}; examples={p:{} for p in P}; final={p:collections.Counter() for p in P};whole={p:collections.Counter() for p in P}
for folder in sorted(root.glob('native-replay-shard-*')):
 if not folder.is_dir():continue
 ev={}; start={}; runs={}
 for v in V:
  eventpath=next(folder.rglob(v+'-events.jsonl.gz'))
  c=collections.Counter(); m={}; initial={}
  with gzip.open(eventpath,'rt') as f:
   for l in f:
    e=json.loads(l)
    if e['type']=='initial':
     initial[e['script']] = (dig(e['state']),dig(e['signature']),shape(e['state']))
    if e['type']!='action':continue
    k=(e['script'],dig(e['input'])); n=c[k];c[k]+=1;m[k+(n,)]=info(e)
  ev[v]=m;start[v]=initial
  with gzip.open(next(folder.rglob(v+'-runs.jsonl.gz')),'rt') as f:
   runs[v]={r['script']:r for r in map(json.loads,f)}
 for p in P:
  n=total[p];b=by[p]; st=statuses[p]
  keys=set.intersection(*(set(ev[v]) for v in p))
  n['matched']+=len(keys)
  for k in keys:
   z=[ev[v][k] for v in p]; act=z[0]['input_action']; assert all(x['input_action']==act for x in z)
   ac=b[act]
   def add(s):n[s]+=1;ac[s]+=1
   def eq(field):return all(x[field]==z[0][field] for x in z)
   add('matched_events')
   if eq('status'):add('same_status_all')
   if not eq('before'):continue
   add('same_pre')
   st[(act,)+tuple(x['status'] for x in z)]+=1
   if not eq('status'):
    add('different_status_same_pre')
    if all(x['status']=='ACCEPTED' for x in z[:-1]) and z[-1]['status']!='ACCEPTED':
     add('last_not_accepted_others_accept')
    key=('status',act,tuple(x['status'] for x in z))
    examples[p].setdefault(key,(k[0],z[0]['time'],tuple(x['reason'] for x in z)))
    continue
   add('same_status_same_pre')
   if z[0]['status']=='ACCEPTED':add('accepted_same_pre')
   if eq('after'):
    add('same_full_after')
    if z[0]['status']=='ACCEPTED':add('accepted_same_full_after')
   else:
    add('different_after_same_status')
    if z[0]['status']=='ACCEPTED':add('accepted_different_full_after')
   if eq('shape'):
    add('same_timeline_same_status')
    if z[0]['status']=='ACCEPTED':add('accepted_same_timeline')
   else:
    add('different_timeline_same_status')
    if z[0]['status']=='ACCEPTED':add('accepted_different_timeline')
    if not eq('work'):add('different_workshape')
    if not eq('special'):add('different_special')
    if not eq('work') and not eq('special'):add('different_both')
    if len(set(len(x['work']) for x in z))>1:add('different_regular_count')
    key=('timeline',act)
    examples[p].setdefault(key,(k[0],z[0]['time'],[(x['work'],x['special']) for x in z]))
  for i in start[p[0]]:
   z=[start[v][i] for v in p]
   for idx,l in enumerate(('initial_state','signature','shape')):
    if all(x[idx]==z[0][idx] for x in z):init[p][l]+=1;initialBy[p][(i[0],l)]+=1
   zz=[runs[v][i] for v in p]
   if all(r['outcome']=='FINISHED' for r in zz):
    final[p]['common_finished']+=1
    fs=[r['final'] for r in zz]
    if all(shape(s)==shape(fs[0]) for s in fs):final[p]['same_final_shape']+=1
    if all(s['observed_work_s']==fs[0]['observed_work_s'] for s in fs):final[p]['same_observed_work']+=1
    if all(s==fs[0] for s in fs):final[p]['same_final_state']+=1
 # compare raw result to archived pair counts per shard later in totals
 print(folder.name, 'done',flush=True)
for p in P:
 print('\nPAIR',p,'initial',dict(init[p]),'initial shape by A-D',dict(initialBy[p]),'final',dict(final[p]))
 print('TOTAL',dict(total[p]))
 print('BY ACTION', {act:dict(c) for act,c in sorted(by[p].items())})
 print('STATUS_DIFF', {str(k):v for k,v in sorted(statuses[p].items()) if len(set(k[1:]))>1})
 print('EXAMPLES',str(examples[p])[:9000])
# output structured valid json
out={'pairs':{'__'.join(p):{'counts':dict(total[p]),'by_action':{a:dict(c) for a,c in by[p].items()},'status_transitions':[{'action':k[0],'statuses':k[1:],'count':n} for k,n in statuses[p].items()],'initial':dict(init[p]),'initial_by_example':[{'example':k[0],'metric':k[1],'count':n} for k,n in initialBy[p].items()],'final':dict(final[p]),'examples':[{'kind':str(k),'example':v} for k,v in examples[p].items()]} for p in P}}
(root/'decision-comparison.json').write_text(json.dumps(out,indent=2))
