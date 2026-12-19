package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U

/** Only for the two queries of P.certify: first unconstrained exact clean
 * placement, then existence of another globally equal placement on the
 * opposite side of the approved materiality rule. Every globally equal
 * witness must be profile-optimal; all such paths are in the pool.
 * Never use as a general exact-scope/receipt/placement batch. */
internal class CompactCleanProof35(val request:T.Request,val frame:T.Frame,
    private val values:List<Pair<U.Plan,T.Choice>>){
    val choices=values.map{it.second}
    private fun compare(a:U.Plan,b:U.Plan):Int{
        val v=compareValuesBy(a,b,{it.score.net},{it.score.joint},{it.score.loss},{it.score.single},{it.score.tail},{it.score.shift})
        if(v!=0)return v
        fun lex(p:U.Plan)=p.phases.filter{it.kind==C.Kind.POSE}.joinToString(","){it.seconds.toString()}
        val l=lex(a).compareTo(lex(b));return if(l!=0)l else a.topology.compareTo(b.topology)
    }
    fun reference(preferred:T.Choice):P.Result{
        check(preferred.frame===frame&&preferred.request==request&&preferred in choices)
        return P.certify(X.runtime(preferred),frame.capture.rules.poseSeconds){scope->
            check(!scope.modeDeviation&&scope.key.increased.isEmpty()&&scope.key.unverified.isEmpty()&&scope.key.relations.isEmpty())
            val best=mutableMapOf<U.Stratum,Pair<U.Plan,T.Choice>>()
            for(v in values)if(scope.matches(v.first)){
                val key=v.second.point.stratum
                val old=best[key]
                if(old==null||compare(v.first,old.first)<0)best[key]=v
            }
            val witnesses=best.entries.sortedWith(compareBy({it.key.count},{it.key.work})).map{v->v.value.second.let{X.runtime(it) to it.point.phases}}
            P.Search(if(witnesses.isEmpty())"NO_WITNESS_IN_DOMAIN" else "READY",witnesses)
        }
    }
}
