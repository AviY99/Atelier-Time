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
    var checks=0;var requests=0;var frontierCases=0;var frontierWitnesses=0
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
    for(action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST,A.Action.NEXT)){
        var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        val phases=session.phases
        val current=if(action==A.Action.REPEAT_LAST)phases.indices.first{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        for(v in phases.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+phases[current].startSeconds*1000L+11_345;timer.update()
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val oldOrd=ordinary(phases).map{it.id}.toSet()
        for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val req=T.Request(action,phases[target].id,mode,U.Risk.ANY,budget=500_000)
            val cap=timer.researchCapture(req).captured!!
            val snapshot=timer.recoverySnapshot()
            val r=S.runtime(cap.frame,req,reviewer);requests++
            ck(timer.recoverySnapshot()==snapshot)
            println("frontier action=$action mode=$mode status=${r.status} reason=${r.nomination.reason} candidates=${r.nomination.candidates.size}")
            if(r.nomination.reason=="NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED")frontierCases++
            for((index,p) in r.nomination.candidates.withIndex()){
                val v=p.vector;val actual=p.choice!!
                val nowOrd=ordinary(p.phases).map{it.id}.toSet()
                ck(actual.frame===cap.frame&&actual.required.risk.isEmpty()&&actual.required.relations.isEmpty()&&!actual.required.replay&&!actual.required.reentry&&!actual.historyReviewRequired)
                ck(v.exposure.increased.isEmpty()&&v.exposure.unverified.isEmpty()&&v.exposure.relations.isEmpty()&&!v.exposure.modeDeviation)
                frontierWitnesses++
                // Separately evaluate placement within this exact scope. It
                // must not be used as a replacement for an unapproved
                // nominal-vs-topology/ending preference.
                val dist=P.certify(v,session.rules.poseSeconds){scope->
                    val q=actual.request.copy(policy=U.Policy.PLACEMENT,stabilize=false)
                    val pr=T.scopedPreview(cap.frame,q,reviewer,scope,actual)
                    P.Search(pr.status,pr.choices.map(X::runtime).zip(pr.choices.map{it.point.phases}))
                }
                println("witness action=$action mode=$mode index=$index count=${v.stratum.count} regular=${regular(p.phases).map{it.durationSeconds}} nominal_count=${v.nominalCount} single=${v.score.single} ordinary=${v.ordinarySlots} added_regular=${v.introducedRegular} removed_regular=${v.removedRegular} added_ordinary=${nowOrd-oldOrd} removed_ordinary=${oldOrd-nowOrd} net=${v.balance.net} gross=${v.balance.gross} dist=${dist.decision.result} certified=${dist.tiesCertified} layout=${layout(p.phases)}")
                ck(timer.recoverySnapshot()==snapshot)
            }
        }
    }
    ck(frontierCases>0&&frontierWitnesses>0)
    println("nominal_frontier33 assertions=$checks actual_native_requests=$requests unresolved_structure_cases=$frontierCases exact_witnesses=$frontierWitnesses")
}
