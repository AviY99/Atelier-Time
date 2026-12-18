"""Independent arithmetic on the ORIGINAL native captures; not replay evidence."""
import gzip,json,pathlib,collections,math
records=[]
for d in [*sorted(pathlib.Path('stage34d').glob('shard-[0-3]')),pathlib.Path('stage34e/targeted')]:
 for line in gzip.open(d/'UNIFIED-events.jsonl.gz','rt'):
  e=json.loads(line)
  if e.get('status')!='ENGINEERING_REVIEW':continue
  b=e['before'];t=e['target'];steps=b['phases'];ix=next(i for i,p in enumerate(steps) if p['id']==t['id']);after=steps[ix+1:]
  assert t['source']=='REGULAR' and t==b['phase'] and all(p['kind'] in ('POSE','SHORT_BREAK','SPECIAL_BREAK','SUMMARY') for p in after)
  assert all(p['source']=='REGULAR' for p in after if p['kind']=='POSE')
  assert all(p['duration']==300 and p['group'] is None for p in after if p['kind']=='SHORT_BREAK')
  available=b['deadline_ms']-b['clock_ms']; cursor=b['cursor_ms'] if e['input']['action']=='RESUME' else t['start']*1000
  physical_target=t['end']*1000-cursor
  summary=sum(p['duration'] for p in after if p['kind']=='SUMMARY')*1000
  special=[p for p in after if p['kind']=='SPECIAL_BREAK']
  if special:
   assert all(p['duration']==600 for p in special)
   preceding=steps[:ix+1]; prev=max((p['ordinal'] or 0 for p in preceding),default=0)
   # A fixed future ordinal requires every slot between the protected target and this ordinal.
   slot_count=special[-1]['ordinal']-prev if e['input']['action']=='RESUME' else len(special)
   assert slot_count>=len(special)>0
   ordinary=slot_count-len(special)
   lower=physical_target+summary+sum(p['duration'] for p in special)*1000+(slot_count*60+ordinary*300)*1000
   assert lower>available
   kind='REQUIRED_SPECIAL_TIME';detail={'available_ms':available,'lower_ms':lower,'mandatory_slots':slot_count,'required_specials':len(special)}
  else:
   # integer plan shares native physical deadline modulo <1 second, not rounded user input
   remaining_whole=(available+cursor)//1000
   gap=remaining_whole-t['end']-summary//1000
   assert 0<=gap<360
   kind='EXACT_ZERO' if gap==0 else 'POSITIVE_NO_CYCLE';detail={'gap_s':gap,'physical_remaining_ms':available,'target_end_s':t['end'],'summary_s':summary//1000}
  records.append({'script':e['script'],'classification':kind,**detail})
assert len(records)==22
out=collections.Counter(r['classification'] for r in records)
print(out)
pathlib.Path('stage34f/remaining-arithmetic.json').write_text(json.dumps(records,indent=2)+'\n')
