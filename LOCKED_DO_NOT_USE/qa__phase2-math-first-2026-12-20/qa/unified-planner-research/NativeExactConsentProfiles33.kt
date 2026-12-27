package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.unified.UnifiedSearch as U
import atelier.research.consent.ScopedConsent as C

/** Complete exact ending scope groups, not just one unrestricted winner per
 * stratum. Retain every exact exposure and explicit acknowledgement. No
 * candidate is authorized, discarded, or promoted using this evidence. */
object NativeExactConsentProfiles33{
    data class Scope(val exposure:X.Exposure,val required:T.Requirements,val historyReview:Boolean)
    data class Candidate(val choice:T.Choice,val scope:Scope,val structure:R.Evidence)
    data class Group(val scope:Scope,val candidates:List<Candidate>)
    data class Ending(val mode:U.Mode,val status:String,val groups:List<Group>){
        val all get()=groups.flatMap{it.candidates}
        val accepted get()=all.filter{isAccepted(it.scope)}
    }
    data class Result(val requested:U.Mode,val selected:Ending,val alternate:List<Ending>,val status:String)
    private fun isAccepted(s:Scope)=s.exposure.increased.isEmpty()&&s.exposure.unverified.isEmpty()&&s.exposure.relations.isEmpty()&&
        s.exposure.replayExcess==0L&&(s.exposure.reentryExcess?:0L)==0L&&!s.exposure.modeDeviation&&
        s.required.risk.isEmpty()&&s.required.relations.isEmpty()&&!s.required.replay&&!s.required.reentry&&!s.historyReview
    private fun known(s:String)=s=="READY"||s=="NO_WITNESS_IN_DOMAIN"
    private fun ending(frame:T.Frame,q:T.Request,review:T.Review,batch:PlacementBatch35?):Ending{
        val p=T.exactProfiles(frame,q,review,batch)
        val v=p.choices.map{c->
            check(c.frame===frame&&c.request==q&&c.point.score.loss.signum()==0)
            val x=X.runtime(c);val s=R.runtime(c)
            Candidate(c,Scope(x.exposure,c.required,c.historyReviewRequired),s)
        }
        return Ending(q.mode,p.status,v.groupBy{it.scope}.map{Group(it.key,it.value)})
    }
    fun preview(frame:T.Frame,q:T.Request,review:T.Review):Result=preview(frame,q,review,null)
    internal fun preview(frame:T.Frame,q:T.Request,review:T.Review,batch:PlacementBatch35?,cleanAlternate:((T.Request)->Ending?)?=null,
        exactCompact:((T.Request)->Ending?)?=null,mathFirst:Boolean=false):Result{
        if(q.policy!=U.Policy.MODE||q.stabilize)return Result(q.mode,Ending(q.mode,"SEPARATE_STABILIZATION_OR_POLICY",emptyList()),emptyList(),"ENGINEERING_REVIEW")
        val chosen=exactCompact?.invoke(q)?:ending(frame,q,review,batch)
        // Only defined other modes; no arbitrary Custom ratio. Distinct
        // requests require an explicit mode change. Single-fallback status
        // stays visible; do not silently reinterpret it as true Even.
        val others=if(known(chosen.status)&&chosen.accepted.none{it.choice.point.score.single==0}){
            listOf(U.Mode.EVEN,U.Mode.REMAINDER).filter{it!=q.mode}.map{
                val request=q.copy(mode=it)
                // Existing exception route ignores every non-clean
                // alternative in this ending once a true clean witness
                // exists. This is a sufficient complete proof for precisely
                // that alternate query. Try it BEFORE the irrelevant full
                // exposure enumeration in mathematical-first research.
                val clean=if(mathFirst)cleanAlternate?.invoke(request)else null
                if(clean!=null)clean else {
                    val original=exactCompact?.invoke(request)?:ending(frame,request,review,batch)
                    if(!known(original.status)&&!mathFirst)cleanAlternate?.invoke(request)?:original else original
                }
            }
        }else emptyList()
        val status=if(!known(chosen.status)||others.any{!known(it.status)})"ENGINEERING_REVIEW"else "COMPLETE_EXACT_PROFILE_EVIDENCE"
        return Result(q.mode,chosen,others,status)
    }
    /** Diagnostic partial order over explicit exception facts within the same
     * ending request. Scope identities and magnitudes are retained. Distinct
     * risks in different phases are not assumed equivalent. No scalar weight,
     * automatic choice or pruning; a genuine comparison still needs the
     * approved structural/placement decision and complete legal evidence. */
    internal fun noGreaterScope(a:Scope,b:Scope):Boolean {
        fun noGreater(a:Map<String,Long>,b:Map<String,Long>)=a.all{(k,v)->b[k]?.let{it>=v}==true}
        fun exposure(v:Set<C.RiskChange>)=v.associate{it.id to it.after}
        return noGreater(a.required.risk,b.required.risk)&&b.required.relations.containsAll(a.required.relations)&&
            noGreater(exposure(a.exposure.increased),exposure(b.exposure.increased))&&
            noGreater(exposure(a.exposure.unverified),exposure(b.exposure.unverified))&&
            b.exposure.relations.containsAll(a.exposure.relations)&&
            a.exposure.replayExcess<=b.exposure.replayExcess&&
            (a.exposure.reentryExcess?:0L)<=(b.exposure.reentryExcess?:0L)&&
            (!a.required.replay||b.required.replay)&&(!a.required.reentry||b.required.reentry)&&
            (!a.historyReview||b.historyReview)&&a.exposure.modeDeviation==b.exposure.modeDeviation
    }
}
