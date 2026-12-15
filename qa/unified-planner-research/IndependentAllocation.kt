package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.consent.ScopedConsent as C

/** Exact separable L1 minimizer when each work phase has its own safety group,
 * with no placement objective. Retains Stage10 textual tie, not a new product policy. */
internal object IndependentAllocation {
    private fun b(v:Long)=B.valueOf(v)
    fun applies(p:List<UnifiedSearch.Phase>,poses:List<Int>):Boolean =
        poses.zipWithNext().all{(a,z)->(a+1 until z).any{i->
            p[i].kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&p[i].lo>=300}}
    private fun lexical(a:Long,h:Long):Long{
        var best=a;var scale=B.ONE
        while(scale<=b(h)){
            val q=(b(a)+scale-B.ONE)/scale*scale
            if(q<=b(h)&&q.toString()<best.toString())best=q.toLong()
            scale*=b(10)
        };return best
    }
    fun solve(p:List<UnifiedSearch.Phase>,poses:List<Int>,regular:List<Int>,targets:List<B>,
              lo:List<Long>,hi:List<Long>,work:Long,caps:Map<String,Long>):List<Long>?{
        val low=poses.map{lo[it]};val high=poses.map{i->minOf(hi[i],work,1500L+minOf(Long.MAX_VALUE-1500,caps[p[i].id]?:0L))}
        if(low.indices.any{low[it]>high[it]})return null
        val total=b(work);val sums={a:List<Long>->a.fold(B.ZERO){v,x->v+b(x)}}
        if(total<sums(low)||total>sums(high))return null
        val target=regular.zip(targets).toMap()
        val middle=poses.indices.map{j->(target[poses[j]]?:b(low[j])).coerceIn(b(low[j]),b(high[j])).toLong()}
        // For a fixed sum the triangle inequality is tight exactly when
        // all deviations from the clipped targets have the same sign.
        val up=total>=sums(middle)
        val l=if(up)middle else low;val h=if(up)high else middle
        val sl=Array(l.size+1){B.ZERO};val sh=Array(h.size+1){B.ZERO}
        for(j in l.indices.reversed()){sl[j]=sl[j+1]+b(l[j]);sh[j]=sh[j+1]+b(h[j])}
        var remaining=total;val d=lo.toMutableList()
        for(j in poses.indices){
            val a=maxOf(b(l[j]),remaining-sh[j+1]).toLong();val z=minOf(b(h[j]),remaining-sl[j+1]).toLong()
            val v=lexical(a,z);d[poses[j]]=v;remaining-=b(v)
        }
        check(remaining==B.ZERO);return d
    }
}
