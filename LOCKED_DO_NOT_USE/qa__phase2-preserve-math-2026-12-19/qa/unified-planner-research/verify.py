"""Independent template oracle + arithmetic/score checks. No Android simulation."""
import itertools, json, gzip, csv, pathlib, random, subprocess, sys, time
ROOT=pathlib.Path(__file__).parent

def inp(name,budget,p,b,l=900,s=0,slots='-',mode='EVEN',num=1,den=2,prior=0,short=0,net=0,gross=0,total=None,consumed=0,forecast=-1,limit=200000,all_=True):
    return [name,budget,p,b,l,s,slots,mode,num,den,prior,short,net,gross,total or max(1,budget+gross),consumed,forecast,limit]+(['ALL'] if all_ else [])

def execute(rows):
    data='\n'.join('\t'.join(map(str,r)) for r in rows)+'\n'
    proc=subprocess.run(['java','-Xmx768m','-jar',str(ROOT/'unified-tail.jar')],input=data,text=True,capture_output=True,check=True)
    result={}
    for line in proc.stdout.splitlines():
        f=line.split('\t'); result[f[0]]=(f[1]=='true',f[2],int(f[3]),parse(f[4]),parse(f[5]),[parse(v) for v in f[6:]])
    assert len(result)==len(rows),(len(result),len(rows))
    return result

def parse(t):
    if t=='-':return None
    p,s,ex,a,b,nom,net,gross,shift=t.split(';')
    return (tuple(map(int,p.split(','))) if p else (),tuple(map(int,s.split(','))) if s else (),int(ex),a=='true',b=='true',int(nom),float(net),float(gross),int(shift))

def compositions(w,n):
    if n==1:
        if w>=60:yield (w,)
    elif n>1:
        for d in range(60,w-60*(n-1)+1):
            for tail in compositions(w-d,n-1):yield (d,)+tail

