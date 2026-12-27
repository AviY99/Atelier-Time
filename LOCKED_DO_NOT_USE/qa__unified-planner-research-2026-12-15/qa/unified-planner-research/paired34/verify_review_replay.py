"""Cross-check focused native replay against first 22 engineering inputs."""
import argparse,collections,gzip,json,pathlib
ap=argparse.ArgumentParser();ap.add_argument('new',type=pathlib.Path);ap.add_argument('arithmetic',type=pathlib.Path);ap.add_argument('old',type=pathlib.Path,nargs='+');a=ap.parse_args()
pred={x['script']:x for x in json.loads(a.arithmetic.read_text())};assert len(pred)==22
variants=['D168','D169','UNIFIED'];old={v:collections.defaultdict(list) for v in variants};oldrun={v:{} for v in variants}
def rows(p):
 with gzip.open(p,'rt') as f:
  yield from map(json.loads,f)
for d in a.old:
 for v in variants:
  for r in rows(d/f'{v}-runs.jsonl.gz'):
   if r['script'] in pred:oldrun[v][r['script']]=r
  for e in rows(d/f'{v}-events.jsonl.gz'):
   if e['script'] in pred:old[v][e['script']].append(e)
checks=0; outcomes=collections.Counter(); changed=[]
for v in variants:
 new=collections.defaultdict(list)
 for e in rows(a.new/f'{v}-events.jsonl.gz'):new[e['script']].append(e)
 for r in rows(a.new/f'{v}-runs.jsonl.gz'):
  i=r['script'];assert i in pred and r['input']==oldrun[v][i]['input'] and not r['violations'] and r['fault'] is None;checks+=4
  if v!='UNIFIED':
   assert r==oldrun[v][i] and new[i]==old[v][i];checks+=2;continue
  original=old[v][i];k=next(n for n,x in enumerate(original) if x.get('status')=='ENGINEERING_REVIEW');former=original[k];current=new[i][k]
  assert new[i][:k]==original[:k] and former['before']==current['before'] and former['input']==current['input'] and former['target']==current['target'];checks+=4
  b=current['before'];t=current['target'];pr=pred[i];outcomes[current['status']]+=1
  if pr['classification']=='EXACT_ZERO':
   assert current['status']=='ACCEPTED' and current['after']['status']=='RUNNING';checks+=2
   after=current['after'];ix=next(n for n,p in enumerate(b['phases']) if p['id']==t['id'])
   assert after['phases'][:ix+1]==b['phases'][:ix+1] and after['phase']==t;checks+=2
   assert len(after['phases'])==ix+1+sum(p['kind']=='SUMMARY' for p in b['phases']);checks+=1
   assert after['deadline_ms']==b['deadline_ms'] and after['cursor_ms']==b['cursor_ms'] and after['observed_work_s']==b['observed_work_s'];checks+=3
   def history(z):return [{**p, 'id':None if p['kind'] is None else p['id']} for p in z['fragments'] if p['observed']]
   assert history(after)==history(b);checks+=1
  else:
   assert current['status']=='PROVEN_BLOCKAGE' and current['after']==b;checks+=2
   proof=current['options'][0];assert proof['available_ms']==b['deadline_ms']-b['clock_ms'] and proof['lower_bound_ms']==sum(c['ms'] for c in proof['charges']);checks+=2
   if pr['classification']=='POSITIVE_NO_CYCLE':
    assert proof['exact_gap_s']==pr['gap_s'] and 0<proof['exact_gap_s']<proof['next_cycle_s']==360;checks+=2
   else:
    assert proof['lower_bound_ms']==pr['lower_ms'] and proof['lower_bound_ms']>proof['available_ms'];checks+=2
  changed.append({'id':i,'from':former['status'],'to':current['status'],'final':r['outcome']})
assert len(changed)==22
print('independent_actual_replay_checks',checks,'outcomes_at_prior_stop',dict(outcomes),'final_outcomes',dict(collections.Counter(x['final'] for x in changed)))
print(json.dumps(changed,indent=2))
