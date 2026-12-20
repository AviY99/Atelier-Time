package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.unified.AlternatingDomain as D
import atelier.research.unified.UnifiedSearch as U
import atelier.research.consent.ScopedConsent as C

/** Exact representation of the existing terminal-pair merge privilege.
 * Not a general nominal cap or a new eligibility rule. */
object NativeFinalMerge31 {
    data class Collapse(val restId:String,val removedPoseId:String,val survivorId:String,
        val restKind:PhaseKind,val restSeconds:Int,val oldSlot:Int?)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun rest(p:SchedulePhase)=p.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&p.openingGroupId==null
    fun pair(before:List<SchedulePhase>):Collapse? {
        val end=before.indexOfLast(::regular)
        if(end<2||before.drop(end+1).any{it.kind!=PhaseKind.SUMMARY})return null
        val a=before[end-2];val b=before[end-1];val c=before[end]
        if(!regular(a)||!rest(b)||!regular(c))return null
        return Collapse(b.id,c.id,a.id,b.kind,b.durationSeconds,b.breakOrdinal)
    }
    /** Structural lineage, not itself a proof of the applicable duration or action rule. */
    fun retiredPair(before:List<SchedulePhase>,after:List<SchedulePhase>):Collapse? {
        val c=pair(before)?:return null
        if(after.any{it.id==c.restId||it.id==c.removedPoseId})return null
        return c.takeIf{after.lastOrNull(::regular)?.id==it.survivorId}
    }
    fun eligible(r:SessionRules,before:List<SchedulePhase>,lockedThrough:Int,targetId:String,protectedReentryId:String?):Collapse? {
        val c=pair(before)?:return null
        val survivor=before.indexOfFirst{it.id==c.survivorId}
        if(survivor<=lockedThrough||c.restSeconds>r.shortBreakSeconds&&c.restKind==PhaseKind.SPECIAL_BREAK)return null
        if(targetId==c.restId||targetId==c.removedPoseId||protectedReentryId==c.removedPoseId)return null
        return c
    }
    /** Joint family for a single lawful terminal replacement collapse plus
     * any budget-feasible redesign of ordinary cycles before its survivor.
     * [request.workId] must produce fresh reserved-generation IDs; all retained
     * IDs are installed before scoring. No additional replacement is removed.
     * The survivor remains the final regular, not a newly issued session. */
    fun alternatives(request:D.Request,c:Collapse,originalWork:List<SchedulePhase>,
        nominal:Int,requiredFirstId:String?):D.Domain {
        require(originalWork.takeLast(2).map{it.id}==listOf(c.survivorId,c.removedPoseId))
        require(c.restKind==PhaseKind.SPECIAL_BREAK&&c.restSeconds<=request.ordinary&&nominal>=60)
        require(request.specials.count{it.id==c.restId}==1)
        val earlier=originalWork.dropLast(2)
        // The identity of the first survivor is a function of count alone.
        // Existing target/reentry preservation already rejects every other
        // count after layout generation. Validate it before generation.
        val countCheck=if((request.directSingleton||java.lang.Boolean.getBoolean("atelier.research.terminalArithmetic35"))&&
            requiredFirstId!=null&&request.fixedWork.isEmpty()&&request.fixedRest.isEmpty()){
            {n:Int,w:Long->
                val first=if(n==1)c.survivorId else earlier.firstOrNull()?.id?:request.workId(1)
                first==requiredFirstId&&(request.exactCountFeasible?.invoke(n,w)!=false)
            }
        }else request.exactCountFeasible
        val raw=D.generate(request.copy(specials=request.specials.filter{it.id!=c.restId},exactCount=null,exactCountFeasible=countCheck))
        if(raw.status!="COMPLETE")return raw
        val result=mutableListOf<U.Topology>()
        for(t in raw.topologies){
            val positions=t.phases.indices.filter{t.phases[it].modeAdjustable&&t.phases[it].source==C.Source.REGULAR}
            if(positions.isEmpty())continue
            val ids=positions.indices.map{i->
                if(i==positions.lastIndex)c.survivorId else earlier.getOrNull(i)?.id?:request.workId(i+1)
            }
            if(requiredFirstId!=null&&ids.first()!=requiredFirstId)continue
            val byPosition=positions.zip(ids).toMap()
            val phases=t.phases.mapIndexed{i,v->
                val id=byPosition[i]?:return@mapIndexed v
                v.copy(id=id,hi=if(id==c.survivorId)minOf(v.hi,nominal.toLong())else v.hi)
            }
            check(phases.map{it.id}.distinct().size==phases.size)
            result+=t.copy(key="merge:"+t.key,phases=phases)
        }
        return D.Domain("COMPLETE",result,raw.steps)
    }
    fun legal(r:SessionRules,c:Collapse,after:List<SchedulePhase>):Boolean {
        val a=after.lastOrNull(::regular)?:return false
        return a.id==c.survivorId&&a.durationSeconds in 60..r.poseSeconds&&
            !(c.restKind==PhaseKind.SPECIAL_BREAK&&c.restSeconds>r.shortBreakSeconds)&&
            after.none{it.id==c.restId||it.id==c.removedPoseId}
    }
}
