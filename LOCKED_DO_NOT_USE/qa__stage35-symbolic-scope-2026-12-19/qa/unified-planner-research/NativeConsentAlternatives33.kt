package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33

/**
 * Research route evidence for Q3/Q4. The approved selected mode, risk,
 * relationship, actual-history, and D169 scopes cannot be silently exchanged.
 * No winner, receipt, authorization, user dialog, or timer mutation is produced.
 * Every emitted option is tied to the same actual captured frame. An offered
 * alternate ending has its own distinct request and requires explicit choice.
 */
object NativeConsentAlternatives33 {
    enum class Kind { ACCEPTED_ZERO_MODE_LOSS, ACCEPTED_ENDING_DEVIATION,
        NEW_APPROVAL_ZERO_MODE_LOSS, NEW_APPROVAL_ENDING_DEVIATION, RETAINED_UNVERIFIED_OR_HISTORY_REVIEW }
    enum class Route { ACCEPTED_ZERO_LOSS_AVAILABLE, EXPLICIT_TRADEOFF_REVIEW,
        NO_WITNESS_IN_SEARCHED_DOMAIN, ENGINEERING_REVIEW }
    data class Option(val choice:T.Choice,val vector:X.Vector,val structure:R.Evidence,
        val kind:Kind, val endingDeviation:Boolean,val singleShortFallback:Boolean,
        val observedWorkMs:Long,val futureWorkMs:Long)
    data class AlternativeEnding(val originalMode:U.Mode,val offeredMode:U.Mode,val status:String,val accepted:List<Option>)
    data class Result(val route:Route,val exactStatus:String,val unrestrictedStatus:String,
        val acceptedExact:List<Option>,val alternateEndings:List<AlternativeEnding>,val unrestricted:List<Option>)
    private fun acceptedScope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    private fun kind(c:T.Choice,v:X.Vector):Kind {
        if(c.historyReviewRequired||v.exposure.unverified.isNotEmpty())return Kind.RETAINED_UNVERIFIED_OR_HISTORY_REVIEW
        val warnings=c.required.risk.isNotEmpty()||c.required.relations.isNotEmpty()||c.required.replay||c.required.reentry||
            v.exposure.increased.isNotEmpty()||v.exposure.relations.isNotEmpty()||v.exposure.replayExcess>0L||(v.exposure.reentryExcess?:0)>0L
        return if(warnings){
            if(v.exposure.modeDeviation)Kind.NEW_APPROVAL_ENDING_DEVIATION else Kind.NEW_APPROVAL_ZERO_MODE_LOSS
        }else{
            if(v.exposure.modeDeviation)Kind.ACCEPTED_ENDING_DEVIATION else Kind.ACCEPTED_ZERO_MODE_LOSS
        }
    }
    private fun option(c:T.Choice):Option{
        val v=X.runtime(c)
        return Option(c,v,R.runtime(c),kind(c,v),v.exposure.modeDeviation,v.score.single!=0,
            c.point.observedWorkMs,c.point.futureWorkMs)
    }
    private fun known(s:String)=s=="READY"||s=="NO_WITNESS_IN_DOMAIN"
    fun preview(frame:T.Frame,request:T.Request,review:T.Review):Result{
        // Keep existing independent D169/BAND per-stratum stabilization intact.
        // This diagnostic cannot certify that separate selection path.
        if(request.policy!=U.Policy.MODE||request.stabilize)
            return Result(Route.ENGINEERING_REVIEW,"SEPARATE_STABILIZATION_OR_POLICY","NOT_SEARCHED",emptyList(),emptyList(),emptyList())
        val exact=T.acceptedPreview(frame,request,review,acceptedScope(),true)
        val unrestricted=T.preview(frame,request,review)
        val x=exact.choices.map(::option);val u=unrestricted.choices.map(::option)
        check(x.all{it.choice.frame===frame&&it.choice.request==request&&it.kind==Kind.ACCEPTED_ZERO_MODE_LOSS})
        check(u.all{it.choice.frame===frame&&it.choice.request==request})
        // Stage33n attempt 1's exhaustive positive loss slice hit SEARCH_LIMIT.
        // Here offer other *defined* ending modes as distinct exact requests
        // only when the selected mode has no accepted zero-loss witness.
        // An alternate mode request is NEVER the original request, and its
        // selection requires an explicit mode choice; no cross-mode ranking.
        // No invented Custom ratio, and no claim of exhaustive nonexact plans.
        val alternatives=if(exact.status=="NO_WITNESS_IN_DOMAIN"){
            listOf(U.Mode.EVEN,U.Mode.REMAINDER).filter{it!=request.mode}.map{mode->
                val alternate=request.copy(mode=mode)
                val result=T.acceptedPreview(frame,alternate,review,acceptedScope(),true)
                val witnesses=result.choices.map(::option)
                check(witnesses.all{it.choice.frame===frame&&it.choice.request==alternate&&it.kind==Kind.ACCEPTED_ZERO_MODE_LOSS})
                AlternativeEnding(request.mode,mode,result.status,witnesses)
            }
        }else emptyList()
        val route=when{
            !known(exact.status)||!known(unrestricted.status)||alternatives.any{!known(it.status)}->Route.ENGINEERING_REVIEW
            x.isNotEmpty()->Route.ACCEPTED_ZERO_LOSS_AVAILABLE
            alternatives.any{it.accepted.isNotEmpty()}||u.isNotEmpty()->Route.EXPLICIT_TRADEOFF_REVIEW
            else->Route.NO_WITNESS_IN_SEARCHED_DOMAIN
        }
        return Result(route,exact.status,unrestricted.status,x,alternatives,u)
    }
}
