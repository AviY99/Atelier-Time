package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import com.ateliertime.domain.*

/** Sensitivity, not a new preference: vary nominal work P, ordinary rest B,
 * residual budget and actual action. Distinguish complete accepted domain
 * from absent/limited research result. No timer mutation. */
fun main(){
    var assertions=0;var requests=0;var fixtureSkips=0;var ready=0;var noWitness=0;var limited=0
    var structurePairs=0;var singlePairs=0;var placementReview=0;var witnessedRestRatios=mutableSetOf<String>()
    fun ck(ok:Boolean,msg:String=""){assertions++;check(ok){msg}}
    fun regular(p:List<SchedulePhase>)=p.filter{it.poseSource==PoseSource.REGULAR}
    fun ordinary(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null}.map{it.id}.toSet()
    val engine=ScheduleEngine()
    val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    val reviewer=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    // This grid is solely a research sample, NOT a limit on product inputs.
    val cases=listOf(360 to 60,360 to 180,360 to 300,600 to 60,600 to 180,600 to 300,900 to 60,900 to 180,900 to 300,1200 to 60,1200 to 180,1200 to 300)
    for((nominal,rest) in cases)for(residual in listOf((nominal*2/3+30)/60*60,(nominal*5/6+30)/60*60)){
        val special=rest+120;val total=nominal*3+residual+2*rest+special+60
        val rules=SessionRules("ratio33","ratio",total,60,poseSeconds=nominal,shortBreakSeconds=rest,specialBreakSeconds=special,specialBreakCount=1)
        ck(total%60==0);val initial=engine.generate(rules);val plan=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else initial
        if(!plan.canApprove||plan.phases.count{it.poseSource==PoseSource.REGULAR}<3){
            fixtureSkips++;println("ratio_fixture_skip P=$nominal B=$rest residual=$residual reason=FROZEN_FIXTURE_NOT_APPROVABLE total=$total");continue
        }
        val session=engine.approve(plan,true);val phases=session.phases;val oldOrd=ordinary(phases)
        for(action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST)){
            val current=if(action==A.Action.REPEAT_LAST)phases.indices.firstOrNull{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK}else 0
            if(current==null){fixtureSkips++;println("ratio_fixture_skip P=$nominal B=$rest residual=$residual reason=NO_REPEAT_TARGET");continue}
            val start=1_000_000L;var clock=start
            val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
            for(v in phases.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
            clock=start+phases[current].startSeconds*1000L+11_345;timer.update()
            val target=if(action==A.Action.REPEAT_LAST)current-1 else current
            val req=T.Request(action,phases[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
            val cap=timer.researchCapture(req).captured!!
            val snapshot=timer.recoverySnapshot()
            val result=T.acceptedPreview(cap.frame,req,reviewer,scope,true);requests++
            ck(timer.recoverySnapshot()==snapshot)
            when(result.status){"READY"->ready++;"NO_WITNESS_IN_DOMAIN"->noWitness++;else->limited++}
            val before=regular(phases).map{it.durationSeconds}
            val candidates=result.choices.map{it to X.runtime(it)}
            println("ratio_case P=$nominal B=$rest relativeB=$rest/$nominal residual=$residual special=$special total=$total action=$action before=$before status=${result.status} candidates=${candidates.size}")
            for((choice,v) in candidates){
                ck(choice.frame===cap.frame&&choice.required.risk.isEmpty()&&choice.required.relations.isEmpty()&&!choice.required.replay&&!choice.required.reentry&&!choice.historyReviewRequired)
                ck(v.exposure.increased.isEmpty()&&v.exposure.unverified.isEmpty()&&v.exposure.relations.isEmpty()&&!v.exposure.modeDeviation)
            }
            // Within same topology identity edits / duration profile, select a representative
            // by the existing placement comparator solely for evidence, not new ranking.
            val distinct=candidates.groupBy{(choice,v)->listOf(v.regular,v.introducedRegular,v.removedRegular,ordinary(choice.point.phases)-oldOrd,oldOrd-ordinary(choice.point.phases),v.score.single)}
                .values.map{list->list.minWithOrNull(Comparator{a,b->P.comparePlacement(a.second,b.second)})!!}
            val preserved=distinct.filter{(choice,v)->v.score.single==0&&v.introducedRegular.isEmpty()&&v.removedRegular.isEmpty()&&ordinary(choice.point.phases)==oldOrd}
            val base=preserved.maxByOrNull{it.second.nominalCount}
            if(base!=null){
                val (baseChoice,bv)=base
                val added=distinct.filter{(choice,v)->v.score.single==0&&v.nominalCount>bv.nominalCount&&v.introducedRegular.size==1&&v.removedRegular.isEmpty()&&(ordinary(choice.point.phases)-oldOrd).size==1&&(oldOrd-ordinary(choice.point.phases)).isEmpty()}
                val single=distinct.filter{(choice,v)->v.score.single==1&&v.nominalCount>bv.nominalCount&&v.introducedRegular.isEmpty()&&v.removedRegular.isEmpty()&&ordinary(choice.point.phases)==oldOrd}
                fun certificate(choice:T.Choice,v:X.Vector):String {
                    val cert=P.certify(v,nominal){match->
                        val q=choice.request.copy(policy=U.Policy.PLACEMENT,stabilize=false)
                        val pr=T.scopedPreview(cap.frame,q,reviewer,match,choice)
                        P.Search(pr.status,pr.choices.map(X::runtime).zip(pr.choices.map{it.point.phases}))
                    }
                    ck(timer.recoverySnapshot()==snapshot)
                    if(!cert.tiesCertified)placementReview++
                    return "${cert.decision.result}:${cert.tiesCertified}"
                }
                if(added.isNotEmpty()||single.isNotEmpty()){
                    val baseDist=certificate(baseChoice,bv)
                    for((c,v) in added){
                        ck(bv.workSeconds-v.workSeconds==rest.toLong())
                        structurePairs++;witnessedRestRatios.add("$rest/$nominal")
                        val dist=certificate(c,v)
                        println("ratio_pair type=ADD_REST P=$nominal B=$rest residual=$residual action=$action base=${bv.regular} alternative=${v.regular} base_nominal=${bv.nominalCount} alt_nominal=${v.nominalCount} work_loss=${bv.workSeconds-v.workSeconds} base_dist=$baseDist alt_dist=$dist base_gross=${bv.balance.gross} alt_gross=${v.balance.gross} base_net=${bv.balance.net} alt_net=${v.balance.net}")
                    }
                    for((c,v) in single){
                        ck(bv.workSeconds==v.workSeconds)
                        singlePairs++
                        val dist=certificate(c,v)
                        println("ratio_pair type=SINGLE_SHORT P=$nominal B=$rest residual=$residual action=$action base=${bv.regular} alternative=${v.regular} base_nominal=${bv.nominalCount} alt_nominal=${v.nominalCount} work_loss=0 base_dist=$baseDist alt_dist=$dist")
                    }
                }
            }
        }
    }
    ck(requests>0&&ready>0)
    println("ratio_tradeoff33 assertions=$assertions actual_native_requests=$requests ready=$ready no_accepted_witness=$noWitness other_status=$limited fixture_skips=$fixtureSkips added_rest_pairs=$structurePairs single_short_pairs=$singlePairs placement_uncertified=$placementReview witnessed_ratios=$witnessedRestRatios")
}
