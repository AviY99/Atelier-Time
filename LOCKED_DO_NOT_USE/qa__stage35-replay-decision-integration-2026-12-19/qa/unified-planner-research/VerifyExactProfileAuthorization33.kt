package atelier.research.nativebridge

import atelier.research.nativebridge.NativeExactProfileAuthorization33 as V
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

fun main(){
    var checks=0;var commits=0;var nonOldWinner=0;var alternate=0;var risk=0;var stale=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    val engine=ScheduleEngine()
    val rules=SessionRules("profile33","profile",28*60,60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val startPlan=engine.generate(rules)
    val plan=if(startPlan.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else startPlan
    ck(plan.canApprove);val session=engine.approve(plan,true)
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    // Distinct real timer instances: accepted alternate profile, repeated
    // actual history, explicit ending change, explicit new planned risk,
    // and stale preview rejection. Test choices only; no product selection.
    for(test in listOf("RESTART","REPEAT_LAST","ALTERNATE_MODE","RISK_SCOPE","STALE")){
        val action=when(test){"REPEAT_LAST"->A.Action.REPEAT_LAST;"ALTERNATE_MODE","RISK_SCOPE"->A.Action.NEXT;else->A.Action.RESTART}
        val start=1_000_000L;var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        val p=session.phases
        val current=if(action==A.Action.REPEAT_LAST)p.indices.first{it>0&&p[it].poseSource==PoseSource.REGULAR&&p[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        for(v in p.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+p[current].startSeconds*1000L+11_345;timer.update()
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val mode=if(test=="RISK_SCOPE")U.Mode.REMAINDER else U.Mode.EVEN
        val request=T.Request(action,p[target].id,mode,U.Risk.ANY,budget=500_000)
        val original=if(test=="ALTERNATE_MODE")request.copy(mode=U.Mode.REMAINDER)else request
        val frame=timer.researchCapture(request).captured!!.frame
        val snapshot=timer.recoverySnapshot()
        val prior=T.preview(frame,request,review)
        ck(prior.status=="READY")
        val chosen=if(test=="RISK_SCOPE"){
            prior.choices.first{it.point.score.loss.signum()==0&&it.required.risk.isNotEmpty()}
        }else{
            val expanded=T.acceptedPreview(frame,request,review,scope(),true,true)
            ck(expanded.status=="READY")
            expanded.choices.firstOrNull{v->prior.choices.any{it.point.stratum==v.point.stratum&&it.point.phases!=v.point.phases}}
                ?:expanded.choices.first()
        }
        ck(chosen.point.score.loss.signum()==0&&!chosen.historyReviewRequired)
        val outside=prior.choices.none{it.point==chosen.point&&it.required==chosen.required}
        val receipt=T.Receipt(chosen,true,chosen.required)
        var captured:S.Captured?=null;var writes=0
        val port=object:T.Port{
            override fun capture(request:T.Request):T.Frame=timer.researchCapture(request).captured!!.also{captured=it}.frame
            override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                ck(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected))
                return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
            }
        }
        ck(V.confirm(original,receipt.copy(accepted=false),null,null,port,review).status=="CANCELLED")
        val ack=if(test=="ALTERNATE_MODE"){
            ck(V.confirm(original,receipt,null,null,port,review).status=="EXPLICIT_MODE_CHOICE_REQUIRED")
            ck(V.ModeAcknowledgement.acknowledge(original,chosen,false)==null)
            ck(V.ModeAcknowledgement.acknowledge(original.copy(targetId="incorrect"),chosen,true)==null)
            V.ModeAcknowledgement.acknowledge(original,chosen,true)!!
        }else null
        ck(V.confirm(original,receipt.copy(acknowledged=chosen.required.copy(replay=!chosen.required.replay)),ack,null,port,review).status=="ACKNOWLEDGEMENT_MISMATCH")
        ck(writes==0&&timer.recoverySnapshot()==snapshot)
        if(test=="STALE")clock+=1500 else clock+=50
        val result=V.confirm(original,receipt,ack,null,port,review)
        if(test=="STALE"){
            ck(result.status!="COMMITTED_BY_PORT"&&writes==0)
            ck(timer.recoverySnapshot().physicalDeadlineMs==snapshot.physicalDeadlineMs)
            stale++
        }else{
            ck(result.status=="COMMITTED_BY_PORT","$test ${result.status}")
            ck(writes==1&&timer.recoverySnapshot().physicalDeadlineMs==snapshot.physicalDeadlineMs)
            ck(timer.recoverySnapshot().observedFragments.take(snapshot.observedFragments.size)==snapshot.observedFragments)
            commits++;if(outside)nonOldWinner++;if(test=="ALTERNATE_MODE")alternate++;if(test=="RISK_SCOPE")risk++
        }
        println("exact_profile_auth test=$test status=${result.status} outside_old_stratum_winner=$outside writes=$writes")
    }
    ck(nonOldWinner>0&&alternate==1&&risk==1&&stale==1)
    println("exact_profile_auth33 assertions=$checks actual_native_commits=$commits non_old_winner_commits=$nonOldWinner explicit_mode_commits=$alternate explicit_risk_commits=$risk stale_rejections=$stale")
}