def matches_mode(ds,p,mode,num,den):
    n=len(ds)
    if not n:return True
    # Oracle checks each composition for existence of a nominal outer block
    # and the required inner distribution, not the solver construction.
    for i in range(n):
        if any(d!=p for d in ds[:i]):continue
        for j in range(i+1,n+1) if mode=='EVEN' else [n]:
            if any(d!=p for d in ds[j:]):continue
            v=ds[i:j]
            if mode=='EVEN' and all(v[k]<=v[k+1] for k in range(len(v)-1)) and max(v)-min(v)<=1:return True
            if mode=='REMAINDER' and len(v)==1:return True
            if mode=='CUSTOM' and (n==1 or (len(v)==2 and v[0]==(sum(v)*num+den//2)//den)):return True
    return False

def oracle(r):
    _,R,p,B,L,S,lock,mode,num,den,*_=r
    out=set()
    if R==0 and S==0:out.add(((),()))
    for n in range(1,R//60+1):
        for slots in itertools.combinations(range(1,n),S):
            if lock!='-' and slots!=(() if lock=='_' else tuple(map(int,lock.split(',')))):continue
            w=R-sum(L if i in slots else B for i in range(1,n))
            for ds in compositions(w,n):
                if matches_mode(ds,p,mode,num,den):out.add((ds,slots))
    return out

def check(r,c):
    _,R,p,B,L,S,lock,mode,num,den,prior,short,net_before,gross_before,gross_total,consumed,forecast,*_=r
    ds,slots,ex,a,b,nom,net,gross,shift=c
    assert len(slots)==S and slots==tuple(sorted(set(slots))) and all(1<=i<len(ds) for i in slots)
    assert all(x>=60 for x in ds) and sum(ds)+sum(L if i in slots else B for i in range(1,len(ds)))==R
    if lock!='-':assert slots==(() if lock=='_' else tuple(map(int,lock.split(','))))
    assert matches_mode(ds,p,mode,num,den)
    prefix_short=bool(short); a0=b0=False; acc=prior; peak=0; work=net_before; time=gross_before; nerr=gerr=0.; starts=[]
    for i,d in enumerate(ds,1):
        b0|=prefix_short and d>=p; prefix_short|=d<p
        acc+=d;peak=max(peak,acc-1500); work+=d;time+=d
        if i==len(ds):break
        if i in slots:
            starts.append(time);a0|=L>B and prefix_short
            target=(consumed+len(starts))/(consumed+S+1)
            nerr+=100*abs(work/(net_before+sum(ds))-target)
            gerr+=100*abs((time+L/2)/gross_total-target)
        rest=L if i in slots else B
        if rest>=300:acc=0
        time+=rest
    assert (ex,a,b,nom)==(peak,a0,b0,sum(max(0,d-p) for d in ds))
    assert abs(net-nerr)<1e-9 and abs(gross-gerr)<1e-9
    assert shift==(abs(starts[0]-forecast) if len(starts)==1 and forecast>=0 else 0)

def main():
    start=time.time(); rng=random.Random(20261215)
    rows=[]
    for R in [0,59,60,61,119,120,121,179,180,181,239,240,241,300,301]:
        for p,B,L,S,mode in itertools.product([60,90,120],[30,60],[30,90],[0,1],['EVEN','REMAINDER','CUSTOM']):
            rows.append(inp('o'+str(len(rows)),R,p,B,L,S,mode=mode,num=1,den=3))
    for i in range(150):
        B=rng.choice([30,60,120]);L=rng.choice([30,90,120]);S=rng.randrange(3)
        slots=','.join(map(str,range(1,S+1))) if S else '_'
        rows.append(inp('o'+str(len(rows)),rng.randint(60,350),rng.choice([60,90,150]),B,L,S,slots,mode=rng.choice(['EVEN','REMAINDER','CUSTOM'])))
    result=execute(rows); count=0
    for r in rows:
        complete,decision,n,preferred,clean,cs=result[r[0]]
        actual={(c[0],c[1]) for c in cs}; expected=oracle(r)
        assert complete and n==len(cs)==len(actual) and actual==expected,(r,actual-expected,expected-actual)
        for c in cs:check(r,c)
        count+=n
    print(f'EXACT TEMPLATE ORACLE PASS: {len(rows)} inputs, {count} candidates',flush=True)
    rows=[inp('A0086',1824,1500,300,900,0,'_',prior=0,short=1,net=5916,gross=8076,total=9900,consumed=1),inp('S53',3180,1500,300,900,1),inp('S53none',3180,1500,300),inp('S53manual',3180,1500,300,900,1,'1'),inp('two',7200,1500,300,900,2),inp('limit',7200,1500,300,900,2,limit=1),inp('prior',1500,1500,300,prior=600),inp('shortrest',1860,840,180,mode='EVEN')]
    for i in range(500):
        B=rng.choice([60,180,299,300,301,600]);L=rng.choice([60,180,300,600,900]);S=rng.randrange(4)
        R=rng.randint(0,7200);p=rng.choice([60,300,600,840,1499,1500,1501,1800]);
        rows.append(inp('r'+str(i),R,p,B,L,S,mode=rng.choice(['EVEN','CUSTOM','REMAINDER']),prior=rng.randint(0,1700),short=rng.randrange(2),net=rng.randint(0,4000),gross=1000,total=R+1000,consumed=rng.randrange(3),forecast=rng.choice([-1,2000]),limit=3000,all_=False))
    results=execute(rows); limited=0; checked=0
    for r in rows:
        complete,decision,n,preferred,clean,cs=results[r[0]]
        if not complete:assert decision=='SEARCH_LIMIT';limited+=1
        for c in cs+([preferred] if preferred is not None else [])+([clean] if clean is not None else []):check(r,c);checked+=1
        if decision=='AUTO':assert complete and preferred[2]==0 and not preferred[3] and not preferred[4]
        if clean is not None:assert not clean[3] and not clean[4]
    assert results['A0086'][3][:5]==((762,762),(),0,False,False)
    assert results['S53'][3][:5]==((1140,1140),(1,),0,True,False)
    assert results['S53'][4][:5]==((1500,780),(1,),0,False,False)
    assert results['S53none'][3][0]==(1440,1440)
    assert results['limit'][1]=='SEARCH_LIMIT'
    for name in ['A0086','S53','S53none','S53manual','two','prior','shortrest','limit']:
        print(name,results[name][:5],flush=True)
    print(f'BOUNDARY/RANDOM PASS: {len(rows)} inputs, {checked} candidate/selection checks, {limited} resource-limited (explicit)',flush=True)
    summary={'exact_oracle_inputs':len(result),'exact_oracle_candidates':count,'boundary_random_inputs':len(rows),'candidate_checks':checked,'explicit_search_limits':limited,'wall_seconds':round(time.time()-start,3)}
    (ROOT/'verification.json').write_text(json.dumps(summary,indent=2)+'\n')
if __name__=='__main__':main()
