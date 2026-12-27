package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeSpecialOptimization as N
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C

/**
 * Request-local research reuse of the COMPLETE canonical zero-loss witness set
 * already searched by exactProfiles. No sharing between captures/reviews,
 * requests, modes, or confirmation. A profile fixes every adjustable
 * duration and a topology fixes all remaining phases; therefore MODE exact
 * profile enumeration contains every raw witness of a zero-loss PLACEMENT
 * search in that same domain. Filtering the exact exposure and native
 * consent predicate cannot create a new witness. Select with the ORIGINAL
 * within-stratum PLACEMENT ordering, including the raw pose-string and
 * topology tie-breaks; the separate opposite-side proof still runs against
 * the same complete set. No ranking, legal coverage, or approval changes.
 *
 * Default off; verify mode executes the original search as an independent
 * shadow oracle. Incomplete domains are never installed in this pool.
 */
internal class PlacementBatch35(private val frame:T.Frame,private val review:T.Review,private val acceptedOnly:Boolean=false) {
    companion object {
        val enabled=java.lang.Boolean.getBoolean("atelier.research.placementBatch")
        val verify=java.lang.Boolean.getBoolean("atelier.research.placementBatchVerify")
        val cleanEnabled=java.lang.Boolean.getBoolean("atelier.research.cleanPlacementBatch")
        val cleanVerify=java.lang.Boolean.getBoolean("atelier.research.cleanPlacementBatchVerify")
    }
    data class Witness(val raw:U.Plan,val native:N.Point)
    private val pools=mutableMapOf<T.Request,Map<ExactExposure33.Key,List<Witness>>>()
    fun install(f:T.Frame,q:T.Request,r:T.Review,values:List<Witness>,acceptedCoverage:Boolean=false){
        require(acceptedCoverage==acceptedOnly)
        require(f===frame&&r===review&&q.policy==U.Policy.MODE&&!q.stabilize)
        check(values.all{it.raw.score.loss.signum()==0&&it.native.score==it.raw.score})
        if(acceptedOnly)check(values.all{cleanKey(ExactExposure33.key(it.raw))})
        check(q !in pools)
        pools[q]=values.groupBy{ExactExposure33.key(it.raw)}
    }
    /** Null means no applicable complete pool: retain original route. */
    fun select(f:T.Frame,q:T.Request,r:T.Review,scope:ExactExposure33,
        additional:((N.Point)->Boolean)?,preferred:T.Choice?=null):List<N.Point>? {
        if(f!==frame||r!==review||q.policy!=U.Policy.PLACEMENT||q.stabilize||scope.modeDeviation)return null
        // An accepted-only pool is complete ONLY for references whose exact
        // native requirements imply the original acceptedOnly predicate.
        // No use for other exposure/receipt scopes, even in the same frame.
        if(acceptedOnly){
            val c=preferred?:return null
            if(!cleanKey(scope.key)||c.frame!==frame||c.request!=q.copy(policy=U.Policy.MODE)||
                c.required.risk.isNotEmpty()||c.required.relations.isNotEmpty()||c.required.replay||c.required.reentry||
                c.point.replayExcess!=0L||(c.point.reentryRisk?.excess?:0L)!=0L||c.historyReviewRequired||additional==null)return null
        }
        val index=pools[q.copy(policy=U.Policy.MODE)]?:return null
        val start=Stage35SearchTiming.mark()
        val candidates=index[scope.key]?:emptyList()
        val best=mutableMapOf<U.Stratum,Witness>()
        for(w in candidates){
            if(!scope.matches(w.raw)||additional?.invoke(w.native)==false)continue
            val old=best[w.native.stratum]
            if(old==null||compare(w.raw,old.raw)<0)best[w.native.stratum]=w
        }
        val points=best.entries.sortedWith(compareBy({it.key.count},{it.key.work})).map{it.value.native}
        Stage35SearchTiming.record(if(acceptedOnly)"clean_batch_placement" else "batch_placement","action=${q.action},mode=${q.mode}",if(points.isEmpty())"EMPTY" else "COMPLETE",start,candidates.size.toLong(),points.size)
        return points
    }
    private fun cleanKey(k:ExactExposure33.Key)=!k.modeDeviation&&k.increased.isEmpty()&&k.unverified.isEmpty()&&k.relations.isEmpty()
    fun shadowRequired()=if(acceptedOnly)cleanVerify else verify
    fun isAcceptedOnly()=acceptedOnly
    // Exact runtime placement comparator in UnifiedSearch.search, where
    // scoreScale/common denominators are identical within one stratum.
    private fun compare(a:U.Plan,b:U.Plan):Int{
        val v=compareValuesBy(a,b,{it.score.net},{it.score.joint},{it.score.loss},{it.score.single},{it.score.tail},{it.score.shift})
        if(v!=0)return v
        fun lex(p:U.Plan)=p.phases.filter{it.kind==C.Kind.POSE}.joinToString(","){it.seconds.toString()}
        val l=lex(a).compareTo(lex(b))
        return if(l!=0)l else a.topology.compareTo(b.topology)
    }
}
