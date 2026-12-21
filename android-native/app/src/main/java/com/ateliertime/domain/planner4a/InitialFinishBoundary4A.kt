package com.ateliertime.domain.planner4a

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import atelier.research.nativebridge.NativeTopology31 as T
import com.ateliertime.domain.*

/**
 * Changed initial Finish, using the existing NativeInitialFinish32 identity
 * mapping BEFORE exact consent/structural evaluation. The native owner must
 * have audited the approved revision's topology and captured the physical
 * start/deadline. This is not a launch, approval or legacy fallback.
 */
internal object InitialFinishBoundary4A {
    data class Input(
        val session: ApprovedSession,
        val nowMs: Long,
        val targetMs: Long,
        val exactReceipt: R.Receipt,
        /** Result of the existing native source topology audit. */
        val sourceTopologyAudited: Boolean,
    )
    sealed interface Capture {
        data class Ready(val boundary: NativeCapturedBoundary4A.Captured, val context: F.Context): Capture
        data class UnchangedApproved(val phases: List<SchedulePhase>): Capture
        data class Review(val reason: String): Capture
    }
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun slot(p:SchedulePhase)=p.openingGroupId==null&&p.kind in
        listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)
    private fun fixed(p:SchedulePhase)=p.openingGroupId!=null||p.poseSource==PoseSource.OPENING||
        p.kind==PhaseKind.PREPARATION

    fun capture(input:Input):Capture{
        val r=input.session.rules
        val before=input.session.phases
        val delta=runCatching{Math.subtractExact(input.targetMs,input.nowMs)}.getOrNull()
            ?:return Capture.Review("FINISH_RANGE")
        if(delta<=0)return Capture.Review("FINISH_NOT_FUTURE")
        val total=delta/1000L
        if(total !in 1L..Int.MAX_VALUE.toLong()||total>2L*r.totalSeconds)
            return Capture.Review("FINISH_RANGE")
        if(before.map{it.id}.distinct().size!=before.size||input.exactReceipt.actual!=null||
            !input.exactReceipt.exactEnding)return Capture.Review("INITIAL_RECEIPT_OR_IDENTITY_REVIEW")
        if(total==r.totalSeconds.toLong()){
            // No changed-Finish reflow on the unchanged approved revision.
            // A nonempty new/unverified receipt is not authorized by this path.
            if(input.exactReceipt.risks.isNotEmpty()||input.exactReceipt.relations.isNotEmpty())
                return Capture.Review("UNCHANGED_APPROVED_RECEIPT_REVIEW")
            return Capture.UnchangedApproved(before.toList())
        }
        val pair=before.indices.filter{regular(before[it])}.takeLast(2)
        if(pair.size!=2||pair[1]!=pair[0]+2||!slot(before[pair[0]+1]))
            return Capture.Review("LEGACY_CHANGED_FINISH_NO_PAIR")
        val auditRules=if(r.specialBreakCount==0)r.copy(placement=SpecialBreakPlacement())else r
        if(!input.sourceTopologyAudited||!T.audit(auditRules,before).matches)
            return Capture.Review("SOURCE_TOPOLOGY_REVIEW")
        val head=before.takeWhile(::fixed)
        val foot=before.takeLastWhile{it.kind==PhaseKind.SUMMARY}
        val oldSlots=before.filter(::slot)
        val oldRegular=before.filter(::regular)
        val leading=before.getOrNull(head.size)?.let(::slot)==true
        val lead=if(leading)1 else 0
        val genuine=r.specialBreakSeconds>r.shortBreakSeconds
        if(r.shortBreakSeconds<=0||r.poseSeconds<60||total<=r.summarySeconds||
            (head+foot).sumOf{it.durationSeconds.toLong()}>total)
            return Capture.Review("FIXED_BUDGET_REVIEW")
        if(oldSlots.any{it.kind==PhaseKind.SPECIAL_BREAK&&
                (!r.placement.automatic||!genuine)&&(it.breakOrdinal?:0)<1})
            return Capture.Review("SOURCE_SPECIAL_ORDINAL_REVIEW")
        val specials=oldSlots.filter{it.kind==PhaseKind.SPECIAL_BREAK}.mapIndexed{i,p->
            M.Special(p.id,p.durationSeconds.toLong(),genuine,i+1,
                if(r.placement.automatic&&genuine)null else setOf(checkNotNull(p.breakOrdinal)-lead))
        }
        val budget=M.Budget(total,(head+foot).sumOf{it.durationSeconds.toLong()},r.poseSeconds.toLong(),
            r.shortBreakSeconds.toLong(),leading,specials)
        val ending=when(input.session.selectedChoice?.mode){
            FinalPoseMode.CUSTOM_SPLIT->{
                val numerator=before[pair[0]].durationSeconds.toLong()
                M.EndingRule(M.Ending.CUSTOM,num=numerator,den=numerator+before[pair[1]].durationSeconds)
            }
            FinalPoseMode.REMAINDER->M.EndingRule(M.Ending.REMAINDER)
            else->M.EndingRule(M.Ending.EVEN)
        }
        val minimum=maxOf(if(ending.mode==M.Ending.CUSTOM)2 else 1,specials.size+1-lead)
        if(budget.N<minimum)return Capture.Review("NO_WITNESS_IN_ALTERNATING_BOUNDARY")
        val oldIds=before.map{it.id}.toSet()
        var tag="initial32-"
        while(oldIds.any{it.startsWith(tag)})tag+="x"
        val earlier=oldRegular.dropLast(2)
        val prefixIds=(1..budget.N).map{i->earlier.getOrNull(i-1)?.id?:"${tag}pose-$i"}
        val endIds=oldRegular.takeLast(2).map{it.id}
        // Here the previous ordinary ID is retained by physical slot, not
        // by ordinary rank. Fresh IDs use the original slot coordinate.
        val slotIds=((1-lead) until budget.N).map{j->
            oldSlots.getOrNull(j-(1-lead))?.takeIf{it.kind==PhaseKind.SHORT_BREAK}?.id
                ?:"${tag}rest-$j"
        }
        val scope=NativeConsent4A.Scope.approved(input.session,PresetCatalog.signature(input.session))
            ?:return Capture.Review("APPROVED_REVISION_SCOPE_REVIEW")
        val scoring=specials.associate{it.id to checkNotNull(it.ordinal)}
        val coordinates=P.Coordinates(1,0,0,total-r.summarySeconds,specials.size,
            P.Context.RUNTIME,ordinals=scoring)
        val c=NativeCapturedBoundary4A.transfer(NativeCapturedBoundary4A.Shape(
            key="native-initial-finish",rules=r,correctedTotalSeconds=total,ending=ending,
            before=before,head=head,foot=foot,leadingRest=leading,specials=specials,
            workIdsByRank=prefixIds,ordinaryIdsByRank=emptyList(),countRange=minimum..budget.N,
            fixedLengths=emptyMap(),fixedOrdinaryIdentities=emptyMap(),
            protectedUtilityIncludedIds=emptySet(),approvedRisk=scope.risk,approvedRelations=scope.relations,
            exactReceipt=input.exactReceipt,coordinates=coordinates,
            workEndIds=endIds,ordinaryIdsBySlot=slotIds))
        val previousSlots=scoring.keys.associateWith{id->
            val at=before.indexOfFirst{it.id==id}
            before.take(at).count(::regular)
        }
        return Capture.Ready(c,F.Context(freshEditor=false,automaticPlacement=r.placement.automatic,
            ordinaryExcludedIds=before.filter{it.openingGroupId!=null}.map{it.id}.toSet(),
            metadataBySlice=mapOf(c.slice.key to before.associate{it.id to (it.openingGroupId?:"")}),
            previousSlots=previousSlots))
    }
}
