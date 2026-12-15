"""Independent exhaustive integer-composition oracle, no template filter."""
import itertools,random,json,pathlib,subprocess,time
from verify import compositions
ROOT=pathlib.Path(__file__).parent

def request(name,R,P,B,L,S,prior=0,short=0,fw=None,fr=None,fs=(),clean=True,cap=True,limit=200000):
    return (name,R,P,B,L,S,prior,short,fw or {},fr or {},tuple(fs),int(clean),int(cap),limit)
def execute(rows):
    def mapping(x):return ','.join(f'{k}:{v}' for k,v in sorted(x.items())) or '-'
    def line(r):return '\t'.join(map(str,(*r[:8],mapping(r[8]),mapping(r[9]),','.join(map(str,r[10])) or '-',*r[11:])))
    p=subprocess.run(['java','-Xmx512m','-jar',str(ROOT/'exact-feasibility.jar')],input='\n'.join(map(line,rows))+'\n',capture_output=True,text=True,check=True)
    out={}
    for line_ in p.stdout.splitlines():
        name,status,patterns,w,rest,s,cut=line_.split('\t')
        def seq(v):return tuple(map(int,v.split(','))) if v not in ('','-') else ()
        out[name]=(status,int(patterns),seq(w),seq(rest),seq(s),int(cut))
    assert len(out)==len(rows)
    return out

def valid(r,w,rest,slots):
    _,R,P,B,L,S,prior,short,fw,fr,fs,clean,cap,_=r
    if len(rest)!=max(0,len(w)-1) or len(slots)!=S or len(set(slots))!=S or any(not 1<=i<len(w) for i in slots):return False
    if sum(w)+sum(rest)!=R or any(v<60 or (cap and v>P) for v in w):return False
    if not set(fs)<=set(slots) or set(fr)&set(slots):return False
    if any(i>len(w) or w[i-1]!=d for i,d in fw.items()):return False
    if any(i>len(rest) or rest[i-1]!=d for i,d in fr.items()):return False
    if any(d!=(L if i in slots else fr.get(i,B)) for i,d in enumerate(rest,1)):return False
    work=prior;seen=bool(short)
    for i,d in enumerate(w,1):
        work+=d
        if work>1500:return False
        if clean and seen and d>=P:return False
        seen|=d<P
        if clean and L>B and i in slots and seen:return False
        if i<=len(rest) and rest[i-1]>=300:work=0
    return True

def oracle(r):
    _,R,P,B,L,S,prior,short,fw,fr,fs,clean,cap,_=r
    if R==0 and valid(r,(),(),()):return 0
    for n in range(1,R//60+1):
        for slots in itertools.combinations(range(1,n),S):
            rest=tuple(L if i in slots else fr.get(i,B) for i in range(1,n))
            for w in compositions(R-sum(rest),n):
                if valid(r,w,rest,slots):return n
    return None

def main():
    rng=random.Random(20261215);start=time.time();rows=[]
    for R,P,B,L,S,short in itertools.product([0,59,60,119,120,179,180,181,239,240,241,299,300],[60,90,120],[30,60],[30,90],[0,1],[0,1]):
        rows.append(request('e'+str(len(rows)),R,P,B,L,S,short=short,clean=True,cap=True))
    for i in range(350):
        R=rng.randrange(0,330);P=rng.choice([60,90,120,180]);B=rng.choice([1,30,60,300]);L=rng.choice([30,60,120,300]);S=rng.randrange(3)
        fw={rng.randint(1,3):rng.randint(60,140)} if rng.randrange(3)==0 else {}
        fr={rng.randint(1,3):rng.choice([1,30,300])} if rng.randrange(3)==0 else {}
        fs=(1,) if S and 1 not in fr and rng.randrange(3)==0 else ()
        rows.append(request('r'+str(i),R,P,B,L,S,rng.choice([0,1400,1500]),rng.randrange(2),fw,fr,fs,rng.randrange(2),rng.randrange(2)))
    res=execute(rows);yes=no=0
    for r in rows:
        expected=oracle(r);status,_,w,rest,s,_=res[r[0]]
        assert status!='SEARCH_LIMIT'
        assert (status=='FEASIBLE')==(expected is not None),(r,res[r[0]],expected)
        if expected is not None:
            assert len(w)==expected and valid(r,w,rest,s),(r,res[r[0]],expected);yes+=1
        else:no+=1
    targeted=[request('A0086',1824,1500,300,900,0,short=1),request('S53',3180,1500,300,900,1),request('prior_special',3180,1500,300,900,1,short=1),request('fixed',7200,1500,300,900,2,fw={1:1200},fr={2:600},fs=(3,),clean=False),request('short_rest',1800,840,180,900,0,prior=700),request('limit',7200,1500,300,900,3,limit=1),request('exact_25',1500,1500,300,900,0),request('over25',1501,1500,300,900,0),request('no_reset',300,300,299,900,0,prior=1250),request('fixed_conflict',1000,600,300,900,0,fw={1:1200})]
    for i in range(500):
        R=rng.randrange(0,10801);P=rng.choice([60,300,840,1500,1800]);B=rng.choice([60,180,299,300,600]);L=rng.choice([60,300,600,900]);S=rng.randrange(4)
        targeted.append(request('large'+str(i),R,P,B,L,S,prior=rng.randrange(1700),short=rng.randrange(2),clean=rng.randrange(2),cap=rng.randrange(2),limit=2000))
    res=execute(targeted); counts={}
    for r in targeted:
        status,_,w,rest,s,_=res[r[0]];counts[status]=counts.get(status,0)+1
        if status=='FEASIBLE':assert valid(r,w,rest,s),(r,res[r[0]])
    assert res['A0086'][2:5]==((762,762),(300,),())
    assert res['S53'][2:5]==((1500,780),(900,),(1,))
    assert res['prior_special'][0]=='INFEASIBLE'
    assert res['exact_25'][0]=='FEASIBLE' and res['no_reset'][0]=='INFEASIBLE' and res['fixed_conflict'][0]=='INFEASIBLE'
    for r in targeted[:10]: print(r[0],res[r[0]])
    result={'oracle_inputs':len(rows),'oracle_feasible':yes,'oracle_infeasible':no,'targeted_random':len(targeted),'large_outcomes':counts,'seconds':round(time.time()-start,3)}
    print(json.dumps(result,indent=2));(ROOT/'exact_verification.json').write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':main()
