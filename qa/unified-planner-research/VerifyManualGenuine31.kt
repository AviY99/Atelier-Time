package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeCheckpointStore as S

/** Actual tracked native timer, manual genuine placement and entered protection. */
fun main(){
    var assertions=0;var commits=0;var eligibilityRejections=0
    fun ck(ok:Boolean,why:String){assertions++;check(ok){"$why (#$assertions)"}}
    val engine=ScheduleEngine()
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun fixture(start:CycleStart):ApprovedSession{
        for(total in 1200..2160 step 60)for(slot in 1..8){
            val r=SessionRules("manual-genuine-$start","manual genuine",total,60,listOf(OpeningPoseGroup("opening",2,60,120)),
                180,120,300,1,start,SpecialBreakPlacement.manual(listOf(slot)),preparationSeconds=10)
            val c=runCatching{
                val initial=engine.generate(r);if(initial.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else initial
            }.getOrNull()?:continue
            val at=c.phases.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}
            if(c.canApprove&&at>0&&c.phases[at-1].poseSource==PoseSource.REGULAR&&
                c.phases.getOrNull(at+1)?.poseSource==PoseSource.REGULAR&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3&&
                c.phases.last{it.poseSource==PoseSource.REGULAR}.durationSeconds>=90)return engine.approve(c,true)
        }
        error("no manual genuine fixture")
    }
    for(start in CycleStart.entries){
        val session=fixture(start);val p=session.phases
        val special=p.single{it.kind==PhaseKind.SPECIAL_BREAK};val idx=p.indexOf(special)
        val first=p.indexOfFirst{it.poseSource==PoseSource.REGULAR}
        val originalStart=100_000L;var now=originalStart
        fun begin(current:Int):MonotonicSessionTimer{
            now=originalStart
            val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
            for(v in p.take(current)){now=originalStart+v.endSeconds*1000L;timer.update()}
            now=originalStart+(p[current].startSeconds+11)*1000L;timer.update()
            return timer
        }
        fun commit(timer:MonotonicSessionTimer,a:A.Action,target:String,protectExact:Boolean):ClassTimerSnapshot{
            val before=timer.recoverySnapshot();val ledger=timer.researchIdentitySnapshot().ledger!!
            val req=T.Request(a,target,U.Mode.EVEN,U.Risk.ANY,budget=800_000)
            val cap=timer.researchCapture(req).captured!!
            ck(target in cap.frame.eligible,"manual action eligible $a")
            val prev=T.preview(cap.frame,req,review)
            val choice=prev.choices.firstOrNull{it.point.topologyEvidence?.complete==true&&!it.historyReviewRequired}
                ?:error("manual genuine no certified choice $start/$a ${prev.status}")
            val out=timer.researchConfirmRouted(cap,T.Receipt(choice,true,choice.required))
            ck(out.route==NativeActionRouting.Route.COMMITTED,"manual native commit ${out.reason}")
            val after=timer.recoverySnapshot();val g=after.activePhases.single{it.id==special.id}
            ck(g.kind==PhaseKind.SPECIAL_BREAK&&g.durationSeconds==special.durationSeconds&&g.breakOrdinal==special.breakOrdinal,"manual genuine fixed slot/id/length")
            if(protectExact)ck(g==before.activePhases.single{it.id==special.id},"entered/target exact start")
            ck(after.physicalDeadlineMs==before.physicalDeadlineMs&&after.observedFragments.take(before.observedFragments.size)==before.observedFragments,"deadline/history")
            ck(after.activePhases==choice.point.phases,"exact validated plan")
            ck(NativeIdentityCheckpoint31.extends(ledger,timer.researchIdentitySnapshot().ledger!!),"persistent identities")
            ck(timer.researchIdentitySnapshot().ledger!!.collapses.values.none{it.restId==special.id},"genuine never merged")
            commits++;return after
        }
        val restarting=begin(first)
        commit(restarting,A.Action.RESTART,p[first].id,false)
        val resuming=begin(first)
        resuming.pause();now+=10_000
        commit(resuming,A.Action.RESUME,p[first].id,false)
        val entering=begin(idx-1)
        val entered=commit(entering,A.Action.NEXT,special.id,true)
        val current=entered.activePhases[entered.lastPhaseIndex!!];ck(current.id==special.id,"entered genuine")
        now+=1000;entering.update()
        val old=entering.recoverySnapshot();val ledger=entering.researchIdentitySnapshot().ledger!!
        for((a,target) in listOf(A.Action.RESTART to special.id,A.Action.REPEAT_LAST to entered.activePhases[entered.lastPhaseIndex!!-1].id)){
            val req=T.Request(a,target,U.Mode.EVEN,U.Risk.ANY)
            val cap=entering.researchCaptureRouted(req)
            ck(cap.reason=="ELIGIBILITY_NOT_ESTABLISHED","entered genuine nonreplay $a ${cap.reason}")
            ck(entering.recoverySnapshot()==old&&entering.researchIdentitySnapshot().ledger==ledger,"ineligible action remains atomic")
            eligibilityRejections++
        }
        entering.pause();now+=10_000
        val resumed=commit(entering,A.Action.RESUME,special.id,true)
        now+=1000;entering.update()
        val target=resumed.activePhases[resumed.lastPhaseIndex!!+1]
        val left=commit(entering,A.Action.NEXT,target.id,true)
        ck(left.observedFragments.any{it.id==special.id&&it.kind==PhaseKind.SPECIAL_BREAK&&it.durationSeconds>0&&it.observed},"actual short fragment of genuine rest preserved")
        val cp=entering.researchSaveCheckpoint().checkpoint!!
        val decoded=S.decode(session,S.encode(session,cp)).checkpoint!!
        val fresh=MonotonicSessionTimer(session){now};fresh.researchEnableIdentityTracking()
        ck(fresh.researchRestoreCheckpoint(decoded,0)=="READY"&&fresh.recoverySnapshot()==left&&fresh.researchIdentitySnapshot().ledger==cp.identityLedger,"exact protected manual recovery")
        println("manual genuine tracked passed start=$start")
    }
    ck(commits==10&&eligibilityRejections==4,"full manual protection fixtures")
    println("manual_genuine_commits=$commits protected_replay_rejections=$eligibilityRejections assertions=$assertions")
}
