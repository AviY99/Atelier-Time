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
        val resetCorrection:((Int)->Long)?=null,
        val position:I?=null,val enabled:Int?=null)
    private val exposures=mutableListOf<ExposureAt>()
    fun add(e:ExposureAt){exposures+=e}
    val isEmpty get()=exposures.isEmpty()
    val maxRules get()=2*exposures.size
    /** One directed G_K difference; enabled is an exact algebraic predicate. */
    data class Rule(val from:I,val to:I,val shift:I,val enabled:Int)
    /** Deferred certificate: no interval arithmetic until the caller
     * confirms that the current endpoint still needs to be rejected. */
    data class Fence(val h:I,val r:I,val threshold:I,val enabled:Int)
    data class Projected(val scalar:Int,val rules:List<Rule>,val fences:List<Fence>)
    private data class FenceKey(val h:List<Int>,val r:List<Int>,val threshold:List<Int>)
    fun cutsFor(p:Projected,mask:Int):List<I>{
        val merged=linkedMapOf<FenceKey,Fence>()
        for(f in p.fences){
            val on=a.and(mask,f.enabled)
            if(on==a.no)continue
            val key=FenceKey(f.h.bits,f.r.bits,f.threshold.bits)
            val prior=merged[key]
            merged[key]=f.copy(enabled=if(prior==null)on else a.or(prior.enabled,on))
        }
        return merged.values.flatMap{d.spanGeFences(it.h,it.r,it.threshold,it.enabled)}
            .distinctBy{it.bits}
    }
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
        val fences=mutableListOf<Fence>()
        fun fence(h:I,r:I,threshold:I,on:Int){
            if(certificate&&on!=a.no)fences+=Fence(h,r,threshold,on)
        }
        fun lambda(x:I)=(x.min(n-one)-first+one).max(zero)
        for(e in exposures){
            val h=e.position?:e.h?.let(::value)?:n
            val v=h-one
            val active=e.enabled?:e.h?.let{value(it).atMost(n)}?:a.yes
            val activeMask=a.and(mask,active)
            if(activeMask==a.no)continue
            val exact=e.receipt.required!=null
            val limit=value(Z.valueOf(1500)+Z.valueOf(e.receipt.amount)-Z.valueOf(e.added))
            fun wc(x:I)=correction(e.workCorrection,x,0,d.N)
            fun rc(x:I)=correction(e.resetCorrection,x,-1,d.N-1)
            val H=value(e.head)-wc(zero)
            val z=H+Q(h)+wc(h)-limit
            val positive=zero.less(z)
            val negative=z.less(zero)
            val headLimit=limit-H-wc(h)
            fence(h,zero,headLimit+one,activeMask)
            if(exact){
                fence(h,zero,headLimit,activeMask)
                scalar=a.and(scalar,a.not(a.and(active,negative)))
            }
            val positiveMask=a.and(activeMask,positive)
            val relevant=if(exact)a.and(activeMask,a.not(negative))else positiveMask
            if(relevant==a.no)continue

            // V(r)=H+Q(r)+wc(r); r=0 is a real leading-rest
            // coordinate, distinct from the no-reset sentinel.
            fun V(r:I)=H+Q(r)+wc(r)
            fun inverse(lower:Boolean,domain:Int):I{
                val sentinel=if(lower)v+one else first-one
                if(domain==a.no)return sentinel
                if(e.workCorrection!=null){
                    // Invert a supplied monotone corrected prefix by index
                    // bisection, not by scanning possible reset layouts.
                    var l=if(lower)first else first-one
                    var u=if(lower)(v+one).max(l) else v.max(l)
                    repeat(Z.valueOf(d.N.toLong()+2).bitLength()){
                        val mid=if(lower)(l+u).floorDiv(value(2))else(l+u+one).floorDiv(value(2))
                        val r=mid.max(zero).min(n.max(zero))
                        val good=if(lower)z.atMost(V(r))else V(r).atMost(z)
                        val pending=a.and(domain,l.less(u))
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
                    val overlap=a.and(domain,l.atMost(u))
                    if(overlap==a.no)continue
                    val delta=z-V(seg.l)
                    val flat=seg.slope.equal(zero)
                    val noSlope=a.and(overlap,flat)
                    val hasSlope=a.and(overlap,a.not(flat))
                    if(noSlope!=a.no){
                        val flatOk=if(lower)delta.atMost(zero)else zero.atMost(delta)
                        answer=a.choose(a.and(noSlope,flatOk),if(lower)answer.min(l)else answer.max(u),answer)
                    }
                    if(hasSlope!=a.no){
                        val shifted=a.choose(hasSlope,delta,zero)
                        val slope=a.choose(hasSlope,seg.slope.max(one),one)
                        val r=if(lower)seg.l-((-shifted).floorDiv(slope)) else seg.l+shifted.floorDiv(slope)
                        val candidate=if(lower)r.max(l)else r.min(u)
                        val ok=a.and(hasSlope,if(lower)candidate.atMost(u)else l.atMost(candidate))
                        answer=a.choose(ok,if(lower)answer.min(candidate)else answer.max(candidate),answer)
                    }
                }
                return answer
            }
            val lower=inverse(true,positiveMask)
            val upper=if(exact)inverse(false,relevant)else v
            if(certificate){
                // p needs span >= L+1 (negated at p); q needs span >= L
                // (negated at q+1). No other comparisons are needed.
                // A sentinel or a missing neighbor contributes no fence.
                fun neighbor(r:I,domain:Int,strict:Boolean){
                    val on=a.all(listOf(domain,first.atMost(r),r.atMost(v)))
                    if(on==a.no)return
                    val threshold=limit-wc(h)+wc(r)+(if(strict)one else zero)
                    fence(h,r,threshold,on)
                }
                neighbor(lower,positiveMask,true)
                neighbor(lower-one,positiveMask,true)
                if(exact){
                    neighbor(upper,relevant,false)
                    neighbor(upper+one,relevant,false)
                }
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
        return Projected(scalar,rules,fences)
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
