package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.AlternatingDomain as D
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeCheckpointStore as S

/** Independent exact small-count and integer final-duration oracle; actual
 * native mixed short replacement + ordinary count redesign and later growth.
 * Test selections intentionally exercise alternatives, not product ranking. */
fun main(){
    var checks=0;var cases=0;var actual=0;var actualGrowth=0
    fun ck(ok:Boolean,why:String){checks++;check(ok){"$why (#$checks)"}}
    val nominal=180
    val ordinary=120L
    val work=(1..4).map{SchedulePhase("p$it",PhaseKind.POSE,0,nominal,poseNumber=it,poseSource=PoseSource.REGULAR)}
    for(lead in listOf(false,true))for(length in listOf(60L,120L))
        for(slot in (if(lead)0..1 else 1..2))for(protect in listOf(false,true))
        for(remain in listOf(59L,60,119,120,179,180,181,239,240,241,300,359,360,480,600,900,1200)){
            val fixed=listOf(U.Phase("opening",C.Kind.POSE,60,source=C.Source.OPENING,modeAdjustable=false))
            val foot=listOf(U.Phase("summary",C.Kind.SUMMARY,60,modeAdjustable=false))
            val pair=NativeFinalMerge31.Collapse("gone-special","p4","p3",PhaseKind.SPECIAL_BREAK,length.toInt(),3)
            val request=D.Request(remain+120,ordinary,fixed,foot,
                listOf(D.Special("retained",length,false,allowedSlots=setOf(slot)),D.Special(pair.restId,length,false,allowedSlots=setOf(3))),
                emptyMap(),emptyMap(),{i->"fresh-pose-$i"},{i->"fresh-rest-$i"},100_000,lead)
            val generated=NativeFinalMerge31.alternatives(request,pair,work,nominal,if(protect)"p1" else null)
            ck(generated.status=="COMPLETE","oracle domain")
            // Independent finite exact enumeration: bound via >=60s per work,
            // then inspect every possible final duration. No selected score.
            val expected=mutableSetOf<Int>()
            for(n in 1..(remain/60).toInt()){
                val slots=n-1+if(lead)1 else 0
                if(slots<1||slot>=n||protect&&n==1)continue
                val w=remain-(slots-1)*ordinary-length
                if((60..nominal).any{last->if(n==1)w==last.toLong() else w-last>=60L*(n-1)})expected+=n
            }
            val feasible=generated.topologies.filter{t->t.phases.sumOf{it.lo}<=request.seconds&&t.phases.sumOf{it.hi}>=request.seconds}
            val got=feasible.map{t->t.phases.count{it.source==C.Source.REGULAR}}.toSet()
            ck(got==expected,"count oracle lead=$lead length=$length slot=$slot protect=$protect R=$remain got=$got expected=$expected")
            for(t in feasible){
                val poses=t.phases.filter{it.source==C.Source.REGULAR}
                ck(poses.last().id==pair.survivorId&&poses.last().hi<=nominal,"exact final survivor cap")
                ck(t.phases.none{it.id==pair.restId||it.id==pair.removedPoseId},"retired identities absent")
                ck(t.phases.count{it.id=="retained"}==1&&t.phases.map{it.id}.distinct().size==t.phases.size,"single retained replacement")
                if(protect)ck(poses.first().id=="p1","protected first target")
                val restIds=t.phases.filter{it.kind==C.Kind.SHORT_BREAK||it.kind==C.Kind.SPECIAL_BREAK}
                ck(restIds[slot-(if(lead)0 else 1)].id=="retained","fixed retained slot")
            };cases++
        }
    val engine=ScheduleEngine()
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun fixture(start:CycleStart,length:Int,automatic:Boolean):ApprovedSession{
        for(total in 840..2160 step 60){
            val placements=if(automatic)listOf(SpecialBreakPlacement())else (2..8).map{SpecialBreakPlacement.manual(listOf(1,it))}
            for(placement in placements){
                val r=SessionRules("mixed-$start-$length-$automatic","mixed",total,60,listOf(OpeningPoseGroup("opening",2,60,120)),
                    nominal,ordinary.toInt(),length,2,start,placement,preparationSeconds=10)
                val c=runCatching{
                    val initial=engine.generate(r)
                    if(initial.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else initial
                }.getOrNull()?:continue
                val pair=NativeFinalMerge31.pair(c.phases)?:continue
                val required=if(automatic)3 else 4
                if(c.canApprove&&pair.restKind==PhaseKind.SPECIAL_BREAK&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=required)
                    return engine.approve(c,true)
            }
        }
        error("no mixed native fixture $start/$length/$automatic")
    }
    // Short automatic/manual with both start modes; equal manual with both
    // modes. Equal automatic topology is independently enumerated above: a
    // same-stratum equivalent optimizer representative need not expose it.
    for(start in CycleStart.entries)for((length,automatic) in listOf(60 to true,60 to false,120 to false)){
        val session=fixture(start,length,automatic);val p=session.phases;val r=session.rules
        val pair=NativeFinalMerge31.pair(p)!!;val retained=p.single{it.kind==PhaseKind.SPECIAL_BREAK&&it.id!=pair.restId}
        val originalCount=p.count{it.poseSource==PoseSource.REGULAR}
        var now=100_000L;var timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
        now+=11_000;timer.update()
        val old=timer.recoverySnapshot();val ledger=timer.researchIdentitySnapshot().ledger!!
        val target=old.activePhases[old.lastPhaseIndex!!+1]
        val req=T.Request(A.Action.NEXT,target.id,U.Mode.EVEN,U.Risk.ANY,budget=1_000_000)
        val cap=timer.researchCapture(req).captured!!
        val preview=T.preview(cap.frame,req,review)
        val candidates=preview.choices.filter{q->q.point.topologyEvidence?.complete==true&&q.point.phases.none{it.id==pair.restId}}
        val choice=candidates.filter{it.point.phases.count{v->v.poseSource==PoseSource.REGULAR}!=originalCount-1}
            .minByOrNull{it.point.phases.count{v->v.poseSource==PoseSource.REGULAR}}
            ?:error("mixed count+merge alternative missing $start/$length/$automatic old=$originalCount choices=${candidates.map{it.point.phases.count{v->v.poseSource==PoseSource.REGULAR}}} status=${preview.status}")
        val out=timer.researchConfirmRouted(cap,T.Receipt(choice,true,choice.required))
        ck(out.route==NativeActionRouting.Route.COMMITTED,"actual mixed commit ${out.reason}")
        val after=timer.recoverySnapshot();val nowLedger=timer.researchIdentitySnapshot().ledger!!
        ck(after.activePhases==choice.point.phases&&after.physicalDeadlineMs==old.physicalDeadlineMs,"same mixed proposal/deadline")
        ck(after.activePhases.single{it.id==retained.id}.breakOrdinal==retained.breakOrdinal,"retained replacement slot")
        ck(nowLedger.collapses[pair.restId]==pair,"pair ledger")
        ck(NativeIdentityCheckpoint31.extends(ledger,nowLedger),"lineage extension")
        ck(NativeFinalMerge31.legal(r,pair,after.activePhases),"legal terminal merge survivor")
        ck(after.observedFragments.take(old.observedFragments.size)==old.observedFragments,"history")
        val newCount=after.activePhases.count{it.poseSource==PoseSource.REGULAR}
        ck(newCount!=originalCount-1,"joint ordinary count redesign")
        actual++
        val cp=timer.researchSaveCheckpoint().checkpoint!!
        val restored=S.decode(session,S.encode(session,cp)).checkpoint!!
        val fresh=MonotonicSessionTimer(session){now};fresh.researchEnableIdentityTracking()
        ck(fresh.researchRestoreCheckpoint(restored,0)=="READY"&&fresh.researchIdentitySnapshot().ledger==nowLedger,"mixed v3 restore")
        timer=fresh
        now+=1000;timer.update()
        val live=timer.recoverySnapshot();val nextTarget=live.activePhases[live.lastPhaseIndex!!+1]
        val grow=T.Request(A.Action.NEXT,nextTarget.id,U.Mode.EVEN,U.Risk.ANY,budget=1_000_000)
        val gc=timer.researchCapture(grow).captured!!
        val gp=T.preview(gc.frame,grow,review)
        val growChoice=gp.choices.filter{q->q.point.topologyEvidence?.complete==true&&q.point.phases.count{it.poseSource==PoseSource.REGULAR}>newCount}
            .maxByOrNull{q->q.point.phases.count{it.poseSource==PoseSource.REGULAR}}
        // In a fixture whose first mixed alternative already reaches the
        // maximum feasible count, later growth is not required. The separate
        // actual grow/shrink test covered exact positive actions. Record only
        // actual growth when a certified larger count exists.
        if(growChoice!=null){
            val g=timer.researchConfirmRouted(gc,T.Receipt(growChoice,true,growChoice.required))
            ck(g.route==NativeActionRouting.Route.COMMITTED,"actual post-merge growth ${g.reason}")
            val grown=timer.recoverySnapshot();val gl=timer.researchIdentitySnapshot().ledger!!
            ck(grown.activePhases.none{it.id==pair.restId||it.id==pair.removedPoseId},"never reissue retired merge identities")
            ck(gl.collapses==nowLedger.collapses&&NativeIdentityCheckpoint31.extends(nowLedger,gl),"merge lineage through regrowth")
            ck(grown.activePhases.single{it.id==retained.id}.breakOrdinal==retained.breakOrdinal,"retained slot after expansion")
            ck(grown.physicalDeadlineMs==after.physicalDeadlineMs,"growth deadline")
            actualGrowth++
        }
        println("mixed native start=$start length=$length auto=$automatic original_count=$originalCount merged_count=$newCount growth=${growChoice!=null}")
    }
    ck(actual==6&&actualGrowth>=2,"actual mixed and post-merge regrowth coverage")
    println("mixed_count_oracle_cases=$cases actual_mixed_merges=$actual actual_post_merge_growth=$actualGrowth assertions=$checks")
}
