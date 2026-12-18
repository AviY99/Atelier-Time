package atelier.research.nativebridge

import atelier.research.nativebridge.NativeDecisionBridge33 as B
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.NativeExactProfileAuthorization33 as V
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*

fun main(){
    var checks=0;var automatic=0;var ownerRule=0;var engineering=0;var choice=0;var native=0;var commits=0;var exceptionChoices=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun verify(r:B.Result){
        val d=r.decision?:error("unexpected unchanged")
        when(d.outcome){
            D.Outcome.AUTO_PROPOSAL->{automatic++;ck(d.options.size==1&&d.options.single().scope==D.Scope.ACCEPTED)}
            D.Outcome.OWNER_GENERAL_RULE_REQUIRED->{ownerRule++;error("approved comparator must not return owner rule missing")}
            D.Outcome.ENGINEERING_PROOF_REQUIRED->{engineering++;ck(d.options.isEmpty())}
            D.Outcome.USER_PLACEMENT_CHOICE->{choice++;ck(d.options.size>=2&&d.options.all{it.scope==D.Scope.ACCEPTED})}
            D.Outcome.USER_CONSENT_OR_MODE_CHOICE->{choice++;exceptionChoices++;ck(d.options.any{it.scope==D.Scope.EXPLICIT_APPROVAL_REQUIRED})}
            D.Outcome.USER_EQUIVALENT_CHOICE->{choice++;ck(d.options.size>=2&&d.options.all{it.scope==D.Scope.ACCEPTED})}
            else->error("uncertified route "+d.outcome)
        }
        ck(d.options.all{it.payload.choice?.point?.topologyEvidence?.complete!=false})
        ck(d.options.all{it.scope!=D.Scope.HARD_INVALID&&it.scope!=D.Scope.NOT_VALIDATED})
    }
    val owner=SessionRules("tree","tree",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val ed=B.editor(owner,NativeEditor32.Request());verify(ed)
    // With new owner approval, compare the FULL exact candidate domain.
    ck(ed.decision!!.outcome in listOf(D.Outcome.AUTO_PROPOSAL,D.Outcome.USER_PLACEMENT_CHOICE),"owner Editor "+ed.decision)
    ck(ed.decision!!.options.first().payload.phases.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds}==listOf(660,660))
    ck(W.utility(300,listOf(240))==W.utility(1500,listOf(1200)))
    ck(W.utility(300,listOf(240))<W.utility(1500,listOf(1440)))
    ck(W.utility(300,listOf(360))==W.utility(300,listOf(240)))
    ck(W.utility(600,listOf(480,480))>W.utility(600,listOf(600,150,150)))
    val exact=B.editor(owner.copy(totalSeconds=23*60,specialBreakCount=0),NativeEditor32.Request());verify(exact)
    ck(exact.decision!!.outcome==D.Outcome.AUTO_PROPOSAL,"unambiguous exact Editor "+exact.decision)
    val engine=ScheduleEngine()
    val rules=owner.copy(poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180)
    for(startMode in CycleStart.entries){
        val r=rules.copy(cycleStart=startMode)
        val first=engine.generate(r);val plan=if(first.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else first
        ck(plan.canApprove);val session=engine.approve(plan,true)
        val start=1_000_000L
        val init=B.initial(session,NativeInitialFinish32.Request(start,start+(session.rules.totalSeconds-60)*1000L));verify(init)
        val unchanged=B.initial(session,NativeInitialFinish32.Request(start,start+session.rules.totalSeconds*1000L))
        ck(unchanged.decision==null&&unchanged.unchanged==session.phases)
        val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
        for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST))for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val p=session.phases
            val current=if(action==A.Action.REPEAT_LAST)p.indices.first{it>0&&p[it].poseSource==PoseSource.REGULAR&&p[it-1].kind==PhaseKind.SHORT_BREAK}else 0
            val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
            var clock=start
            val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
            for(v in p.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
            clock=start+p[current].startSeconds*1000L+11_345;timer.update()
            val q=T.Request(action,p[target].id,mode,U.Risk.ANY,budget=500000)
            val frame=timer.researchCapture(q).captured!!.frame;val snapshot=timer.recoverySnapshot()
            val result=B.runtime(frame,q,review);verify(result);native++
            ck(result.decision!!.options.all{it.payload.choice?.frame===frame})
            ck(timer.recoverySnapshot()==snapshot)
            val limited=B.runtime(frame,q.copy(budget=1),review)
            ck(limited.decision!!.outcome==D.Outcome.ENGINEERING_PROOF_REQUIRED&&limited.decision!!.options.isEmpty())
            val separate=B.runtime(frame,q.copy(stabilize=true),review)
            ck(separate.decision!!.reason=="SEPARATE_EXISTING_STABILIZATION")
            val evidence=E.preview(frame,q,review)
            if(result.decision!!.outcome==D.Outcome.AUTO_PROPOSAL){
                val chosen=result.decision!!.options.single().payload.choice!!
                val clean=evidence.selected.accepted
                val quality=clean.minOf{it.choice.point.score.single}
                val maxScore=clean.filter{it.choice.point.score.single==quality}.maxOf{W.utility(r.poseSeconds,it.structure.regularSeconds)}
                ck(chosen.request==q&&W.utility(r,result.decision!!.options.single().payload)==maxScore)
                ck(chosen.required.risk.isEmpty()&&chosen.required.relations.isEmpty()&&!chosen.required.replay&&!chosen.required.reentry&&!chosen.historyReviewRequired)
                var captured:S.Captured?=null;var writes=0
                val port=object:T.Port{
                    override fun capture(request:T.Request):T.Frame=timer.researchCapture(request).captured!!.also{captured=it}.frame
                    override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                        ck(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected))
                        return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
                    }
                }
                val receipt=T.Receipt(chosen,true,chosen.required)
                ck(V.confirm(q,receipt.copy(accepted=false),null,null,port,review).status=="CANCELLED")
                ck(writes==0)
                clock+=50
                val done=V.confirm(q,receipt,null,null,port,review)
                ck(done.status=="COMMITTED_BY_PORT","commit "+done.status)
                ck(writes==1&&timer.recoverySnapshot().physicalDeadlineMs==snapshot.physicalDeadlineMs)
                ck(timer.recoverySnapshot().observedFragments.take(snapshot.observedFragments.size)==snapshot.observedFragments)
                commits++
            }
            println("decision_bridge action=$action mode=$mode start=$startMode outcome="+result.decision!!.outcome+" reason="+result.decision!!.reason+" searched="+result.searched)
        }
    }
    ck(native==12&&automatic>0&&commits>0&&ownerRule==0)
    println("native_decision_bridge33 assertions=$checks actual_native_requests=$native automatic=$automatic owner_general_rule=$ownerRule engineering_review=$engineering explicit_choice=$choice actual_commits=$commits consent_routes=$exceptionChoices")
}
