package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeRatioPolicy33 as G
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import com.ateliertime.domain.*

fun main(){
    var checks=0;var exactCases=0;var exactWitnesses=0;var ratioPairs=0
    var editorRequests=0;var initialRequests=0;var runtimeRequests=0;var ready=0;var noWitness=0;var other=0
    var proposedChosen=0;var placementChoice=0;var remainingReview=0;var extraProfiles=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    // Independent exact-profile oracle. All generated planned work is below
    // 25/5 cumulative threshold; no special or protected/fixed work here.
    // Compute clean zero-loss Even profiles independently of UnifiedSearch.
    for(p in listOf(90,120,180))for(n in listOf(2,3))for(w in (n*60..n*p+30).step(13)){
        val rests=(n-1)*60;val total=w+rests
        val phases=(0 until n).flatMap{i->
            listOf(U.Phase("p$i",C.Kind.POSE,60,total.toLong(),C.Source.REGULAR))+
                if(i<n-1)listOf(U.Phase("b$i",C.Kind.SHORT_BREAK,60))else emptyList()
        }
        val expected=(0 until n).map{k->
            val left=w-k*p;val len=n-k
            List(k){p}+List(len){j->Math.floorDiv(left,len)+if(j>=len-Math.floorMod(left,len))1 else 0}
        }.filter{it.all{v->v>=60}&&it.indices.none{i->it[i]<p&&it.drop(i+1).any{later->later>=p}}}.toSet()
        val c=U.Context(total.toLong(),p.toLong(),U.Mode.EVEN,grossTotal=total.toLong(),runtime=false,budget=100000)
        val top=listOf(U.Topology("one",phases))
        val all=U.solve(c,top,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope(),topologyWinners=true,profileWinners=true)
        val old=U.solve(c,top,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope(),topologyWinners=true)
        ck(all.status=="COMPLETE"&&old.status=="COMPLETE")
        val actual=all.points.mapNotNull{it.plan}.map{z->z.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds.toInt()}}.toSet()
        ck(actual==expected,"p=$p n=$n w=$w expected=$expected actual=$actual")
        ck(old.points.mapNotNull{it.plan}.all{z->z.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds.toInt()} in actual})
        ck(all.points.mapNotNull{it.plan}.all{it.score.loss.signum()==0&&it.topology=="one"})
        exactCases++;exactWitnesses+=actual.size
        if(actual.size>old.points.count{it.plan!=null})extraProfiles++
    }
    ck(extraProfiles>0)
    // Verify exact ratio key on a grid of fixed-budget pair profiles and
    // scale invariance (no hidden seconds/minutes cutoff in the proposal).
    var splitPreferred=0;var preservedPreferred=0;var tied=0
    for(p in listOf(360,600,900,1200))for(b in listOf(60,120,180,300))for(x in (p/2 until p).step(7)){
        val left=2*x-p-b;if(left<120)continue
        val y=left/2;val z=left-y
        val a=R.describe(p,b,listOf(p,p,x,x),listOf(b,b))
        val d=R.describe(p,b,listOf(p,p,p,y,z),listOf(b,b,b))
        val ka=G.key(a,0);val kd=G.key(d,0)
        ck(ka.compareTo(kd).sign()==-kd.compareTo(ka).sign())
        val aa=R.describe(p*3,b*3,a.regularSeconds.map{it*3},List(a.ordinaryCount){b*3})
        val dd=R.describe(p*3,b*3,d.regularSeconds.map{it*3},List(d.ordinaryCount){b*3})
        ck(ka.compareTo(kd).sign()==G.key(aa,0).compareTo(G.key(dd,0)).sign())
        ck((kd.deficit.num.signum()==0)==(y>=minOf(p,b)&&z>=minOf(p,b)))
        when(ka.compareTo(kd).sign()){1->splitPreferred++;-1->preservedPreferred++;else->tied++}
        ratioPairs++
    }
    ck(splitPreferred>0&&preservedPreferred>0)
    fun verify(r:G.Result){
        when{
            r.all.isNotEmpty()->{
                ready++
                val best=r.all.minOf{it.key}
                ck(r.best.isNotEmpty()&&r.best.all{it.key==best})
                ck(r.best.toSet()==r.all.filter{it.key==best}.toSet())
                ck(r.all.all{it.candidate.vector.exposure.increased.isEmpty()&&it.candidate.vector.exposure.relations.isEmpty()&&!it.candidate.vector.exposure.modeDeviation})
                val chosen=r.nomination?.chosen
                if(chosen!=null){
                    proposedChosen++;ck(r.best.any{it.candidate==chosen})
                    if(r.status=="PROPOSED_KEEP"&&chosen.vector.automatic&&chosen.vector.perOrdinal.isNotEmpty())
                        ck(r.reference!!.tiesCertified||r.reference.decision.result==SpecialDistributionDecision33.Result.NOT_APPLICABLE)
                    if(r.status=="PROPOSED_PLACEMENT_CHOICE"){placementChoice++;ck(r.reference!!.tiesCertified)}
                }
                if(r.status.contains("UNRESOLVED"))remainingReview++
            }
            r.status in listOf("NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER","NO_ACCEPTED_WITNESS_IN_SEARCHED_DOMAIN")->noWitness++
            else->other++
        }
    }
    val request=NativeEditor32.Request()
    val sample=SessionRules("general33","general",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val owner=G.editor(sample,request);editorRequests++;verify(owner)
    ck(owner.status=="PROPOSED_KEEP")
    ck(owner.nomination!!.chosen!!.phases.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds}==listOf(600,300,300),"approved Class must remain")
    val small=sample.copy(totalSeconds=12*60,poseSeconds=240,shortBreakSeconds=60,specialBreakSeconds=180)
    for(start in CycleStart.entries)for(special in listOf(0,1,2))for(length in listOf(60,180)){
        val v=G.editor(small.copy(cycleStart=start,specialBreakCount=special,specialBreakSeconds=length),request)
        editorRequests++;verify(v)
    }
    for(mode in listOf(U.Mode.REMAINDER,U.Mode.CUSTOM)){
        val q=if(mode==U.Mode.CUSTOM)request.copy(mode=mode,customFirstSeconds=180)else request.copy(mode=mode)
        verify(G.editor(small,q));editorRequests++
    }
    val engine=ScheduleEngine()
    val initialRules=sample.copy(totalSeconds=28*60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180)
    for(startMode in CycleStart.entries){
        val input=initialRules.copy(cycleStart=startMode)
        val first=engine.generate(input);val plan=if(first.needsFinalPoseChoice)engine.generate(input,FinalPoseChoice.remainder())else first
        if(plan.canApprove){
            val session=engine.approve(plan,true);val start=1_000_000L
            val q=NativeInitialFinish32.Request(start,start+(session.rules.totalSeconds-60)*1000L)
            val r=G.initial(session,q);initialRequests++;verify(r)
            ck(G.initial(session,q.copy(targetMs=start+session.rules.totalSeconds*1000L)).status=="UNCHANGED_APPROVED")
        }
    }
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    for(p in listOf(360,600,900,1200))for(b in listOf(60,180,300))for(residual in listOf((p*2/3+30)/60*60,(p*5/6+30)/60*60)){
        val special=b+120;val total=p*3+residual+2*b+special+60
        val rules=SessionRules("general33","general",total,60,poseSeconds=p,shortBreakSeconds=b,specialBreakSeconds=special,specialBreakCount=1)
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
            val r=G.runtime(frame,q,review);runtimeRequests++;verify(r)
            val prior=T.acceptedPreview(frame,q,review,scope(),true)
            if(prior.status=="READY"&&r.all.isNotEmpty())ck(prior.choices.all{c->r.all.any{it.candidate.phases==c.point.phases}})
            ck(timer.recoverySnapshot()==snapshot)
            println("general_ratio P=$p B=$b action=$action status=${r.status} profiles=${r.all.size} best=${r.best.size} selected=${r.nomination?.chosen?.vector?.regular}")
        }
    }
    ck(editorRequests>0&&initialRequests>0&&runtimeRequests==48)
    println("general_ratio33 assertions=$checks exact_profile_oracle_cases=$exactCases exact_profile_witnesses=$exactWitnesses topology_profile_expansions=$extraProfiles arithmetic_pairs=$ratioPairs split_preferred=$splitPreferred preserved_preferred=$preservedPreferred equal=$tied editor_requests=$editorRequests initial_requests=$initialRequests actual_native_requests=$runtimeRequests ready=$ready no_accepted_witness=$noWitness other_status=$other proposed_chosen=$proposedChosen placement_choice=$placementChoice remaining_review=$remainingReview")
}
private fun Int.sign()=compareTo(0)
