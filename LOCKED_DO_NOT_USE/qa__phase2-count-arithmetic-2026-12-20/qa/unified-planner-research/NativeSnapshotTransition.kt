package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import java.util.Collections

/** Read-only capture and pure proposed native checkpoint update. No live timer writes.
 * Caller owns synchronization, actual clock, scope persistence and cue delivery. */
object NativeSnapshotTransition {
    private fun <X> freeze(x:List<X>):List<X> = Collections.unmodifiableList(ArrayList(x))
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ms(s:Int)=s.toLong()*1000L
    data class Captured(val snapshot:ClassTimerSnapshot,val frame:T.Frame,val originalRegularCount:Int)
    data class Read(val status:String,val captured:Captured?=null)
    data class Update(val snapshot:ClassTimerSnapshot,val scope:T.Scope,val revision:Long,val cue:TimerCue?,val identityLedger:NativeIdentityLedger31.Ledger?=null)
    data class Apply(val status:String,val update:Update?=null)
    fun capture(rules:SessionRules,originalRegularCount:Int,s:ClassTimerSnapshot,now:Long,revision:Long,
                scope:T.Scope,request:T.Request,identityLedger:NativeIdentityLedger31.Ledger?=null):Read {
        val state=when(s.status){TimerStatus.RUNNING->A.State.RUNNING;TimerStatus.PAUSED->A.State.PAUSED;TimerStatus.STOPPED->A.State.STOPPED;else->return Read("OUTSIDE_ACTIVE_STATE")}
        if(now>=s.physicalDeadlineMs)return Read("DEADLINE_REACHED")
        if(now<s.originalStartMs||s.activeTotalMs<=0||s.pauseRemainderMs !in 0..999)return Read("OUTSIDE_CAPTURE_DOMAIN")
        if(s.activePhases.isEmpty()||s.activeTotalMs!=ms(s.activePhases.last().endSeconds))return Read("OUTSIDE_CAPTURE_DOMAIN")
        if(state==A.State.RUNNING&&(s.runningFromMs==null||s.runningFromMs>now||s.suspendedFromMs!=null))return Read("OUTSIDE_CAPTURE_DOMAIN")
        if(state!=A.State.RUNNING&&(s.runningFromMs!=null||s.suspendedFromMs==null||s.suspendedFromMs>now))return Read("OUTSIDE_CAPTURE_DOMAIN")
        val cursor=(s.elapsedBeforeRunMs+(s.runningFromMs?.let{now-it}?:0L)).coerceIn(0L,if(state==A.State.RUNNING)s.activeTotalMs-1 else s.activeTotalMs)
        val p=s.activePhases
        if(!NativeIdentityPlan31.matches(identityLedger,p))return Read("IDENTITY_LEDGER_MISMATCH")
        val i=p.indexOfFirst{cursor>=ms(it.startSeconds)&&cursor<ms(it.endSeconds)}
        if(i<0||s.lastPhaseIndex!=i)return Read("NATIVE_BOUNDARY_PENDING")
        val current=p[i];val last=p.indexOfLast(::regular)
        if(s.fragmentStartMs !in ms(current.startSeconds)..cursor||state!=A.State.RUNNING&&s.fragmentStartMs!=cursor)return Read("OUTSIDE_CAPTURE_DOMAIN")
        val history=s.observedFragments.toMutableList()
        val performed=((cursor-s.fragmentStartMs)/1000).toInt()
        if(performed>0)history+=RuntimeTimelineSegment(current.id,current.kind,performed,true)
        if(state!=A.State.RUNNING){val paused=(now-s.suspendedFromMs!!+999)/1000;if(paused>0)history+=RuntimeTimelineSegment("paused-live",null,paused.toInt(),true)}
        val eligible=when(request.action){
            A.Action.NEXT->if(state!=A.State.STOPPED)listOfNotNull(p.getOrNull(i+1)?.takeUnless{it.kind==PhaseKind.SUMMARY})else emptyList()
            A.Action.RESTART->if(state!=A.State.STOPPED&&originalRegularCount>=2&&i<last&&current.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK))listOf(current)else emptyList()
            A.Action.REPEAT_LAST->{
                val prior=p.getOrNull(i-1)
                if(state==A.State.STOPPED||current.kind in listOf(PhaseKind.SPECIAL_BREAK,PhaseKind.SUMMARY)||s.repeatLockedPhaseId==current.id||prior==null)emptyList()
                else if(current.kind==PhaseKind.POSE&&current.poseSource==PoseSource.OPENING&&prior.kind==PhaseKind.PREPARATION&&prior.openingGroupId==current.openingGroupId)
                    listOfNotNull(prior,p.getOrNull(i-2)?.takeIf{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.OPENING&&it.openingGroupId==current.openingGroupId}).filter{p.indexOf(it)<last}
                else listOf(prior).filter{it.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)&&p.indexOf(it)<last}
            }
            A.Action.RESUME->if(state!=A.State.RUNNING)listOf(current)else emptyList()
        }
        val obs=history.map{C.Fragment(it.kind?.let{k->C.Kind.valueOf(k.name)}?:C.Kind.OTHER,it.durationSeconds.toLong(),it.observed)}
        val frozen=s.copy(activePhases=freeze(p),observedFragments=freeze(s.observedFragments))
        val frame=T.Frame(A.Capture.of(rules,p,obs,A.Clock(now,s.originalStartMs,s.physicalDeadlineMs,cursor,s.initialEndCorrectionSeconds),state,s.repeatLockedPhaseId,revision,historicalGaps=true,identityLedger=identityLedger),scope,eligible.map{it.id}.toSet())
        return Read("READY",Captured(frozen,frame,originalRegularCount))
    }
    /** Pure update for the exact freshly sampled native checkpoint; no optimistic write yet. */
    fun apply(expected:Captured,live:ClassTimerSnapshot,now:Long,revision:Long,scope:T.Scope,intent:T.Intent,liveLedger:NativeIdentityLedger31.Ledger?=null):Apply {
        val c=intent.choice;val req=c.request;val f=expected.frame
        if(c.historyReviewRequired&&intent.historyPermit?.matches(c)!=true)return Apply("HISTORY_REVIEW_REQUIRED")
        if(intent.historyPermit!=null&&!intent.historyPermit.matches(c))return Apply("HISTORY_REVIEW_REQUIRED")
        if(live!=expected.snapshot||revision!=f.capture.revision||now!=f.capture.clock.nowMs||scope!=f.scope||liveLedger!=f.capture.identityLedger)return Apply("STALE_SNAPSHOT")
        val fresh=capture(f.capture.rules,expected.originalRegularCount,live,now,revision,scope,req,liveLedger).captured?:return Apply("OUTSIDE_CAPTURE_DOMAIN")
        if(!f.exact(fresh.frame)||!f.exact(c.frame)||req.targetId !in f.eligible)return Apply("STALE_SNAPSHOT")
        val b=A.prepare(f.capture,req.action,req.targetId).boundary?:return Apply("OUTSIDE_BOUNDARY")
        if(b.targetCursorMs!=c.boundary.targetCursorMs||b.correctionMs!=c.boundary.correctionMs||b.totalSeconds!=c.boundary.totalSeconds)return Apply("STALE_BOUNDARY")
        val phases=c.point.phases;val old=live.activePhases;val i=live.lastPhaseIndex!!;val current=old[i]
        val targetIndex=phases.indexOfFirst{it.id==req.targetId};if(targetIndex<0||phases.isEmpty()||phases.last().endSeconds.toLong()!=b.totalSeconds||phases.first().startSeconds!=0||phases.zipWithNext().any{(x,y)->x.endSeconds!=y.startSeconds}||phases.any{it.durationSeconds<=0||it.kind==PhaseKind.POSE&&it.durationSeconds<60})return Apply("INVALID_PROPOSAL")
        val target=phases[targetIndex];val original=old.single{it.id==req.targetId}
        if(target.kind!=original.kind||target.startSeconds!=original.startSeconds||b.targetCursorMs !in ms(target.startSeconds) until ms(target.endSeconds)||req.action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST)&&target!=original)return Apply("INVALID_PROPOSAL")
        val identity=NativeIdentityPlan31.transition(f.capture.identityLedger,liveLedger,old,phases)
        if(!identity.ready)return Apply("IDENTITY_LEDGER_REVIEW")
        val history=live.observedFragments.toMutableList();var remainder=live.pauseRemainderMs
        if(req.action!=A.Action.RESUME){val seconds=((f.capture.clock.cursorMs-live.fragmentStartMs)/1000).toInt();if(seconds>0)history+=RuntimeTimelineSegment(current.id,current.kind,seconds,true)}
        if(live.status!=TimerStatus.RUNNING){val paused=now-live.suspendedFromMs!!+remainder;val seconds=(paused/1000).toInt();remainder=paused%1000;if(seconds>0)history+=RuntimeTimelineSegment("paused-"+history.size,null,seconds,true)}
        val lock=when(req.action){A.Action.NEXT->null;A.Action.REPEAT_LAST->target.id;else->live.repeatLockedPhaseId}
        val cue=if(req.action==A.Action.NEXT)when(current.kind){PhaseKind.POSE->TimerCue.POSE_FINISHED;PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK->TimerCue.BREAK_FINISHED;else->null}else null
        val out=live.copy(status=TimerStatus.RUNNING,elapsedBeforeRunMs=b.targetCursorMs,runningFromMs=now,suspendedFromMs=null,
            lostSeconds=b.correctedSeconds.toInt(),lostMillis=b.correctionMs,activePhases=freeze(phases),activeTotalMs=b.totalSeconds*1000,
            lastPhaseIndex=targetIndex,nextHasOccurred=live.nextHasOccurred||req.action==A.Action.NEXT,repeatLockedPhaseId=lock,
            observedFragments=freeze(history),fragmentStartMs=if(req.action==A.Action.RESUME)live.fragmentStartMs else b.targetCursorMs,pauseRemainderMs=remainder)
        return Apply("READY",Update(out,intent.nextScope.frozen(),Math.addExact(revision,1),cue,identity.ledger))
    }
}
