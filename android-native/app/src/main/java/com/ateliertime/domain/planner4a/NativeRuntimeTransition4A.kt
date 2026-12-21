package com.ateliertime.domain.planner4a

import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import atelier.research.nativebridge.NativeTopology31 as T
import atelier.research.math4a.ReceiptDomain4A as R
import com.ateliertime.domain.*
import java.util.Collections

/**
 * Existing NativeSnapshotTransition.apply's pure runtime update using V4
 * validated intent instead of a legacy search Choice. All timing, history,
 * cue and repeat lock fields are from that existing action transaction.
 * No write, cue delivery or clock freezing; the app owner must perform
 * one atomic compare-and-install of snapshot, ledger, scope and revision.
 */
internal object NativeRuntimeTransition4A {
    private fun <T> list(xs:List<T>):List<T> = Collections.unmodifiableList(ArrayList(xs))
    private fun ms(s:Int)=s.toLong()*1000L
    data class Update internal constructor(val snapshot:ClassTimerSnapshot,
        val scope:NativeConsent4A.Scope,val ledger:L.Ledger,val revision:Long,
        val selection:RunPlanningSelection,val cue:TimerCue?)
    sealed interface Prepared {
        data class Ready(val update:Update):Prepared
        data class Review(val reason:String):Prepared
    }

    fun prepare(session:ApprovedSession,selection:RunPlanningSelection,live:ClassTimerSnapshot,
        now:Long,revision:Long,scope:NativeConsent4A.Scope,ledger:L.Ledger,
        intent:RuntimeActionFrame4A.Intent):Prepared{
        val permit=intent.fresh
        val proposal=permit.proposal
        val f=proposal.frame
        if(live!=f.snapshot||revision!=f.revision||now!=f.nowMs||scope!=f.scope||
            ledger!=f.ledger||selection!=f.selection||PresetCatalog.signature(session)!=f.signature)
            return Prepared.Review("STALE_SNAPSHOT")
        val captured=RuntimeActionFrame4A.capture(session,selection,live,now,revision,scope,ledger,f.request)
        if(captured !is RuntimeActionFrame4A.Read.Ready)return Prepared.Review("OUTSIDE_CAPTURE_DOMAIN")
        val fresh=captured.frame
        if(f.input!=fresh.input||f.eligible!=fresh.eligible||f.correctionMs!=fresh.correctionMs||
            f.correctionSeconds!=fresh.correctionSeconds||f.physicalRemainingMs!=fresh.physicalRemainingMs)
            return Prepared.Review("STALE_BOUNDARY")
        val validated=RuntimeActionFrame4A.checked(fresh,proposal.preview)
        if(validated !is RuntimeActionFrame4A.Planned.Ready||validated.proposal.nextLedger!=proposal.nextLedger)
            return Prepared.Review("NATIVE_TOPOLOGY_OR_IDENTITY_REVIEW")
        val p=permit.phases
        val alternative=permit.alternative
        if(alternative!=null){
            val i=f.input
            if(permit.displayedAlternatives.none{it===alternative}||
                alternative.evidence.receipt!=proposal.preview.consent.receipt||
                !R.matches(alternative.slice.boundary,NativeConsent4A.math(i.rules,p))||
                NativeConsent4A.evidence(alternative.slice.boundary,NativeConsent4A.math(i.rules,p))!=alternative.evidence)
                return Prepared.Review("PLACEMENT_SCOPE_REVIEW")
            val topology=T.project(i.rules,i.before,p,T.Action.valueOf(i.action.name),
                i.currentId,i.targetId,i.currentCursorMs,Math.toIntExact(i.correctedTotalSeconds),ledger)
            val advanced=L.advance(ledger,i.before,p)
            if(!topology.complete||topology.phases!=p||!advanced.ready||advanced.ledger!=permit.ledger)
                return Prepared.Review("PLACEMENT_TOPOLOGY_REVIEW")
        }
        val i=checkNotNull(live.lastPhaseIndex)
        val current=live.activePhases[i]
        val action=f.request.action
        val targetIndex=p.indexOfFirst{it.id==f.request.targetId}
        if(targetIndex<0||p.isEmpty()||p.last().endSeconds.toLong()!=f.input.correctedTotalSeconds)
            return Prepared.Review("INVALID_PROPOSAL")
        val target=p[targetIndex]
        val original=live.activePhases.single{it.id==f.request.targetId}
        if(target.kind!=original.kind||target.startSeconds!=original.startSeconds||
            f.input.targetCursorMs !in ms(target.startSeconds) until ms(target.endSeconds)||
            action in listOf(AlternatingRuntimeBoundary4A.Action.RESTART,AlternatingRuntimeBoundary4A.Action.REPEAT_LAST)&&target!=original)
            return Prepared.Review("INVALID_PROPOSAL")
        if(NativeConsent4A.Scope.restore(session.rules,p,intent.nextScope.risk,intent.nextScope.relations)!=intent.nextScope||
            intent.nextScope!=NativeConsent4A.Scope.confirmed(permit.evidence.report))
            return Prepared.Review("INVALID_APPROVAL_TRANSITION")
        // Same actual fragment closure and exact pause remainder as the
        // existing SnapshotTransition. A failed preview/commit has not
        // appended a fragment, replayed a cue, or advanced the Repeat lock.
        val history=live.observedFragments.toMutableList()
        var remainder=live.pauseRemainderMs
        if(action!=AlternatingRuntimeBoundary4A.Action.RESUME){
            val seconds=((f.input.currentCursorMs-live.fragmentStartMs)/1000).toInt()
            if(seconds>0)history+=RuntimeTimelineSegment(current.id,current.kind,seconds,true)
        }
        if(live.status!=TimerStatus.RUNNING){
            val paused=now-checkNotNull(live.suspendedFromMs)+remainder
            val seconds=(paused/1000L).toInt()
            remainder=paused%1000L
            if(seconds>0)history+=RuntimeTimelineSegment("paused-"+history.size,null,seconds,true)
        }
        val nextLedger=permit.ledger
        if(!C.known(nextLedger,p,history.mapNotNull{h->h.kind?.let{h.id to it}}))
            return Prepared.Review("HISTORY_IDENTITY_REVIEW")
        val lock=when(action){
            AlternatingRuntimeBoundary4A.Action.NEXT->null
            AlternatingRuntimeBoundary4A.Action.REPEAT_LAST->target.id
            else->live.repeatLockedPhaseId
        }
        val cue=if(action==AlternatingRuntimeBoundary4A.Action.NEXT)when(current.kind){
            PhaseKind.POSE->TimerCue.POSE_FINISHED
            PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK->TimerCue.BREAK_FINISHED
            else->null
        }else null
        val total=f.input.correctedTotalSeconds*1000L
        val out=live.copy(status=TimerStatus.RUNNING,elapsedBeforeRunMs=f.input.targetCursorMs,
            runningFromMs=now,suspendedFromMs=null,lostSeconds=Math.toIntExact(f.correctionSeconds),
            lostMillis=f.correctionMs,activePhases=list(p),activeTotalMs=total,lastPhaseIndex=targetIndex,
            nextHasOccurred=live.nextHasOccurred||action==AlternatingRuntimeBoundary4A.Action.NEXT,
            repeatLockedPhaseId=lock,observedFragments=list(history),
            fragmentStartMs=if(action==AlternatingRuntimeBoundary4A.Action.RESUME)live.fragmentStartMs
                else f.input.targetCursorMs,pauseRemainderMs=remainder)
        return Prepared.Ready(Update(out,intent.nextScope,nextLedger,Math.addExact(revision,1),selection,cue))
    }
}
