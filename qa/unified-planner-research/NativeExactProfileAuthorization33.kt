package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeReviewAuthorization33 as V
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.unified.ExactExposure33
import atelier.research.unified.UnifiedSearch as U

/**
 * Research exact selected-profile revalidation. The old per-stratum
 * confirmation can miss a selected nonwinning profile. This route is for
 * ALREADY selected zero-mode-loss choices from the verified decision tree,
 * not a method of nominating a candidate or creating a receipt.
 * Nonzero-loss and D169/BAND/interval paths remain separate and unchanged.
 */
object NativeExactProfileAuthorization33 {
    class ModeAcknowledgement private constructor(internal val original:T.Request,internal val choice:T.Choice){
        companion object {
            fun acknowledge(original:T.Request,choice:T.Choice,accepted:Boolean):ModeAcknowledgement?{
                if(!accepted||original.mode==choice.request.mode||original.copy(mode=choice.request.mode)!=choice.request)
                    return null
                return ModeAcknowledgement(original,choice)
            }
        }
    }
    fun confirm(original:T.Request,receipt:T.Receipt,mode:ModeAcknowledgement?,
        history:V.HistoryAcknowledgement?,port:T.Port,review:T.Review):T.Outcome{
        if(!receipt.accepted)return T.Outcome("CANCELLED")
        val old=receipt.choice
        if(original!=old.request&&
            (original.copy(mode=old.request.mode)!=old.request||mode==null||mode.original!=original||mode.choice!==old))
            return T.Outcome("EXPLICIT_MODE_CHOICE_REQUIRED")
        if(receipt.acknowledged!=old.required)return T.Outcome("ACKNOWLEDGEMENT_MISMATCH")
        if(old.historyReviewRequired&&(history==null||history.choice!==old))
            return T.Outcome("HISTORY_REVIEW_REQUIRED")
        if(old.request.policy!=U.Policy.MODE||old.request.stabilize||old.point.score.loss.signum()!=0)
            return T.Outcome("SEPARATE_EXISTING_AUTHORIZATION_PATH")
        val live=port.capture(old.request)
        if(!old.frame.sameState(live))return T.Outcome("STATE_CHANGED")
        if(live.capture.clock.nowMs<old.frame.capture.clock.nowMs||live.capture.clock.cursorMs<old.frame.capture.clock.cursorMs)
            return T.Outcome("CLOCK_CHANGED")
        val e=X.runtime(old).exposure
        // Search exact approval scope and every canonical exact duration
        // profile; do not require the former per-stratum MODE winner.
        // This scope restriction is revalidation of a specific displayed
        // proposal, not a restriction on what the planner may offer.
        val scope=ExactExposure33(e.increased,e.unverified,e.relations,false)
        val fresh=T.scopedPreview(live,old.request,review,scope,old,profileWinners=true)
        if(fresh.status!="READY")return T.Outcome(fresh.status,fresh)
        val material=fresh.choices.filter{V.sameMaterial(old,it)}.distinctBy{it.point to it.required}
        val selected=material.singleOrNull()?:return T.Outcome("PROPOSAL_CHANGED",fresh)
        val intent=V.authorize(receipt,history,selected)?:return T.Outcome("HISTORY_REVIEW_REQUIRED",fresh)
        return T.Outcome(if(port.compareAndCommit(live,intent))"COMMITTED_BY_PORT" else "CONCURRENT_CHANGE")
    }
}
