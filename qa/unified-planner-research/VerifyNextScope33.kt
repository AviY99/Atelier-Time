package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.nativebridge.NativeNominalSelection33 as S
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import com.ateliertime.domain.*

/** Targeted actual frozen-native previews to expose structural conflicts
 * without presupposing a winner or turning an engineering review into a
 * product prompt. No timer mutation. */
fun main(){
    var checks=0;var requests=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun regular(p:List<SchedulePhase>)=p.filter{it.poseSource==PoseSource.REGULAR}
    fun ordinary(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null}
    fun layout(p:List<SchedulePhase>)=p.joinToString(" "){v->"${v.kind}:${v.durationSeconds}:${v.id}:${v.breakOrdinal}"}
    val base=SessionRules("frontier33","frontier",28*60,60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val engine=ScheduleEngine()
    val session=(28..40).firstNotNullOfOrNull{i->
        val rules=base.copy(totalSeconds=i*60);val p=engine.generate(rules)
        val c=if(p.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else p
        if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)engine.approve(c,true)else null
    }?:error("fixture")
    val start=1_000_000L
    val reviewer=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    println("frozen_approved_fixture total=${session.rules.totalSeconds} nominal=${session.rules.poseSeconds} short=${session.rules.shortBreakSeconds} special=${session.rules.specialBreakSeconds} layout=${layout(session.phases)}")

    val action=A.Action.NEXT
    var clock=start
    val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
    val phases=session.phases
    clock=start+11_345;timer.update()
    val oldOrd=ordinary(phases).map{it.id}.toSet()
    val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
        val req=T.Request(action,phases[1].id,mode,U.Risk.ANY,budget=500_000)
        val cap=timer.researchCapture(req).captured!!
        val snapshot=timer.recoverySnapshot()
        val accepted=T.acceptedPreview(cap.frame,req,reviewer,scope,true);requests++
        val unconstrained=T.preview(cap.frame,req,reviewer);requests++
        ck(timer.recoverySnapshot()==snapshot)
        println("next_all mode=$mode accepted_status=${accepted.status} accepted_count=${accepted.choices.size} unrestricted_status=${unconstrained.status} unrestricted_count=${unconstrained.choices.size}")
        for((label,preview) in listOf("accepted" to accepted,"unrestricted" to unconstrained)){
            for(p in preview.choices){
                val v=X.runtime(p)
                val nowOrd=ordinary(p.point.phases).map{it.id}.toSet()
                ck(p.frame===cap.frame)
                ck(timer.recoverySnapshot()==snapshot)
                if(label=="accepted")ck(v.exposure.increased.isEmpty()&&v.exposure.unverified.isEmpty()&&v.exposure.relations.isEmpty()&&!v.exposure.modeDeviation&&p.required.risk.isEmpty()&&p.required.relations.isEmpty()&&!p.required.replay&&!p.required.reentry&&!p.historyReviewRequired)
                println("next_witness mode=$mode scope=$label count=${v.stratum.count} regular=${v.regular} nominal=${v.nominalCount} single=${v.score.single} loss=${v.score.loss} ordinary=${v.ordinarySlots} added_regular=${v.introducedRegular} removed_regular=${v.removedRegular} added_ordinary=${nowOrd-oldOrd} removed_ordinary=${oldOrd-nowOrd} risk=${v.exposure.increased} unverified=${v.exposure.unverified} relations=${v.exposure.relations} required=${p.required} history_review=${p.historyReviewRequired} net=${v.balance.net} gross=${v.balance.gross} work=${v.workSeconds} layout=${layout(p.point.phases)}")
            }
        }
    }
    println("next_scope33 assertions=$checks actual_native_requests=$requests")
}
