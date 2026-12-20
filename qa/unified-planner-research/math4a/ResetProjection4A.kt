package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.ExactAlgebra4A.Integer as I
import atelier.research.math4a.MathematicalModel4A as M

/**
 * Edition 3, sections 2–5 and 7: inverse work coordinates, compact
 * reset-count inequalities, and their local interval certificates.
 * This class calculates algebraic coordinates, never candidate layouts.
 */
internal class ResetProjection4A(private val d:ClosedExtraction4A) {
    private val a=d.a
    private val zero=a.number(0)
    private val one=a.number(1)
    private val first=a.number(d.firstSlot)
    private val beta=if(d.budget.ordinary>=300)1 else 0
    val prefix=IntArray(d.m+1).also{g->
        d.budget.specials.forEachIndexed{i,s->
            g[i+1]=g[i]+kotlin.math.abs((if(s.seconds>=300)1 else 0)-beta)
        }
    }
    data class ExposureAt(val h:Int?,val head:Long,val added:Long,
        val receipt:ClosedExtraction4A.Exposure,
        val workCorrection:((Int)->Long)?=null,
        val resetCorrection:((Int)->Long)?=null)
    private val exposures=mutableListOf<ExposureAt>()
    fun add(e:ExposureAt){exposures+=e}
    val isEmpty get()=exposures.isEmpty()
    val maxRules get()=2*exposures.size
    /** One directed G_K difference; enabled is an exact algebraic predicate. */
    data class Rule(val from:I,val to:I,val shift:I,val enabled:Int)
    data class Projected(val scalar:Int,val rules:List<Rule>,val cuts:List<I>)
    private fun value(x:Int)=a.number(x)
    private fun value(x:Long)=a.number(x)
    private fun value(x:Z)=a.number(x)
    private fun correction(f:((Int)->Long)?,x:I,lo:Int,hi:Int):I{
        if(f==null)return zero
        val c=x.constantValue()
        if(c!=null)return value(f(c.intValueExact().coerceIn(lo,hi)))
        // A supplied physical correction is immutable; only its actual
        // change points define this piecewise-constant lookup.
        var previous=f(lo);var result=value(previous)
        for(j in lo+1..hi){
            val next=f(j)
            if(next!=previous){result=a.choose(value(j).atMost(x),value(next),result);previous=next}
        }
        return result
    }

