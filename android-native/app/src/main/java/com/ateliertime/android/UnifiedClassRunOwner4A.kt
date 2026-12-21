package com.ateliertime.android

import android.os.SystemClock
import com.ateliertime.domain.*
import com.ateliertime.domain.planner4a.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** DEV coordinator for the existing Activity/main-thread timer owner.
 * Capture/install/storage remain on that owner, exact planning runs on a
 * worker. The screen must still mount the complete approved decision
 * flow; do not route unanswered engineering Review to legacy planning. */
internal class UnifiedClassRunOwner4A(
    private val session:ApprovedSession,
    private val timer:MonotonicSessionTimer,
    private val store:ClassRunCheckpointStore,
    private val preferences:PlanningModePreferences,
) {
    private val owner=Thread.currentThread()
    private var token:UnifiedRunCheckpointPayload4A.Token?=null
    private var startEpoch:Long?=null
    private var deadlineEpoch:Long?=null
    private fun owner(){check(Thread.currentThread()===owner)}
    fun preferredMode():PlanningMode=preferences.read(session.rules.id)
    fun newSelection(mode:PlanningMode)=RunPlanningSelection(session.rules.id,mode)

    suspend fun previewLaunch(signature:String,selection:RunPlanningSelection,deadlineMs:Long):NativeLaunch4A.Preview {
        owner()
        val now=SystemClock.elapsedRealtime()
        return withContext(Dispatchers.Default){NativeLaunch4A.preview(session,signature,selection,now,deadlineMs)}
    }
    data class Start(val result:MonotonicSessionTimer.UnifiedCommit,val preferenceWarning:String?=null)
    /** The caller supplies the exact prior token from its explicitly
     * resolved slot and the approved physical deadline's epoch mapping. */
    fun start(confirmed:NativeLaunch4A.Confirmed,expected:UnifiedRunCheckpointPayload4A.Token?,
        approvedDeadlineEpochMs:Long):Start {
        owner()
        val result=timer.startUnified(confirmed){sample,snapshot,state->
            val start=Math.subtractExact(approvedDeadlineEpochMs,snapshot.physicalDeadlineMs-snapshot.originalStartMs)
            val saved=store.writeUnified(expected,session,start,approvedDeadlineEpochMs,sample,snapshot,state)
            token=saved;startEpoch=start;deadlineEpoch=approvedDeadlineEpochMs
        }
        // Only a successful committed launch changes the per-Class
        // preference; never overwrite preferences when recovering a Run.
        val warning=if(result is MonotonicSessionTimer.UnifiedCommit.Applied)
            runCatching{preferences.rememberConfirmed(confirmed.offer.selection)}.exceptionOrNull()?.message
            else null
        return Start(result,warning)
    }
    private fun writer()=MonotonicSessionTimer.UnifiedCheckpointWriter{sample,snapshot,state->
        token=store.writeUnified(checkNotNull(token),session,checkNotNull(startEpoch),
            checkNotNull(deadlineEpoch),sample,snapshot,state)
    }

    sealed interface Preview {
        data class Ready(val decision:NativeDecision4A.Runtime):Preview
        data class Blocked(val proof:NativeHardBlockage4A.Proof):Preview
        data class Pending(val reason:UnifiedPlanning4A.Preview):Preview
        data class Review(val reason:String):Preview
    }
    suspend fun previewAction(request:RuntimeActionFrame4A.Request):Preview{
        owner()
        val frame=when(val read=timer.captureUnified(request)){
            is RuntimeActionFrame4A.Read.Ready->read.frame
            is RuntimeActionFrame4A.Read.Review->return Preview.Review(read.reason)
        }
        return withContext(Dispatchers.Default){
            when(val p=RuntimeActionFrame4A.plan(frame)){
                is RuntimeActionFrame4A.Planned.Ready->Preview.Ready(NativeDecision4A.runtime(p.proposal))
                is RuntimeActionFrame4A.Planned.Blocked->Preview.Blocked(p.proof)
                is RuntimeActionFrame4A.Planned.Pending->Preview.Pending(p.review)
            }
        }
    }
    sealed interface Confirm {
        data class Applied(val tick:TimerTick):Confirm
        data class Refresh(val preview:Preview):Confirm
        data class Review(val reason:String):Confirm
        data object Cancelled:Confirm
    }

    /** Already-proven clean automatic outcome: do not invoke the solver
     * twice merely to obtain a duplicate. The exact owner commit still
     * revalidates its single live sample; stale/changed means Refresh. */
    fun applyAutomatic(decision:NativeDecision4A.Runtime.Accepted):Confirm {
        owner()
        val p=decision.permit
        val intent=RuntimeActionFrame4A.confirm(p,p,null)
            ?:return Confirm.Review("FRESH_DECISION_REQUIRED")
        return when(val result=timer.commitUnified(intent,writer())){
            is MonotonicSessionTimer.UnifiedCommit.Applied->Confirm.Applied(result.tick)
            is MonotonicSessionTimer.UnifiedCommit.Review->Confirm.Review(result.reason)
        }
    }

    /** Show choices first; after explicit selection recompute and compare
     * the same decision/material, never approve changed alternatives.
     * Return a fresh review instead of looping or falling back. */
    suspend fun confirmAction(old:NativeDecision4A.Permit,accepted:Boolean,
        ack:NativeConsent4A.Acknowledgement?=null):Confirm{
        owner()
        if(!accepted)return Confirm.Cancelled
        val fresh=previewAction(old.proposal.frame.request)
        owner()
        val d=(fresh as? Preview.Ready)?.decision?:return Confirm.Refresh(fresh)
        val permit=when(d){
            is NativeDecision4A.Runtime.Accepted->d.permit
            is NativeDecision4A.Runtime.PlacementChoice->{
                val alternative=old.alternative?.let{o->
                    d.alternatives.singleOrNull{it.phases==o.phases&&it.evidence==o.evidence}
                        ?:return Confirm.Refresh(fresh)
                }
                NativeDecision4A.choosePlacement(d,alternative,true)?:return Confirm.Refresh(fresh)
            }
            is NativeDecision4A.Runtime.Review->return Confirm.Refresh(fresh)
        }
        val intent=RuntimeActionFrame4A.confirm(old,permit,ack)?:return Confirm.Refresh(fresh)
        return when(val result=timer.commitUnified(intent,writer())){
            is MonotonicSessionTimer.UnifiedCommit.Applied->Confirm.Applied(result.tick)
            is MonotonicSessionTimer.UnifiedCommit.Review->Confirm.Review(result.reason)
        }
    }

    fun restore(stored:StoredClassRunCheckpoint,nowEpochMs:Long,bootCount:Int):MonotonicSessionTimer.UnifiedCommit {
        owner()
        val u=stored.unified?:return MonotonicSessionTimer.UnifiedCommit.Review("NOT_UNIFIED_CHECKPOINT")
        if(!stored.eligibleFor(session.rules.id,PresetCatalog.signature(session),nowEpochMs))
            return MonotonicSessionTimer.UnifiedCommit.Review("CHECKPOINT_NOT_ELIGIBLE")
        val cp=u.restore(session,stored.presetSignature,stored.timer)
            ?:return MonotonicSessionTimer.UnifiedCommit.Review("CHECKPOINT_REVIEW")
        val shift=stored.clockShift(nowEpochMs,SystemClock.elapsedRealtime(),bootCount)
        // The existing durable compare-and-write below also claims ownership
        // of that generation; a competing/stale owner cannot overwrite it.
        return timer.restoreUnified(cp,shift){sample,snapshot,state->
            val saved=store.writeUnified(u.token,session,stored.classStartEpochMs,stored.classDeadlineEpochMs,
                sample,snapshot,state)
            token=saved;startEpoch=stored.classStartEpochMs;deadlineEpoch=stored.classDeadlineEpochMs
        }
    }

    /** Called by the current owner after periodic clock service/Pause/Stop;
     * this is not a new planning request. */
    fun saveClockState(){
        owner()
        val cp=timer.unifiedCheckpoint()?:return
        writer().write(cp.sampledMs,cp.snapshot,cp.state)
    }
    fun retire(){
        owner()
        val active=checkNotNull(token)
        store.retireUnified(active)
        token=null
        startEpoch=null
        deadlineEpoch=null
    }
}
