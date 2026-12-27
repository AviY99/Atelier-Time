package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.ExactAlgebra4A.Integer as I
import atelier.research.math4a.MathematicalModel4A as M

/**
 * Approved sections 7, 8.3–8.5. The only free variable in Optimize is n.
 * Conditions are unions/intersections/complements of inclusive intervals
 * in t with bounds that are exact expressions of n.
 * The graph is the threshold implication matrix X(j,i), not placements.
 */
internal class ClosedExtraction4A(
    val budget:M.Budget,val ending:M.EndingRule,
    val protectedUtilityNumerator:Z=Z.ZERO,
    private val reference:Boolean=false,
    maxCount:Int=budget.N,
    fixedCount:Int?=null
){
    init{require(ending.grid==1L){"The §8.4 endpoint theorem applies to the exact-second domain only"}}
    init{require(maxCount in 1..budget.N)}
    val a=ExactAlgebra4A(maxCount,reference,fixedCount=fixedCount)
    private fun z(x:Int)=a.number(x)
    private fun z(x:Long)=a.number(x)
    private fun z(x:Z)=a.number(x)
    private val zero=z(0);private val one=z(1);private val P=z(budget.nominal)
    val n=a.n
    val W=z(budget.C)-z(budget.ordinary)*n
    private val D=(W-n*P).abs()
    private val elongated=(n*P).less(W)
    val firstSlot=1-budget.lead
    val m=budget.specials.size
    val N=maxCount
    private val guards=mutableListOf<Condition>()
    private val edges=mutableListOf<Edge>()
    private var sealed=false
    data class Condition internal constructor(val cuts:List<I>,val at:(I)->Int)
    private fun cuts(xs:List<I>)=xs.distinctBy{it.bits}
    fun constant(p:Int)=Condition(emptyList()){p}
    fun interval(l:I,u:I,p:Int=a.yes)=Condition(listOf(l,u+one)){t->a.all(listOf(p,l.atMost(t),t.atMost(u)))}
    fun and(vararg x:Condition)=Condition(cuts(x.flatMap{it.cuts})){t->
        var v=a.yes
        for(c in x){if(v==a.no)break;v=a.and(v,c.at(t))}
        v
    }
    fun or(vararg x:Condition)=Condition(cuts(x.flatMap{it.cuts})){t->
        var v=a.no
        for(c in x){if(v==a.yes)break;v=a.or(v,c.at(t))}
        v
    }
    fun not(x:Condition)=Condition(x.cuts){t->a.not(x.at(t))}
    fun implies(x:Condition,y:Condition)=or(not(x),y)
    fun requireCondition(c:Condition){check(!sealed);guards+=c}
    fun countRange(l:Int,u:Int)=requireCondition(constant(a.and(z(l).atMost(n),n.atMost(z(u)))))
    fun active(h:Int)=constant(z(h).atMost(n))
    data class Profile(val k:I,val t:I,val base:I,val remainder:I,val R:I,val firstCustom:I)
    fun profile(t:I):Profile{
        val k=n-t;val r=W-k*P;val positive=t.max(one)
        val base=r.floorDiv(positive);val remainder=r-base*positive
        val first=ending.customFirst?.let(::z)?:(r*z(ending.num)+z(ending.den/2)).floorDiv(z(ending.den))
        return Profile(k,t,base,remainder,r,first)
    }
    fun Q(t:I,j:I):I{
        val p=profile(t)
        val h=(j-p.k).max(zero)
        return when(ending.mode){
            M.Ending.EVEN->P*j.min(p.k)+p.base*h+(h-(p.t-p.remainder)).max(zero)
            M.Ending.REMAINDER->P*j.min(p.k)+a.choose(j.equal(n),p.R,zero)
            M.Ending.CUSTOM->a.choose(n.equal(one),a.choose(j.equal(n),W,zero),
                P*j.min(p.k)+a.choose((n-one).atMost(j),p.firstCustom,zero)+a.choose(j.equal(n),p.R-p.firstCustom,zero))
        }
    }
    private fun u(d:I):I{val q=(P-(d-P).abs()).max(zero);return q*q*q*(z(4)*P-z(3)*q)}
    val denominator=Z.valueOf(budget.nominal).pow(4)
    fun S(t:I):I{
        val p=profile(t)
        return z(protectedUtilityNumerator)+p.k*z(denominator)+when(ending.mode){
            M.Ending.EVEN->(t-p.remainder)*u(p.base)+p.remainder*u(p.base+one)
            M.Ending.REMAINDER->u(p.R)
            M.Ending.CUSTOM->a.choose(n.equal(one),u(W),u(p.firstCustom)+u(p.R-p.firstCustom))
        }
    }
    /** §8.3 B(A,X), H(l,u,M), L(l,u,M) are direct integer expressions. */
    private fun bound(A:I,X:I)=a.choose(A.equal(zero),a.choose(zero.atMost(X),n,-one),X.floorDiv(A.max(one)))
    private fun H(l:I,u:I,M:I):I {
        val p=(M-one).floorDiv((u-l).max(one))
        val v=M-p*(u-l)
        val eta=a.flag(elongated)
        return D.floorDiv((p+one).max(one)).max(bound(p,D).min(bound(p+one-eta,D+(one-eta)*u-eta*l-v)))
    }
    private fun Ege(l:I,u:I,M:I):Condition{
        val L=a.choose(l.equal(zero),one,(l+one).max(H(zero,l,D-M+one)+one))
        val upper=H(l,u,M)
        val ok=a.all(listOf(one.atMost(M),M.atMost(D),zero.atMost(l),l.less(u),u.atMost(n)))
        return or(constant(M.atMost(zero)),interval(L,upper,ok))
    }
    /** Q(h)-Q(r) >= amount, including the exact correction of §5/6.
     * h and r may be symbolic boundary expressions. */
    fun spanGe(h:I,r:I,amount:I):Condition {
        if(ending.mode!=M.Ending.EVEN)return Condition(emptyList()){t->amount.atMost(Q(t,h)-Q(t,r))}
        val l=n-h;val u=n-r;val base=P*(h-r)
        return or(and(constant(elongated),Ege(l,u,amount-base)),
            and(constant(a.not(elongated)),not(Ege(l,u,base-amount+one))))
    }
    /**
     * Same §8.3 Ege/H boundary formula as spanGe, restricted to the
     * unresolved valuations that actually need a certificate.
     *
     * A constant Ege (M<=0, M>D, or invalid span) has no fences.
     * eta is fixed by the active branch. Outside its mask all fences
     * are zero, which cannot split an admissible t in [1,n].
     */
    fun spanGeFences(h:I,r:I,amount:I,mask:Int):List<I>{
        if(mask==a.no||ending.mode!=M.Ending.EVEN)return emptyList()
        val l=n-h;val u=n-r;val base=P*(h-r)
        val result=mutableListOf<I>()
        fun Hmasked(l:I,u:I,M:I,domain:Int,eta:I):I{
            if(domain==a.no)return zero
            val x=a.choose(domain,l,zero)
            val y=a.choose(domain,u,one)
            val vM=a.choose(domain,M,one)
            val deviation=a.choose(domain,D,zero)
            val p=(vM-one).floorDiv((y-x).max(one))
            val v=vM-p*(y-x)
            fun boundMasked(A:I,X:I):I{
                val nonzero=a.and(domain,a.not(A.equal(zero)))
                val atZero=a.choose(zero.atMost(X),n,-one)
                if(nonzero==a.no)return atZero
                val quotient=a.choose(nonzero,X,zero).floorDiv(a.choose(nonzero,A.max(one),one))
                return a.choose(nonzero,quotient,atZero)
            }
            return deviation.floorDiv((p+one).max(one)).max(
                boundMasked(p,deviation).min(boundMasked(p+one-eta,deviation+(one-eta)*y-eta*x-v)))
        }
        fun branch(domain:Int,M:I,eta:I){
            if(domain==a.no)return
            val active=a.all(listOf(domain,one.atMost(M),M.atMost(D),zero.atMost(l),l.less(u),u.atMost(n)))
            if(active==a.no)return
            val lowerActive=a.and(active,a.not(l.equal(zero)))
            val low=if(lowerActive==a.no)one else
                a.choose(lowerActive,(l+one).max(Hmasked(zero,l,D-M+one,lowerActive,eta)+one),one)
            val high=Hmasked(l,u,M,active,eta)
            result+=a.choose(active,low,zero)
            result+=a.choose(active,high+one,zero)
        }
        val longer=a.and(mask,elongated)
        val shorter=a.and(mask,a.not(elongated))
        if(longer!=a.no)branch(longer,amount-base,one)
        if(shorter!=a.no)branch(shorter,base-amount+one,zero)
        return cuts(result)
    }
    fun spanLe(h:I,r:I,amount:I)=not(spanGe(h,r,amount+one))
    fun spanEq(h:I,r:I,amount:I)=and(spanGe(h,r,amount),spanLe(h,r,amount))
    /** Exact single-length thresholds in Even. l=n-h. In the tail,
     * elongated d_h>=P+k (k>0) iff D>=(k-1)t+l+1.
     * Shortened d_h>=P-k (k>=0) iff (k+1)t>=D+l+1.
     * Only constant-divisor bounds are needed; h is active. */
    private fun lengthGeAt(h:I,amount:Z):Condition{
        if(ending.mode!=M.Ending.EVEN)return spanGe(h,h-one,z(amount))
        val l=n-h
        val delta=amount-Z.valueOf(budget.nominal)
        return if(delta.signum()>0){
            val k=delta
            val tail=if(k==Z.ONE)and(constant((l+one).atMost(D)),interval(l+one,n))
                else interval(l+one,(D-l-one).floorDiv(z(k-Z.ONE)))
            and(constant(elongated),tail)
        }else{
            val divisor=z(Z.ONE-delta)
            val lower=(D+l+divisor).floorDiv(divisor)
            or(constant(elongated),interval(one,l),interval((l+one).max(lower),n))
        }
    }
    fun lengthGe(h:Int,amount:Long)=lengthGeAt(z(h),Z.valueOf(amount))
    fun lengthEq(h:Int,amount:Long)=and(lengthGe(h,amount),not(lengthGeAt(z(h),Z.valueOf(amount)+Z.ONE)))
    /** Native end-relative IDs use the same length predicates at a
     * symbolic position. These are not new eligibility or scoring rules. */
    fun rolePresent(role:IdentityCoordinates4A.Work)=constant(role.present(a,n))
    fun roleLengthGe(role:IdentityCoordinates4A.Work,amount:Long)=lengthGeAt(role.at(a,n),Z.valueOf(amount))
    fun roleLengthEq(role:IdentityCoordinates4A.Work,amount:Long)=and(
        roleLengthGe(role,amount),not(lengthGeAt(role.at(a,n),Z.valueOf(amount)+Z.ONE)))
    fun roleFirst(role:IdentityCoordinates4A.Work)=and(rolePresent(role),constant(role.at(a,n).equal(one)))
    // §7. Thresholds X(j,i), including the two constant nodes.
    val top=0;val bottom=1
    val physicalSize=Math.addExact(2,Math.multiplyExact((N-firstSlot).coerceAtLeast(0),m))
    // Auxiliary nodes exist only for the independent reference min-cut
    // adapter. Optimize and structural membership stay in compact coordinates.
    val size get()=physicalSize+(if(reference)2*resetProjection.maxRules*(m+1)else 0)
    fun X(j:Int,i:Int):Int=when{
        i<=0->top
        i>m||j<firstSlot->bottom
        j>=N->top
        else->2+(j-firstSlot)*m+i-1
    }
    private data class Edge(val from:Int,val to:Int,val condition:Condition)
    fun implication(u:Int,v:Int,c:Condition=constant(a.yes)){
        check(!sealed);require(u in 0 until size&&v in 0 until size)
        if(u!=bottom&&v!=top&&u!=v)edges+=Edge(u,v,c)
    }
    fun forbidSlot(i:Int,j:Int,c:Condition=constant(a.yes))=implication(X(j,i),X(j-1,i),c)
    fun slotAtLeast(i:Int,j:Int,c:Condition=constant(a.yes))=implication(X(j-1,i),bottom,c)
    fun slotAtMost(i:Int,j:Int,c:Condition=constant(a.yes))=implication(top,X(j,i),c)
    fun fixedSlot(i:Int,j:Int){slotAtLeast(i,j);slotAtMost(i,j)}
    /** F(h) legal identity bounds, fixed durations and selected ending
     * quality stay in this interval algebra (not a final post-filter). */
    fun fixedDuration(h:Int,length:Long)=requireCondition(and(active(h),lengthEq(h,length)))
    private val b=if(budget.ordinary>=300)1 else 0
    private val G=IntArray(m+1).also{g->budget.specials.forEachIndexed{i,s->
        g[i+1]=g[i]+kotlin.math.abs((if(s.seconds>=300)1 else 0)-b)}}
    private val resetProjection=ResetProjection4A(this)
    private fun inverse(v:Long):Int{
        if(v<=0)return 0
        if(v>G.last())return m+1
        var l=0;var r=m
        while(l<r){val j=(l+r)/2;if(G[j].toLong()>=v)r=j else l=j+1}
        return l
    }
    /** R(v)-R(u)>=d; protected reset correction is R0(v)-R0(u)
     * in addition to the base ordinary slot count. */
    fun resets(u:Int,v:Int,d:Long,c:Condition=constant(a.yes),protectedCorrection:Long=0){
        val base=b.toLong()*(maxOf(0,v-firstSlot+1)-maxOf(0,u-firstSlot+1))+protectedCorrection
        val shift=d-base
        val from=if(b==0)u else v;val to=if(b==0)v else u
        for(i in 0..m)implication(X(from,i),X(to,inverse(G[i].toLong()+shift)),c)
    }
    /** §6.1/6.2 exact requested or unchanged-approved relation.
     * No relation record is synthesized from a good score. */
    data class Relation(val shortSeconds:Long,val laterSeconds:Long,val required:Boolean)
    fun lawA(h:Int,i:Int,record:Relation?){
        require(h in 1..N&&i in 1..m)
        val s=budget.specials[i-1]
        val occurs=and(active(h),not(lengthGe(h,budget.nominal)),constant(a.truth(s.genuine)))
        val matching=if(record==null||record.laterSeconds!=s.seconds)constant(a.no)else lengthEq(h,record.shortSeconds)
        slotAtMost(i,h-1,and(occurs,not(matching)))
        if(record?.required==true){requireCondition(and(occurs,matching));slotAtLeast(i,h)}
    }
    /** A: an unapproved run [l,u] only needs its first short
     * session. In shortening Even the short group starts at n-t+1;
     * the first intersection is max(l,n-t+1). Explicit records keep
     * their individual exact receipt conditions. */
    fun lawAAll(i:Int,records:Map<Int,Relation>){
        val special=budget.specials[i-1]
        if(!special.genuine){
            if(records.values.any{it.required})requireCondition(constant(a.no))
            return
        }
        if(ending.mode!=M.Ending.EVEN){
            for(h in 1..N)lawA(h,i,records[h])
            return
        }
        val shortening=constant(a.and(a.not(elongated),one.atMost(D)))
        fun forbidRun(l:Int,u:Int){
            if(l>u)return
            // If the short group starts before l, l itself is the
            // first forbidden short iff it is active and short.
            slotAtMost(i,l-1,and(active(l),not(lengthGe(l,budget.nominal))))
            // If the group starts strictly inside the run, j=n-t
            // is its predecessor, and the group is nonempty.
            for(j in l until u)
                slotAtMost(i,j,and(shortening,interval(n-z(j),n-z(j))))
        }
        var lo=1
        for(h in records.keys.sorted()){
            forbidRun(lo,h-1);lawA(h,i,records.getValue(h));lo=h+1
        }
        forbidRun(lo,N)
    }
    fun lawB(h:Int,v:Int,record:Relation?){
        require(h in 1 until v&&v<=N)
        val occurs=and(active(v),not(lengthGe(h,budget.nominal)),lengthGe(v,budget.nominal))
        val matching=if(record==null)constant(a.no)else and(lengthEq(h,record.shortSeconds),lengthEq(v,record.laterSeconds))
        requireCondition(implies(occurs,matching))
        if(record?.required==true)requireCondition(and(occurs,matching))
    }
    /** B by exact group geometry. For Even, B pairs form precisely
     * [n-t+1,n-t+D] x [n-t+D+1,n] when shortening and 0<D<t.
     * Instead of all pairs, impose the complement of the authorized
     * later-index runs per short identity, retaining required records.
     * Custom has only the last pair; Remainder has no internal B. */
    fun lawBAll(records:Map<Pair<Int,Int>,Relation>){
        val p=budget.nominal
        if(ending.mode==M.Ending.REMAINDER){
            if(records.values.any{it.required})requireCondition(constant(a.no))
            return
        }
        if(ending.mode==M.Ending.CUSTOM){
            val t=n.min(z(2));val q=profile(t)
            val first=q.firstCustom;val last=q.R-first
            val occurs=a.all(listOf(one.less(n),first.less(P),P.atMost(last)))
            var allowed=a.no
            for((key,r) in records){
                val (h,v)=key
                val match=a.all(listOf(n.equal(z(v)),a.truth(h==v-1),first.equal(z(r.shortSeconds)),last.equal(z(r.laterSeconds))))
                allowed=a.or(allowed,match)
                if(r.required)requireCondition(constant(a.and(occurs,match)))
            }
            requireCondition(constant(a.or(a.not(occurs),allowed)))
            return
        }
        val short=a.all(listOf(a.not(elongated),one.atMost(D)))
        val applicable=records.filterValues{it.shortSeconds==p-1&&it.laterSeconds==p}
        if(applicable.isEmpty()){
            requireCondition(or(constant(a.not(short)),interval(one,D)))
            if(records.values.any{it.required})requireCondition(constant(a.no))
            return
        }
        fun occurrence(h:Int,l:Int,u:Int):Condition{
            val last=n.min(z(u))
            val lower=(n-z(h)+one).max(n+D-last+one).max(D+one)
            return interval(lower,(n-z(h)+D).min(n),a.and(short,z(l).atMost(n)))
        }
        val byRow=applicable.keys.groupBy{it.first}
        for(h in 1 until N){
            var lo=h+1
            for(v in byRow[h].orEmpty().map{it.second}.sorted()){
                if(lo<v)requireCondition(not(occurrence(h,lo,v-1)))
                lo=v+1
            }
            if(lo<=N)requireCondition(not(occurrence(h,lo,N)))
        }
        for((key,r) in records)if(r.required)
            requireCondition(if(key in applicable)occurrence(key.first,key.second,key.second)else constant(a.no))
    }
    /** The existing A relation with an end-relative identity. Fixed
     * ranks still use a single threshold; end-relative roles address the
     * same graph by guarded coordinate, never by candidate plan. */
    fun lawAAtRole(role:IdentityCoordinates4A.Work,i:Int,record:Relation?){
        require(i in 1..m)
        val s=budget.specials[i-1]
        val occurs=and(rolePresent(role),not(roleLengthGe(role,budget.nominal)),constant(a.truth(s.genuine)))
        val match=if(record==null||record.laterSeconds!=s.seconds)constant(a.no)else roleLengthEq(role,record.shortSeconds)
        val fail=and(occurs,not(match))
        if(record?.required==true)requireCondition(and(occurs,match))
        fun wire(h:Int,guard:Condition){
            slotAtMost(i,h-1,and(guard,fail))
            if(record?.required==true)slotAtLeast(i,h,guard)
        }
        val rank=role.rank
        if(rank!=null)wire(rank,constant(a.yes))
        else for(h in 1..N)wire(h,constant(role.at(a,n).equal(z(h))))
    }
    /** B uses the same two authorized ending groups. For each ordered role
     * row, apply the original interval-complement test to runs of forbidden
     * later roles; each run's active rank endpoints are symbolic. Sparse
     * approved/required pairs are checked individually. No pair matrix or
     * enumeration of counts is built. */
    fun lawBAtRoles(roles:List<IdentityCoordinates4A.Work>,records:Map<Pair<String,String>,Relation>){
        val p=budget.nominal
        if(ending.mode==M.Ending.REMAINDER){
            if(records.values.any{it.required})requireCondition(constant(a.no))
            return
        }
        val index=roles.withIndex().associate{it.value.id to it.index}
        val applicable=records.filter{(key,r)->
            val h=index[key.first];val v=index[key.second]
            h!=null&&v!=null&&h<v&&(ending.mode!=M.Ending.EVEN||r.shortSeconds==p-1&&r.laterSeconds==p)
        }
        if(records.any{(k,r)->r.required&&k !in applicable})requireCondition(constant(a.no))
        val byRow=applicable.entries.groupBy{it.key.first}
        val short=a.all(listOf(a.not(elongated),one.atMost(D)))
        fun occurrence(h:IdentityCoordinates4A.Work,run:IdentityCoordinates4A.Run):Condition{
            val H=h.at(a,n)
            val live=a.and(h.present(a,n),run.present)
            if(ending.mode==M.Ending.CUSTOM){
                val q=profile(n.min(z(2)));val first=q.firstCustom;val last=q.R-first
                return constant(a.all(listOf(live,one.less(n),H.equal(n-one),
                    run.first.atMost(n),n.atMost(run.last),first.less(P),P.atMost(last))))
            }
            val lower=(n-H+one).max(n+D-run.last+one).max(D+one)
            return interval(lower,(n-H+D).min(n),a.all(listOf(live,short)))
        }
        for((i,h) in roles.withIndex()){
            if(i==roles.lastIndex)break
            val allowed=byRow[h.id].orEmpty().sortedBy{index.getValue(it.key.second)}
            var lo=i+1
            fun forbid(l:Int,u:Int){
                if(l<=u)requireCondition(not(occurrence(h,IdentityCoordinates4A.run(a,n,roles,l,u))))
            }
            for((key,r) in allowed){
                val v=index.getValue(key.second)
                forbid(lo,v-1)
                val later=roles[v]
                val occurs=occurrence(h,IdentityCoordinates4A.run(a,n,roles,v,v))
                val match=and(roleLengthEq(h,r.shortSeconds),roleLengthEq(later,r.laterSeconds))
                requireCondition(implies(occurs,match))
                if(r.required)requireCondition(and(occurs,match))
                lo=v+1
            }
            forbid(lo,roles.lastIndex)
        }
    }
    /** Same cumulative-work predicate as law25, with the work position
     * read from an identity coordinate and exact active mask. */
    fun law25AtRole(role:IdentityCoordinates4A.Work,head:Long,receipt:Exposure){
        require(head>=0)
        val h=role.at(a,n)
        val active=role.present(a,n)
        val act=constant(active)
        val exact=receipt.required!=null
        val limit=Z.valueOf(1500)+Z.valueOf(receipt.amount)
        if(G.last()==0){
            val reset=if(b==1)constant(z(firstSlot+1).atMost(h))else constant(a.no)
            val lastLe=not(lengthGeAt(h,limit+Z.ONE))
            val lastOk=if(exact)and(lengthGeAt(h,limit),lastLe)else lastLe
            val H=limit-Z.valueOf(head)
            val headOk=if(exact)spanEq(h,zero,z(H))else spanLe(h,zero,z(H))
            requireCondition(implies(act,and(implies(reset,lastOk),implies(not(reset),headOk))))
            return
        }
        resetProjection.add(ResetProjection4A.ExposureAt(null,head,0,receipt,position=h,enabled=active))
    }
    fun workBudgetCapRoles(exposures:List<Pair<IdentityCoordinates4A.Work,Exposure>>){
        val resets=z(b)*(n-z(1-budget.lead))+z((1-2*b)*G.last())
        var allowance=zero
        for((role,e) in exposures)if(e.amount>0)
            allowance+=a.choose(role.present(a,n),z(e.amount),zero)
        requireCondition(constant(W.atMost(z(1500)*(resets+one)+allowance)))
        if(b==0){
            val total=exposures.fold(Z.ZERO){v,e->v+Z.valueOf(e.second.amount)}
            val excess=budget.C-Z.valueOf(1500L)*(Z.valueOf(G.last().toLong())+Z.ONE)-total
            val B=Z.valueOf(budget.ordinary)
            requireCondition(constant(z(-M.floor(-excess,B)).atMost(n)))
        }
    }
    /** Edition 3 §5: necessary budget condition for the standard
     * physical flexible work axis. All Special resets are counted without
     * choosing their slots. This is an implication of 25/5, not a cap. */
    fun workBudgetCap(exposures:List<Exposure>){
        require(exposures.size==N)
        val resets=z(b)*(n-z(1-budget.lead))+z((1-2*b)*G.last())
        var allowance=zero
        for((i,e) in exposures.withIndex())if(e.amount>0)
            allowance+=a.choose(z(i+1).atMost(n),z(e.amount),zero)
        requireCondition(constant(W.atMost(z(1500)*(resets+one)+allowance)))
        if(b==0){
            val total=exposures.fold(Z.ZERO){v,e->v+Z.valueOf(e.amount)}
            val excess=budget.C-Z.valueOf(1500L)*(Z.valueOf(G.last().toLong())+Z.ONE)-total
            val B=Z.valueOf(budget.ordinary)
            val lower=-M.floor(-excess,B)
            requireCondition(constant(z(lower).atMost(n)))
        }
    }
    /** §6.3: a receipt amount is a required positive equality; otherwise
     * the cap is min(previous,approved). The head and fixed work offset
     * are supplied by the mathematical boundary, not history guesses.
     * Mixed cases register an exposure for the Edition 3 inverse. */
    data class Exposure(val previous:Long,val approved:Long,val required:Long?=null){
        init{require(previous>=0&&approved>=0&&(required==null||required>0))}
        val amount get()=required?:minOf(previous,approved)
    }
    fun law25(h:Int,head:Long,receipt:Exposure,workCorrection:((Int)->Long)?=null,resetCorrection:((Int)->Long)?=null){
        require(h in 1..N&&head>=0)
        val exact=receipt.required!=null;val limitZ=Z.valueOf(1500)+Z.valueOf(receipt.amount)
        val act=active(h)
        val wc=workCorrection?:{_:Int->0L}
        // If reset types are homogeneous, the last reset is known
        // algebraically, including the leading-gap and protected head.
        if(resetCorrection==null&&G.last()==0){
            val reset=b==1&&h-1>=firstSlot
            val r=if(reset)h-1 else 0
            val amount=limitZ-Z.valueOf(wc(h))+Z.valueOf(wc(r))-(if(reset)Z.ZERO else Z.valueOf(head))
            val condition=if(h-r==1){
                val le=not(lengthGeAt(z(h),amount+Z.ONE))
                if(exact)and(lengthGeAt(z(h),amount),le)else le
            }else if(exact)spanEq(z(h),zero,z(amount))else spanLe(z(h),zero,z(amount))
            requireCondition(implies(act,condition))
            return
        }
        resetProjection.add(ResetProjection4A.ExposureAt(h,head,0,receipt,workCorrection,resetCorrection))
    }
    /** Same exposure formula at a protected Pose after all flexible work,
     * before the next protected qualifying rest. End n is symbolic. */
    fun law25AtEnd(head:Long,added:Long,receipt:Exposure){
        require(head>=0&&added>=0)
        val exact=receipt.required!=null
        val limitZ=Z.valueOf(1500)+Z.valueOf(receipt.amount)-Z.valueOf(added)
        val lim=z(limitZ)
        if(G.last()==0){
            val noReset=if(b==0)constant(a.yes)else and(constant(a.truth(firstSlot==1)),constant(n.equal(one)))
            val headValue=W+z(head)
            val headOk=constant(if(exact)headValue.equal(lim)else headValue.atMost(lim))
            if(b==0){requireCondition(headOk);return}
            val lastLe=not(lengthGeAt(n,limitZ+Z.ONE))
            val lastOk=if(exact)and(lengthGeAt(n,limitZ),lastLe)else lastLe
            requireCondition(and(implies(noReset,headOk),implies(not(noReset),lastOk)))
            return
        }
        resetProjection.add(ResetProjection4A.ExposureAt(null,head,added,receipt))
    }
    init{
        requireCondition(constant(a.all(listOf(a.countBound,one.atMost(n),z(m+1-budget.lead).atMost(n),(z(60)*n).atMost(W)))))
        if(ending.mode==M.Ending.EVEN){
            val minimum=if(budget.nominal==60L)constant(D.equal(zero))
                else{val d=z(budget.nominal-60);interval(D.floorDiv(d)+a.flag(a.not(D.mod(d).equal(zero))),n)}
            requireCondition(or(constant(elongated),minimum))
        }else requireCondition(Condition(emptyList()){t->
            val p=profile(t)
            if(ending.mode==M.Ending.REMAINDER)z(60).atMost(p.R)
            else a.or(a.and(n.equal(one),z(60).atMost(W)),
                a.all(listOf(one.less(n),z(60).atMost(p.firstCustom),z(60).atMost(p.R-p.firstCustom))))
        })
        for(j in firstSlot until N)for(i in 1..m){
            implication(X(j,i+1),X(j,i))
            implication(X(j-1,i),X(j,i))
            implication(X(j,i),X(j-1,i-1))
            implication(top,X(j,i),constant(n.atMost(z(j+1))))
            if(budget.specials[i-1].allowedSlots?.contains(j)==false)forbidSlot(i,j)
        }
    }
    data class Arc(val u:Int,val v:Int,val enabled:Int)
    fun baseGraph(t:I):List<Arc> = edges.map{Arc(it.from,it.to,it.condition.at(t))}
    /**
     * Independent min-cut reference adapter. One source and target hub per
     * ordinal/range links the compact inequality to the existing threshold
     * network. No (h,r) span/equality matrix or pair of endpoint slots.
     */
    fun graph(t:I):List<Arc>{
        val result=baseGraph(t).toMutableList()
        if(resetProjection.isEmpty)return result
        require(reference){"Only reference materializes threshold routing hubs"}
        val law=resetProjection.at(t)
        fun arc(u:Int,v:Int,enabled:Int){
            if(enabled!=a.no&&u!=bottom&&v!=top&&u!=v)result+=Arc(u,v,enabled)
        }
        fun source(x:I,i:Int,hub:Int,on:Int){
            if(i==0){arc(top,hub,on);return}
            val c=x.constantValue()
            if(c!=null){arc(X(c.intValueExact(),i),hub,on);return}
            arc(top,hub,a.and(on,z(N).atMost(x)))
            for(j in firstSlot until N)arc(X(j,i),hub,a.and(on,x.equal(z(j))))
        }
        fun target(x:I,i:Int,hub:Int){
            val c=x.constantValue()
            if(c!=null){arc(hub,X(c.intValueExact(),i),a.yes);return}
            arc(hub,bottom,x.less(z(firstSlot)))
            for(j in firstSlot until N)arc(hub,X(j,i),x.equal(z(j)))
        }
        val G=resetProjection.prefix
        for((r,rule) in law.rules.withIndex()){
            val sourceBase=physicalSize+2*r*(m+1)
            val targetBase=sourceBase+m+1
            for(i in 0..m){
                source(rule.from,i,sourceBase+i,rule.enabled)
                val need=z(G[i])+rule.shift
                arc(sourceBase+i,bottom,z(G.last()).less(need))
                for(k in 1..m)if(G[k]!=G[k-1])
                    arc(sourceBase+i,targetBase+k,need.equal(z(G[k])))
            }
            for(k in 1..m)if(G[k]!=G[k-1])target(rule.to,k,targetBase+k)
        }
        return result
    }
    fun compactPlacementLegal(t:I,target:ExactAlgebra4A,lift:ExactAlgebra4A.Translation,slots:List<I>):Int{
        if(resetProjection.isEmpty)return target.yes
        return resetProjection.membership(resetProjection.at(t),target,lift,slots)
    }
    /** The residual graph with routing hubs has an admissible extension
     * iff no forced true physical bit reaches a forced false physical bit. */
    fun graphWitness(arcs:List<Arc>,count:Int,tail:Int,slots:List<Int>):Boolean{
        val state=BooleanArray(size);state[top]=true
        for((i,j) in slots.withIndex())for(k in firstSlot until N)state[X(k,i+1)]=k>=j
        val outgoing=Array(size){mutableListOf<Int>()}
        for(e in arcs)if(a.holds(e.enabled,count,tail))outgoing[e.u]+=e.v
        val queue=java.util.ArrayDeque<Int>()
        for(i in 0 until physicalSize)if(state[i])queue.add(i)
        while(queue.isNotEmpty()){
            val u=queue.removeFirst()
            for(v in outgoing[u])if(!state[v]){
                if(v<physicalSize)return false
                state[v]=true;queue.add(v)
            }
        }
        return true
    }
    fun reachable(arcs:List<Arc>,source:Int=top):List<Int>{
        val result=MutableList(size){a.no};result[source]=a.yes
        repeat(size-1){
            var changed=false
            for(e in arcs){
                val next=a.or(result[e.v],a.and(result[e.u],e.enabled))
                if(next!=result[e.v]){result[e.v]=next;changed=true}
            }
            if(!changed)return result
        }
        return result
    }
    private fun ruleTail()=if(ending.mode==M.Ending.REMAINDER)one else n.min(z(2))
    /** For an explicitly supplied slot witness, its graph implications
     * already certify reachability legality. Do not project the graph twice. */
    fun scalarLegal(t:I):Int{
        var p=a.all(listOf(a.countBound,one.atMost(t),t.atMost(n),
            if(ending.mode==M.Ending.EVEN)a.yes else t.equal(ruleTail())))
        for(g in guards){if(p==a.no)return a.no;p=a.and(p,g.at(t))}
        return p
    }
    /** Edition 3 §6: greatest upper-bound fixed point. A coordinate is
     * decreased only by a necessary consequence; it is not a chosen
     * placement. All inequalities are retained for later nomination. */
    private fun project(t:I,initial:Int,law:ResetProjection4A.Projected):Int{
        var valid=a.and(initial,law.scalar)
        if(valid==a.no)return valid
        val U=MutableList(m){i->n-z(m-i)}
        val static=baseGraph(t).filter{it.enabled!=a.no}
        val G=resetProjection.prefix
        val changedOrdinals=U.indices.filter{G[it+1]!=G[it]}
        fun truth(x:Int):Int=when(x){
            top->a.yes;bottom->a.no
            else->{val index=x-2;U[index%m].atMost(z(firstSlot+index/m))}
        }
        // Worklist keyed by the changed source bound or changed
        // requirement G_K(f)+shift. No reset rule is re-applied merely
        // because another unrelated bound was reduced.
        val bySource=Array(m){mutableListOf<Int>()}
        for((i,e) in static.withIndex())if(e.u>=2)bySource[(e.u-2)%m]+=i
        val flags=Array(law.rules.size){r->IntArray(m){i->
            if(G[i+1]!=G[i])U[i].atMost(law.rules[r].from)else a.no
        }}
        val need=MutableList(law.rules.size){r->
            changedOrdinals.fold(law.rules[r].shift){x,i->x+a.flag(flags[r][i])}
        }
        val queue=java.util.ArrayDeque<Int>()
        val queued=BooleanArray(static.size+law.rules.size)
        fun enqueue(i:Int){if(!queued[i]){queued[i]=true;queue.addLast(i)}}
        for(i in queued.indices)enqueue(i)
        fun changed(i:Int){
            for(e in bySource[i])enqueue(e)
            if(G[i+1]==G[i])return
            for((r,rule) in law.rules.withIndex()){
                val next=U[i].atMost(rule.from)
                val old=flags[r][i]
                if(old==next)continue
                flags[r][i]=next
                val required=need[r]-a.flag(old)+a.flag(next)
                if(required.bits!=need[r].bits){need[r]=required;enqueue(static.size+r)}
            }
        }
        fun reduce(index:Int,bound:I,on:Int){
            var i=index;var upper=bound;var condition=on
            while(i>=0&&valid!=a.no){
                val next=a.choose(a.and(valid,condition),U[i].min(upper),U[i])
                if(next.bits==U[i].bits)break
                U[i]=next;valid=a.and(valid,z(firstSlot).atMost(next))
                changed(i)
                // Equation U_(i-1) <- M_(i-1)(U_i-1). Domain holes
                // are enforced by the existing threshold implications.
                upper=next-one;condition=a.yes;i--
            }
        }
        while(queue.isNotEmpty()&&valid!=a.no){
            val event=queue.removeFirst();queued[event]=false
            if(event<static.size){
                val e=static[event];val trigger=a.and(e.enabled,truth(e.u))
                if(e.v==bottom)valid=a.and(valid,a.not(trigger))
                else if(e.v!=top){val i=e.v-2;reduce(i%m,z(firstSlot+i/m),trigger)}
            }else{
                val r=event-static.size;val rule=law.rules[r];val required=need[r]
                valid=a.and(valid,a.not(a.and(rule.enabled,z(G.last()).less(required))))
                for(i in changedOrdinals)reduce(i,rule.to,a.and(rule.enabled,required.equal(z(G[i+1]))))
            }
        }
        return valid
    }
    fun legal(t:I):Int{
        val p=scalarLegal(t)
        if(p==a.no)return p
        return if(resetProjection.isEmpty)a.and(p,a.not(reachable(baseGraph(t))[bottom]))
            else project(t,p,resetProjection.at(t,mask=p))
    }
    fun quality(t:I)=if(ending.mode==M.Ending.EVEN)a.not(a.all(listOf(one.less(n),t.equal(one),a.not(W.equal(n*P)))))else a.yes
    /** §8.3 interval algebra produces endpoints only from primitive cuts. */
    private fun fences(extra:Condition)=cuts(listOf(one,n+one,z(2))+
        guards.flatMap{it.cuts}+edges.flatMap{it.condition.cuts}+extra.cuts)
    private fun boundaries(extra:Condition)=cuts(listOf(one,n,z(2))+
        (guards.flatMap{it.cuts}+edges.flatMap{it.condition.cuts}+extra.cuts).flatMap{listOf(it,it-one)})
    private fun cell(t:I,cuts:List<I>):Pair<I,I>{
        var lo=one;var hi=n
        for(c in cuts){
            val before=c.atMost(t)
            lo=a.choose(before,lo.max(c),lo)
            hi=a.choose(before,hi,hi.min(c-one))
        }
        return lo to hi
    }
    /** Edition 3 §7: move between exact interval certificates, with n
     * retained as an algebraic variable and a mask of unresolved counts. */
    private fun mixedEndpoint(preferred:Boolean?,extra:Condition,lower:Boolean):Pair<Int,I>{
        val base=fences(extra)
        var open=a.and(a.countBound,one.atMost(n))
        var cursor=if(lower)one else n
        var found=a.no
        var endpoint=if(lower)n+one else zero
        while(open!=a.no){
            val t=cursor
            val qual=when(preferred){true->quality(t);false->a.not(quality(t));null->a.yes}
            val scalar=a.all(listOf(open,scalarLegal(t),extra.at(t),qual))
            val projected=resetProjection.at(t,true,scalar)
            val legal=if(scalar==a.no)a.no else project(t,scalar,projected)
            endpoint=a.choose(legal,t,endpoint);found=a.or(found,legal)
            open=a.and(open,a.not(legal))
            if(open==a.no)break
            val range=cell(t,base+resetProjection.cutsFor(projected,open))
            val next=if(lower)range.second+one else range.first-one
            open=a.all(listOf(open,one.atMost(next),next.atMost(n)))
            cursor=a.choose(open,next,if(lower)one else n)
        }
        return found to endpoint
    }
    private data class Extremes(val exists:Int,val low:I,val high:I)
    private fun extremes(preferred:Boolean?,extra:Condition):Extremes{
        if(!resetProjection.isEmpty&&ending.mode==M.Ending.EVEN){
            if(preferred==false){
                val ok=a.all(listOf(legal(one),extra.at(one),a.not(quality(one))))
                return Extremes(ok,one,one)
            }
            val (exists,low)=mixedEndpoint(preferred,extra,true)
            val (existsHigh,high)=mixedEndpoint(preferred,extra,false)
            check(exists==existsHigh)
            return Extremes(exists,low,high)
        }
        var e=a.no;var lo=n+one;var hi=zero
        val endpoints=if(ending.mode==M.Ending.EVEN)boundaries(extra)else listOf(ruleTail())
        for(t in endpoints){
            val v=a.all(listOf(legal(t),extra.at(t),when(preferred){true->quality(t);false->a.not(quality(t));null->a.yes}))
            lo=a.choose(v,lo.min(t),lo);hi=a.choose(v,hi.max(t),hi);e=a.or(e,v)
        }
        return Extremes(e,lo,hi)
    }
    data class Solution internal constructor(val model:ClosedExtraction4A,val counts:Int,val multiplicity:Z,
        val quality:Boolean?,val utility:Z,val uniqueCount:Int?,val extra:Condition){
        fun contains(n:Int,t:Int):Boolean{
            val m=model;val a=m.a
            if(n !in 1..m.N||t !in 1..n||!a.holds(counts,n))return false
            val v=m.z(t)
            return a.holds(m.legal(v),n)&&a.holds(extra.at(v),n)&&
                (quality==null||a.holds(m.quality(v),n)==quality)&&a.value(m.S(v),n)==utility
        }
        /** Exact intersection T(n) ∩ Gamma(n,U*) as a membership relation.
         * In particular no tied n or t is arbitrarily discarded. */
        fun witness(n:Int,t:Int,slots:List<Int>):Boolean{
            if(!contains(n,t)||slots.size!=model.m||slots.any{it !in model.firstSlot until n}||
                !slots.zipWithNext().all{(x,y)->x<y})return false
            val tail=model.z(t)
            if(!model.graphWitness(model.baseGraph(tail),n,0,slots))return false
            val lift=model.a.translate(model.a,IntArray(model.a.variableCount){model.a.variable(it)})
            val membership=model.compactPlacementLegal(tail,model.a,lift,slots.map{model.z(it)})
            return model.a.holds(membership,n)
        }
        /** §8.4 Gamma: split only at primitive interval boundaries and
         * at the peak of the interpolated loss ratio. On either side the
         * utility is monotone, so exact equality endpoints are obtained by
         * integer bisection. No loop over all t. */
        fun tailIntervals(count:Int):List<IntRange>{
            val d=model;val a=d.a
            require(count in 1..d.N&&a.holds(counts,count))
            if(d.ending.mode!=M.Ending.EVEN){
                val t=if(d.ending.mode==M.Ending.REMAINDER)1 else minOf(2,count)
                return if(contains(count,t))listOf(t..t)else emptyList()
            }
            val end=Z.valueOf(count.toLong()+1)
            val fences=(listOf(d.one,d.z(2),d.z(end))+d.guards.flatMap{it.cuts}+d.edges.flatMap{it.condition.cuts}+extra.cuts)
                .map{a.value(it,count).max(Z.ONE).min(end).intValueExact()}.toMutableSet()
            if(!d.resetProjection.isEmpty){
                // Only cells on this explicitly requested count, not a
                // scan of tail values. Intersect with the same certificates.
                var cursor=1
                val mask=d.n.equal(d.z(count))
                while(cursor<=count){
                    val t=d.z(cursor)
                    val active=a.and(mask,d.scalarLegal(t))
                    val law=d.resetProjection.at(t,true,active)
                    val upper=a.value(d.cell(t,d.fences(extra)+d.resetProjection.cutsFor(law,active)).second,count).intValueExact()
                    check(upper>=cursor)
                    fences+=cursor;fences+=upper+1;cursor=upper+1
                }
            }
            val delta=a.value(d.D,count)
            if(delta>Z.ZERO){
                val p=Z.valueOf(d.budget.nominal)
                val square=p*p*Z.TEN;val root=square.sqrt()
                val ceil=if(root*root==square)root else root+Z.ONE
                val j=((p*Z.valueOf(8)-ceil)/Z.valueOf(9)).max(Z.ONE).min(p)
                val k=(j+Z.ONE).min(p)
                fun lossRatio(x:Z)=Z.valueOf(6)*x*p*p-Z.valueOf(8)*x*x*p+Z.valueOf(3)*x*x*x
                val peak=if(lossRatio(j)>=lossRatio(k))j else k
                fences+=(delta/peak+Z.ONE).max(Z.ONE).min(end).intValueExact()
            }
            fun score(t:Int)=a.value(d.S(d.z(t)),count)
            val intervals=mutableListOf<IntRange>()
            for((l,e) in fences.sorted().zipWithNext()){
                val r=e-1;if(l>r)continue
                val t=d.z(l)
                if(!a.holds(d.legal(t),count)||!a.holds(extra.at(t),count)||
                    quality!=null&&a.holds(d.quality(t),count)!=quality)continue
                val left=score(l)==utility;val right=score(r)==utility
                if(!left&&!right)continue
                var lo=l;var hi=r
                if(left&&right)intervals+=l..r
                else if(left){
                    while(lo<hi){val m=lo+(hi-lo+1)/2;if(score(m)==utility)lo=m else hi=m-1}
                    intervals+=l..lo
                }else{
                    while(lo<hi){val m=lo+(hi-lo)/2;if(score(m)==utility)hi=m else lo=m+1}
                    intervals+=lo..r
                }
            }
            val merged=mutableListOf<IntRange>()
            for(v in intervals){
                val old=merged.lastOrNull()
                if(old!=null&&old.last.toLong()+1==v.first.toLong())merged[merged.lastIndex]=old.first..v.last
                else merged+=v
            }
            return merged
        }
        fun durations(n:Int,t:Int):List<Long>{
            require(contains(n,t))
            val p=M.profile(model.budget,model.ending,n,t)
            return (1..n).map{p.duration(it).longValueExact()}
        }
    }
    /** §8.4, 8.5: two endpoints, n-only extraction. */
    fun optimize():Solution? {
        require(!reference);sealed=true
        val all=constant(a.yes)
        val yes:Extremes;val no:Extremes
        if(!resetProjection.isEmpty){
            yes=extremes(true,all);no=extremes(false,all)
        }else{
            var y=Extremes(a.no,n+one,zero);var f=Extremes(a.no,n+one,zero)
            val endpoints=if(ending.mode==M.Ending.EVEN)boundaries(all)else listOf(ruleTail())
            fun include(e:Extremes,t:I,v:Int)=Extremes(a.or(e.exists,v),a.choose(v,e.low.min(t),e.low),a.choose(v,e.high.max(t),e.high))
            for(t in endpoints){
                val law=legal(t);if(law==a.no)continue
                val q=quality(t)
                y=include(y,t,a.and(law,q));f=include(f,t,a.and(law,a.not(q)))
            }
            yes=y;no=f
        }
        val eligible=a.or(yes.exists,no.exists)
        val lo=a.choose(yes.exists,yes.low,no.low)
        val hi=a.choose(yes.exists,yes.high,no.high)
        val score=a.choose(eligible,S(lo).max(S(hi)),zero)
        val answer=a.maximum(eligible,listOf(yes.exists)+score.msb())?:return null
        val utility=answer.score.drop(1).fold(Z.ZERO){s,v->s.shiftLeft(1)+if(v)Z.ONE else Z.ZERO}
        val count=if(answer.multiplicity==Z.ONE)a.moment(n,answer.predicate).intValueExact()else null
        return Solution(this,answer.predicate,answer.multiplicity,answer.score.first(),utility,count,all)
    }
    /** Independent Preserve. The prefix counts only the existing
     * eligible nominal-duration session sequence: protected head, active
     * nonexcluded flexible ids, protected foot. Each Boolean says whether
     * the corresponding protected session has exactly nominal length.
     *
     * For ell>=L the first L PRESENT sessions must exist and have P.
     * A flexible identity h is present iff h<=n; its prefix rank among
     * included flexible ids is fixed whenever present. Foot rank depends
     * on the included flexible count, not on Special placement or tail.
     * All duration conditions expose their existing exact t interval cuts. */
    private fun prefixAtLeast(L:Int,head:List<Boolean>,flexible:List<Int>,foot:List<Boolean>):Condition{
        require(L>=0)
        if(L<=head.size)return constant(a.truth(head.take(L).all{it}))
        if(head.any{!it})return constant(a.no)
        val required=L-head.size
        val present=flexible.fold(zero){v,h->v+a.flag(z(h).atMost(n))}
        val terms=mutableListOf<Condition>()
        terms+=constant(z(required).atMost(present+z(foot.size)))
        for((rank,h) in flexible.withIndex()){
            if(rank>=required)break
            terms+=implies(active(h),lengthEq(h,budget.nominal))
        }
        for((rank,nominal) in foot.withIndex())if(!nominal)
            terms+=constant(z(required).atMost(present+z(rank)))
        return and(*terms.toTypedArray())
    }
    private fun prefixAtLeastRoles(L:Int,head:List<Boolean>,roles:List<IdentityCoordinates4A.Work>,foot:List<Boolean>):Condition{
        if(L<=head.size)return constant(a.truth(head.take(L).all{it}))
        if(head.any{!it})return constant(a.no)
        val required=L-head.size
        var seen=zero
        val terms=mutableListOf<Condition>()
        for(role in roles){
            val active=role.present(a,n)
            terms+=implies(constant(a.and(active,seen.less(z(required)))),roleLengthEq(role,budget.nominal))
            seen+=a.flag(active)
        }
        terms+=constant(z(required).atMost(seen+z(foot.size)))
        for((rank,nominal) in foot.withIndex())if(!nominal)
            terms+=constant(z(required).atMost(seen+z(rank)))
        return and(*terms.toTypedArray())
    }
    data class PrefixSolution(val prefix:Int,val solution:Solution)
    /** First ending quality, then maximal contiguous original prefix,
     * then the SAME exact utility. No Optimize winner/key is an input.
     * Feasibility of ell>=L is monotone in L even if legal t have holes.
     * Binary search is on the score threshold, not on plans or n/t/slots.
     * Once L* is known, §8.4 still applies on the restricted legal t set:
     * the utility maximum is at one of its two actual extreme endpoints.
     * The n-only extraction retains every tied count and profile. */
    fun preserve(head:List<Boolean>,flexible:List<Int>,foot:List<Boolean>):PrefixSolution?{
        require(!reference&&flexible.zipWithNext().all{(x,y)->x<y}&&flexible.all{it in 1..N})
        return preserveWithThreshold(Math.addExact(Math.addExact(head.size,flexible.size),foot.size)){L->prefixAtLeast(L,head,flexible,foot)}
    }
    fun preserveRoles(head:List<Boolean>,roles:List<IdentityCoordinates4A.Work>,foot:List<Boolean>):PrefixSolution?{
        require(!reference)
        return preserveWithThreshold(Math.addExact(Math.addExact(head.size,roles.size),foot.size)){L->prefixAtLeastRoles(L,head,roles,foot)}
    }
    private fun preserveWithThreshold(maxPrefix:Int,threshold:(Int)->Condition):PrefixSolution?{
        sealed=true
        val all=constant(a.yes)
        val preferred=extremes(true,all)
        val quality=preferred.exists!=a.no
        var winning=if(quality)preferred else extremes(false,all)
        if(winning.exists==a.no)return null
        var low=0
        var high=maxPrefix
        var restriction=all
        while(low<high){
            val L=low+(high-low)/2+(high-low)%2
            val constraint=threshold(L)
            val domain=extremes(quality,constraint)
            if(domain.exists!=a.no){low=L;winning=domain;restriction=constraint}else high=L-1
        }
        val score=a.choose(winning.exists,S(winning.low).max(S(winning.high)),zero)
        val answer=checkNotNull(a.maximum(winning.exists,score.msb()))
        val utility=answer.score.fold(Z.ZERO){v,b->v.shiftLeft(1)+if(b)Z.ONE else Z.ZERO}
        val count=if(answer.multiplicity==Z.ONE)a.moment(n,answer.predicate).intValueExact()else null
        return PrefixSolution(low,Solution(this,answer.predicate,answer.multiplicity,quality,utility,count,restriction))
    }
}