    private fun build(t:I,certificate:Boolean,mask:Int):Projected {
        if(mask==a.no)return Projected(a.yes,emptyList(),emptyList())
        val p=d.profile(t)
        val n=d.n
        val P=value(d.budget.nominal)
        fun Q(j:I):I{
            val tail=(j-p.k).max(zero)
            return when(d.ending.mode){
                M.Ending.EVEN->P*j.min(p.k)+p.base*tail+(tail-(t-p.remainder)).max(zero)
                M.Ending.REMAINDER->P*j.min(p.k)+a.choose(j.equal(n),p.R,zero)
                M.Ending.CUSTOM->a.choose(n.equal(one),a.choose(j.equal(n),d.W,zero),
                    P*j.min(p.k)+a.choose((n-one).atMost(j),p.firstCustom,zero)+
                    a.choose(j.equal(n),p.R-p.firstCustom,zero))
            }
        }
        data class Segment(val l:I,val u:I,val slope:I)
        val segments=when(d.ending.mode){
            M.Ending.EVEN->listOf(Segment(zero,p.k,P),Segment(p.k,n-p.remainder,p.base),
                Segment(n-p.remainder,n,p.base+one))
            M.Ending.REMAINDER->listOf(Segment(zero,n-one,P),Segment(n-one,n,p.R))
            M.Ending.CUSTOM->listOf(Segment(zero,(n-value(2)).max(zero),P),
                Segment((n-value(2)).max(zero),(n-one).max(zero),p.firstCustom),
                Segment((n-one).max(zero),n,a.choose(n.equal(one),d.W,p.R-p.firstCustom)))
        }
        var scalar=a.yes
        val rules=mutableListOf<Rule>()
        val cuts=mutableListOf<I>()
        fun addCuts(c:ClosedExtraction4A.Condition){if(certificate)cuts+=c.cuts}
        fun lambda(x:I)=(x.min(n-one)-first+one).max(zero)
        for(e in exposures){
            val h=e.h?.let(::value)?:n
            val v=h-one
            val active=e.h?.let{value(it).atMost(n)}?:a.yes
            if(a.and(mask,active)==a.no)continue
            val exact=e.receipt.required!=null
            val limit=value(Z.valueOf(1500)+Z.valueOf(e.receipt.amount)-Z.valueOf(e.added))
            fun wc(x:I)=correction(e.workCorrection,x,0,d.N)
            fun rc(x:I)=correction(e.resetCorrection,x,-1,d.N-1)
            val H=value(e.head)-wc(zero)
            val z=H+Q(h)+wc(h)-limit
            val positive=zero.less(z)
            val negative=z.less(zero)
            val headLimit=limit-H-wc(h)
            addCuts(d.spanGe(h,zero,headLimit+one))
            if(exact){
                addCuts(d.spanGe(h,zero,headLimit))
                scalar=a.and(scalar,a.not(a.and(active,negative)))
            }
            val relevant=a.and(mask,a.and(active,if(exact)a.not(negative)else positive))
            if(relevant==a.no)continue

            // V(r)=H+Q(r)+wc(r); r=0 is a real leading-rest
            // coordinate, distinct from the no-reset sentinel.
            fun V(r:I)=H+Q(r)+wc(r)
            fun inverse(lower:Boolean):I{
                val sentinel=if(lower)v+one else first-one
                if(e.workCorrection!=null){
                    // Invert a supplied monotone corrected prefix by index
                    // bisection, not by scanning possible reset layouts.
                    var l=if(lower)first else first-one
                    var u=if(lower)(v+one).max(l) else v.max(l)
                    repeat(Z.valueOf(d.N.toLong()+2).bitLength()){
                        val mid=if(lower)(l+u).floorDiv(value(2))else(l+u+one).floorDiv(value(2))
                        val r=mid.max(zero).min(n.max(zero))
                        val good=if(lower)z.atMost(V(r))else V(r).atMost(z)
                        val pending=l.less(u)
                        if(lower){
                            val yes=a.and(pending,good)
                            val no=a.and(pending,a.not(good))
                            u=a.choose(yes,mid,u);l=a.choose(no,mid+one,l)
                        }else{
                            val yes=a.and(pending,good)
                            val no=a.and(pending,a.not(good))
                            l=a.choose(yes,mid,l);u=a.choose(no,mid-one,u)
                        }
                    }
                    return a.choose(v.less(first),sentinel,l)
                }
                var answer=sentinel
                for(seg in segments){
                    val l=seg.l.max(first);val u=seg.u.min(v)
                    val delta=z-V(seg.l)
                    val flat=seg.slope.equal(zero)
                    val s=seg.slope.max(one)
                    val r=if(lower)seg.l-((-delta).floorDiv(s)) else seg.l+delta.floorDiv(s)
                    val candidate=if(lower)r.max(l)else r.min(u)
                    val valid=a.and(l.atMost(u),if(lower)candidate.atMost(u)else l.atMost(candidate))
                    val flatOk=if(lower)delta.atMost(zero)else zero.atMost(delta)
                    val ordinary=a.and(a.not(flat),valid)
                    val flatValid=a.all(listOf(flat,l.atMost(u),flatOk))
                    val x=a.choose(flatValid,if(lower)l else u,candidate)
                    val ok=a.or(ordinary,flatValid)
                    answer=a.choose(ok,if(lower)answer.min(x)else answer.max(x),answer)
                }
                return answer
            }
            val lower=inverse(true)
            val upper=if(exact)inverse(false)else v
            if(certificate){
                // The current p/q and its neighbor are symbolic functions
                // of n at the current tail boundary. Only those adjacent
                // comparisons supply the next exact interval fence.
                fun fence(r:I){
                    val j=r.max(zero).min(v.max(zero))
                    val threshold=limit-wc(h)+wc(j)
                    addCuts(d.spanGe(h,j,threshold))
                    addCuts(d.spanGe(h,j,threshold+one))
                }
                fence(lower);fence(lower-one)
                if(exact){fence(upper);fence(upper+one)}
            }
            fun range(x:I,y:I,k:Int,on:Int){
                if(a.and(mask,on)==a.no)return
                val shift=value(k)-value(beta)*(lambda(y)-lambda(x))-(rc(y)-rc(x))
                rules+=if(beta==0)Rule(x,y,shift,on)else Rule(y,x,shift,on)
            }
            if(exact){
                val required=a.and(active,positive)
                scalar=a.and(scalar,a.or(a.not(required),lower.atMost(upper)))
                range(lower-one,upper,1,required)
                // R(v)-R(q)=0; monotonicity supplies the other direction.
                range(v,upper,0,a.and(active,a.not(negative)))
            }else range(lower-one,v,1,a.and(active,positive))
        }
        return Projected(scalar,rules,cuts.distinctBy{it.bits})
    }
    fun at(t:I,certificate:Boolean=false,mask:Int=a.yes)=build(t,certificate,mask)

    /** G_K on a vector of slot coordinates; no threshold grid. */
    fun g(x:I,slots:List<I>):I{
        var result=zero
        for(i in slots.indices)if(prefix[i+1]!=prefix[i])result+=a.flag(slots[i].atMost(x))
        return result
    }
    /** Lift the exact compact inequalities into the structural relation's
     * own named-coordinate algebra. */
    fun membership(p:Projected,target:ExactAlgebra4A,lift:ExactAlgebra4A.Translation,slots:List<I>):Int{
        fun count(x:I):I{
            var result=target.number(0)
            val v=lift.integer(x)
            for(i in slots.indices)if(prefix[i+1]!=prefix[i])result+=target.flag(slots[i].atMost(v))
            return result
        }
        var answer=lift.predicate(p.scalar)
        for(rule in p.rules){
            val on=lift.predicate(rule.enabled)
            val valid=(count(rule.from)+lift.integer(rule.shift)).atMost(count(rule.to))
            answer=target.and(answer,target.or(target.not(on),valid))
        }
        return answer
    }
}
