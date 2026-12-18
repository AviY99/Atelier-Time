package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeReviewEvidence33 as R
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import java.math.BigInteger as B

fun main(){
    var checks=0;var cases=0;var live=0;var gaps=0;var d142=0;var scopeAudit=0
    fun ck(v:Boolean,msg:String=""){checks++;check(v){msg}}
    fun frag(k:C.Kind,s:Long,o:Boolean=true)=C.Fragment(k,s,o)
    // Unknown is never a work/rest credit. A later documented qualifying
    // rest clears unresolved-since-rest, but not historical unknown evidence.
    for(before in listOf(0L,1499L,1500L,1700L))for(unknown in listOf(0L,1L,299L,300L,900L))for(rest in listOf(0L,299L,300L,301L)){
        val h=listOf(frag(C.Kind.POSE,before),frag(C.Kind.OTHER,unknown,false),
            frag(C.Kind.SHORT_BREAK,rest),frag(C.Kind.POSE,60))
        val v=R.history(h);cases++
        ck(v.observedWork==before+60)
        ck(v.unknownSecondsTotal==unknown)
        ck(v.unknownSecondsSinceRest==if(rest>=300)0 else unknown)
        ck(v.unknownFragmentsSinceRest==if(rest>=300)0 else 1)
        ck(v.unresolved==(rest<300))
        ck(v.documentedWorkSinceRest==if(rest>=300)60 else before+60)
    }
    val engine=ScheduleEngine()
    val rules=SessionRules("review33","Stage33 review",28*60,60,poseSeconds=360,
        shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val session=(28..40).firstNotNullOfOrNull{i->
        val r=rules.copy(totalSeconds=i*60);val p=engine.generate(r)
        val c=if(p.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else p
        if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)engine.approve(c,true)else null
    }?:error("fixture")
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST,A.Action.RESUME)){
        val start=1_000_000L;var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        val p=session.phases
        val current=if(action==A.Action.REPEAT_LAST)p.indices.first{it>0&&p[it].poseSource==PoseSource.REGULAR&&p[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        for(v in p.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+p[current].startSeconds*1000L+11_345;timer.update()
        if(action==A.Action.RESUME){timer.pause();clock+=13_000}
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val req=T.Request(action,p[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
        val cap=timer.researchCapture(req).captured?:error("capture $action")
        val before=timer.recoverySnapshot()
        val v=T.preview(cap.frame,req,review)
        ck(v.status=="READY",v.status)
        val a=v.choices.first()
        for(choice in v.choices){
            val s=R.scope(choice);ck(s.newRisk==choice.required.risk);ck(s.notIncludedNewRelations.isEmpty())
            ck(s.historyReviewRequired==choice.historyReviewRequired)
            ck(s.documentedReplayExcess==choice.point.replayExcess);scopeAudit++
        }
        val self=R.refresh(a,a)
        ck(self.exactResearchComparisonMatches&&!self.stateChanged&&!self.timelineChanged&&!self.scoreChanged)
        // Fault injection to isolate exact-change categories; no receipt or
        // commit built from these fabricated diagnostic points.
        val score=a.point.score.copy(gross=a.point.score.gross+B.ONE)
        val scoreOnly=T.Choice(a.request,a.frame,a.boundary,a.point.copy(score=score),a.required)
        val d=R.refresh(a,scoreOnly)
        ck(d.scoreChanged&&!d.timelineChanged&&!d.scopeChanged&&!d.exactResearchComparisonMatches)
        val scopeOnly=T.Choice(a.request,a.frame,a.boundary,a.point,a.required.copy(replay=!a.required.replay))
        val s=R.refresh(a,scopeOnly);ck(s.scopeChanged&&!s.timelineChanged&&!s.exactResearchComparisonMatches)
        // Real later sample of same timer, no commit.
        clock+=50
        val fresh=timer.researchCapture(req).captured?:error("recapture")
        val pv=T.preview(fresh.frame,req,review)
        val same=pv.choices.singleOrNull{it.point.stratum==a.point.stratum}
        if(same!=null){
            val changed=R.refresh(a,same)
            val expected=a.frame.sameState(same.frame)&&a.point==same.point&&a.required==same.required&&
                a.boundary.targetCursorMs==same.boundary.targetCursorMs&&a.boundary.correctedSeconds==same.boundary.correctedSeconds
            ck(changed.exactResearchComparisonMatches==expected);live++
            println("refresh=$action timeline=${changed.timelineChanged} scope=${changed.scopeChanged} actual=${changed.actualEvidenceChanged} boundary=${changed.boundaryChanged} score=${changed.scoreChanged} strict_equal=${changed.exactResearchComparisonMatches}")
        }
        // Synthetic legacy unknown fragment replaces a known fragment, not
        // a claim that the physical timer actually lost history.
        val old=cap.frame.capture
        val observed=old.history.toMutableList()
        val last=observed.indexOfLast{it.observed&&it.kind==C.Kind.POSE}
        ck(last>=0)
        observed[last]=observed[last].copy(observed=false)
        val synthetic=A.Capture.of(old.rules,old.phases,observed,old.clock,old.state,old.repeatLock,old.revision,true,old.identityLedger)
        val frame=T.Frame(synthetic,cap.frame.scope,cap.frame.eligible)
        val pvGap=T.preview(frame,req,review)
        for(choice in pvGap.choices){
            val audit=R.scope(choice)
            ck(audit.history.unresolved)
            ck(audit.history.unknownSecondsSinceRest>0)
            ck(audit.historyReviewRequired==choice.historyReviewRequired)
            if(action==A.Action.RESTART)ck(audit.historyReviewRequired)
            gaps++
        }
        // Time sample may advance automatically, but comparisons never
        // change the timer plan, actual history, deadline or identity ledger.
        val after=timer.recoverySnapshot()
        ck(after.activePhases==before.activePhases&&after.observedFragments==before.observedFragments&&after.physicalDeadlineMs==before.physicalDeadlineMs)
    }
    // D142 nonminute and whole-minute recovery: exact shown value, not a
    // rounded input and not an automatically applied proposed total.
    for(n in listOf(6,7))for(rem in 1..5){
        val r=SessionRules("d142-$n-$rem","D142", (183+rem)*60,900,
            listOf(OpeningPoseGroup("g",n,60,300)),1500,300,900,1,
            placement=SpecialBreakPlacement.manual(listOf(3)),preparationSeconds=10)
        val review142=NativeEditorRecovery32.review(r)
        val exact=R.d142(review142)?:continue
        ck(exact.exactResidualSeconds==exact.minutes*60+exact.seconds)
        ck(exact.desiredFinalExtensionSeconds==exact.exactResidualSeconds)
        ck(exact.desiredSummarySeconds==900L+exact.exactResidualSeconds)
        if(exact.seconds!=0){
            ck(review142.status=="NON_MINUTE_RESIDUAL_REVIEW")
            ck(exact.options[NativeEditorRecovery32.Choice.SUMMARY]=="EXACT_MINUTE_FIELD_REVIEW")
            ck(exact.options[NativeEditorRecovery32.Choice.FINAL_SESSION]=="EXACT_MINUTE_FIELD_REVIEW")
        }
        println("d142_opening_count=$n exact=${exact.exactResidualSeconds} shown=${exact.minutes}m${exact.seconds}s summary_total=${exact.desiredSummarySeconds} status=${review142.status}")
        d142++
    }
    ck(live>0&&gaps>0&&d142>0&&scopeAudit>0)
    println("unknown_history_cases=$cases live_refresh_samples=$live synthetic_gap_choices=$gaps scope_audits=$scopeAudit exact_d142_cases=$d142 assertions=$checks")
}
