package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeNominalSelection33 as S
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import com.ateliertime.domain.*

fun main(){
    var checks=0;var editorRequests=0;var initialRequests=0;var nativeRequests=0;var nominated=0;var review=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    fun poses(p:List<SchedulePhase>)=p.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds}
    fun assess(r:S.Result){
        ck(r.status in listOf("KEEP_NOMINAL","PRESENT_ALTERNATIVES","REVIEW_REQUIRED","UNCHANGED_APPROVED"))
        val a=r.nomination.chosen
        if(a!=null){
            nominated++;val e=a.vector.exposure
            ck(e.increased.isEmpty()&&e.unverified.isEmpty()&&e.relations.isEmpty()&&e.replayExcess==0L&&(e.reentryExcess?:0L)==0L&&!e.modeDeviation)
            ck(a.phases.isNotEmpty()&&a.phases.first().startSeconds==0&&a.phases.zipWithNext().all{(x,y)->x.endSeconds==y.startSeconds})
            if(r.status=="PRESENT_ALTERNATIVES")ck(r.reference!!.tiesCertified&&r.reference.timelines.isNotEmpty())
            if(r.status=="KEEP_NOMINAL"&&a.vector.automatic&&a.vector.perOrdinal.isNotEmpty())ck(r.reference!!.tiesCertified)
        }
        if(r.status=="REVIEW_REQUIRED")review++
    }
    val q=NativeEditor32.Request()
    // Owner-approved comparison: preserving the full nominal session wins
    // although a pure distribution-only option is centered with fewer slots.
    val r=SessionRules("nominal33","nominal",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val z=S.editor(r,q);editorRequests++
    assess(z);ck(z.status=="KEEP_NOMINAL","owner example ${z.status} ${z.nomination.reason}")
    val a=z.nomination.chosen!!
    ck(poses(a.phases)==listOf(600,300,300),"owner example ${poses(a.phases)}")
    ck(a.vector.nominalCount==1&&a.vector.ordinarySlots==1)
    val domain=NativeEditor32.precisePreview(r,q,scope=scope(),topologyWinners=true)
    ck(domain.status=="READY")
    // The actual owner example may have only one clean slot topology per
    // count. Construct two synthetic allowed placements with same stratum.
    val pa=U.Phase("a",C.Kind.POSE,60,240,C.Source.REGULAR)
    val pb=U.Phase("b",C.Kind.POSE,60,240,C.Source.REGULAR)
    val sp=U.Phase("s",C.Kind.SPECIAL_BREAK,60,genuine=true,ordinal=1)
    val layouts=listOf(U.Topology("middle",listOf(pa,sp,pb)),U.Topology("leading",listOf(sp,pa,pb)))
    val context=U.Context(300,60,U.Mode.REMAINDER,grossTotal=300,totalOrdinals=1,runtime=false,budget=10000)
    val one=U.solve(context,layouts,emptyList(),U.Risk.SAFE,U.Structure.CLEAN,exactScope=scope())
    val two=U.solve(context,layouts,emptyList(),U.Risk.SAFE,U.Structure.CLEAN,exactScope=scope(),topologyWinners=true)
    ck(one.status=="COMPLETE"&&one.points.count{it.plan!=null}==1)
    ck(two.status=="COMPLETE"&&two.points.mapNotNull{it.plan?.topology}.toSet()==setOf("middle","leading"))
    ck(two.points.map{it.stratum}.distinct().size==1)
    val all=X.editor(domain).zip(domain.points).map{(v,p)->S.Candidate(v,p.phases)}
    ck(all.maxOf{it.vector.nominalCount}==a.vector.nominalCount)
    ck(all.any{poses(it.phases)==listOf(660,660)})
    ck(all.any{it.vector.nominalCount==1&&it.vector.ordinarySlots>1})
    ck(S.nominate(all,emptyList(),false).chosen==null)
    ck(S.nominate(emptyList(),emptyList(),true).reason=="NO_ACCEPTED_EXACT_ENDING_WITNESS")
    // Reject non-equivalent exposure and mixed input, not a legal-domain verdict.
    val other=all.first{it.phases!=a.phases}
    ck(S.nominate(listOf(a,other.copy(vector=other.vector.copy(exposure=other.vector.exposure.copy(replayExcess=1)))),emptyList(),true).chosen==null)
    ck(S.nominate(listOf(a,other.copy(vector=other.vector.copy(input=X.Input.Diagnostic("other")))),emptyList(),true).chosen==null)
    val before=a.phases
    val old=a.copy(vector=a.vector.copy(introducedRegular=emptySet(),removedRegular=emptySet(),nominalCount=1))
    val changed=other.copy(vector=other.vector.copy(introducedRegular=setOf("synthetic-added"),removedRegular=emptySet(),nominalCount=2,
        score=other.vector.score.copy(single=old.vector.score.single)))
    ck(S.nominate(listOf(old,changed),before,true).reason=="NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED")
    val small=r.copy(totalSeconds=12*60,poseSeconds=240,shortBreakSeconds=60,specialBreakSeconds=180)
    for(start in CycleStart.entries)for(special in listOf(0,1,2))for(length in listOf(60,180)){
        val x=small.copy(cycleStart=start,specialBreakCount=special,specialBreakSeconds=length)
        val p=S.editor(x,q);editorRequests++;assess(p)
        p.nomination.chosen?.let{v->ck(v.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==special);ck(v.phases.last().endSeconds==x.totalSeconds)}
    }
    val manual=small.copy(placement=SpecialBreakPlacement.manual(listOf(1)))
    val m=S.editor(manual,q);editorRequests++;assess(m)
    m.nomination.chosen?.let{ck(it.phases.single{p->p.kind==PhaseKind.SPECIAL_BREAK}.breakOrdinal==1);ck(m.reference!!.decision.result==SpecialDistributionDecision33.Result.NOT_APPLICABLE)}
    for(mode in listOf(U.Mode.REMAINDER,U.Mode.CUSTOM)){
        val v=S.editor(small,if(mode==U.Mode.CUSTOM)q.copy(mode=mode,customFirstSeconds=180)else q.copy(mode=mode))
        editorRequests++;assess(v)
    }
    val limited=S.editor(r,q.copy(budget=1));ck(limited.status=="REVIEW_REQUIRED"&&limited.nomination.chosen==null&&limited.nomination.reason=="SEARCH_LIMIT");assess(limited)
    val engine=ScheduleEngine()
    val session=(28..40).firstNotNullOfOrNull{i->
        val rules=small.copy(totalSeconds=i*60,poseSeconds=360);val p=engine.generate(rules)
        val c=if(p.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else p
        if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)engine.approve(c,true)else null
    }?:error("fixture")
    val start=1_000_000L
    val original=PresetCatalog.signature(session)
    val iq=NativeInitialFinish32.Request(start,start+(session.rules.totalSeconds-60)*1000L)
    val unchanged=S.initial(session,iq.copy(targetMs=start+session.rules.totalSeconds*1000L));initialRequests++
    ck(unchanged.status=="UNCHANGED_APPROVED"&&unchanged.unchanged==session.phases)
    val initial=S.initial(session,iq);initialRequests++;assess(initial)
    ck(PresetCatalog.signature(session)==original)
    val reviewer=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST)){
        var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        val phases=session.phases
        val current=if(action==A.Action.REPEAT_LAST)phases.indices.first{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        for(v in phases.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+phases[current].startSeconds*1000L+11_345;timer.update()
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val req=T.Request(action,phases[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
        val captured=timer.researchCapture(req).captured!!
        val snapshot=timer.recoverySnapshot()
        val result=S.runtime(captured.frame,req,reviewer)
        nativeRequests++;assess(result)
        ck(timer.recoverySnapshot()==snapshot)
        result.nomination.chosen?.let{c->ck(c.choice!!.frame===captured.frame&&!c.choice.historyReviewRequired)}
        if(action==A.Action.NEXT){
            val b=S.runtime(captured.frame,req.copy(policy=U.Policy.BAND,stabilize=true),reviewer);nativeRequests++;assess(b)
            ck(timer.recoverySnapshot()==snapshot)
        }
        println("runtime_nomination action=$action status=${result.status} reason=${result.nomination.reason}")
    }
    ck(nominated>0&&review>0)
    println("nominal_selection33 assertions=$checks editor_requests=$editorRequests initial_requests=$initialRequests actual_native_preview_requests=$nativeRequests nominated=$nominated engineering_review=$review owner_example=${poses(a.phases)} initial=${initial.status}")
}
