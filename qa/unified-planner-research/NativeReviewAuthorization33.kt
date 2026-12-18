package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeReviewEvidence33 as R

/** Approved research policy for score-only refresh and explicit historical
 * uncertainty review. Never invent observations or change the 25/5 report.
 * Old routing and interval certificates remain available, unchanged.
 * Fresh point must be obtained from a completed full preview and committed
 * through the owner's exact snapshot/clock CAS. */
object NativeReviewAuthorization33 {
    class HistoryAcknowledgement private constructor(internal val choice:T.Choice,internal val facts:R.History){
        companion object {
            fun acknowledge(choice:T.Choice,displayed:R.History,accepted:Boolean):HistoryAcknowledgement?{
                if(!accepted||!choice.historyReviewRequired||displayed!=R.history(choice.frame.capture.history))return null
                return HistoryAcknowledgement(choice,displayed)
            }
        }
    }
    // A capability bound to precisely one freshly verified Choice instance.
    class HistoryPermit private constructor(private val choice:T.Choice){
        internal fun matches(other:T.Choice)=other===choice&&other.historyReviewRequired
        companion object {
            internal fun verify(ack:HistoryAcknowledgement?,old:T.Choice,fresh:T.Choice):HistoryPermit?{
                if(ack==null||ack.choice!==old||!old.historyReviewRequired||!fresh.historyReviewRequired||
                    ack.facts!=R.history(old.frame.capture.history)||ack.facts!=R.history(fresh.frame.capture.history)||
                    !sameMaterial(old,fresh))return null
                return HistoryPermit(fresh)
            }
        }
    }
    /** Ignore solely diagnostic clock-dependent score components. Preserve
     * mode loss, count, tail, all other point fields, raw actual history,
     * boundary budget/bounds, eligibility, state, deadline and exact scope. */
    fun sameMaterial(old:T.Choice,fresh:T.Choice):Boolean {
        val a=old.point;val d=fresh.point;val b=old.boundary;val f=fresh.boundary
        val x=old.frame.capture.clock;val y=fresh.frame.capture.clock
        return old.request==fresh.request&&old.frame.sameState(fresh.frame)&&
            y.nowMs>=x.nowMs&&y.cursorMs>=x.cursorMs&&y.nowMs<y.physicalDeadlineMs&&
            old.frame.capture.history==fresh.frame.capture.history&&
            a.score.loss==d.score.loss&&a.score.single==d.score.single&&a.score.tail==d.score.tail&&
            a.copy(score=d.score)==d&&old.required==fresh.required&&old.historyReviewRequired==fresh.historyReviewRequired&&
            b.action==f.action&&b.targetId==f.targetId&&b.targetCursorMs==f.targetCursorMs&&
            b.correctedSeconds==f.correctedSeconds&&b.totalSeconds==f.totalSeconds&&b.bounds==f.bounds&&b.replayExcess==f.replayExcess
    }
    internal fun authorize(receipt:T.Receipt,ack:HistoryAcknowledgement?,fresh:T.Choice):T.Intent?{
        val old=receipt.choice
        if(!receipt.accepted||receipt.acknowledged!=old.required||!sameMaterial(old,fresh))return null
        val permit=if(fresh.historyReviewRequired)HistoryPermit.verify(ack,old,fresh)?:return null else null
        return T.Intent(fresh,T.nextScope(fresh),permit)
    }
    /** A diagnostic refresh is never a commit. This path recaptures and
     * recomputes the complete proposal, then asks the existing owner CAS to
     * install precisely the newly validated choice. Certificate proof remains
     * required for any owner path attempting an interval instead of exact CAS. */
    fun confirm(receipt:T.Receipt,history:HistoryAcknowledgement?,port:T.Port,review:T.Review):T.Outcome{
        if(!receipt.accepted)return T.Outcome("CANCELLED")
        val old=receipt.choice
        if(receipt.acknowledged!=old.required)return T.Outcome("ACKNOWLEDGEMENT_MISMATCH")
        if(old.historyReviewRequired&&(history==null||history.choice!==old))
            return T.Outcome("HISTORY_REVIEW_REQUIRED")
        val live=port.capture(old.request)
        if(!old.frame.sameState(live))return T.Outcome("STATE_CHANGED",T.preview(live,old.request,review))
        if(live.capture.clock.nowMs<old.frame.capture.clock.nowMs||live.capture.clock.cursorMs<old.frame.capture.clock.cursorMs)
            return T.Outcome("CLOCK_CHANGED")
        val pv=T.preview(live,old.request,review)
        if(pv.status!="READY")return T.Outcome(pv.status,pv)
        val selected=pv.choices.singleOrNull{it.point.stratum==old.point.stratum}
            ?:return T.Outcome("PROPOSAL_CHANGED",pv)
        if(!sameMaterial(old,selected))return T.Outcome("PROPOSAL_CHANGED",pv)
        val intent=authorize(receipt,history,selected)?:return T.Outcome("HISTORY_REVIEW_REQUIRED",pv)
        return T.Outcome(if(port.compareAndCommit(live,intent))"COMMITTED_BY_PORT" else "CONCURRENT_CHANGE")
    }
}
