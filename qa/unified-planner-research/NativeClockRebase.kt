package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeSnapshotTransition as S

/** Exact clock-only fast path. No materiality threshold and no new ranking.
 * Without scored Special boundaries, fixed target, integer budget and unchanged
 * safety-relevant observations imply identical optimizer input/output. */
object NativeClockRebase {
    data class Result(val status:String,val captured:S.Captured?=null,val intent:T.Intent?=null)
    fun rebase(expected:S.Captured,live:ClassTimerSnapshot,now:Long,revision:Long,
               scope:T.Scope,intent:T.Intent,liveLedger:NativeIdentityLedger31.Ledger?=null):Result {
        val old=intent.choice;val f=expected.frame;val req=old.request
        if(!f.exact(old.frame)||live!=expected.snapshot||revision!=f.capture.revision||scope!=f.scope||liveLedger!=f.capture.identityLedger)
            return Result("STATE_CHANGED")
        if(now<f.capture.clock.nowMs)return Result("CLOCK_CHANGED")
        val read=S.capture(f.capture.rules,expected.originalRegularCount,live,now,revision,scope,req,liveLedger)
        val cap=read.captured?:return Result(read.status)
        if(!f.sameState(cap.frame)||req.targetId !in cap.frame.eligible)return Result("STATE_CHANGED")
        if(now==f.capture.clock.nowMs)return Result("READY",cap,intent)
        val b=A.prepare(cap.frame.capture,req.action,req.targetId).boundary?:return Result("BOUNDARY_CHANGED")
        if(b.targetCursorMs!=old.boundary.targetCursorMs||b.correctedSeconds!=old.boundary.correctedSeconds||
            b.totalSeconds!=old.boundary.totalSeconds)return Result("BUDGET_CHANGED")
        // Pauses have no influence on work/real-rest evaluation. Their actual duration
        // and fractional carry are still recomputed by the exact snapshot transition.
        fun relevant(c:A.Capture)=c.history.filter{it.kind!=C.Kind.OTHER||!it.observed}
        if(relevant(f.capture)!=relevant(cap.frame.capture)||b.replayExcess!=old.boundary.replayExcess)
            return Result("OBSERVATION_CHANGED")
        val p=f.capture.phases
        val current=live.lastPhaseIndex?:return Result("STATE_CHANGED")
        val target=p.indexOfFirst{it.id==req.targetId}
        if(p.indices.any{it>maxOf(current,target)&&p[it].kind==PhaseKind.SPECIAL_BREAK&&
                f.capture.rules.specialBreakSeconds>f.capture.rules.shortBreakSeconds})
            return Result("PLACEMENT_REVALIDATION_REQUIRED")
        // No scored boundary: MODE/PLACEMENT/BAND scores are invariant here.
        // The exact original plan, report, replay and reentry evidence are reused.
        val choice=T.Choice(req,cap.frame,b,old.point,old.required)
        return Result("READY",cap,T.Intent(choice,intent.nextScope))
    }
}
