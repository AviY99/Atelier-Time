package com.ateliertime.domain.planner4a

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import com.ateliertime.domain.*
import java.util.Collections

/**
 * Existing scoped-consent and history evidence, exposed at the native V4
 * boundary. No alternative generation, automatic approval, or timer writes.
 * NativeInitialApproval33, NativePreviewTransaction/ReviewAuthorization33,
 * NativeHistoryEvidence and the edition 4 receipt equations are authorities.
 */
internal object NativeConsent4A {
    private fun <T> list(xs:List<T>):List<T> = Collections.unmodifiableList(ArrayList(xs))
    private fun <T> set(xs:Set<T>):Set<T> = Collections.unmodifiableSet(LinkedHashSet(xs))
    private fun <K,V> map(xs:Map<K,V>):Map<K,V> = Collections.unmodifiableMap(LinkedHashMap(xs))

    class Scope private constructor(risk:Map<String,Long>,relations:Set<R.Relation>){
        val risk=map(risk)
        val relations=set(relations)
        override fun equals(other:Any?)=other is Scope&&risk==other.risk&&relations==other.relations
        override fun hashCode()=31*risk.hashCode()+relations.hashCode()
        companion object {
            fun empty()=Scope(emptyMap(),emptySet())
            /** Only the already approved, signature-validated revision is a
             * grandfathered baseline. A candidate is never such a revision. */
            fun approved(session:ApprovedSession,signature:String):Scope?{
                if(PresetCatalog.signature(session)!=signature)return null
                val (risk,relations)=R.approvedBaseline(math(session.rules,session.phases),session.rules.poseSeconds.toLong())
                return Scope(risk.filterValues{it>0},relations)
            }
            /** Restore recorded approvals from an owner-validated checkpoint,
             * NOT exposure inferred from its live timeline. Missing approvals
             * remain missing. Reject inconsistent records rather than broaden. */
            fun restore(rules:SessionRules,phases:List<SchedulePhase>,
                risk:Map<String,Long>,relations:Set<R.Relation>):Scope?{
                val (actual,actualRelations)=R.approvedBaseline(math(rules,phases),rules.poseSeconds.toLong())
                if(risk.any{(id,v)->v<=0||v!=actual[id]}||!actualRelations.containsAll(relations))return null
                return Scope(risk,relations)
            }
            internal fun confirmed(report:R.Report)=Scope(
                report.risks.associate{it.id to it.after},report.relations.map{it.relation}.toSet())
        }
    }

    fun math(rules:SessionRules,phases:List<SchedulePhase>):List<R.Phase>{
        require(phases.map{it.id}.distinct().size==phases.size)
        return phases.map{NativePhase4A.toMath(it,rules.shortBreakSeconds,rules.specialBreakSeconds)}
    }

    data class History(val observedWork:Long,val documentedWorkSinceRest:Long,
        val unknownSecondsTotal:Long,val unknownSecondsSinceRest:Long,
        val unknownFragmentsSinceRest:Int,val unresolved:Boolean)

    /** Input is historical fragments only: false means a recorded gap,
     * never the unperformed planned suffix from RuntimeTimeline.segments. */
    fun history(fragments:List<M.Fragment>):History{
        var total=0L;var unknownTotal=0L;var unknown=0L;var count=0
        for(f in fragments){
            require(f.seconds>=0)
            if(!f.observed){
                unknownTotal=Math.addExact(unknownTotal,f.seconds)
                unknown=Math.addExact(unknown,f.seconds)
                count=Math.addExact(count,1)
            }else when(f.kind){
                M.PhaseKind.POSE->total=Math.addExact(total,f.seconds)
                M.PhaseKind.ORDINARY_REST,M.PhaseKind.SPECIAL->if(f.seconds>=300){unknown=0;count=0}
                else->Unit
            }
        }
        return History(total,M.observedWork(fragments).longValueExact(),unknownTotal,unknown,count,count>0)
    }

    private fun fragment(p:R.Phase)=M.Fragment(p.kind,p.seconds)
    private fun reset(p:R.Phase)=p.kind in listOf(M.PhaseKind.ORDINARY_REST,M.PhaseKind.SPECIAL)&&p.seconds>=300

    /** Existing full-Replay and Repeat-B actual exposure, independent of
     * planned approvals. History review follows the original rule:
     * an unresolved gap matters to Pose replay, or to reentry without
     * an intervening qualifying planned rest. */
    fun actual(history:List<M.Fragment>,after:List<R.Phase>,targetId:String,reentryId:String?):R.Actual?{
        val start=after.indexOfFirst{it.id==targetId}
        if(start<0)return null
        val target=after[start]
        val h=NativeConsent4A.history(history)
        val replay=M.replay(history,fragment(target)).longValueExact()
        val through=if(reentryId==null)null else {
            val i=after.indexOfFirst{it.id==reentryId&&it.regular}
            if(i<=start)return null
            after.subList(start,i+1)
        }
        val reentry=through?.let{M.reentry(history,it.map(::fragment)).longValueExact()}
        val review=h.unresolved&&(target.kind==M.PhaseKind.POSE||
            through!=null&&through.dropLast(1).none(::reset))
        return R.Actual(list(history),targetId,replay,reentryId,reentry,review)
    }

