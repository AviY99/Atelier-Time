"""Independent finite abstract affine-domain verification of reference/pass proof.
Score units synthetic; not native scenarios. Includes endpoint-only counterexamples.
"""
import random
r=random.Random(2301)

def solve(c,t,band,stab,margin=0,direction=0,span=0,project=False):
    def sc(i):
        x=c[i];return (x[0],x[1],x[2]+x[3]*t,x[4]+x[5]*t,i)
    def mode(i): return sc(i)[0]
    def net(i): return sc(i)[1]
    def gross(i): return sc(i)[2]
    def joint(i): return net(i)+gross(i)
    def shift(i): return sc(i)[3]
    trace=[];valid=True
    def search(key,caps=(),base=None):
        nonlocal valid
        # Each cap is (score accessor, exact limit, allowed widening)
        def admissible(i):
            if not project: return all(f(i)<=v+w for f,v,w,ref in caps)
            # All caps are affine in this root-free interval. Intersect exact
            # integer-time feasible intervals, without widening any cap.
            lo,hi=0,span
            for f,v,w,ref in caps:
                a=f(i)-v
                slope=0 if f is net else direction*(c[i][3]-c[ref][3])
                if slope==0:
                    if a>0:return False
                elif slope>0:hi=min(hi,(-a)//slope)
                else:lo=max(lo,-((-a)//(-slope)))
                if lo>hi:return False
            return True
        avail=[i for i in range(len(c)) if (base is None or c[i][6]<=c[base][6]) and admissible(i)]
        best=min(avail,key=key) if avail else None
        trace.append(best)
        if best is not None and any(f(best)>v for f,v,w,ref in caps):valid=False
        return best
    def widen(i):return margin if direction==0 else max(0,margin+direction*c[i][3]*margin//5)
    caps=[]
    if band:
        a=search(lambda i:(net(i),joint(i),mode(i),shift(i),i))
        caps=[(net,net(a)+4,0,a),(gross,gross(a)+4,widen(a),a),(joint,joint(a)+4,widen(a),a)]
    raw=search(lambda i:(mode(i),net(i),joint(i),shift(i),i),caps)
    if raw is None:return tuple(trace),False,False,valid,None
    trigger=stab and shift(raw)>=20
    result=raw
    if trigger:
        j=search(lambda i:(mode(i),joint(i),net(i),shift(i),i),caps,raw)
        if j is not None:
            s=search(lambda i:(mode(i),shift(i),joint(i),net(i),i),caps+[(net,net(raw)+4,0,raw),(gross,gross(raw)+4,widen(raw),raw),(joint,joint(j)+8,widen(j),j)],raw)
            if s is not None and mode(s)==mode(raw) and shift(s)<shift(raw):result=s
    return tuple(trace),trigger,result!=raw,valid,result

certs=checks=groups=unsafe_endpoints=triggered=changed=0
example=None
oldcert=0;gains=0;losses=0;projected=projected_checks=projected_gains=projected_losses=0
for _ in range(6000):
    span=r.randint(1,14);band=r.choice([False,True]);stab=r.choice([False,True]);
    if not band and not stab:band=True
    c=[]
    for i in range(r.randint(3,14)):
        gs=r.randint(-5,5);ss=r.randint(-1,1)
        c.append((r.randrange(4),r.randrange(25),r.randrange(75)+max(0,-gs*span),gs,r.randrange(70)+max(0,-ss*span),ss,r.randrange(5)))
    a=solve(c,0,band,stab);z=solve(c,span,band,stab)
    ex=[solve(c,t,band,stab) for t in range(span+1)]
    if a[-1]==z[-1] and any(x[-1]!=a[-1] for x in ex):
        unsafe_endpoints+=1
        if example is None:example=(span,band,stab,c,[x[-1] for x in ex])
    # universal |gross slope| <= 5; widen each candidate-reference gap by 10*span
    ol=solve(c,0,band,stab,10*span);oh=solve(c,span,band,stab,10*span)
    old=ol==oh and ol[3] and ol[-1] is not None
    oldcert+=old
    l=solve(c,0,band,stab,5*span,1);h=solve(c,span,band,stab,5*span,-1)
    new=l==h and l[3] and l[-1] is not None
    gains+=new and not old;losses+=old and not new
    pl=solve(c,0,band,stab,direction=1,span=span,project=True);ph=solve(c,span,band,stab,direction=-1,span=span,project=True)
    pc=pl==ph and pl[3] and pl[-1] is not None
    projected+=pc;projected_gains+=pc and not new;projected_losses+=new and not pc
    if pc:
        for x in ex:
            assert x==pl,(c,pl,x)
            projected_checks+=1
    groups+=1
    if l==h and l[3] and l[-1] is not None:
        certs+=1;triggered+=l[1];changed+=l[2]
        for x in ex:
            assert x==l,(c,l,x)
            checks+=1
print(f'groups={groups} certificates={certs} exact_interior_and_endpoint_checks={checks} triggered_certificates={triggered} improved_certificates={changed} endpoint_only_false_certificates={unsafe_endpoints}')
print(f'old_certificates={oldcert} additional={gains} lost={losses}')
assert losses==0
assert certs>0 and triggered>0 and changed>0 and unsafe_endpoints>0

print(f"projected_certificates={projected} exact_checks={projected_checks} additional_vs_directional={projected_gains} lost_vs_directional={projected_losses}")
assert projected_losses==0
