package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeCheckpointStore as S

/** Actual generated D168 timer + tracked research planner owner. Explicit
 * test choices, not an automatically selected product policy or historical replay. */
fun main(){
    var checks=0;var reentry=0;var changedReentry=0;var riskyReentry=0;var opening=0
    val counts=linkedMapOf<A.Action,Int>()
    fun ck(ok:Boolean,why:String){checks++;check(ok){"$why (#$checks)"}}
    val engine=ScheduleEngine()
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun fixture(start:CycleStart,prep:Int,length:Int?,big:Boolean=false,minFinal:Int=90):ApprovedSession {
        val nominal=if(big)900 else 180
        val range=if(big)3000..3900 else 1080..1800
        for(total in range step 60){
            val r=SessionRules("action-$start-$prep-$length-$big","research",total,60,
                listOf(OpeningPoseGroup("opening",2,60,120)),nominal,120,length?:120,
                if(length==null)0 else 1,start,preparationSeconds=prep)
            val initial=engine.generate(r)
            val c=if(initial.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else initial
            if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3&&
                c.phases.last{it.poseSource==PoseSource.REGULAR}.durationSeconds>=minFinal)return engine.approve(c,true)
        }
        error("no fixture $start/$prep/$length/$big")
    }
    fun run(session:ApprovedSession,action:A.Action,current:Int,target:Int,requireRisk:Boolean=false){
        val r=session.rules;val p=session.phases;val a=p[current];val t=p[target]
        val start=100_000L;var now=start
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
        for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
        val performed=if(requireRisk)120 else 11
        now=start+(a.startSeconds+performed)*1000L;timer.update()
        if(action==A.Action.RESUME){timer.pause();now+=17_000}
        val old=timer.recoverySnapshot();val ledger=timer.researchIdentitySnapshot().ledger!!
        val req=T.Request(action,t.id,U.Mode.EVEN,U.Risk.ANY,budget=800_000)
        val cap=timer.researchCapture(req).captured?:error("capture $action ${r.id}")
        ck(t.id in cap.frame.eligible,"native eligibility $action")
        val preview=T.preview(cap.frame,req,review)
        val ready=preview.choices.filter{it.point.topologyEvidence?.complete==true&&!it.historyReviewRequired}
        val chosen=if(requireRisk)ready.firstOrNull{(it.point.reentryRisk?.excess?:0)>0&&it.point.phases.any{v->v.id==a.id&&v.durationSeconds!=a.durationSeconds}}
            else if(action==A.Action.REPEAT_LAST&&a.poseSource==PoseSource.REGULAR)
                ready.firstOrNull{it.point.phases.any{v->v.id==a.id&&v.durationSeconds!=a.durationSeconds}}?:ready.firstOrNull()
            else ready.firstOrNull()
        val choice=chosen?:error("no certified choice $action ${r.id} status=${preview.status} choices=${preview.choices.map{it.point.topologyEvidence to it.historyReviewRequired}}")
        ck(timer.researchIdentitySnapshot().ledger==ledger&&timer.recoverySnapshot()==old,"preview atomic")
        val cancel=timer.researchConfirmRouted(cap,T.Receipt(choice,false,choice.required))
        ck(cancel.reason=="CANCELLED"&&timer.recoverySnapshot()==old&&timer.researchIdentitySnapshot().ledger==ledger,"cancel")
        val receipt=T.Receipt(choice,true,choice.required)
        val out=timer.researchConfirmRouted(cap,receipt)
        ck(out.route==NativeActionRouting.Route.COMMITTED,"native commit $action ${out.reason}")
        val after=timer.recoverySnapshot();val next=timer.researchIdentitySnapshot().ledger!!
        ck(after.activePhases==choice.point.phases&&after.physicalDeadlineMs==old.physicalDeadlineMs,"exact approved plan/deadline")
        ck(after.observedFragments.take(old.observedFragments.size)==old.observedFragments,"immutable observed prefix")
        ck(next==NativeIdentityLedger31.advance(ledger,p,after.activePhases).ledger,"exact ledger")
        ck(NativeIdentityCheckpoint31.extends(ledger,next)&&next.completeFromStart,"durable ledger")
        val selected=after.activePhases.single{it.id==t.id}
        ck(selected.startSeconds==t.startSeconds&&selected.kind==t.kind,"target identity")
        if(action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST))ck(selected==t,"full replay target")
        ck(after.activePhases.filter{it.openingGroupId!=null}==p.filter{it.openingGroupId!=null},"fixed opening/preparation")
        val genuine=p.filter{it.kind==PhaseKind.SPECIAL_BREAK&&it.durationSeconds>r.shortBreakSeconds}
        ck(after.activePhases.filter{it.id in genuine.map{v->v.id}}.map{it.id to it.durationSeconds}==genuine.map{it.id to it.durationSeconds},"genuine identities")
        if(action==A.Action.RESUME){
            val currentAfter=after.activePhases.single{it.id==a.id}
            ck(currentAfter.startSeconds==a.startSeconds&&currentAfter.durationSeconds<=a.durationSeconds&&currentAfter.durationSeconds>=60,"active final suffix")
            ck(after.fragmentStartMs==old.fragmentStartMs,"resume does not reset attempt")
        }
        if(action==A.Action.REPEAT_LAST&&a.poseSource==PoseSource.REGULAR){
            val actual=after.observedFragments.drop(old.observedFragments.size).filter{it.id==a.id&&it.kind==PhaseKind.POSE&&it.observed}.sumOf{it.durationSeconds}
            ck(actual==performed,"abandoned actual work $actual/$performed")
            val newAttempt=after.activePhases.single{it.id==a.id}
            ck(newAttempt.poseSource==PoseSource.REGULAR&&newAttempt.durationSeconds>=60,"full new attempt")
            val risk=choice.point.reentryRisk?:error("missing Repeat B risk evidence")
            // Independent actual-work accumulation, not planned/virtual history.
            var work=0L
            fun accumulation(kind:C.Kind?,seconds:Long){when(kind){
                C.Kind.POSE->work+=seconds
                C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK->if(seconds>=300)work=0
                else->Unit
            }}
            for(f in after.observedFragments.filter{it.observed})accumulation(f.kind?.let{C.Kind.valueOf(it.name)},f.durationSeconds.toLong())
            ck(work==risk.observedSinceRest,"actual accumulated work")
            val future=after.activePhases.dropWhile{it.id!=t.id}
            for(v in future.takeWhile{it.id!=a.id})accumulation(C.Kind.valueOf(v.kind.name),v.durationSeconds.toLong())
            ck(work==risk.beforeReentry,"risk before reentry")
            work+=newAttempt.durationSeconds
            ck(work==risk.afterReentry&&maxOf(0L,work-1500)==risk.excess,"risk after full reentry")
            ck(choice.required.reentry==(risk.excess>0),"scoped reentry approval requirement")
            if(risk.excess>0)riskyReentry++
            if(newAttempt.durationSeconds!=a.durationSeconds)changedReentry++
            reentry++
        }
        if(a.poseSource==PoseSource.OPENING)opening++
        ck(timer.researchScopeSnapshot()==T.nextScope(choice),"exact consent scope")
        ck(timer.researchConfirmRouted(cap,receipt).route!=NativeActionRouting.Route.COMMITTED,"duplicate rejected")
        val cp=timer.researchSaveCheckpoint().checkpoint!!
        val decoded=S.decode(session,S.encode(session,cp)).checkpoint?:error("decode")
        val fresh=MonotonicSessionTimer(session){now};fresh.researchEnableIdentityTracking()
        ck(fresh.researchRestoreCheckpoint(decoded,0)=="READY","recover")
        ck(fresh.researchIdentitySnapshot().ledger==next&&fresh.recoverySnapshot()==after&&fresh.researchScopeSnapshot()==cp.scope,"recovered exact snapshot/ledger/scope")
        counts[action]=(counts[action]?:0)+1
        println("tracked passed action=$action session=${r.id} current=${a.kind}/${a.poseSource} target=${t.kind}")
    }
    for(start in CycleStart.entries)for(prep in listOf(0,5,10))for(l in listOf<Int?>(null,60,120,180)){
        val s=fixture(start,prep,l);val p=s.phases
        val regular=p.indices.filter{p[it].poseSource==PoseSource.REGULAR}
        val restart=regular.first()
        run(s,A.Action.RESTART,restart,restart)
        val repeat=regular.first{it>0&&p[it-1].kind==PhaseKind.SHORT_BREAK}
        run(s,A.Action.REPEAT_LAST,repeat,repeat-1)
        val final=regular.last()
        run(s,A.Action.RESUME,final,final)
        // Replaying opening preparation or previous full opening pose is not
        // the regular Repeat-B case, but preserves both legal native targets.
        val openingSecond=p.indices.filter{p[it].poseSource==PoseSource.OPENING}[1]
        run(s,A.Action.REPEAT_LAST,openingSecond,openingSecond-1)
        if(prep>0)run(s,A.Action.REPEAT_LAST,openingSecond,openingSecond-2)
    }
    // Preserve and verify the exact fixture that failed the positive Resume
    // test: if the remaining physical budget would require <60s total final
    // work, no lawful active-final suffix can fit. No mutation on preview.
    run {
        val s=fixture(CycleStart.POSE_FIRST,0,60,minFinal=60)
        val p=s.phases;val current=p.indexOfLast{it.poseSource==PoseSource.REGULAR};val final=p[current]
        val start=100_000L;var now=start
        val timer=MonotonicSessionTimer(s){now};timer.researchEnableIdentityTracking();timer.start()
        for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
        now=start+(final.startSeconds+11)*1000L;timer.update();timer.pause();now+=17_000
        val old=timer.recoverySnapshot();val ledger=timer.researchIdentitySnapshot().ledger!!
        val req=T.Request(A.Action.RESUME,final.id,U.Mode.EVEN,U.Risk.ANY,budget=800_000)
        val cap=timer.researchCapture(req).captured!!
        val boundary=A.prepare(cap.frame.capture,req.action,req.targetId).boundary!!
        ck(boundary.totalSeconds-final.startSeconds-s.rules.summarySeconds<60L,"original final fixture arithmetic duration=${final.durationSeconds}")
        val preview=T.preview(cap.frame,req,review)
        ck(preview.status=="NO_WITNESS_IN_DOMAIN"&&preview.choices.isEmpty(),"minimum active final work")
        ck(timer.recoverySnapshot()==old&&timer.researchIdentitySnapshot().ledger==ledger,"failed positive fixture atomic")
        println("negative_resume_fixture_final_seconds=${final.durationSeconds} corrected_final_seconds=${boundary.totalSeconds-final.startSeconds-s.rules.summarySeconds}")
    }
    // Explicit cumulative >25m case with short (nonqualifying) rests. Choose a
    // plan with a changed full new attempt and a real reentry approval.
    for(start in CycleStart.entries){
        val s=fixture(start,10,null,true);val p=s.phases
        val current=p.indices.filter{p[it].poseSource==PoseSource.REGULAR}[1]
        run(s,A.Action.REPEAT_LAST,current,current-1,true)
    }
    // One real owner sequence across four opening targets, with a restore
    // between actions. Test selection of min/max available counts is intentional,
    // not a product ranking. The final regrowth cannot reuse retired IDs.
    var growthActions=0;var retiredIds=0
    for(start in CycleStart.entries){
        val s=fixture(start,10,null);var now=100_000L
        var timer=MonotonicSessionTimer(s){now};timer.researchEnableIdentityTracking();timer.start()
        repeat(4){step->
            now+=1000;timer.update()
            val old=timer.recoverySnapshot();val prior=timer.researchIdentitySnapshot().ledger!!
            val current=old.lastPhaseIndex!!;val target=old.activePhases[current+1]
            val req=T.Request(A.Action.NEXT,target.id,U.Mode.EVEN,U.Risk.ANY,budget=800_000)
            val cap=timer.researchCapture(req).captured?:error("grow capture")
            val preview=T.preview(cap.frame,req,review)
            val oldCount=old.activePhases.count{it.poseSource==PoseSource.REGULAR}
            val options=preview.choices.filter{q->q.point.topologyEvidence?.complete==true&&
                (if(step%2==0)q.point.phases.count{it.poseSource==PoseSource.REGULAR}<oldCount
                 else q.point.phases.count{it.poseSource==PoseSource.REGULAR}>oldCount)}
            val chosen=(if(step%2==0)options.minByOrNull{it.point.phases.count{v->v.poseSource==PoseSource.REGULAR}}
                else options.maxByOrNull{it.point.phases.count{v->v.poseSource==PoseSource.REGULAR}})
                ?:error("grow/shrink option $start/$step $oldCount ${preview.status}")
            val result=timer.researchConfirmRouted(cap,T.Receipt(chosen,true,chosen.required))
            ck(result.route==NativeActionRouting.Route.COMMITTED,"grow/shrink commit ${result.reason}")
            val nowPlan=timer.recoverySnapshot();val next=timer.researchIdentitySnapshot().ledger!!
            val removed=prior.active.keys-next.active.keys;val added=next.active.keys-prior.active.keys
            ck(added.none{it in prior.issued},"actual growth no reused issued IDs")
            ck(removed.all{it in next.issued&&it !in next.active},"actual retirement")
            ck(NativeIdentityCheckpoint31.extends(prior,next),"identity monotonic")
            ck(nowPlan.physicalDeadlineMs==old.physicalDeadlineMs&&nowPlan.observedFragments.take(old.observedFragments.size)==old.observedFragments,"growth history/deadline")
            ck(nowPlan.activePhases==chosen.point.phases,"growth exact proposal")
            retiredIds+=removed.size;growthActions++
            val cp=timer.researchSaveCheckpoint().checkpoint!!
            val decoded=S.decode(s,S.encode(s,cp)).checkpoint!!
            val fresh=MonotonicSessionTimer(s){now};fresh.researchEnableIdentityTracking()
            ck(fresh.researchRestoreCheckpoint(decoded,0)=="READY"&&fresh.researchIdentitySnapshot().ledger==next,"growth restore")
            timer=fresh
        }
    }
    ck(growthActions==8&&retiredIds>0,"actual growth/shrink/regrowth")
    println("tracked_grow_shrink_actions=$growthActions retired_ids=$retiredIds")
    ck(riskyReentry>=2&&changedReentry>=2,"dedicated 25/5 Repeat B coverage")
    println("tracked_actions=$counts opening_repeat=$opening regular_reentry=$reentry changed_reentry=$changedReentry risky_reentry=$riskyReentry assertions=$checks")
}
