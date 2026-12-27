package atelier.research.nativebridge
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U

/** Isolated, exact constant planned scope per profile. Every tied best
 * local placement retained, including all possible global reference and
 * opposite-side witnesses. Exact receipt/history separately fixed by
 * profile and canonical report-only review. Never used in decision routing.
 */
internal class CompactConstantScope35(val request:T.Request,val frame:T.Frame,
    private val values:List<Pair<U.Plan,T.Choice>>){
    val choices=values.map{it.second}
    fun scope(c:T.Choice)=E.Scope(X.runtime(c).exposure,c.required,c.historyReviewRequired)
    private fun compare(a:U.Plan,b:U.Plan):Int{
        val v=compareValuesBy(a,b,{it.score.net},{it.score.joint},{it.score.loss},{it.score.single},{it.score.tail},{it.score.shift})
        if(v!=0)return v
        fun lex(p:U.Plan)=p.phases.filter{it.kind==C.Kind.POSE}.joinToString(","){it.seconds.toString()}
        val l=lex(a).compareTo(lex(b));return if(l!=0)l else a.topology.compareTo(b.topology)
    }
    fun reference(preferred:T.Choice):P.Result{
        check(preferred.frame===frame&&preferred.request==request&&preferred in choices)
        val exact=scope(preferred)
        return P.certify(X.runtime(preferred),frame.capture.rules.poseSeconds){match->
            val best=mutableMapOf<U.Stratum,Pair<U.Plan,T.Choice>>()
            for(v in values)if(scope(v.second)==exact&&match.matches(v.first)){
                val key=v.second.point.stratum
                val old=best[key]
                if(old==null||compare(v.first,old.first)<0)best[key]=v
            }
            val witnesses=best.entries.sortedWith(compareBy({it.key.count},{it.key.work})).map{v->v.value.second.let{X.runtime(it) to it.point.phases}}
            P.Search(if(witnesses.isEmpty())"NO_WITNESS_IN_DOMAIN" else "READY",witnesses)
        }
    }
}