    sealed interface Clean {
        data class Ready(val receipt:R.Receipt):Clean
        /** These actual replay facts are fixed by the action before planning.
         * Do not pretend that a planned topology can remove them. No refusal
         * or authorization: owner must show the precise explicit review. */
        data class ActualReview(val replayExcess:Long,val historyReview:Boolean,val history:History):Clean
        data class Review(val reason:String):Clean
    }
    fun cleanEditor()=R.Receipt(emptySet(),emptySet())
    fun cleanRuntime(action:AlternatingRuntimeBoundary4A.Action,history:List<RuntimeTimelineSegment>,
        rules:SessionRules,before:List<SchedulePhase>,currentId:String,targetId:String):Clean{
        val replay=action in listOf(AlternatingRuntimeBoundary4A.Action.RESTART,
            AlternatingRuntimeBoundary4A.Action.REPEAT_LAST)
        if(!replay)return Clean.Ready(cleanEditor())
        val current=before.singleOrNull{it.id==currentId}?:return Clean.Review("CURRENT_ID_REQUIRED")
        val reentryId=current.id.takeIf{action==AlternatingRuntimeBoundary4A.Action.REPEAT_LAST&&
            current.kind==PhaseKind.POSE&&current.poseSource==PoseSource.REGULAR}
        // Replay and intervening prefix are protected. Reentry duration can
        // change; ask the exact domain for zero reentry excess, rather than
        // copying a positive exposure from the previous planned duration.
        val fixed=actual(RuntimeCoordinates4A.history(history),math(rules,before),targetId,reentryId)
            ?:return Clean.Review("ACTUAL_REPLAY_BOUNDARY_REQUIRED")
        if(fixed.replayExcess>0||fixed.historyReview)return Clean.ActualReview(fixed.replayExcess,fixed.historyReview,NativeConsent4A.history(fixed.history))
        return Clean.Ready(R.Receipt(emptySet(),emptySet(),fixed.copy(reentryExcess=reentryId?.let{0L})))
    }

    /** For a concrete legally captured proposal supplied by the native
     * decision owner: calculate its exact receipt without comparing other
     * scopes. Exact-ending eligibility must be established by the owner. */
    fun receipt(rules:SessionRules,before:List<SchedulePhase>,after:List<SchedulePhase>,
        scope:Scope,actual:R.Actual?,exactEnding:Boolean):R.Receipt?{
        val next=math(rules,after)
        val projected=actual?.let{NativeConsent4A.actual(it.history,next,it.replayTarget,it.reentryId)}
        if(actual!=null&&projected==null)return null
        return R.report(math(rules,before),next,rules.poseSeconds.toLong(),scope.risk,scope.relations)
            .pending(projected,exactEnding)
    }

    data class Evidence(val report:R.Report,val receipt:R.Receipt,val history:History?){
        val retainedUnverified get()=receipt.risks.any{it.state==R.RiskState.RETAINED_UNVERIFIED}
        val requiresExplicitReview get()=receipt.risks.isNotEmpty()||receipt.relations.isNotEmpty()||
            !receipt.exactEnding||receipt.actual?.let{it.replayExcess>0||(it.reentryExcess?:0)>0||it.historyReview}==true
    }

    /** Verify the exact same scope on the nominated witness, including the
     * original unknown-history review predicate (separate from excess). */
    fun evidence(boundary:R.Boundary,after:List<R.Phase>):Evidence?{
        val requested=boundary.receipt
        val a=requested.actual
        if(a!=null&&actual(a.history,after,a.replayTarget,a.reentryId)!=a)return null
        val report=R.report(boundary.before,after,boundary.budget.nominal,boundary.approvedRisk,boundary.approvedRelations)
        if(report.pending(a,requested.exactEnding)!=requested)return null
        val frozen=R.Report(set(report.risks),set(report.relations),set(report.removed))
        val receipt=R.Receipt(set(requested.risks),set(requested.relations),
            a?.copy(history=list(a.history)),requested.exactEnding)
        return Evidence(frozen,receipt,a?.let{history(it.history)})
    }

    /** Acknowledgement binds the precise displayed timeline and exact receipt.
     * History uncertainty and ending change are distinct owner choices. A
     * retained unverified risk is not grandfathered by this generic route
     * (NativeDecisionBridge33); that case stays in explicit owner review. */
    class Acknowledgement private constructor(internal val proposal:UnifiedPlanning4A.Preview.Proposed,
        internal val acknowledged:R.Receipt,internal val historyAcknowledged:Boolean){
        companion object {
            fun accept(proposal:UnifiedPlanning4A.Preview.Proposed,displayed:R.Receipt,
                accepted:Boolean,historyAcknowledged:Boolean):Acknowledgement?{
                if(!accepted||displayed!=proposal.consent.receipt||proposal.consent.retainedUnverified||
                    !displayed.exactEnding||displayed.actual?.historyReview==true&&!historyAcknowledged)return null
                return Acknowledgement(proposal,displayed,historyAcknowledged)
            }
        }
    }
    /** Pure next-scope calculation after a separate owner decision and fresh
     * material revalidation. This is not permission to commit or persist. */
    fun confirmedScope(old:UnifiedPlanning4A.Preview.Proposed,fresh:UnifiedPlanning4A.Preview.Proposed,
        ack:Acknowledgement?,ownerMaterialRevalidated:Boolean):Scope?{
        if(!ownerMaterialRevalidated||old.selection.mode!=fresh.selection.mode||
            old.selection.slice.boundary.ending!=fresh.selection.slice.boundary.ending||
            old.phases!=fresh.phases||old.consent!=fresh.consent||fresh.consent.retainedUnverified||
            !fresh.consent.receipt.exactEnding)return null
        if(ack!=null&&(ack.proposal!==old||ack.acknowledged!=fresh.consent.receipt))return null
        if(fresh.consent.requiresExplicitReview&&ack==null)return null
        return Scope.confirmed(fresh.consent.report)
    }
}
