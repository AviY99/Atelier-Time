package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*
import java.math.BigInteger as B

fun main(){
    var checks=0;var editor=0;var initial=0;var native=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    val r=SessionRules("reference33","Placement reference",12*60,60,poseSeconds=240,
        shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val q=NativeEditor32.Request(risk=U.Risk.SAFE,structure=U.Structure.CLEAN)
    val pv=NativeEditor33.preview(r,q)
    ck(pv.status=="READY",pv.status)
    val all=X.editor(pv)
    val chosen=all.maxBy{it.nominalCount}
    val result=P.editor(r,q,chosen.stratum)
    ck(result.decision.result in listOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES),result.decision.reason)
    ck(result.tiesCertified&&result.timelines.isNotEmpty())
    if(result.references.isNotEmpty()){
        ck(result.references.all{it.exposure==chosen.exposure})
        val scope=atelier.research.unified.ExactExposure33(chosen.exposure.increased,chosen.exposure.unverified,chosen.exposure.relations,chosen.exposure.modeDeviation)
        val placement=X.editor(NativeEditor32.precisePreview(r,q.copy(policy=U.Policy.PLACEMENT),scope=scope))
        ck(result.references.all{ref->placement.none{it.balance.gross<ref.balance.gross}})
        editor++
    }
    fun ratio(n:Long)=X.Ratio.of(B.valueOf(n),B.valueOf(100))
    fun vec(a:X.Vector,g:Long):X.Vector{
        val b=X.Balance(ratio(0),ratio(g),ratio(g))
        return a.copy(input=X.Input.Diagnostic("reference"),runtime=false,balance=b,perOrdinal=mapOf(1 to b))
    }
    val a=vec(chosen,20);val best=vec(chosen,11);val worse=vec(chosen,19)
    ck(P.assess(a,listOf(worse,best),true).decision.result==D.Result.PRESENT_ALTERNATIVES)
    ck(P.assess(a,listOf(worse,best),true).references==listOf(best))
    ck(P.assess(a,listOf(worse,best),false).decision.result==D.Result.REVIEW_REQUIRED)
    ck(P.assess(a,listOf(worse,best.copy(exposure=best.exposure.copy(replayExcess=1))),true).decision.reason=="BEST_REFERENCE_EXPOSURE_REQUIRES_REVIEW")
    val engine=ScheduleEngine()
    val session=(28..40).firstNotNullOfOrNull{i->
        val rules=r.copy(totalSeconds=i*60,poseSeconds=360);val p=engine.generate(rules)
        val c=if(p.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else p
        if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)engine.approve(c,true)else null
    }?:error("fixture")
    val start=1_000_000L
    val iq=NativeInitialFinish32.Request(start,start+(session.rules.totalSeconds-60)*1000L)
    val before=NativeInitialFinish32.preview(session,iq)
    ck(before.status=="READY")
    val ir=P.initial(session,iq,before.points.first().stratum)
    ck(ir.decision.result in listOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES),ir.decision.reason)
    ck(ir.tiesCertified&&ir.timelines.isNotEmpty())
    initial++
    var clock=start
    val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
    clock+=11_345;timer.update()
    val req=T.Request(A.Action.NEXT,session.phases[1].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
    val cap=timer.researchCapture(req).captured!!
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    val choices=T.preview(cap.frame,req,review)
    ck(choices.status=="READY")
    val snapshot=timer.recoverySnapshot()
    val actual=P.runtime(cap.frame,req,review,choices.choices.first().point.stratum)
    ck(timer.recoverySnapshot()==snapshot)
    ck(actual.decision.result in listOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES),actual.decision.reason)
    ck(actual.tiesCertified&&actual.timelines.isNotEmpty())
    ck(actual.references.all{it.runtime&&it.input is X.Input.Runtime&&it.exposure==X.runtime(choices.choices.first()).exposure})
    native++
    println("certified_reference33 assertions=$checks comparable_editor_results=$editor initial_finish_requests=$initial actual_native_preview_requests=$native editor_decision=${result.decision.result} initial_decision=${ir.decision.result} native_decision=${actual.decision.result}")
}
