package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

/** Isolated JVM owner lifecycle, not Android persistence. */
object NativeOwnerLifecycle {
    private val versions=AtomicLong(0)
    fun nextRevision():Long=versions.updateAndGet{Math.addExact(it,1)}
    private fun <X> freeze(x:List<X>):List<X> = Collections.unmodifiableList(ArrayList(x))
    data class SessionKey(val rules:SessionRules,val phases:List<SchedulePhase>,val choice:FinalPoseChoice?,val warnings:List<ScheduleIssue>)
    fun key(s:ApprovedSession)=SessionKey(s.rules.copy(openingGroups=freeze(s.rules.openingGroups),placement=s.rules.placement.copy(breakOrdinals=freeze(s.rules.placement.breakOrdinals))),freeze(s.phases),s.selectedChoice,freeze(s.acknowledgedWarnings))
    fun retain(r:SessionRules,before:List<SchedulePhase>,after:List<SchedulePhase>,scope:T.Scope):T.Scope {
        val report=C.compare(A.consentPhases(r,before),A.consentPhases(r,after),r.poseSeconds.toLong(),scope.risk,scope.relations)
        return T.Scope(report.risk.filter{it.state=="RETAINED_APPROVED"}.associate{it.id to it.after},report.structure.filter{it.state=="UNCHANGED_APPROVED"}.map{it.relation}.toSet()).frozen()
    }
    class Checkpoint internal constructor(val session:SessionKey,val sampledMs:Long,s:ClassTimerSnapshot,scope:T.Scope,val identityLedger:NativeIdentityLedger31.Ledger?=null){
        val snapshot=s.copy(activePhases=freeze(s.activePhases),observedFragments=freeze(s.observedFragments))
        val scope=scope.frozen()
    }
    data class Saved(val status:String,val checkpoint:Checkpoint?=null)
    data class Restored(val status:String,val snapshot:ClassTimerSnapshot?=null,val scope:T.Scope=T.Scope(),val identityLedger:NativeIdentityLedger31.Ledger?=null)
    private fun cursor(s:ClassTimerSnapshot,now:Long):Long = (s.elapsedBeforeRunMs+(s.runningFromMs?.let{now-it}?:0L)).coerceIn(0L,s.activeTotalMs-1)
    private fun index(s:ClassTimerSnapshot,c:Long)=s.activePhases.indexOfFirst{c>=it.startSeconds*1000L&&c<it.endSeconds*1000L}
    fun save(session:ApprovedSession,s:ClassTimerSnapshot,now:Long,scope:T.Scope,identityLedger:NativeIdentityLedger31.Ledger?=null):Saved {
        if(now>=s.physicalDeadlineMs)return Saved("DEADLINE_REACHED")
        if(s.activeTotalMs<=0||now<s.originalStartMs||s.runningFromMs?.let{it>now}==true)return Saved("OUTSIDE_CHECKPOINT_DOMAIN")
        if(!NativeIdentityCheckpoint31.known(identityLedger,s.activePhases,s.observedFragments.mapNotNull{f->f.kind?.let{f.id to it}}))return Saved("IDENTITY_LEDGER_REVIEW")
        val c=cursor(s,now);val i=index(s,c)
        if(i<0||i!=s.lastPhaseIndex)return Saved("NATIVE_BOUNDARY_PENDING")
        if(s.fragmentStartMs !in s.activePhases[i].startSeconds*1000L..c)return Saved("OUTSIDE_CHECKPOINT_DOMAIN")
        return Saved("READY",Checkpoint(key(session),now,s,retain(session.rules,s.activePhases,s.activePhases,scope),identityLedger))
    }
    /** Running recovery only. Preserve known work through saved sample, mark
     * missing time (including a partial phase) as unobserved, not actual rest. */
    fun restoreRunning(session:ApprovedSession,cp:Checkpoint,now:Long,shift:Long):Restored {
        if(cp.session!=key(session))return Restored("SESSION_MISMATCH")
        val s=cp.snapshot;val running=s.runningFromMs
        if(s.status!=TimerStatus.RUNNING||running==null)return Restored("OUTSIDE_RUNNING_RECOVERY")
        val shiftedSample=Math.addExact(cp.sampledMs,shift)
        val deadline=Math.addExact(s.physicalDeadlineMs,shift)
        if(now<shiftedSample)return Restored("CLOCK_CHANGED")
        if(now>=deadline)return Restored("DEADLINE_REACHED")
        val shifted=s.copy(originalStartMs=Math.addExact(s.originalStartMs,shift),physicalDeadlineMs=deadline,runningFromMs=Math.addExact(running,shift))
        val from=cursor(s,cp.sampledMs);val to=cursor(shifted,now)
        val first=index(s,from);val last=index(s,to)
        if(first<0||last<first||first!=s.lastPhaseIndex||s.fragmentStartMs !in s.activePhases[first].startSeconds*1000L..from)return Restored("OUTSIDE_CHECKPOINT_DOMAIN")
        if(to==from)return Restored("READY",shifted,cp.scope,cp.identityLedger)
        val history=s.observedFragments.toMutableList()
        fun append(p:SchedulePhase,start:Long,end:Long,observed:Boolean){val d=(end-start)/1000L;if(d>0||!observed&&end>start)history+=RuntimeTimelineSegment(p.id,p.kind,Math.toIntExact(d),observed)}
        append(s.activePhases[first],s.fragmentStartMs,from,true)
        for(i in first..last){val p=s.activePhases[i];append(p,maxOf(from,p.startSeconds*1000L),minOf(to,p.endSeconds*1000L),false)}
        val lock=s.repeatLockedPhaseId?.takeIf{it==s.activePhases[last].id}
        val out=shifted.copy(lastPhaseIndex=last,fragmentStartMs=to,repeatLockedPhaseId=lock,observedFragments=freeze(history))
        return Restored("READY",out,cp.scope,cp.identityLedger)
    }
    /** Restore the suspended checkpoint exactly; subsequent explicit Resume uses
     * the existing proposal transaction. Not a change to legacy auto-resume UI. */
    fun restore(session:ApprovedSession,cp:Checkpoint,now:Long,shift:Long):Restored {
        if(cp.snapshot.status==TimerStatus.RUNNING)return restoreRunning(session,cp,now,shift)
        if(cp.session!=key(session))return Restored("SESSION_MISMATCH")
        val s=cp.snapshot
        if(s.status !in listOf(TimerStatus.PAUSED,TimerStatus.STOPPED)||s.runningFromMs!=null||s.suspendedFromMs==null)return Restored("OUTSIDE_SUSPENDED_RECOVERY")
        val sampled=Math.addExact(cp.sampledMs,shift);val deadline=Math.addExact(s.physicalDeadlineMs,shift)
        if(now<sampled)return Restored("CLOCK_CHANGED")
        if(now>=deadline)return Restored("DEADLINE_REACHED")
        if(s.suspendedFromMs>cp.sampledMs||s.fragmentStartMs!=s.elapsedBeforeRunMs||index(s,s.elapsedBeforeRunMs)!=s.lastPhaseIndex)return Restored("OUTSIDE_CHECKPOINT_DOMAIN")
        val out=s.copy(originalStartMs=Math.addExact(s.originalStartMs,shift),physicalDeadlineMs=deadline,suspendedFromMs=Math.addExact(s.suspendedFromMs,shift))
        return Restored("READY",out,cp.scope,cp.identityLedger)
    }

}
