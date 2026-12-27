"""Offline analysis only, of already executed native JVM replays.
Compares equal prior state + equal action/occurrence, never divergent histories.
No new engine, scoring weights, thresholds or product rules.
"""
from pathlib import Path
from collections import Counter,defaultdict
from statistics import median,mean
import gzip,json,hashlib,itertools,sys
ROOT=Path(sys.argv[1]) if len(sys.argv)>1 else Path('.')
V=('D168','D169','QUARTIC','LINEAR')
def dig(x):return hashlib.sha256(json.dumps(x,sort_keys=True,separators=(',',':')).encode()).hexdigest()
def isreg(p):return p['kind']=='POSE' and p.get('source')=='REGULAR'
def read(n,v):
 p=ROOT/f'utility-four-engine-shard-{n}'/('linear/UNIFIED-events.jsonl.gz' if v=='LINEAR' else 'UNIFIED-events.jsonl.gz' if v=='QUARTIC' else f'{v}-events.jsonl.gz')
 es={};occ=Counter()
 with gzip.open(p,'rt') as f:
  for l in f:
   e=json.loads(l)
   if e['type']!='action' or e['input']['action']=='PAUSE':continue
   k=(e['script'],dig(e['input']));occ[k]+=1;k+= (occ[k],)
   before=e['before'];after=e['after'];ph=after['phase'];cursor=after['cursor_ms']
   target=e['target'];targetid=target['id'] if target else None
   # For utility evidence match NativeStructuralRatio33 runtime: phases from selected target.
   target_idx=next((i for i,p in enumerate(after['phases']) if p['id']==targetid),None)
   active_idx=next((i for i,p in enumerate(after['phases']) if ph and p['id']==ph['id']),None)
   suffix=after['phases'][target_idx:] if target_idx is not None else []
   active=after['phases'][active_idx:] if active_idx is not None else []
   es[k]={'pre':dig(before),'status':e['status'],'action':e['input']['action'],'after':dig(after),
    'target':targetid,'activeid':ph['id'] if ph else None,'clock':after['clock_ms'],'deadline':after['deadline_ms'],'cursor':cursor,
    'active_offset':cursor-ph['start']*1000 if ph else None,
    'suffix':suffix,'active':active,'before_nominal_by_id':{p['id']:p['duration'] for p in before['phases'] if isreg(p)},
    'physical':e['physical_ms']}
 return es
def shape(p):return (p['kind'],p.get('source'),p.get('group'),None if isreg(p) else p['duration'])
def rs(e):return [p for p in e['suffix'] if isreg(p)]
def upcoming(e):return [p for p in e['active'] if isreg(p) and p['start']*1000>=e['cursor']]
def score_num(p,ds):
 return sum(4*x**3*p-3*x**4 for d in ds for x in [max(0,p-abs(d-p))])
def compare(k,q,b):
 P=1500 if k[0][0] in 'AB' else 840
 d=dict(script=k[0],occ=k[-1],action=q['action'],time_ms=q['physical'],p=P,
        remaining_s=(q['deadline']-q['clock'])/1000,
        target_same=q['target']==b['target'],target_active_both=(q['target']==q['activeid'] and b['target']==b['activeid']),
        full_result_same=q['after']==b['after'])
 qrs=rs(q);brs=rs(b);qd=[p['duration'] for p in qrs];bd=[p['duration'] for p in brs]
 d.update(q_d=qd,b_d=bd,work_delta=sum(qd)-sum(bd),q_ordinary=sum(p['kind']=='SHORT_BREAK' and p['group'] is None for p in q['suffix']),b_ordinary=sum(p['kind']=='SHORT_BREAK' and p['group'] is None for p in b['suffix']))
 d['q_score_num']=score_num(P,qd);d['b_score_num']=score_num(P,bd)
 d['gain_pp']=100*(d['q_score_num']-d['b_score_num'])/P**4
 d['gain_pct']=100*(d['q_score_num']-d['b_score_num'])/d['b_score_num'] if d['b_score_num'] else None
 d['pure']=(d['target_same'] and d['target_active_both'] and q['active_offset']==b['active_offset'] and bool(q['suffix']) and list(map(shape,q['suffix']))==list(map(shape,b['suffix'])) and sum(qd)==sum(bd))
 qu,bu=upcoming(q),upcoming(b)
 d['q_upcoming']=[p['duration'] for p in qu];d['b_upcoming']=[p['duration'] for p in bu]
 # Strongest user-facing signal: immediate next FULL regular session (not an already-started Resume)
 # is nominal in comparator but shorter in quartic, and at least one further regular session in quartic and comparator.
 d['first_early']=len(qu)>1 and len(bu)>1 and bu[0]['duration']==P and qu[0]['duration']<P
 # Strict structural cohort, ordinal pairing from the same target, no work/rest totals or topology differences.
 # Only compare not-started regular phases, with at least one later regular session.
 d['paired_early']=[]
 if d['pure'] and len(qu)==len(bu):
  for i,(a,c) in enumerate(zip(qu,bu)):
   if i<len(qu)-1 and c['duration']==P and a['duration']<P:
    d['paired_early'].append({'index':i,'later_sessions':len(qu)-i-1,'shorten_s':P-a['duration'],
          'prior_sameid_nominal':q['before_nominal_by_id'].get(a['id'])==P,
          'same_id':a['id']==c['id'],
          'remaining_at_start_s':(q['deadline']-q['clock'])/1000-(a['start']*1000-q['cursor'])/1000,
          'delay_from_decision_s':(a['start']*1000-q['cursor'])/1000})
 d['paired_early_any']=bool(d['paired_early'])
 d['first_short_s']=P-qu[0]['duration'] if d['first_early'] else None
 d['tail1_b_less']=bool(qd and bd and bd[-1]<qd[-1])
 d['tail2_b_both_less']=bool(len(qd)>=2 and len(bd)>=2 and all(x<y for x,y in zip(bd[-2:],qd[-2:])))
 d['tail2_b_sum_less']=bool(len(qd)>=2 and len(bd)>=2 and sum(bd[-2:])<sum(qd[-2:]))
 return d
