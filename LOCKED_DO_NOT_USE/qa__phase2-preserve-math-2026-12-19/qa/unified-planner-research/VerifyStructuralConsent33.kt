package atelier.research.nativebridge

import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.nativebridge.NativeConsentAlternatives33 as C
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*
import java.math.BigInteger as Big

fun main(){
    var checks=0;var grid=0;var requests=0;var witnessed=0;var explicitTradeoffs=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun ratio(n:Long,d:Long)=atelier.research.nativebridge.CrossCountEvidence33.Ratio.of(Big.valueOf(n),Big.valueOf(d))
    // Arithmetic evidence grid, separate from native previews. No arbitrary
    // relative threshold, no claim that each arithmetic example is a legal Class.
    for(p in listOf(360,600,900,1200))for(b in listOf(60,120,180,300))
        for(x in (p/2 until p).step(7)){
            val left=2*x-p-b
            val a=R.describe(p,b,listOf(p,p,x,x),listOf(b,b))
            ck(a.inputRestPerNominal==ratio(b.toLong(),p.toLong()))
            ck(a.endingPerNominal==listOf(ratio(x.toLong(),p.toLong()),ratio(x.toLong(),p.toLong())))
            if(left>=120){
                val y=left/2;val z=left-y
                val alt=R.describe(p,b,listOf(p,p,p,y,z),listOf(b,b,b))
                val d=R.difference(a,alt)
                ck(a.regularWorkSeconds+a.ordinaryRestSeconds==alt.regularWorkSeconds+alt.ordinaryRestSeconds)
                ck(d.nominalCountDelta==1&&d.addedOrdinaryCount==1&&d.regularWorkDeltaSeconds==-b.toLong()&&d.ordinaryRestDeltaSeconds==b.toLong())
                ck(d.addedOrdinaryPerNominal==a.inputRestPerNominal)
                ck(alt.endingPerOrdinary==listOf(ratio(y.toLong(),b.toLong()),ratio(z.toLong(),b.toLong())))
                ck(z-y in 0..1)
                grid++
            }
        }
    val noRest=R.describe(360,0,listOf(360,120),emptyList())
    ck(noRest.endingPerOrdinary==null&&noRest.inputRestPerNominal==ratio(0,360))
    val noWork=R.describe(360,60,emptyList(),listOf(60))
    ck(noWork.plannedOrdinaryRestPerRegularWork==null&&noWork.regularWorkSeconds==0L)
    val engine=ScheduleEngine()
    val reviewer=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    val rules=SessionRules("structural33","structural",28*60,60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val initial=engine.generate(rules);val plan=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else initial
    ck(plan.canApprove);val session=engine.approve(plan,true)
    for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST)){
        val phases=session.phases
        val current=if(action==A.Action.REPEAT_LAST)phases.indices.first{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        val start=1_000_000L;var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        for(v in phases.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+phases[current].startSeconds*1000L+11_345;timer.update()
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val req=T.Request(action,phases[target].id,mode,U.Risk.ANY,budget=500_000)
            val frame=timer.researchCapture(req).captured!!.frame
            val snapshot=timer.recoverySnapshot()
            val result=C.preview(frame,req,reviewer);requests++
            ck(timer.recoverySnapshot()==snapshot)
            val opts=result.acceptedExact+result.unrestricted+result.alternateEndings.flatMap{it.accepted}
            for(o in opts){
                val c=o.choice;val s=o.structure
                ck(c.frame===frame&&c.request.copy(mode=req.mode)==req)
                ck(o.observedWorkMs==c.point.observedWorkMs&&o.futureWorkMs==c.point.futureWorkMs)
                ck(s.regularSeconds==c.point.phases.dropWhile{it.id!=req.targetId}.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds})
                ck(s.inputRestPerNominal==ratio(60,360))
                ck(o.endingDeviation==(c.point.score.loss.signum()!=0)&&o.singleShortFallback==(c.point.score.single!=0))
                if(o.kind==C.Kind.ACCEPTED_ZERO_MODE_LOSS||o.kind==C.Kind.ACCEPTED_ENDING_DEVIATION)
                    ck(c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.replay&&!c.required.reentry&&!c.historyReviewRequired)
                witnessed++
            }
            if(result.route==C.Route.EXPLICIT_TRADEOFF_REVIEW)explicitTradeoffs++
            println("structural_route action=$action mode=$mode status=${result.route} exact=${result.exactStatus}:${result.acceptedExact.size} alternate=${result.alternateEndings.map{"${it.offeredMode}:${it.status}:${it.accepted.size}"}} unrestricted=${result.unrestrictedStatus}:${result.unrestricted.size}")
            if(action==A.Action.NEXT&&mode==U.Mode.REMAINDER){
                ck(result.acceptedExact.isEmpty());ck(result.unrestricted.any{it.kind==C.Kind.NEW_APPROVAL_ZERO_MODE_LOSS&&it.choice.required.risk.isNotEmpty()})
                ck(result.route==C.Route.EXPLICIT_TRADEOFF_REVIEW)
                val alternative=result.alternateEndings.single{it.offeredMode==U.Mode.EVEN}
                ck(alternative.originalMode==U.Mode.REMAINDER&&alternative.accepted.isNotEmpty())
                ck(alternative.accepted.all{it.choice.request.mode==U.Mode.EVEN&&!it.endingDeviation&&it.choice.frame===frame})
                ck(alternative.accepted.all{it.choice.request!=req&&!it.choice.historyReviewRequired})
            }
            if(action==A.Action.NEXT&&mode==U.Mode.EVEN)ck(result.acceptedExact.isNotEmpty())
            for(o in result.alternateEndings.flatMap{it.accepted}+result.unrestricted.filter{it.kind==C.Kind.NEW_APPROVAL_ZERO_MODE_LOSS}){
                println("structural_option action=$action mode=$mode offered=${o.choice.request.mode} type=${o.kind} fallback=${o.singleShortFallback} regular=${o.structure.regularSeconds} ending_over_rest=${o.structure.endingPerOrdinary} risk=${o.choice.required.risk} mode_loss=${o.choice.point.score.loss} actual_ms=${o.observedWorkMs} future_ms=${o.futureWorkMs}")
            }
            if(action==A.Action.NEXT&&mode==U.Mode.EVEN){
                val tiny=C.preview(frame,req.copy(budget=1),reviewer)
                ck(tiny.route==C.Route.ENGINEERING_REVIEW)
                val separate=C.preview(frame,req.copy(stabilize=true),reviewer)
                ck(separate.route==C.Route.ENGINEERING_REVIEW&&separate.exactStatus=="SEPARATE_STABILIZATION_OR_POLICY")
                ck(timer.recoverySnapshot()==snapshot)
            }
        }
    }
    ck(grid>0&&witnessed>0&&explicitTradeoffs>0)
    println("structural_consent33 assertions=$checks arithmetic_pairs=$grid actual_native_requests=$requests witnessed_options=$witnessed explicit_tradeoff_cases=$explicitTradeoffs")
}
