package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import com.ateliertime.domain.*

fun main(){
    var checks=0;var exactCases=0;var exactWitnesses=0;var ratioPairs=0
    var editorRequests=0;var initialRequests=0;var runtimeRequests=0;var ready=0;var noWitness=0;var other=0
    var riskWitnesses=0;var proposedChosen=0;var placementChoice=0;var remainingReview=0;var extraProfiles=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    // Independent exact-profile oracle. All generated planned work is below
    // 25/5 cumulative threshold; no special or protected/fixed work here.
    // Compute clean zero-loss Even profiles independently of UnifiedSearch.
    for(p in listOf(600,900,1200))for(n in listOf(2,3))for(w in (n*60..n*p+30).step(137))for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
        val rests=(n-1)*60;val total=w+rests
        val phases=(0 until n).flatMap{i->
            listOf(U.Phase("p$i",C.Kind.POSE,60,total.toLong(),C.Source.REGULAR))+
                if(i<n-1)listOf(U.Phase("b$i",C.Kind.SHORT_BREAK,60))else emptyList()
        }
        val expected=(if(mode==U.Mode.EVEN)(0 until n).toList()else listOf(n-1)).map{k->
            val left=w-k*p;val len=n-k
            List(k){p}+List(len){j->Math.floorDiv(left,len)+if(j>=len-Math.floorMod(left,len))1 else 0}
        }.filter{it.all{v->v>=60}&&it.indices.none{i->it[i]<p&&it.drop(i+1).any{later->later>=p}}}.toSet()
        val c=U.Context(total.toLong(),p.toLong(),mode,grossTotal=total.toLong(),runtime=false,budget=100000)
        val top=listOf(U.Topology("one",phases))
        val all=U.solve(c,top,emptyList(),U.Risk.ANY,U.Structure.ANY,topologyWinners=true,profileWinners=true)
        val old=U.solve(c,top,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope(),topologyWinners=true)
        ck(all.status=="COMPLETE"&&old.status=="COMPLETE")
        val actual=all.points.mapNotNull{it.plan}.map{z->z.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds.toInt()}}.toSet()
        ck(actual==expected,"p=$p n=$n w=$w expected=$expected actual=$actual")
        ck(old.points.mapNotNull{it.plan}.filter{it.score.loss.signum()==0}.all{z->z.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds.toInt()} in actual})
        for(z in all.points.mapNotNull{it.plan}){ck(z.report==C.compare(emptyList(),z.phases,p.toLong(),emptyMap(),emptySet()));if(z.report.risk.isNotEmpty())riskWitnesses++}
        ck(all.points.mapNotNull{it.plan}.all{it.score.loss.signum()==0&&it.topology=="one"})
        exactCases++;exactWitnesses+=actual.size
        if(actual.size>old.points.count{it.plan!=null})extraProfiles++
    }
    ck(extraProfiles>0&&riskWitnesses>0)
    val engine=ScheduleEngine()
    val rules=SessionRules("scope33","scope",28*60,60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val first=engine.generate(rules);val plan=if(first.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else first
    ck(plan.canApprove);val session=engine.approve(plan,true)
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    var scopes=0;var acceptedCount=0;var alternateCount=0;var exceptionCount=0
    for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST))for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
        val p=session.phases
        val current=if(action==A.Action.REPEAT_LAST)p.indices.first{it>0&&p[it].poseSource==PoseSource.REGULAR&&p[it-1].kind==PhaseKind.SHORT_BREAK}else 0
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val start=1_000_000L;var clock=start
        val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start()
        for(v in p.take(current)){clock=start+v.endSeconds*1000L;timer.update()}
        clock=start+p[current].startSeconds*1000L+11_345;timer.update()
        val q=T.Request(action,p[target].id,mode,U.Risk.ANY,budget=500000)
        val frame=timer.researchCapture(q).captured!!.frame;val snapshot=timer.recoverySnapshot()
        val r=E.preview(frame,q,review)
        ck(r.status=="COMPLETE_EXACT_PROFILE_EVIDENCE","$action $mode "+r.status)
        for(end in listOf(r.selected)+r.alternate){
            val rq=q.copy(mode=end.mode)
            ck(end.status in listOf("READY","NO_WITNESS_IN_DOMAIN"))
            val scoped=T.acceptedPreview(frame,rq,review,scope(),true,true)
            val old=T.preview(frame,rq,review)
            ck(scoped.status in listOf("READY","NO_WITNESS_IN_DOMAIN")&&old.status in listOf("READY","NO_WITNESS_IN_DOMAIN"))
            ck(scoped.choices.map{it.point.phases to it.required}.toSet()==end.accepted.map{it.choice.point.phases to it.choice.required}.toSet(),"accepted mismatch $action "+end.mode)
            ck(old.choices.filter{it.point.score.loss.signum()==0}.all{c->end.all.any{it.choice.point.phases==c.point.phases&&it.choice.required==c.required}},"old winner omitted")
            ck(end.all.all{it.choice.request==rq&&it.choice.frame===frame&&it.choice.point.score.loss.signum()==0})
            for(g in end.groups){
                ck(g.candidates.all{it.scope==g.scope})
                ck(E.noGreaterScope(g.scope,g.scope))
                for(h in end.groups)for(j in end.groups)if(E.noGreaterScope(g.scope,h.scope)&&E.noGreaterScope(h.scope,j.scope))ck(E.noGreaterScope(g.scope,j.scope))
            }
            scopes+=end.groups.size;acceptedCount+=end.accepted.size;exceptionCount+=end.all.size-end.accepted.size
        }
        if(action==A.Action.NEXT&&mode==U.Mode.REMAINDER){
            ck(r.selected.accepted.isEmpty()&&r.selected.all.isNotEmpty())
            ck(r.selected.all.any{it.scope.required.risk.isNotEmpty()})
            ck(r.alternate.any{it.mode==U.Mode.EVEN&&it.accepted.isNotEmpty()})
        }
        ck(timer.recoverySnapshot()==snapshot)
        runtimeRequests++;alternateCount+=r.alternate.size
        println("exact_consent action=$action mode=$mode profiles="+r.selected.all.size+" accepted="+r.selected.accepted.size+" scopes="+r.selected.groups.size+" alternate="+r.alternate.map{it.mode to it.accepted.size})
    }
    ck(exceptionCount>0&&acceptedCount>0&&alternateCount>0)
    println("exact_consent_profiles33 assertions=$checks oracle_cases=$exactCases oracle_witnesses=$exactWitnesses risk_witnesses=$riskWitnesses actual_native_requests=$runtimeRequests scopes=$scopes accepted_witnesses=$acceptedCount exception_witnesses=$exceptionCount alternate_endings=$alternateCount")
}
