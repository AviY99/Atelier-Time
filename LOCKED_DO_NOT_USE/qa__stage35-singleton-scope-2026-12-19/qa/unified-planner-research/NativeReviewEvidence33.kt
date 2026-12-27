package atelier.research.nativebridge

import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativePreviewTransaction as T

/** Owner-policy evidence, not a new approval or refresh decision. Existing
 * exact native transaction and clock certificate remain unchanged. */
object NativeReviewEvidence33 {
    data class History(val observedWork:Long,val documentedWorkSinceRest:Long,
        val unknownSecondsTotal:Long,val unknownSecondsSinceRest:Long,
        val unknownFragmentsSinceRest:Int,val unresolved:Boolean)
    fun history(fragments:List<C.Fragment>):History{
        val actual=NativeHistoryEvidence.assess(fragments)
        var unknown=0L;var count=0
        for(f in fragments)if(!f.observed){unknown=Math.addExact(unknown,f.seconds);count=Math.addExact(count,1)}
        else if(f.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&f.seconds>=300){unknown=0;count=0}
        check(actual.unresolvedGap==(count>0))
        return History(actual.observedWork,actual.sinceDocumentedRest,actual.unknownSeconds,unknown,count,actual.unresolvedGap)
    }
    data class ScopeEvidence(val required:T.Requirements,val newRisk:Map<String,Long>,
        val unverifiedRisk:Map<String,Long>,val newlyChangedRelations:Set<C.Relation>,
        val unverifiedRelations:Set<C.Relation>,val notIncludedNewRelations:Set<C.Relation>,
        val documentedReplayExcess:Long,val documentedReentryExcess:Long?,
        val history:History,val historyReviewRequired:Boolean)
    fun scope(c:T.Choice):ScopeEvidence{
        val report=c.point.report
        val risk=report.risk.filter{it.state=="NEW_OR_INCREASED"}.associate{it.id to it.after}
        val unverified=report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.associate{it.id to it.after}
        val changed=report.structure.filter{it.state=="NEW"||it.state=="CHANGED"}.map{it.relation}.toSet()
        val unknown=report.structure.filter{it.state=="UNCHANGED_UNVERIFIED"}.map{it.relation}.toSet()
        check(risk==c.required.risk)
        return ScopeEvidence(c.required,risk,unverified,changed,unknown,changed-c.required.relations,c.point.replayExcess,c.point.reentryRisk?.excess,
            history(c.frame.capture.history),c.historyReviewRequired)
    }
    data class Refresh(val stateChanged:Boolean,val clockWentBack:Boolean,val requestChanged:Boolean,
        val stratumChanged:Boolean,val timelineChanged:Boolean,val scopeChanged:Boolean,val reportChanged:Boolean,
        val actualEvidenceChanged:Boolean,val boundaryChanged:Boolean,val scoreChanged:Boolean,
        val historyReviewChanged:Boolean,val topologyEvidenceChanged:Boolean,val otherPointChanged:Boolean,
        val exactResearchComparisonMatches:Boolean)
    /** Mirrors existing exact comparison as evidence, never a substitute for
     * owner port/CAS, fresh receipt or clock certificate. In particular, a
     * score-only difference is information for UI policy review, not approval. */
    fun refresh(old:T.Choice,fresh:T.Choice):Refresh{
        val a=old.point;val d=fresh.point
        val state=!old.frame.sameState(fresh.frame)
        val regressed=fresh.frame.capture.clock.nowMs<old.frame.capture.clock.nowMs||
            fresh.frame.capture.clock.cursorMs<old.frame.capture.clock.cursorMs
        val request=old.request!=fresh.request
        val stratum=a.stratum!=d.stratum
        val timeline=a.phases!=d.phases
        val required=old.required!=fresh.required
        val report=a.report!=d.report
        val actual=old.frame.capture.history!=fresh.frame.capture.history||
            a.observedWorkMs!=d.observedWorkMs||a.futureWorkMs!=d.futureWorkMs||a.replayExcess!=d.replayExcess||a.reentryRisk!=d.reentryRisk
        val boundary=old.boundary.targetCursorMs!=fresh.boundary.targetCursorMs||old.boundary.correctedSeconds!=fresh.boundary.correctedSeconds
        val score=a.score!=d.score
        val review=old.historyReviewRequired!=fresh.historyReviewRequired
        val topology=a.topologyEvidence!=d.topologyEvidence
        val other=a.copy(stratum=d.stratum,phases=d.phases,score=d.score,report=d.report,observedWorkMs=d.observedWorkMs,
            futureWorkMs=d.futureWorkMs,replayExcess=d.replayExcess,reentryRisk=d.reentryRisk,topologyEvidence=d.topologyEvidence)!=d
        // Existing strict equality predicate includes the point and boundary,
        // not mere equality of the scope. State and reversal checked separately.
        val matches=!state&&!regressed&&!request&&a==d&&!required&&!boundary
        return Refresh(state,regressed,request,stratum,timeline,required,report,actual,boundary,score,review,topology,other,matches)
    }
    data class D142(val exactResidualSeconds:Int,val minutes:Int,val seconds:Int,
        val desiredFinalExtensionSeconds:Int,val desiredSummarySeconds:Long,
        val attemptedBreakSeconds:Int,val attemptedSpecial:Boolean,val options:Map<NativeEditorRecovery32.Choice,String>)
    /** Display exact arithmetic even when minute-only input cannot represent
     * it. These hypothetical totals are NOT validated/selectable proposals. */
    fun d142(review:NativeEditorRecovery32.Review):D142?{
        val gap=review.gap?:return null
        val d=gap.remainingSeconds
        return D142(d,d/60,d%60,d,review.rules.summarySeconds.toLong()+d,
            gap.attemptedBreakSeconds,gap.attemptedSpecial,review.options.associate{it.choice to it.status})
    }
}
