package atelier.research.nativebridge

import atelier.research.nativebridge.NativeSymmetricWorkEvidence33 as E
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

fun main(){
    var checks=0;var pairs=0;var smoothSplit=0;var quadSplit=0;var disagreement=0
    var editor=0;var runtime=0;var initial=0;var ready=0;var noWitness=0;var other=0
    var agree=0;var disagree=0;var ties=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    val a=E.score(600,listOf(480,480));val b=E.score(600,listOf(600,150,150));val c=E.score(600,listOf(600,90,90))
    ck(a.smooth>b.smooth&&a.smooth>c.smooth&&a.quadratic>b.quadratic&&a.quadratic>c.quadratic)
    println("owner_examples preserved_8_8="+a+" fragmented_10_2m30_2m30="+b+" fragmented_10_1m30_1m30="+c)
    ck(E.score(600,listOf(480,480)).smooth>E.score(600,listOf(600,360)).smooth)
    val whole=E.score(600,listOf(600));val near=E.score(600,listOf(480));val tiny=E.score(600,listOf(150))
    ck(tiny.smooth<near.smooth&&near.smooth<whole.smooth)
    // Exact no-rounding, scale invariance, symmetry and peak at nominal.
    for(p in listOf(60,360,600,900,1200)){
        var old=E.score(p,listOf(0))
        for(d in 1..p){
            val now=E.score(p,listOf(d));ck(now.smooth>=old.smooth&&now.quadratic>=old.quadratic)
            ck(now==E.score(p*3,listOf(d*3)))
            old=now
        }
        ck(E.score(p,listOf(p)).smooth>E.score(p,listOf(p+2)).smooth)
        ck(E.score(p,listOf(0))==E.score(p,listOf(2*p)))
        ck(E.score(p,listOf(p/2))==E.score(p,listOf(p+p/2)))
        ck(E.score(p,listOf(p/2)).smooth < X.Ratio.of(java.math.BigInteger.ONE,java.math.BigInteger.TWO))
        for(d in 0..p){ck(E.score(p,listOf(d))==E.score(p,listOf(2*p-d)))}
        ck(E.score(p,listOf(2*p+1))==E.score(p,listOf(0)))
    }
    // Two distinct modes must not be treated as interchangeable. Arithmetic
    // comparison below only demonstrates sensitivity; not a timer execution.
    for(p in listOf(360,600,900,1200))for(breakSeconds in listOf(60,120,180,300))for(x in (p/2 until p).step(7)){
        val left=2*x-p-breakSeconds;if(left<120)continue
        val y=left/2;val z=left-y
        val keep=E.score(p,listOf(p,p,x,x));val split=E.score(p,listOf(p,p,p,y,z))
        val s=split.smooth.compareTo(keep.smooth);val q=split.quadratic.compareTo(keep.quadratic)
        if(s>0)smoothSplit++;if(q>0)quadSplit++;if(s.compareTo(0)!=q.compareTo(0))disagreement++
        ck(E.score(p*3,listOf(p*3,p*3,x*3,x*3))==keep)
        ck(E.score(p*3,listOf(p*3,p*3,p*3,y*3,z*3))==split)
        pairs++
    }
    fun inspect(label:String,cs:List<N.Candidate>,rules:SessionRules,knownStatus:String){
        if(cs.isEmpty()){if(knownStatus in listOf("NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER"))noWitness++ else other++;return}
        ck(knownStatus=="READY")
        val points=cs.map{v->val e=v.choice?.let(R::runtime)?:R.plan(rules,v.phases);E.Evaluated(v,e,E.score(e.nominalSeconds,e.regularSeconds))}
        val r=E.compare(points);ready++
        ck(r.smoothBest.isNotEmpty()&&r.quadraticBest.isNotEmpty())
        val quality=r.all.minOf{it.candidate.vector.score.single};val eligible=r.all.filter{it.candidate.vector.score.single==quality}
        ck(r.smoothBest.toSet()==eligible.filter{it.score.smooth==eligible.maxOf{v->v.score.smooth}}.toSet())
        ck(r.quadraticBest.toSet()==eligible.filter{it.score.quadratic==eligible.maxOf{v->v.score.quadratic}}.toSet())
        ck(r.all.all{it.candidate.vector.exposure.increased.isEmpty()&&it.candidate.vector.exposure.relations.isEmpty()&&!it.candidate.vector.exposure.modeDeviation})
        val sm=r.smoothBest.map{it.structure.regularSeconds}.toSet();val sq=r.quadraticBest.map{it.structure.regularSeconds}.toSet()
        if(sm==sq)agree++ else disagree++
        if(sm.size>1||sq.size>1)ties++
        println("symmetric_work "+label+" profiles="+r.all.size+" smooth="+sm+" square="+sq+" same="+(sm==sq))
    }
    val sample=SessionRules("effective33","effective",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val request=NativeEditor32.Request()
    fun ed(r:SessionRules,q:NativeEditor32.Request){
        val p=NativeEditor32.precisePreview(r,q,scope=scope(),topologyWinners=true,profileWinners=true);editor++
        inspect("editor P="+r.poseSeconds+" B="+r.shortBreakSeconds+" mode="+q.mode,X.editor(p).zip(p.points).map{N.Candidate(it.first,it.second.phases)},r,p.status)
    }
    ed(sample,request)
    val small=sample.copy(totalSeconds=12*60,poseSeconds=240,shortBreakSeconds=60,specialBreakSeconds=180)
    for(start in CycleStart.entries)for(special in listOf(0,1,2))for(length in listOf(60,180))ed(small.copy(cycleStart=start,specialBreakCount=special,specialBreakSeconds=length),request)
    ed(small,request.copy(mode=U.Mode.REMAINDER));ed(small,request.copy(mode=U.Mode.CUSTOM,customFirstSeconds=180))
    val engine=ScheduleEngine()
    for(startMode in CycleStart.entries){
        val r=sample.copy(poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,cycleStart=startMode)
        val f=engine.generate(r);val plan=if(f.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else f
        ck(plan.canApprove);val session=engine.approve(plan,true);val start=1_000_000L
        val q=NativeInitialFinish32.Request(start,start+(session.rules.totalSeconds-60)*1000L)
        val p=NativeInitialFinish32.scopedPreview(session,q,scope(),true,true);initial++
        inspect("initial "+startMode,X.initial(session,p).zip(p.points).map{N.Candidate(it.first,it.second.phases)},r,p.status)
    }
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    for(p in listOf(360,600,900,1200))for(breakSeconds in listOf(60,180,300))for(residual in listOf((p*2/3+30)/60*60,(p*5/6+30)/60*60)){
        val special=breakSeconds+120;val total=p*3+residual+2*breakSeconds+special+60
        val rules=sample.copy(totalSeconds=total,poseSeconds=p,shortBreakSeconds=breakSeconds,specialBreakSeconds=special)
        val first=engine.generate(rules);val plan=if(first.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else first
        ck(plan.canApprove);val session=engine.approve(plan,true);val phases=session.phases
        for(action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST)){
            val current=if(action==A.Action.REPEAT_LAST)phases.indices.first{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK}else 0
            val target=if(action==A.Action.REPEAT_LAST)current-1 else current
            val start=1_000_000L;var clock=start
            val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
            for(v in phases.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
            clock=start+phases[current].startSeconds*1000L+11_345;timer.update()
            val q=T.Request(action,phases[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
            val frame=timer.researchCapture(q).captured!!.frame;val snapshot=timer.recoverySnapshot()
            val pv=T.acceptedPreview(frame,q,review,scope(),true,true);runtime++
            inspect("actual_native P=$p B=$breakSeconds action=$action",pv.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)},rules,pv.status)
            ck(timer.recoverySnapshot()==snapshot)
        }
    }
    ck(runtime==48&&editor==15&&initial==2&&ready>0)
    println("symmetric_work33 assertions=$checks arithmetic_pairs=$pairs smooth_split_preferred=$smoothSplit quadratic_split_preferred=$quadSplit curve_pair_disagreements=$disagreement editor_requests=$editor initial_requests=$initial actual_native_requests=$runtime ready=$ready no_accepted_witness=$noWitness other=$other same_profile_preferences=$agree differing_profile_preferences=$disagree ties=$ties")
}
