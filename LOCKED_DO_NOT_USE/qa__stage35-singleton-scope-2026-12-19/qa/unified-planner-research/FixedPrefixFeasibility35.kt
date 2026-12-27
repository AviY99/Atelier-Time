package atelier.research.unified

import atelier.research.consent.ScopedConsent as C

/** Research-only exact feasibility shortcut for a singleton integer duration box.
 * If all lower/upper bounds coincide, the network has only one possible
 * vector of durations: graph costs cannot select a different witness.
 * Check the identical global prefix, per-rest-group cap, lower exposure
 * and total-work constraints of PrefixFlow before returning that vector.
 * Does not replace any legal/consent/placement/canonical scope checks
 * surrounding the call. No use for intervals, no new product constraint. */
internal object FixedPrefixFeasibility35 {
    val enabled=java.lang.Boolean.getBoolean("atelier.research.fixedFlow")
    fun solve(p:List<UnifiedSearch.Phase>,d:List<Long>,work:Long,caps:Map<String,Long>,
        prefix:Map<Int,LongRange>,requiredExposure:Map<String,Long>):List<Long>?{
        require(d.size==p.size)
        if(p.none{it.kind==C.Kind.POSE})return if(work==0L)d else null
        require(prefix.keys.all{it in 0..p.size})
        var global=0L
        var group=0L
        for(i in p.indices){
            if(prefix[i]?.let{global !in it}==true)return null
            val phase=p[i]
            if(phase.kind==C.Kind.POSE){
                val v=d[i]
                if(v<0||global>work||v>work-global)return null
                global+=v;group+=v // group <= global <= work, checked above
                val upper=minOf(work,1500L+minOf(Long.MAX_VALUE-1500,caps[phase.id]?:0L))
                if(group>upper)return null
                val wanted=requiredExposure[phase.id]
                if(wanted!=null&&(wanted<=0L||wanted>Long.MAX_VALUE-1500||group<1500L+wanted))return null
            }else if(phase.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&phase.lo>=300L)group=0L
        }
        if(global!=work||prefix[p.size]?.let{global !in it}==true)return null
        return d
    }
}
