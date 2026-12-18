package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativeReviewAuthorization33 as V
import atelier.research.nativebridge.NativeReviewEvidence33 as R
import java.math.BigInteger as B

fun main(){
    var checks=0;var nativeCommits=0;var scoreOnly=0;var syntheticGapCommits=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    val engine=ScheduleEngine()
    val rules=SessionRules("auth33","Stage33 authorization",28*60,60,poseSeconds=360,
        shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val session=(28..40).firstNotNullOfOrNull{i->
        val r=rules.copy(totalSeconds=i*60);val p=engine.generate(r)
        val c=if(p.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else p
        if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)engine.approve(c,true)else null
    }?:error("fixture")
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST)){
        val start=1_000_000L;var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        val p=session.phases
        val current=if(action==A.Action.REPEAT_LAST)p.indices.first{it>0&&p[it].poseSource==PoseSource.REGULAR&&p[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        for(v in p.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+p[current].startSeconds*1000L+11_345;timer.update()
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val req=T.Request(action,p[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
        val cap=timer.researchCapture(req).captured!!;val before=timer.recoverySnapshot()
        val pv=T.preview(cap.frame,req,review)
        ck(pv.status=="READY")
        val old=pv.choices.first()
        ck(!old.historyReviewRequired)
        ck(V.sameMaterial(old,old))
        // Fault-injected material differences are rejected; never committed.
        val changedScore=old.point.score.copy(loss=old.point.score.loss+B.ONE)
        ck(!V.sameMaterial(old,T.Choice(req,old.frame,old.boundary,old.point.copy(score=changedScore),old.required)))
        ck(!V.sameMaterial(old,T.Choice(req,old.frame,old.boundary,old.point,old.required.copy(replay=!old.required.replay))))
        ck(!V.sameMaterial(old,T.Choice(req,old.frame,old.boundary.copy(totalSeconds=old.boundary.totalSeconds+1),old.point,old.required)))
        ck(V.HistoryAcknowledgement.acknowledge(old,R.history(old.frame.capture.history),true)==null)
        var captured:S.Captured?=null
        var writes=0
        val port=object:T.Port{
            override fun capture(request:T.Request):T.Frame {
                return timer.researchCapture(request).captured!!.also{captured=it}.frame
            }
            override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                ck(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected))
                return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
            }
        }
        ck(V.confirm(T.Receipt(old,false,old.required),null,port,review).status=="CANCELLED")
        ck(writes==0&&timer.recoverySnapshot()==before)
        clock+=50
        val live=timer.researchCapture(req).captured!!
        val fresh=T.preview(live.frame,req,review).choices.singleOrNull{it.point.stratum==old.point.stratum}
        val can=fresh!=null&&V.sameMaterial(old,fresh)
        val outcome=V.confirm(T.Receipt(old,true,old.required),null,port,review)
        if(can){
            ck(outcome.status=="COMMITTED_BY_PORT","$action ${outcome.status}")
            ck(writes==1&&timer.recoverySnapshot().physicalDeadlineMs==before.physicalDeadlineMs)
            if(fresh!!.point.score!=old.point.score)scoreOnly++
            nativeCommits++
        }else ck(outcome.status=="PROPOSAL_CHANGED"&&writes==0)
    }
    // Explicitly synthetic legacy-gap checkpoint, not historical replay or
    // assertion that the running native timer lost its history.
    val start=2_000_000L;var now=start
    val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
    now+=11_345;timer.update()
    val req=T.Request(A.Action.RESTART,session.phases.first().id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
    val original=timer.researchCapture(req).captured!!
    val unknown=RuntimeTimelineSegment("synthetic-unobserved",null,301,false)
    val snapshot=original.snapshot.copy(observedFragments=original.snapshot.observedFragments+unknown)
    val cap=S.capture(session.rules,original.originalRegularCount,snapshot,now,original.frame.capture.revision,original.frame.scope,req,original.frame.capture.identityLedger).captured!!
    val old=T.preview(cap.frame,req,review).choices.first()
    ck(old.historyReviewRequired)
    val facts=R.history(old.frame.capture.history)
    ck(facts.unknownSecondsTotal==301L&&facts.unresolved)
    ck(V.HistoryAcknowledgement.acknowledge(old,facts,false)==null)
    ck(V.HistoryAcknowledgement.acknowledge(old,facts.copy(unknownSecondsTotal=300),true)==null)
    val ack=V.HistoryAcknowledgement.acknowledge(old,facts,true)!!
    val receipt=T.Receipt(old,true,old.required)
    ck(S.apply(cap,snapshot,now,cap.frame.capture.revision,cap.frame.scope,T.Intent(old,T.nextScope(old)),cap.frame.capture.identityLedger).status=="HISTORY_REVIEW_REQUIRED")
    var writes=0
    val port=object:T.Port{
        override fun capture(request:T.Request)=cap.frame
        override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
            val applied=S.apply(cap,snapshot,now,cap.frame.capture.revision,cap.frame.scope,intent,cap.frame.capture.identityLedger)
            ck(applied.status=="READY",applied.status)
            val next=applied.update!!.snapshot
            ck(next.observedFragments.take(snapshot.observedFragments.size)==snapshot.observedFragments)
            ck(next.observedFragments.count{!it.observed}==snapshot.observedFragments.count{!it.observed})
            ck(next.physicalDeadlineMs==snapshot.physicalDeadlineMs)
            // Same capability cannot authorize a different freshly constructed choice.
            val fake=T.Choice(intent.choice.request,intent.choice.frame,intent.choice.boundary,intent.choice.point,intent.choice.required)
            ck(S.apply(cap,snapshot,now,cap.frame.capture.revision,cap.frame.scope,intent.copy(choice=fake),cap.frame.capture.identityLedger).status=="HISTORY_REVIEW_REQUIRED")
            writes++;return true
        }
    }
    ck(V.confirm(receipt,null,port,review).status=="HISTORY_REVIEW_REQUIRED")
    ck(V.confirm(receipt.copy(accepted=false),ack,port,review).status=="CANCELLED")
    ck(writes==0)
    ck(V.confirm(receipt,ack,port,review).status=="COMMITTED_BY_PORT")
    ck(writes==1);syntheticGapCommits++
    ck(timer.recoverySnapshot()==original.snapshot) // synthetic update did not write actual timer
    ck(nativeCommits>0&&scoreOnly>0)
    println("review33 assertions=$checks native_exact_cas_commits=$nativeCommits real_score_only_refresh=$scoreOnly synthetic_gap_validated_updates=$syntheticGapCommits")
}
