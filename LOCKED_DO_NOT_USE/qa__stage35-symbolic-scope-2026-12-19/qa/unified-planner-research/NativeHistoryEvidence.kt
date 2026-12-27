package atelier.research.nativebridge

import atelier.research.consent.ScopedConsent as C

/** Retrospective history only, never a planned future suffix. Durations retain
 * native whole-second granularity. Unknown is evidence, not actual work/rest. */
object NativeHistoryEvidence {
    data class Evidence(val observedWork:Long,val sinceDocumentedRest:Long,
        val unknownSeconds:Long,val unknownFragments:Int,val unresolvedGap:Boolean)
    fun assess(history:List<C.Fragment>):Evidence {
        var total=0L;var work=0L;var unknown=0L;var count=0;var unresolved=false
        for(f in history){
            require(f.seconds>=0)
            if(!f.observed){unknown=Math.addExact(unknown,f.seconds);count=Math.addExact(count,1);unresolved=true;continue}
            when(f.kind){
                C.Kind.POSE->{total=Math.addExact(total,f.seconds);work=Math.addExact(work,f.seconds)}
                C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK->if(f.seconds>=300){work=0;unresolved=false}
                else->Unit
            }
        }
        return Evidence(total,work,unknown,count,unresolved)
    }
    fun replay(history:List<C.Fragment>,target:C.Phase):Long =
        if(target.kind!=C.Kind.POSE)0 else maxOf(0L,Math.addExact(assess(history).sinceDocumentedRest,target.seconds)-1500)
}
