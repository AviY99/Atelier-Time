package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U

private fun fixture(start:CycleStart,l:Int):ApprovedSession {
        val engine=ScheduleEngine()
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


/** Frozen native domain/projector fixture comparison, not a device replay. */
fun main(){
    System.setProperty("atelier.research.exactProfileCounts","true")
    System.setProperty("atelier.research.countArithmetic35","true")
    System.setProperty("atelier.research.fixedSlots35","true")
    System.setProperty("atelier.research.fixedProfileArithmetic35","true")
    System.setProperty("atelier.research.directProfiles","true")
    System.setProperty("atelier.research.fixedFlow","true")
    var cases=0;var points=0;var merged=0;var affected=0
    for(start in CycleStart.entries)for(l in listOf(60,120,180)){
        val session=fixture(start,l);val r=session.rules;val p=session.phases
        val pair=NativeFinalMerge31.pair(p)!!
        val first=p.indexOfFirst{it.id==pair.survivorId};val current=p[first-1];val target=p[first]
        val seed=NativeIdentityLedger31.start(p).ledger!!
        val originalStart=100_000L;val cursor=current.startSeconds*1000L+1000L
        for(seconds in listOf(59,60,90,120,179,180,181,240,300)){
            val desired=target.startSeconds+seconds+r.summarySeconds
            val now=originalStart+(target.startSeconds+r.totalSeconds-desired)*1000L
            if(now<originalStart+cursor||now>=originalStart+r.totalSeconds*1000L)continue
            val c=A.Capture.of(r,p,emptyList(),A.Clock(now,originalStart,originalStart+r.totalSeconds*1000L,cursor,0),A.State.PAUSED,null,0,identityLedger=seed)
            val b=A.prepare(c,A.Action.NEXT,target.id).boundary?:error("boundary")
            for(mode in U.Mode.entries){
                fun run(on:Boolean):NativeSpecialOptimization.Result{
                    System.setProperty("atelier.research.terminalArithmetic35",on.toString())
                    return NativeSpecialOptimization.solve(b,mode,U.Risk.ANY,budget=500_000,num=2,den=3,topologyWinners=true,profileWinners=true)
                }
                val old=run(false);val fresh=run(true)
                check(old.status=="COMPLETE"&&fresh.status=="COMPLETE"){"status ${old.status}/${fresh.status}"}
                check(old.points==fresh.points){"native terminal exact semantic point mismatch $start $l $seconds $mode"}
                cases++;points+=fresh.points.size;merged+=fresh.points.count{v->v.phases.none{it.id==pair.restId}}
                if(old!=fresh)affected++
            }
        }
    }
    check(merged>0)
    println("NATIVE_TERMINAL_COUNT_EQUIVALENT cases=$cases points=$points merged_witnesses=$merged changed_diagnostics=$affected")
}
