import zipfile,gzip,json,collections,sys
def rows(z,v,k):
 return [json.loads(x) for x in gzip.decompress(z.read(f'preference-replay-evidence/{v}/UNIFIED-{k}.jsonl.gz')).splitlines()]
def stable(x):return json.dumps(x,sort_keys=True,separators=(',',':'))
def match_actions(z,v):
 out={};occ=collections.Counter()
 for e in rows(z,v,'events'):
  if e['type']!='action' or e['input']['action']=='PAUSE':continue
  k=(e['script'],stable(e['input']));occ[k]+=1;k+=(occ[k],)
  out[k]=e
 return out
def semantic_options(e):
 return [dict((k,v) for k,v in x.items() if k!='id') for x in (e.get('options') or [])]
p=sys.argv[1]
totals={v:collections.Counter() for v in ('optimized','preserve')}
transitions={v:collections.Counter() for v in totals}
affected={v:collections.Counter() for v in totals}
for s in range(4):
 with zipfile.ZipFile(f'phase2-evidence/final-phase2-strategy-replay-shard-{s}.zip') as old,zipfile.ZipFile(f'phase2-evidence/{p}-{s}.zip') as new:
  for v,c in totals.items():
   a,b=[{x['script']:x for x in rows(z,v,'runs')} for z in (old,new)]
   assert set(a)==set(b) and len(a)==1000
   c['paths']+=len(a);c['exact_trajectory']+=sum(a[k]==b[k] for k in a)
   for k in a:
    assert all(a[k][f]==b[k][f] for f in ('seed','profile','example','input'))
    if a[k]['outcome']!=b[k]['outcome']:transitions[v][a[k]['outcome']+' -> '+b[k]['outcome']]+=1
   x,y=[match_actions(z,v) for z in (old,new)]
   c['old_actions']+=len(x);c['new_actions']+=len(y)
   for k in x.keys()&y.keys():
    u,w=x[k],y[k]
    if u['before']!=w['before']:continue
    c['same_prior']+=1
    if u['status']==w['status'] and u['after']==w['after']:c['same_status_and_after']+=1
    elif u['status']!=w['status']:c['changed_status']+=1;affected[v][u['status']+' -> '+w['status']]+=1
    else:c['changed_after']+=1
    if semantic_options(u)!=semantic_options(w):c['changed_ordered_option_payload']+=1
print(json.dumps({v:{'metrics':dict(totals[v]),'trajectory_outcome_changes':dict(transitions[v]),'same_prior_action_status_changes':dict(affected[v])} for v in totals},indent=2))
