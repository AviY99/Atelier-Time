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
    // §7. Thresholds X(j,i), including the two constant nodes.
    val top=0;val bottom=1
    val size=Math.addExact(2,Math.multiplyExact((N-firstSlot).coerceAtLeast(0),m))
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
    /** §6.3: a receipt amount is a required positive equality; otherwise
     * the cap is min(previous,approved). The head and fixed work offset
     * are supplied by the mathematical boundary, not history guesses.
     * Each r is a graph coordinate of a reset constraint. */
    data class Exposure(val previous:Long,val approved:Long,val required:Long?=null){
        init{require(previous>=0&&approved>=0&&(required==null||required>0))}
        val amount get()=required?:minOf(previous,approved)
    }
    fun law25(h:Int,head:Long,receipt:Exposure,workCorrection:((Int)->Long)?=null,resetCorrection:((Int)->Long)?=null){
        require(h in 1..N&&head>=0)
        val exact=receipt.required!=null;val limitZ=Z.valueOf(1500)+Z.valueOf(receipt.amount);val lim=z(limitZ)
        val act=active(h)
        val wc=workCorrection?:{_:Int->0L};val rc=resetCorrection?:{_:Int->0L}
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
        val H=z(head)+z(wc(h))-z(wc(0))
        val headLarge=spanGe(z(h),zero,lim-H+one)
        if(exact)requireCondition(implies(act,not(spanLe(z(h),zero,lim-H-one))))
        val acceptable=mutableListOf<Condition>()
        // If ordinary gaps reset, at most G.last() consecutive
        // gaps can be nonresetting. Older gaps cannot be the last reset.
        val first=if(b==1&&workCorrection==null&&resetCorrection==null)maxOf(firstSlot,h-1-G.last())else firstSlot
        for(r in first until h){
            val limit=lim-z(wc(h))+z(wc(r))
            val ok=if(exact)spanEq(z(h),z(r),limit)else spanLe(z(h),z(r),limit)
            acceptable+=ok
            if(exact){
                resets(r-1,r,1,and(act,headLarge,ok),rc(r)-rc(r-1))
                resets(r,r-1,0,and(act,spanLe(z(h),z(r),limit-one)),rc(r-1)-rc(r))
            }else{
                val firstEligible=if(r==first)constant(a.yes)else not(spanLe(z(h),z(r-1),lim-z(wc(h))+z(wc(r-1))))
                resets(r-1,h-1,1,and(act,headLarge,ok,firstEligible),rc(h-1)-rc(r-1))
            }
        }
        requireCondition(implies(and(act,headLarge),or(*acceptable.toTypedArray())))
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
        val headLarge=constant(lim.less(W+z(head)))
        if(exact)requireCondition(constant(lim.atMost(W+z(head))))
        val acceptable=mutableListOf<Condition>()
        for(r in firstSlot until N){
            val act=active(r+1)
            val ok=and(act,if(exact)spanEq(n,z(r),lim)else spanLe(n,z(r),lim))
            acceptable+=ok
            if(exact){
                resets(r-1,r,1,and(headLarge,ok))
                resets(r,r-1,0,and(act,spanLe(n,z(r),lim-one)))
            }else{
                val first=if(r==firstSlot)constant(a.yes)else not(spanLe(n,z(r-1),lim))
                val condition=and(headLarge,ok,first)
                // R(n-1)-R(r-1)>=1 in prefix thresholds.
                if(b==0)implication(X(r-1,inverse(G.last().toLong())),bottom,condition)
                else for(i in 0..m)implication(top,X(r-1,i+1),
                    and(condition,constant((n-z(r)-z(G.last())+z(G[i])).less(one))))
            }
        }
        requireCondition(implies(headLarge,or(*acceptable.toTypedArray())))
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
    fun graph(t:I):List<Arc> = edges.map{Arc(it.from,it.to,it.condition.at(t))}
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
    fun legal(t:I):Int{
        val p=scalarLegal(t)
        return if(p==a.no)p else a.and(p,a.not(reachable(graph(t))[bottom]))
    }
    fun quality(t:I)=if(ending.mode==M.Ending.EVEN)a.not(a.all(listOf(one.less(n),t.equal(one),a.not(W.equal(n*P)))))else a.yes
    /** §8.3 interval algebra produces endpoints only from primitive cuts. */
    private fun boundaries(extra:Condition)=cuts(listOf(one,n,z(2))+
        (guards.flatMap{it.cuts}+edges.flatMap{it.condition.cuts}+extra.cuts).flatMap{listOf(it,it-one)})
    private data class Extremes(val exists:Int,val low:I,val high:I)
    private fun extremes(preferred:Boolean?,extra:Condition):Extremes{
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
            val v=BooleanArray(model.size);v[model.top]=true
            for((i,j) in slots.withIndex())for(k in model.firstSlot until model.N)v[model.X(k,i+1)]=k>=j
            return model.graph(model.z(t)).all{e->!model.a.holds(e.enabled,n)||!v[e.u]||v[e.v]}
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
        var yes=Extremes(a.no,n+one,zero);var no=Extremes(a.no,n+one,zero)
        val endpoints=if(ending.mode==M.Ending.EVEN)boundaries(all)else listOf(ruleTail())
        fun include(e:Extremes,t:I,v:Int)=Extremes(a.or(e.exists,v),a.choose(v,e.low.min(t),e.low),a.choose(v,e.high.max(t),e.high))
        for(t in endpoints){
            val law=legal(t);if(law==a.no)continue
            val q=quality(t)
            yes=include(yes,t,a.and(law,q));no=include(no,t,a.and(law,a.not(q)))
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
    /** §9 Preserve within an already fixed K. The caller fixes K and
     * supplies an Optimize witness in that K, not a different receipt.
     * The nominal prefix of Even is n-t (shortening), n-min(t,D)
     * (lengthening), n when D=0; hence nonincreasing in t.
     * For other endings there is only the specified tail. */
    fun preserveInFixedStructure(count:Int,nominalPrefixDependsOnTail:Boolean,optimizeWitness:Solution):Solution?{
        require(!reference&&optimizeWitness.model===this)
        require(optimizeWitness.uniqueCount==count)
        sealed=true
        val quality=checkNotNull(optimizeWitness.quality)
        val ext=extremes(quality,constant(a.yes))
        if(!a.holds(ext.exists,count))return null
        val low=a.value(ext.low,count).intValueExact()
        val deviation=a.value(D,count)
        val upper=if(!nominalPrefixDependsOnTail||ending.mode!=M.Ending.EVEN||deviation==Z.ZERO||
            a.holds(elongated,count)&&deviation<=Z.valueOf(low.toLong()))count else low
        val restriction=interval(one,z(upper))
        val ex=extremes(quality,restriction);val valid=a.and(ex.exists,n.equal(z(count)))
        val utility=S(ex.low).max(S(ex.high))
        val answer=a.maximum(valid,utility.msb())?:return null
        return Solution(this,answer.predicate,answer.multiplicity,quality,a.value(utility,count),count,restriction)
    }
}
