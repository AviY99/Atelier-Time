import zipfile,gzip,json,collections,glob,sys
pattern=sys.argv[1] if len(sys.argv)>1 else 'phase2-active-replay-shard-*.zip'
totals={}
for p in sorted(glob.glob('phase2-evidence/'+pattern)):
 z=zipfile.ZipFile(p)
 for v in ('optimized','preserve'):
  rows=[json.loads(x) for x in gzip.decompress(z.read(f'preference-replay-evidence/{v}/UNIFIED-runs.jsonl.gz')).splitlines()]
  es=[json.loads(x) for x in gzip.decompress(z.read(f'preference-replay-evidence/{v}/UNIFIED-events.jsonl.gz')).splitlines()]
  d=totals.setdefault(v,{'runs':0,'events':0,'outcomes':collections.Counter(),'faults':collections.Counter(),'violations':0})
  d['runs']+=len(rows);d['events']+=len(es);d['outcomes'].update(x['outcome'] for x in rows)
  d['faults'].update(x['fault'].splitlines()[0] for x in rows if x.get('fault'))
  d['violations']+=sum(bool(x.get('violations')) for x in rows)
print(json.dumps(totals,indent=2))
