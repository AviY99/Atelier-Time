import json,collections,pathlib,statistics,gzip,itertools
root=pathlib.Path('utility-res')
dirs=sorted(root.glob('utility-four-engine-shard-?'))
assert len(dirs)==4
docs=[json.loads((d/'utility-comparison.json').read_text()) for d in dirs]
V=('D168','D169','QUARTIC','LINEAR')
outcomes={v:collections.Counter() for v in V}
pairs={}
for doc in docs:
 assert doc['scripts_per_variant']==1000 and doc['native_runs']==4000
 for v,c in doc['outcomes'].items():outcomes[v].update(c)
 for key,p in doc['pairs'].items():
  a=pairs.setdefault(key,{'counts':collections.Counter(),'by_action':collections.defaultdict(collections.Counter),'outcomes':collections.Counter(),'same_initial':0,'status_transitions':collections.Counter()})
  a['counts'].update(p['counts']);a['outcomes'].update(p['outcomes']);a['same_initial']+=p['same_initial']
  for act,c in p['by_action'].items():a['by_action'][act].update(c)
  for t in p['status_transitions']:a['status_transitions'][(t['action'],*t['statuses'])]+=t['n']
for p in pairs.values():
 nonpause=p['counts'].copy();nonpause.subtract(p['by_action']['PAUSE']);p['without_pause']=dict(nonpause)
 p['status_transitions']=[{'action':k[0],'statuses':k[1:],'n':n} for k,n in sorted(p['status_transitions'].items())]
runs={v:{} for v in V}
def path(d,v):
 return d/'linear'/'UNIFIED-runs.jsonl.gz' if v=='LINEAR' else d/('UNIFIED-runs.jsonl.gz' if v=='QUARTIC' else v+'-runs.jsonl.gz')
for d in dirs:
 assert 'research=83c0ed6d7efbf79462645dda3d92d58d4a3bb418' in (d/'source-manifest.txt').read_text()
 assert 'model=linear-symmetric' in (d/'linear/source-manifest.txt').read_text()
 for v in V:
  with gzip.open(path(d,v),'rt') as f:
   for r in map(json.loads,f):
    assert r['script'] not in runs[v]
    assert isinstance(r['violations'],list) and not r['violations'] and not r['fault']
    runs[v][r['script']]=r
assert all(len(x)==4000 for x in runs.values())
ids=set(runs[V[0]])
assert all(set(runs[v])==ids for v in V)
for i in ids:
 for v in V[1:]:
  assert all(runs[v][i][k]==runs[V[0]][i][k] for k in ('input','seed','profile','example'))
cohort=[i for i in ids if all(runs[v][i]['outcome']=='FINISHED' for v in V)]
cohortstats={}
for v in V:
 a=[runs[v][i]['final']['observed_work_s'] for i in cohort]
 cohortstats[v]={'n':len(a),'mean_s':statistics.mean(a),'median_s':statistics.median(a),'sum_s':sum(a)}
matrix=collections.Counter((runs['QUARTIC'][i]['outcome'],runs['LINEAR'][i]['outcome']) for i in ids)
summary={'source':'83c0ed6d7efbf79462645dda3d92d58d4a3bb418','run':50463737678,'actual_runs':16000,'scripts_per_variant':4000,'faults':0,'reported_violations':0,'outcomes':outcomes,'pairs':pairs,'all_four_finished_cohort':cohortstats,'quartic_to_linear_terminal_matrix':[{'quartic':p[0],'linear':p[1],'n':n} for p,n in sorted(matrix.items())]}
(root/'utility-aggregate.json').write_text(json.dumps(summary,indent=2))
print('cohort',cohortstats,'matrix',dict(matrix))
