package atelier.research.nativebridge

import com.ateliertime.domain.*

/** Application copy of NativeFinalMerge31's pure structural/identity functions.
 * The legacy topology generator is intentionally not included.
 * Exact representation of the existing terminal-pair merge privilege.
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
    fun legal(r:SessionRules,c:Collapse,after:List<SchedulePhase>):Boolean {
        val a=after.lastOrNull(::regular)?:return false
        return a.id==c.survivorId&&a.durationSeconds in 60..r.poseSeconds&&
            !(c.restKind==PhaseKind.SPECIAL_BREAK&&c.restSeconds>r.shortBreakSeconds)&&
            after.none{it.id==c.restId||it.id==c.removedPoseId}
    }
}