def stat(x):
 x=sorted(z for z in x if z is not None)
 if not x:return None
 def pct(p):
  j=(len(x)-1)*p;i=int(j);return x[i]+(x[min(i+1,len(x)-1)]-x[i])*(j-i)
 return {'n':len(x),'min':x[0],'p10':pct(.1),'p25':pct(.25),'median':median(x),'p75':pct(.75),'p90':pct(.9),'max':x[-1],'mean':mean(x)}
def dist(x):return dict(Counter(x))
def summary(rows):
 pure=[r for r in rows if r['pure']]
 early=[r for r in rows if r['first_early']]
 pe=[r for r in pure if r['paired_early_any']]
 ep=[r for r in pe if r['paired_early'][0]['index']==0]
 first_phase=[r['paired_early'][0] for r in pe]
 def signs(rs):return dict(Counter('positive' if r['q_score_num']>r['b_score_num'] else 'negative' if r['q_score_num']<r['b_score_num'] else 'zero' for r in rs))
 return {'accepted_same_prior':len(rows),'different_full_result':sum(not r['full_result_same'] for r in rows),'pure':len(pure),'pure_different_full_result':sum(not r['full_result_same'] for r in pure),
 'nonpure_different_full_result':sum(not r['pure'] and not r['full_result_same'] for r in rows),
 'first_early_any_structure':len(early),'first_early_nonpure':sum(not r['pure'] for r in early),
 'pure_early_any':len(pe),'pure_early_first':len(ep),'unique_scripts_pure_early':len(set(r['script'] for r in pe)),'unique_scripts_first_early':len(set(r['script'] for r in ep)),
 'pure_early_by_example':dist(r['script'][0] for r in pe),'pure_early_by_action':dist(r['action'] for r in pe),
 'pure_early_shorten_first_s':stat(x['shorten_s'] for x in first_phase),'pure_early_shorten_all_s':stat(x['shorten_s'] for r in pe for x in r['paired_early']),
 'pure_early_first_start_remaining_s':stat(x['remaining_at_start_s'] for x in first_phase),'pure_early_first_start_delay_s':stat(x['delay_from_decision_s'] for x in first_phase),
 'pure_early_decision_remaining_s':stat(r['remaining_s'] for r in pe),'pure_early_later_sessions':dist(x['later_sessions'] for x in first_phase),
 'pure_early_first_was_nominal_and_same_id':sum(x['prior_sameid_nominal'] and x['same_id'] for x in first_phase),
 'pure_early_gain_pp':stat(r['gain_pp'] for r in pe),'pure_early_gain_relative_pct':stat(r['gain_pct'] for r in pe),'pure_early_gain_signs':signs(pe),
 'pure_early_tail_last_shorter_in_comparator':sum(r['tail1_b_less'] for r in pe),'pure_early_both_last2_shorter_in_comparator':sum(r['tail2_b_both_less'] for r in pe),'pure_early_last2_total_shorter_in_comparator':sum(r['tail2_b_sum_less'] for r in pe),
 'pure_early_2_or_more_later_sessions':sum(x['later_sessions']>=2 for x in first_phase),
 'pure_early_groups_by_nominal':{str(p):{'n':len(rr:=[r for r in pe if r['p']==p]),'cut_s':stat(r['paired_early'][0]['shorten_s'] for r in rr),'gain_pct':stat(r['gain_pct'] for r in rr),'remaining_s':stat(r['paired_early'][0]['remaining_at_start_s'] for r in rr)} for p in (840,1500)},
 'pure_early_remaining_bins':dist('0-30m' if x['remaining_at_start_s']<1800 else '30-60m' if x['remaining_at_start_s']<3600 else '60-90m' if x['remaining_at_start_s']<5400 else '90-120m' if x['remaining_at_start_s']<7200 else '120m+' for x in first_phase),
 'pure_early_first_shorten_s':stat(r['first_short_s'] for r in ep),
 'any_structure_first_early_gain_signs':signs(early),
 'same_target_active_count':sum(r['target_same'] and r['target_active_both'] for r in rows)
 }
