package com.ateliertime.domain.planner4a

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import atelier.research.nativebridge.NativeTopology31 as T
import com.ateliertime.domain.*
import java.util.Collections

/**
 * Read-only bridge from the existing ClassTimerSnapshot to the V4 port.
 * The eligibility, single-sample clock correction and observed-fragment
 * capture are the existing NativeSnapshotTransition.capture and
 * NativeBoundaryAdapter.prepare rules. No timer implementation is moved,
 * no phase is advanced, and no cue/approval/checkpoint is written here.
 */
internal object RuntimeActionFrame4A {
    private fun <T> list(xs:List<T>):List<T> = Collections.unmodifiableList(ArrayList(xs))
    private fun <T> set(xs:Set<T>):Set<T> = Collections.unmodifiableSet(LinkedHashSet(xs))
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ms(s:Int)=s.toLong()*1000L

    data class Request(val action:AlternatingRuntimeBoundary4A.Action,val targetId:String,
        val ending:M.EndingRule)
    class Frame internal constructor(
        val revision:Long,val signature:String,val selection:RunPlanningSelection,
        val snapshot:ClassTimerSnapshot,val scope:NativeConsent4A.Scope,
        val ledger:L.Ledger,val request:Request,
        val eligible:Set<String>,val nowMs:Long,val correctionMs:Long,
        val correctionSeconds:Long,val physicalRemainingMs:Long,
        val input:AlternatingRuntimeBoundary4A.Input,
    )
    sealed interface Read {
        data class Ready(val frame:Frame):Read
        data class Review(val reason:String):Read
    }
    fun capture(session:ApprovedSession,selection:RunPlanningSelection,snapshot:ClassTimerSnapshot,
        now:Long,revision:Long,scope:NativeConsent4A.Scope,ledger:L.Ledger,request:Request):Read{
        val s=snapshot
        val r=session.rules.copy(openingGroups=list(session.rules.openingGroups),
            placement=session.rules.placement.copy(breakOrdinals=list(session.rules.placement.breakOrdinals)))
        val p=s.activePhases
        val action=request.action
        if(selection.presetId!=r.id)return Read.Review("RUN_SELECTION_SESSION_MISMATCH")
        if(s.status !in listOf(TimerStatus.RUNNING,TimerStatus.PAUSED,TimerStatus.STOPPED))
            return Read.Review("OUTSIDE_ACTIVE_STATE")
        if(now>=s.physicalDeadlineMs)return Read.Review("DEADLINE_REACHED")
        if(now<s.originalStartMs||s.activeTotalMs<=0||s.pauseRemainderMs !in 0..999||
            p.isEmpty()||p.first().startSeconds!=0||s.activeTotalMs!=ms(p.last().endSeconds)||
            p.map{it.id}.distinct().size!=p.size||
            p.zipWithNext().any{(a,b)->a.endSeconds!=b.startSeconds}||
            p.any{it.durationSeconds<=0||it.kind==PhaseKind.POSE&&it.durationSeconds<60}||
            p.filter{it.kind==PhaseKind.SUMMARY}.sumOf{it.durationSeconds.toLong()}!=r.summarySeconds.toLong())
            return Read.Review("OUTSIDE_CAPTURE_DOMAIN")
        if(!C.known(ledger,p,s.observedFragments.mapNotNull{f->f.kind?.let{f.id to it}})||
            session.phases.any{ledger.issued[it.id]!=L.Key(it.kind,it.poseSource,it.openingGroupId)})
            return Read.Review("IDENTITY_LEDGER_MISMATCH")
        val issuedIds=ledger.issued.keys
        if(NativeConsent4A.Scope.restore(r,p,scope.risk,scope.relations)!=scope)
            return Read.Review("RECORDED_SCOPE_MISMATCH")
        val running=s.status==TimerStatus.RUNNING
        val stopped=s.status==TimerStatus.STOPPED
        if(running&&(s.runningFromMs==null||s.runningFromMs>now||s.suspendedFromMs!=null)||
            !running&&(s.runningFromMs!=null||s.suspendedFromMs==null||s.suspendedFromMs>now))
            return Read.Review("OUTSIDE_CAPTURE_DOMAIN")
        val cursor=(s.elapsedBeforeRunMs+(s.runningFromMs?.let{now-it}?:0L))
            .coerceIn(0L,if(running)s.activeTotalMs-1 else s.activeTotalMs)
        val i=p.indexOfFirst{cursor in ms(it.startSeconds) until ms(it.endSeconds)}
        if(i<0||s.lastPhaseIndex!=i)return Read.Review("NATIVE_BOUNDARY_PENDING")
        val current=p[i]
        val last=p.indexOfLast(::regular)
        if(s.fragmentStartMs !in ms(current.startSeconds)..cursor||!running&&s.fragmentStartMs!=cursor)
            return Read.Review("OUTSIDE_CAPTURE_DOMAIN")
        if(s.observedFragments.any{it.durationSeconds<0})return Read.Review("HISTORY_REVIEW")
        val history=s.observedFragments.toMutableList()
        val performed=((cursor-s.fragmentStartMs)/1000).toInt()
        if(performed>0)history+=RuntimeTimelineSegment(current.id,current.kind,performed,true)
        if(!running){
            val paused=(now-checkNotNull(s.suspendedFromMs)+999L)/1000L
            if(paused>Int.MAX_VALUE)return Read.Review("OUTSIDE_CAPTURE_DOMAIN")
            if(paused>0)history+=RuntimeTimelineSegment("paused-live",null,paused.toInt(),true)
        }
        // Original eligible native targets, not guesses derived from a
        // good utility score. The existing owner still owns actual action.
        val eligible=when(action){
            AlternatingRuntimeBoundary4A.Action.NEXT->if(!stopped)
                listOfNotNull(p.getOrNull(i+1)?.takeUnless{it.kind==PhaseKind.SUMMARY})else emptyList()
            AlternatingRuntimeBoundary4A.Action.RESTART->if(!stopped&&session.phases.count(::regular)>=2&&
                i<last&&current.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK))listOf(current)else emptyList()
            AlternatingRuntimeBoundary4A.Action.REPEAT_LAST->{
                val prior=p.getOrNull(i-1)
                if(stopped||current.kind in listOf(PhaseKind.SPECIAL_BREAK,PhaseKind.SUMMARY)||
                    s.repeatLockedPhaseId==current.id||prior==null)emptyList()
                else if(current.kind==PhaseKind.POSE&&current.poseSource==PoseSource.OPENING&&
                    prior.kind==PhaseKind.PREPARATION&&prior.openingGroupId==current.openingGroupId)
                    listOfNotNull(prior,p.getOrNull(i-2)?.takeIf{it.kind==PhaseKind.POSE&&
                        it.poseSource==PoseSource.OPENING&&it.openingGroupId==current.openingGroupId})
                        .filter{p.indexOf(it)<last}
                else listOf(prior).filter{it.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)&&p.indexOf(it)<last}
            }
            AlternatingRuntimeBoundary4A.Action.RESUME->if(!running)listOf(current)else emptyList()
        }.map{it.id}.toSet()
        if(request.targetId !in eligible)return Read.Review("ELIGIBILITY_NOT_ESTABLISHED")
        val target=p.single{it.id==request.targetId}
        val nominalPhysical=ms(r.totalSeconds)-ms(s.initialEndCorrectionSeconds)
        val startResidual=s.physicalDeadlineMs-s.originalStartMs-nominalPhysical
        if(startResidual !in 0..999L)return Read.Review("PHYSICAL_START_BOUNDARY_REQUIRED")
        val targetCursor=if(action==AlternatingRuntimeBoundary4A.Action.RESUME)cursor else ms(target.startSeconds)
        val correction=Math.subtractExact(Math.addExact(ms(s.initialEndCorrectionSeconds),
            Math.subtractExact(now,s.originalStartMs)),targetCursor)
        val rounded=Math.floorDiv(correction,1000L)+if(Math.floorMod(correction,1000L)==0L)0L else 1L
        val corrected=r.totalSeconds.toLong()-rounded
        if(corrected !in 1L..Int.MAX_VALUE.toLong()||corrected*1000<=targetCursor)
            return Read.Review("OUTSIDE_CORRECTED_BUDGET")
        val remain=s.physicalDeadlineMs-now
        val residual=remain-(corrected*1000-targetCursor)
        if(residual!=startResidual+rounded*1000-correction||residual !in 0..1998L)
            return Read.Review("PHYSICAL_REMAINDER_REVIEW")
        val frozen=s.copy(activePhases=list(p),observedFragments=list(s.observedFragments))
        val input=AlternatingRuntimeBoundary4A.Input(action,r,frozen.activePhases,list(history),current.id,
            target.id,cursor,targetCursor,now,s.originalStartMs,s.physicalDeadlineMs,corrected,request.ending,set(issuedIds),
            scope.risk,scope.relations,NativeConsent4A.cleanEditor())
        return Read.Ready(Frame(revision,PresetCatalog.signature(session),selection,frozen,scope,ledger,
            request,set(eligible),now,correction,rounded,remain,input))
    }

    /** Preview at the captured mode only. Null receipt means first check
     * clean/previously approved scope. Nonempty input is exact, not itself
     * an acknowledgement or a claim other scopes are unnecessary. */
    class Proposal internal constructor(val frame:Frame,val preview:UnifiedPlanning4A.Preview.Proposed,
        val nextLedger:L.Ledger)
    /** Pure topology and identity verification before presenting any
     * proposal, including the terminal replacement retirement lineage. */
    fun checked(frame:Frame,v:UnifiedPlanning4A.Preview.Proposed):Planned{
        val input=frame.input
        if(v.selection.mode!=frame.selection.mode||
            v.selection.slice.boundary.budget.remaining!=input.correctedTotalSeconds||
            v.selection.slice.boundary.ending!=frame.request.ending||
            v.selection.slice.boundary.before!=NativeConsent4A.math(input.rules,input.before)||
            v.selection.slice.boundary.approvedRisk!=frame.scope.risk||
            v.selection.slice.boundary.approvedRelations!=frame.scope.relations)
            return Planned.Pending(UnifiedPlanning4A.Preview.Review("NATIVE_PROPOSAL_FRAME_MISMATCH"))
        val p=T.project(input.rules,input.before,v.phases,T.Action.valueOf(input.action.name),
            input.currentId,input.targetId,input.currentCursorMs,Math.toIntExact(input.correctedTotalSeconds),frame.ledger)
        if(!p.complete||p.phases!=v.phases)
            return Planned.Pending(UnifiedPlanning4A.Preview.Review("NATIVE_TOPOLOGY_REVIEW:"+p.issues.joinToString(",")))
        val advanced=L.advance(frame.ledger,input.before,v.phases)
        val ledger=advanced.ledger
        if(!advanced.ready||ledger==null||!C.extends(frame.ledger,ledger))
            return Planned.Pending(UnifiedPlanning4A.Preview.Review("NATIVE_IDENTITY_REVIEW:"+advanced.issues.joinToString(",")))
        return Planned.Ready(Proposal(frame,v,ledger))
    }
    sealed interface Planned {
        data class Ready(val proposal:Proposal):Planned
        data class Pending(val review:UnifiedPlanning4A.Preview):Planned
        data class Blocked(val proof:NativeHardBlockage4A.Proof):Planned
    }
    fun plan(frame:Frame,receipt:R.Receipt?=null):Planned{
        NativeHardBlockage4A.prove(frame)?.let{return Planned.Blocked(it)}
        val v=if(receipt==null)UnifiedPlanning4A.cleanRuntime(frame.selection.mode,frame.input)
            else UnifiedPlanning4A.alternatingRuntime(frame.selection.mode,frame.input.copy(exactReceipt=receipt))
        return if(v is UnifiedPlanning4A.Preview.Proposed)checked(frame,v) else Planned.Pending(v)
    }

    /** NativeReviewAuthorization33 material refresh. Only a fresh exact
     * frame with unchanged approved revision, operation, selected mode,
     * snapshot generation, recorded history, target and corrected budget is
     * comparable. Score-only clock differences do not transfer consent.
     * This is a pure intent for the owner; atomic CAS, topology/ledger and
     * placement decision verification are still mandatory before any write. */
    data class Intent internal constructor(val fresh:NativeDecision4A.Permit,val nextScope:NativeConsent4A.Scope)
    fun confirm(oldPermit:NativeDecision4A.Permit,freshPermit:NativeDecision4A.Permit,
        ack:NativeConsent4A.Acknowledgement?):Intent?{
        if(oldPermit.placement!=freshPermit.placement||
            oldPermit.phases!=freshPermit.phases||oldPermit.evidence!=freshPermit.evidence||
            oldPermit.ledger!=freshPermit.ledger||
            oldPermit.displayedAlternatives.map{it.phases to it.evidence}!=freshPermit.displayedAlternatives.map{it.phases to it.evidence}||
            (oldPermit.alternative==null)!=(freshPermit.alternative==null))return null
        val old=oldPermit.proposal;val fresh=freshPermit.proposal
        val a=old.frame;val b=fresh.frame
        if(a.revision!=b.revision||a.signature!=b.signature||a.selection!=b.selection||
            a.snapshot!=b.snapshot||a.scope!=b.scope||a.ledger!=b.ledger||old.nextLedger!=fresh.nextLedger||
            old.preview.phases!=fresh.preview.phases||old.preview.consent!=fresh.preview.consent||
            a.request!=b.request||a.eligible!=b.eligible||b.nowMs<a.nowMs||
            b.nowMs>=b.snapshot.physicalDeadlineMs||b.input.currentCursorMs<a.input.currentCursorMs||
            a.input.currentId!=b.input.currentId||a.input.targetId!=b.input.targetId||
            a.input.targetCursorMs!=b.input.targetCursorMs||a.correctionSeconds!=b.correctionSeconds||
            a.input.correctedTotalSeconds!=b.input.correctedTotalSeconds||a.input.history!=b.input.history)return null
        val scope=if(freshPermit.alternative==null)
            NativeConsent4A.confirmedScope(old.preview,fresh.preview,ack,ownerMaterialRevalidated=true)?:return null
        else{
            // Explicitly chosen placement reference is in the same clean
            // receipt. No authorization of a different warning or mode.
            if(ack!=null||freshPermit.evidence.requiresExplicitReview||
                freshPermit.evidence.retainedUnverified)return null
            NativeConsent4A.Scope.confirmed(freshPermit.evidence.report)
        }
        return Intent(freshPermit,scope)
    }
}
