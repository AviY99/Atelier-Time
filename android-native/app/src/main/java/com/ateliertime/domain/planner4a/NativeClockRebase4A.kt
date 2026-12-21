package com.ateliertime.domain.planner4a

import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import com.ateliertime.domain.*

/** NativeClockRebase's existing exact clock-only path, for V4.
 * Reuse a proof only if the complete same-receipt legal domain and strategy
 * input are invariant. No new tolerance, cached heuristic, or solver call.
 * Scored Specials require a separate established interval certificate. */
internal object NativeClockRebase4A {
    sealed interface Result {
        data class Ready(val intent:RuntimeActionFrame4A.Intent):Result
        data class Review(val reason:String):Result
    }

    fun rebase(session:ApprovedSession,selection:RunPlanningSelection,live:ClassTimerSnapshot,
        now:Long,revision:Long,scope:NativeConsent4A.Scope,ledger:L.Ledger,
        intent:RuntimeActionFrame4A.Intent):Result {
        val permit=intent.fresh
        val old=permit.proposal
        val f=old.frame
        if(live!=f.snapshot||revision!=f.revision||selection!=f.selection||scope!=f.scope||
            ledger!=f.ledger||PresetCatalog.signature(session)!=f.signature)
            return Result.Review("STATE_CHANGED")
        if(now<f.nowMs)return Result.Review("CLOCK_CHANGED")
        if(now==f.nowMs)return Result.Ready(intent)
        val captured=RuntimeActionFrame4A.capture(session,selection,live,now,revision,scope,ledger,f.request)
        val fresh=when(captured){
            is RuntimeActionFrame4A.Read.Ready->captured.frame
            is RuntimeActionFrame4A.Read.Review->return Result.Review(captured.reason)
        }
        val a=f.input;val b=fresh.input
        if(fresh.eligible!=f.eligible||a.currentId!=b.currentId||a.targetCursorMs!=b.targetCursorMs||
            a.correctedTotalSeconds!=b.correctedTotalSeconds||b.currentCursorMs<a.currentCursorMs)
            return Result.Review("BUDGET_OR_BOUNDARY_CHANGED")
        // Same original NativeClockRebase relevant observations:
        // observed Other (including Pause) cannot act as qualifying rest.
        fun relevant(x:List<RuntimeTimelineSegment>)=RuntimeCoordinates4A.history(x)
            .filter{it.kind!=atelier.research.math4a.MathematicalModel4A.PhaseKind.OTHER||!it.observed}
        if(relevant(a.history)!=relevant(b.history))return Result.Review("OBSERVATION_CHANGED")
        val v=old.preview
        if(permit.alternative!=null||permit.displayedAlternatives.isNotEmpty()||
            permit.placement!=P.Decision.NOT_APPLICABLE||v.domain.slices.any{it.balance.ordinals.isNotEmpty()})
            return Result.Review("PLACEMENT_REVALIDATION_REQUIRED")
        // Strictly retain the already established clean/quality path.
        if(v.consent.requiresExplicitReview||!v.selection.endingQuality)
            return Result.Review("DECISION_REVALIDATION_REQUIRED")
        val actual=v.consent.receipt.actual
        val newActual=actual?.copy(history=RuntimeCoordinates4A.history(b.history))
        val exact=v.consent.receipt.copy(actual=newActual)
        // Re-capture legal shapes using the newly sampled cursor and clock;
        // compare every domain coordinate except the non-material Other
        // observations and unused placement clock. The legal callback comes
        // from the identical native builder, whose inputs are checked above.
        val c=AlternatingRuntimeBoundary4A.capture(b.copy(exactReceipt=exact))
        if(c !is AlternatingRuntimeBoundary4A.Capture.Ready)return Result.Review("BOUNDARY_CHANGED")
        if(c.context!=v.domain.context||
            c.boundaries.map{it.slice.key}!=v.domain.slices.map{it.key})
            return Result.Review("BOUNDARY_CHANGED")
        for((prior,next) in v.domain.slices.zip(c.boundaries)){
            val q=next.slice.boundary
            if(prior.boundary.copy(receipt=exact,legal=q.legal)!=q||
                prior.balance.copy(eta=next.slice.balance.eta,gamma=next.slice.balance.gamma)!=next.slice.balance||
                next.slice.balance.ordinals.isNotEmpty()||
                next.protectedMetadata!=v.domain.protectedMetadata[prior.key])
                return Result.Review("BOUNDARY_CHANGED")
        }
        val slices=c.boundaries.map{it.slice}
        val slice=slices.single{it.key==v.selection.slice.key}
        val math=v.selection.phases
        if(!R.matches(slice.boundary,math))return Result.Review("RECEIPT_CHANGED")
        val evidence=NativeConsent4A.evidence(slice.boundary,math)?:return Result.Review("RECEIPT_CHANGED")
        if(evidence!=v.consent.copy(receipt=exact)||evidence.requiresExplicitReview)
            return Result.Review("ACKNOWLEDGEMENT_CHANGED")
        val refreshed=v.copy(selection=v.selection.copy(slice=slice,receipt=exact),consent=evidence,
            domain=UnifiedPlanning4A.Domain(slices,c.context,c.boundaries.associate{it.slice.key to it.protectedMetadata}))
        val checked=RuntimeActionFrame4A.checked(fresh,refreshed)
        if(checked !is RuntimeActionFrame4A.Planned.Ready||checked.proposal.nextLedger!=old.nextLedger)
            return Result.Review("NATIVE_TOPOLOGY_OR_IDENTITY_REVIEW")
        if(intent.nextScope!=NativeConsent4A.Scope.confirmed(evidence.report))
            return Result.Review("ACKNOWLEDGEMENT_CHANGED")
        val renewed=NativeDecision4A.Permit(checked.proposal,permit.placement)
        return Result.Ready(RuntimeActionFrame4A.Intent(renewed,intent.nextScope))
    }
}
