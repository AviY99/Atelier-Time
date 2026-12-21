package com.ateliertime.domain.planner4a

import atelier.research.math4a.Placement4A as P
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeTopology31 as T
import com.ateliertime.domain.*

/** Initial Finish uses the exact captured deadline, not a second legacy
 * reflow in the timer. Only the already-approved unchanged or proven clean
 * quality route is ready here; other receipts and endings remain review. */
internal object NativeLaunch4A {
    class Option internal constructor(val phases:List<SchedulePhase>,val scope:NativeConsent4A.Scope,
        val ledger:L.Ledger)
    class Offer internal constructor(val signature:String,val selection:RunPlanningSelection,
        val sampledMs:Long,val deadlineMs:Long,val totalSeconds:Int,val options:List<Option>)
    class Confirmed private constructor(val offer:Offer,val option:Option){
        companion object {
            fun accept(offer:Offer,option:Option,accepted:Boolean):Confirmed? =
                if(accepted&&offer.options.any{it===option})Confirmed(offer,option)else null
        }
    }
    sealed interface Preview {
        data class Ready(val offer:Offer):Preview
        data class Review(val reason:String):Preview
    }
    fun preview(session:ApprovedSession,signature:String,selection:RunPlanningSelection,
        now:Long,deadline:Long):Preview{
        if(selection.presetId!=session.rules.id)return Preview.Review("RUN_SELECTION_SESSION_MISMATCH")
        val baseline=NativeConsent4A.Scope.approved(session,signature)
            ?:return Preview.Review("APPROVED_REVISION_SCOPE_REVIEW")
        val r=session.rules
        val auditedRules=if(r.specialBreakCount==0)r.copy(placement=SpecialBreakPlacement())else r
        if(!T.audit(auditedRules,session.phases).matches)return Preview.Review("SOURCE_TOPOLOGY_REVIEW")
        val duration=runCatching{Math.subtractExact(deadline,now)}.getOrNull()
            ?:return Preview.Review("FINISH_RANGE")
        val total=duration/1000
        if(duration<=0||total !in 1..Int.MAX_VALUE.toLong())return Preview.Review("FINISH_RANGE")
        fun option(phases:List<SchedulePhase>,scope:NativeConsent4A.Scope):Option? {
            if(!T.audit(auditedRules,phases,Math.toIntExact(total)).matches||
                NativeConsent4A.Scope.restore(r,phases,scope.risk,scope.relations)!=scope)return null
            val ledger=C.initial(session.phases,phases)?:return null
            return Option(phases.toList(),scope,ledger)
        }
        val v=UnifiedPlanning4A.initialFinish(selection.mode,InitialFinishBoundary4A.Input(
            session,now,deadline,NativeConsent4A.cleanEditor(),true))
        val options=mutableListOf<Option>()
        when(v){
            is UnifiedPlanning4A.Preview.UnchangedApproved->{
                options+=option(v.phases,baseline)?:return Preview.Review("INITIAL_TOPOLOGY_REVIEW")
            }
            is UnifiedPlanning4A.Preview.Proposed->{
                if(v.consent.requiresExplicitReview||!v.selection.endingQuality)
                    return Preview.Review("EXACT_EXCEPTION_OR_ENDING_COMPARISON_REQUIRED")
                val decision=NativeDecision4A.placement(v)
                if(decision.decision==P.Decision.REVIEW||!decision.completeMaterialization)
                    return Preview.Review("PLACEMENT_REFERENCE_REVIEW")
                options+=option(v.phases,NativeConsent4A.Scope.confirmed(v.consent.report))
                    ?:return Preview.Review("INITIAL_TOPOLOGY_REVIEW")
                if(decision.decision==P.Decision.PRESENT_ALTERNATIVES){
                    for(a in decision.alternatives.filter{it.phases!=v.phases}){
                        if(a.evidence.receipt!=v.consent.receipt||a.evidence.requiresExplicitReview)
                            return Preview.Review("PLACEMENT_SCOPE_REVIEW")
                        options+=option(a.phases,NativeConsent4A.Scope.confirmed(a.evidence.report))
                            ?:return Preview.Review("PLACEMENT_TOPOLOGY_REVIEW")
                    }
                    if(options.size==1)return Preview.Review("MATERIAL_PLACEMENT_ALTERNATIVE_NOT_PROVEN")
                }
            }
            is UnifiedPlanning4A.Preview.EmptyReceipt->return Preview.Review("EXACT_RECEIPT_EMPTY:"+v.reason)
            is UnifiedPlanning4A.Preview.OutsideDomain->return Preview.Review(v.reason)
            is UnifiedPlanning4A.Preview.Review->return Preview.Review(v.reason)
            is UnifiedPlanning4A.Preview.ActualReview->return Preview.Review("INITIAL_ACTUAL_RECEIPT_REVIEW")
        }
        return Preview.Ready(Offer(signature,selection,now,deadline,Math.toIntExact(total),options.toList()))
    }

    /** At the owner's actual start sample, retain the same exact whole-
     * second Finish budget and absolute deadline. No stale time allowance. */
    fun prepare(session:ApprovedSession,confirmed:Confirmed,now:Long):Pair<ClassTimerSnapshot,NativeRunState4A>?{
        val o=confirmed.offer
        val selected=confirmed.option
        if(o.signature!=PresetCatalog.signature(session)||o.selection.presetId!=session.rules.id||
            now<o.sampledMs||now>=o.deadlineMs||
            (o.deadlineMs-now)/1000!=o.totalSeconds.toLong())return null
        val total=o.totalSeconds*1000L
        val correction=Math.subtractExact(session.rules.totalSeconds,o.totalSeconds)
        val s=ClassTimerSnapshot(TimerStatus.RUNNING,now,0,now,null,correction,correction*1000L,
            correction,o.deadlineMs,selected.phases,total,0,false,false,null,emptyList(),0,0)
        val state=NativeRunState4A(o.signature,o.selection,0,selected.scope,selected.ledger)
        if(!state.valid(session,s))return null
        return s to state
    }
}
