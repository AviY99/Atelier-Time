package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeCheckpointLifecycle as L
import atelier.research.nativebridge.NativeCheckpointStore as S
import atelier.research.unified.UnifiedSearch as U
import java.nio.file.Files
import java.io.ByteArrayInputStream
import java.io.DataInputStream

/** Exact small terminal-pair oracle plus actual D168 timer owner,
 * tracked research optimizer, durable save/claim/recovery and fresh IDs.
 * Generated fixtures, not historical traces. */
fun main(){
    var assertions=0;var oracleCases=0;var committed=0
    fun ck(ok:Boolean,why:String){assertions++;check(ok){"$why (#$assertions)"}}
    val engine=ScheduleEngine()
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun fixture(start:CycleStart,l:Int):ApprovedSession {
        for(total in 600..1500 step 60)for(slot in 1..8){
            val r=SessionRules("merge-$start-$l","merge",total,60,emptyList(),180,120,l,1,start,SpecialBreakPlacement.manual(listOf(slot)))
            val c=runCatching{
                val p=engine.generate(r)
                if(p.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder())else p
            }.getOrNull()?:continue
            val merge=NativeFinalMerge31.pair(c.phases)?:continue
            if(c.canApprove&&merge.restKind==PhaseKind.SPECIAL_BREAK&&c.phases.indexOfFirst{it.id==merge.survivorId}>0&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)
                return engine.approve(c,true)
        }
        error("no native terminal special fixture $start/$l")
    }
    for(start in CycleStart.entries)for(l in listOf(60,120,180)){
        val session=fixture(start,l);val r=session.rules;val p=session.phases
        val pair=NativeFinalMerge31.pair(p)!!
        val first=p.indexOfFirst{it.id==pair.survivorId};val current=p[first-1];val target=p[first]
        val seed=NativeIdentityLedger31.start(p).ledger!!
        val originalStart=100_000L;val cursor=current.startSeconds*1000L+1000L
        // Independent integer enumeration of the final block: exactly one work
        // phase with 60..P and no intervening rest, versus two (each >=60)
        // with the configured replacement. No ranking across counts asserted.
        for(seconds in listOf(59,60,61,119,120,179,180,181,239,240,241,300)){
            val desired=target.startSeconds+seconds+r.summarySeconds
            val now=originalStart+(target.startSeconds+r.totalSeconds-desired)*1000L
            if(now<originalStart+cursor||now>=originalStart+r.totalSeconds*1000L)continue
            val c=A.Capture.of(r,p,emptyList(),A.Clock(now,originalStart,originalStart+r.totalSeconds*1000L,cursor,0),A.State.PAUSED,null,0,identityLedger=seed)
            val b=A.prepare(c,A.Action.NEXT,target.id).boundary?:error("oracle boundary $seconds")
            val solved=NativeSpecialOptimization.solve(b,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
            ck(solved.status=="COMPLETE","oracle status ${solved.status}")
            val got=solved.points.filter{q->q.phases.none{it.id==pair.restId}}
            val expected=l<=r.shortBreakSeconds&&(60..r.poseSeconds).any{it==seconds}
            ck(got.isNotEmpty()==expected,"merge oracle $start/$l/$seconds")
            for(q in got){
                ck(q.phases.last{it.poseSource==PoseSource.REGULAR}.id==pair.survivorId,"survivor")
                ck(q.phases.last{it.poseSource==PoseSource.REGULAR}.durationSeconds==seconds,"exact oracle duration")
                ck(q.topologyEvidence?.complete==true,"topology ${q.topologyEvidence}")
                ck(q.phases.none{it.id==pair.removedPoseId},"retired pose")
            }
            oracleCases++
        }
        if(l>r.shortBreakSeconds)continue
        var now=originalStart
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
        // Tick every actual boundary, then pause one second into the preceding
        // phase. Move the physical clock while paused to the exact 90s merge.
        for(v in p.take(first-1)){now=originalStart+v.endSeconds*1000L;timer.update()}
        now=originalStart+cursor;timer.update();timer.pause()
        val desired=target.startSeconds+90+r.summarySeconds
        now=originalStart+(target.startSeconds+r.totalSeconds-desired)*1000L
        val req=T.Request(A.Action.NEXT,target.id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
        val cap=timer.researchCapture(req).captured?:error("actual capture")
        val old=timer.recoverySnapshot();val prior=timer.researchIdentitySnapshot().ledger!!
        val preview=T.preview(cap.frame,req,review)
        val choice=preview.choices.singleOrNull{q->q.point.phases.none{it.id==pair.restId}}
            ?:error("actual merge missing ${preview.status} $start/$l")
        ck(choice.point.topologyEvidence?.complete==true,"native projection")
        val result=timer.researchConfirmRouted(cap,T.Receipt(choice,true,choice.required))
        ck(result.route==NativeActionRouting.Route.COMMITTED,"actual commit ${result.reason}")
        val after=timer.recoverySnapshot();val ledger=timer.researchIdentitySnapshot().ledger!!
        ck(after.physicalDeadlineMs==old.physicalDeadlineMs,"deadline")
        ck(after.activePhases==choice.point.phases,"same choice")
        ck(after.observedFragments.take(old.observedFragments.size)==old.observedFragments,"history prefix")
        ck(ledger.collapses[pair.restId]==pair,"durable retirement lineage")
        ck(pair.restId in ledger.issued&&pair.restId !in ledger.active&&pair.removedPoseId !in ledger.active,"no reuse")
        ck(NativeIdentityCheckpoint31.extends(prior,ledger),"ledger extension")
        val cp=timer.researchSaveCheckpoint().checkpoint!!
        val bytes=S.encode(session,cp)
        ck(DataInputStream(ByteArrayInputStream(bytes)).use{it.readInt();it.readInt()}==3,"v3")
        ck(S.decode(session,bytes).checkpoint?.identityLedger==ledger,"codec")
        val dir=Files.createTempDirectory("atelier-merge31");val path=dir.resolve("checkpoint")
        try{
            val begin=L.begin(path,null,session,cp)
            ck(begin.status=="STORED",begin.status)
            val claim=L.claim(path,begin.token!!,session,now,0)
            ck(claim.status=="STORED",claim.status)
            val fresh=MonotonicSessionTimer(session){now};fresh.researchEnableIdentityTracking()
            ck(fresh.researchRestoreCheckpoint(claim.checkpoint!!,0)=="READY","restore")
            ck(fresh.researchIdentitySnapshot().ledger==ledger&&fresh.recoverySnapshot()==after,"exact recovered identity")
            ck(L.retire(path,claim.token!!).status=="STORED","retire")
        }finally{Files.deleteIfExists(path);Files.deleteIfExists(dir.resolve("checkpoint.lock"));Files.deleteIfExists(dir)}
        // Independent lineage regrowth witness only (not an actual timer action).
        val active=after.activePhases
        val body=active.dropLastWhile{it.kind==PhaseKind.SUMMARY}
        val survivor=body.last();val tail=active.drop(body.size)
        val restId=NativeIdentityLedger31.fresh(ledger,pair.restId)
        val poseId=NativeIdentityLedger31.fresh(ledger,pair.removedPoseId)
        val b=SchedulePhase(restId,PhaseKind.SHORT_BREAK,survivor.endSeconds,survivor.endSeconds+r.shortBreakSeconds,breakOrdinal=(body.mapNotNull{it.breakOrdinal}.maxOrNull()?:0)+1)
        val a=SchedulePhase(poseId,PhaseKind.POSE,b.endSeconds,b.endSeconds+60,poseNumber=(survivor.poseNumber?:0)+1,poseSource=PoseSource.REGULAR)
        val grown=body+listOf(b,a)+tail.map{it.shifted(a.endSeconds,a.endSeconds+it.durationSeconds)}
        val next=NativeIdentityLedger31.advance(ledger,active,grown).ledger!!
        ck(next.collapses==ledger.collapses&&restId!=pair.restId&&poseId!=pair.removedPoseId,"regrowth lineage")
        ck(!NativeIdentityLedger31.advance(next,grown,p).ready,"retired IDs cannot reappear")
        committed++
        println("native merge passed start=$start length=$l")
    }
    ck(committed==4,"all actual merge fixtures")
    println("terminal_merge_oracle_cases=$oracleCases native_merges=$committed assertions=$assertions")
}