groups=defaultdict(list)
for n in range(4):
 ev={v:read(n,v) for v in V}
 for label,variants in [('Q_vs_D168',('QUARTIC','D168')),('Q_vs_D169',('QUARTIC','D169')),('Q_vs_L',('QUARTIC','LINEAR')),('ALL4',V)]:
  for k in sorted(set.intersection(*(set(ev[v]) for v in variants))):
   es=[ev[v][k] for v in variants]
   if len(set(e['pre'] for e in es))!=1 or not all(e['status']=='ACCEPTED' for e in es):continue
   if label=='ALL4':
    for b in ('D168','D169','LINEAR'):
     groups['ALL4_Q_vs_'+b].append(compare(k,ev['QUARTIC'][k],ev[b][k]))
   else:groups[label].append(compare(k,es[0],es[1]))
 print('shard',n,flush=True)
result={k:summary(v) for k,v in groups.items()}
def event_key(r):return (r['script'],r['time_ms'],r['action'],r['occ'])
def early_sub(rs):return [r for r in rs if r['paired_early_any']]
def per_event(rs):
 e=early_sub(rs)
 return {
  'gain_bands_descriptive':dist('below_0' if r['gain_pct']<0 else '0_to_under_1_pct' if r['gain_pct']<1 else '1_to_under_5_pct' if r['gain_pct']<5 else '5_to_under_10_pct' if r['gain_pct']<10 else 'at_least_10_pct' for r in e),
  'first_shortened_phase_starts_now':sum(r['paired_early'][0]['delay_from_decision_s']==0 for r in e),
  'cut_over_5_min':sum(r['paired_early'][0]['shorten_s']>300 for r in e),
  'first_shortened_phase_starts_at_least_1h_before_deadline':sum(r['paired_early'][0]['remaining_at_start_s']>=3600 for r in e),
  'last_two_sessions_total_quartic_minus_comparator_s':stat(sum(r['q_d'][-2:])-sum(r['b_d'][-2:]) for r in e),
  'negative_gain_cases':[r for r in e if r['q_score_num']<r['b_score_num']],
  'selected_examples':[r for r in e if r['script'] in {'B-0063','A-0034','B-0789','A-0795'}]}
all4={k:{event_key(r):r for r in early_sub(groups[k])} for k in ('ALL4_Q_vs_D168','ALL4_Q_vs_D169','ALL4_Q_vs_LINEAR')}
common=set.intersection(*(set(v) for v in all4.values()))
supplement={'all_three_comparators_early_intersection':len(common),
  'same_first_early_ordinal':sum(len({v[k]['paired_early'][0]['index'] for v in all4.values()})==1 for k in common),
  'all_three_comparator_first_early':sum(all(v[k]['first_early'] for v in all4.values()) for k in common),
  'per_comparator':{k:per_event(rs) for k,rs in groups.items()},
  'all_three_comparator_early_event_keys':sorted(common)}
assert len(groups['ALL4_Q_vs_LINEAR'])==1604 and len(groups['Q_vs_L'])==4039 and len(groups['Q_vs_D168'])==1610 and len(groups['Q_vs_D169'])==1610
assert len(common)==534

for k,v in result.items():
 print(k,json.dumps(v))
out=ROOT/'early-shortening-results.json'
out.write_text(json.dumps({'run':50463737678,'source':'83c0ed6d7efbf79462645dda3d92d58d4a3bb418','summary':result,'supplement':supplement,'method':'Exact prior state and action input/occurrence, both accepted, PAUSE excluded. Utility of full planned regular sessions from selected target, as NativeStructuralRatio33; not observed human efficacy. Pure = same selected target is current phase after action, same offset, same ordered phase types/source/group, same nonregular phase durations, same total regular work. Early = full upcoming regular session nominal in comparator, shorter in quartic, with >=1 subsequent regular session; ordinal aligned in pure cohort. Descriptive bins only, not product thresholds.'},indent=2))
with gzip.open(ROOT/'early-shortening-events.json.gz','wt') as f:json.dump(groups,f,separators=(',',':'))
