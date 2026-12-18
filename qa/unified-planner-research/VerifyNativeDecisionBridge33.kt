package atelier.research.nativebridge

import atelier.research.nativebridge.NativeDecisionBridge33 as B
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*

fun main(){
    var checks=0;var automatic=0;var ownerRule=0;var engineering=0;var choice=0;var native=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun verify(r:B.Result){
        val d=r.decision?:error("unexpected unchanged")
        when(d.outcome){
            D.Outcome.AUTO_PROPOSAL->{automatic++;ck(d.options.size==1&&d.options.single().scope==D.Scope.ACCEPTED)}
            D.Outcome.OWNER_GENERAL_RULE_REQUIRED->{ownerRule++;ck(d.options.isEmpty())}
            D.Outcome.ENGINEERING_PROOF_REQUIRED->{engineering++;ck(d.options.isEmpty())}
            D.Outcome.USER_PLACEMENT_CHOICE->{choice++;ck(d.options.size>=2&&d.options.all{it.scope==D.Scope.ACCEPTED})}
            D.Outcome.USER_CONSENT_OR_MODE_CHOICE->{choice++;ck(d.options.any{it.scope==D.Scope.EXPLICIT_APPROVAL_REQUIRED})}
            else->error("uncertified route "+d.outcome)
        }
        ck(d.options.all{it.payload.choice?.point?.topologyEvidence?.complete!=false})
        ck(d.options.all{it.scope!=D.Scope.HARD_INVALID&&it.scope!=D.Scope.NOT_VALIDATED})
    }
    val owner=SessionRules("tree","tree",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val ed=B.editor(owner,NativeEditor32.Request());verify(ed)
    // The expanded domain reveals the missing general structural rule even
    // in this example. Do not pass off the former topology winner as proof.
    ck(ed.decision!!.outcome==D.Outcome.OWNER_GENERAL_RULE_REQUIRED,"owner Editor "+ed.decision)
    val proposed=NativeRatioPolicy33.editor(owner,NativeEditor32.Request())
    ck(proposed.status=="PROPOSED_KEEP")
    ck(proposed.nomination!!.chosen!!.phases.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds}==listOf(600,300,300))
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
            println("decision_bridge action=$action mode=$mode start=$startMode outcome="+result.decision!!.outcome+" reason="+result.decision!!.reason+" searched="+result.searched)
        }
    }
    ck(native==12&&automatic>0&&ownerRule+engineering>0)
    println("native_decision_bridge33 assertions=$checks actual_native_requests=$native automatic=$automatic owner_general_rule=$ownerRule engineering_review=$engineering explicit_choice=$choice")
}
