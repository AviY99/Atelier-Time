package atelier.research.consent

/** Exact feasibility in the OPTIONAL no-new/increased planned-risk tier for a fixed topology.
 * This is not an eligibility gate, a complete optimizer, or proof of product infeasibility. */
object ScopedFeasibility {
    data class Bound(val id:String,val kind:ScopedConsent.Kind,val lo:Long,val hi:Long=lo)
    data class Witness(val durations:List<Long>)
    fun solve(seconds:Long,bounds:List<Bound>,beforeExposure:Map<String,Long>):Witness? {
        require(seconds>=0 && bounds.map{it.id}.distinct().size==bounds.size)
        require(beforeExposure.values.all{it>=0})
        require(bounds.all{it.lo>=0 && it.hi>=it.lo &&
            (if(it.kind==ScopedConsent.Kind.POSE)it.lo>=60 else it.lo==it.hi)})
        var spare=seconds
        for(b in bounds){if(b.lo>spare)return null;spare-=b.lo}
        val duration=bounds.map{it.lo}.toMutableList()
        val groups=mutableListOf<MutableList<Int>>(mutableListOf())
        for((i,b) in bounds.withIndex())when(b.kind){
            ScopedConsent.Kind.POSE->groups.last().add(i)
            ScopedConsent.Kind.SHORT_BREAK,ScopedConsent.Kind.SPECIAL_BREAK->if(b.lo>=300)groups.add(mutableListOf())
            else->Unit
        }
        // Saturation at the whole physical budget is exact: no prefix can exceed it.
        fun plus(a:Long,b:Long):Long=if(a>=seconds-minOf(b,seconds))seconds else a+b
        for(g in groups){
            val low=LongArray(g.size+1);val high=LongArray(g.size+1)
            for((j,i) in g.withIndex()){
                val b=bounds[i];low[j+1]=low[j]+b.lo
                val cap=plus(minOf(1500L,seconds),beforeExposure[b.id]?:0L)
                high[j+1]=minOf(cap,plus(high[j],b.hi))
                if(low[j+1]>high[j+1])return null
            }
            val extra=minOf(spare,high.last()-low.last());spare-=extra
            var total=low.last()+extra
            for(j in g.indices.reversed()){
                val b=bounds[g[j]];val d=maxOf(b.lo,total-high[j]);check(d<=b.hi&&total-d in low[j]..high[j])
                duration[g[j]]=d;total-=d
            }
            check(total==0L)
        }
        return if(spare==0L)Witness(duration) else null
    }
}
