"""Replay independent, homogeneous suffix snapshots from D169 archived Next events.
Not a full timer replay: never changes original action chronology or commits an action.
"""
import collections,gzip,json,pathlib,sys,time
from verify import inp,execute,check
root=pathlib.Path(sys.argv[1]); outdir=pathlib.Path(__file__).parent
rows=[]; counts=collections.Counter(); excluded=collections.Counter(); meta={}
for family in ('long','short'):
    with gzip.open(root/family/'D169-events.jsonl.gz','rt') as f:
        for line in f:
            e=json.loads(line)
            if e.get('type')!='action' or e.get('input',{}).get('action')!='NEXT':continue
            x=e['example']; counts[x,'all_next']+=1
            before=e.get('before') or {}; target=e.get('target') or {}; phases=before.get('phases',[]);current=before.get('phase') or {}
            if target.get('kind') not in ('SHORT_BREAK','SPECIAL_BREAK') or current.get('source')!='REGULAR':excluded[x,'non_regular_to_rest']+=1;continue
            try:i=next(i for i,p in enumerate(phases) if p['id']==target['id'])
            except StopIteration:excluded[x,'target_missing']+=1;continue
            if not phases or not before.get('deadline_ms'):continue
            p,b,l,summary=(1500,300,900,900) if x in ('A','B') else (840,300,600,600)
            tail=[v for v in phases[i+1:] if v['kind']!='SUMMARY']
            if not tail or any((v['kind']!='POSE' or v.get('source')!='REGULAR') if j%2==0 else v['kind'] not in ('SHORT_BREAK','SPECIAL_BREAK') for j,v in enumerate(tail)) or len(tail)%2==0:excluded[x,'heterogeneous']+=1;continue
            # Exact whole-second physical budget only; no pretending fractional
            # clock rounding or paused Next semantics are covered here.
            if before.get('status')!='RUNNING' or (before['deadline_ms']-e['physical_ms'])%1000:excluded[x,'paused_or_fractional']+=1;continue
            budget=(before['deadline_ms']-e['physical_ms'])//1000-target['duration']-summary
            if budget<0:excluded[x,'negative_budget']+=1;continue
            consumed=sum(v['kind']=='SPECIAL_BREAK' for v in phases[:i+1]); S=sum(v['kind']=='SPECIAL_BREAK' for v in tail)
            short=int(any(v.get('source')=='REGULAR' and v['duration']<p for v in phases[:i+1]));gross=e['physical_ms']//1000+target['duration']
            forecast=(before.get('special') or {}).get('forecast_ms')
            name=f'{x}:{e["run"]}:{e["sequence"]}';
            rows.append(inp(name,budget,p,b,l,S,'-',prior=0,short=short,net=before['observed_work_s'],gross=gross,total=before['deadline_ms']//1000-summary,consumed=consumed,forecast=forecast//1000 if forecast is not None and S else -1,limit=20000,all_=False))
            counts[x,'eligible']+=1;meta[name]=(e['outcome'],e.get('warning'),budget,S)
# Process bounded batches to avoid holding all candidate sets in memory.
results={};t=time.time()
for i in range(0,len(rows),250):results.update(execute(rows[i:i+250]))
summary={}
for r in rows:
    name=r[0];x=name[0];complete,decision,n,preferred,clean,_=results[name]
    counts[x,decision]+=1
    for c in [preferred,clean]:
        if c is not None:check(r,c)
    if decision=='AUTO':assert complete and preferred[2]==0 and not preferred[3] and not preferred[4]
    if preferred and preferred[2]==0:counts[x,'safe_preferred']+=1
    if clean and clean[2]==0:counts[x,'clean_safe']+=1
    if meta[name][1] and preferred and preferred[2]==0 and complete:counts[x,'old_warning_new_safe_slice']+=1
    if name.startswith('A:A-0086:23'):print('ARCHIVE A0086',r,results[name][:5],flush=True)
for x in 'ABCD':summary[x]={k[1]:v for k,v in counts.items() if k[0]==x}|{'excluded':{k[1]:v for k,v in excluded.items() if k[0]==x}}
summary['total_slices']=len(rows);summary['wall_seconds']=round(time.time()-t,3)
(outdir/'archive_slices.json').write_text(json.dumps(summary,indent=2)+'\n');print(json.dumps(summary,indent=2))
