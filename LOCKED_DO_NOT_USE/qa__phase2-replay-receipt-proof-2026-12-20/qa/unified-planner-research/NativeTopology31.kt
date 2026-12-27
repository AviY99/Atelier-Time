package atelier.research.nativebridge

import com.ateliertime.domain.*

/** Stage 31a: pure structural audit and metadata projection, NOT action eligibility,
 * a complete feasible-set search, a runtime rejection policy or production dispatch.
 * The projection covers the alternating, replacement-preserving family used by Stage30.
 * No allocation, ranking, timing, safety, consent, history or ID-generation changes. */
object NativeTopology31 {
    enum class Action { NEXT, RESTART, REPEAT_LAST, RESUME }
    enum class Origin { RETAINED, GENERATED, REMOVED }
    data class Identity(val id:String,val kind:PhaseKind,val origin:Origin,
        val oldPoseNumber:Int?,val newPoseNumber:Int?,val oldSlot:Int?,val newSlot:Int?)
    data class Audit(val issues:List<String>,val openingPhases:Int,val sharedOpeningSlot:Boolean,
        val regularPoses:Int,val regularSlots:Int) { val matches get()=issues.isEmpty() }
    data class Projection(val issues:List<String>,val phases:List<SchedulePhase>?,val identities:List<Identity>) {
        val complete get()=issues.isEmpty()&&phases!=null
    }
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun slot(p:SchedulePhase)=p.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&p.openingGroupId==null
    private fun fixedOpening(p:SchedulePhase)=p.openingGroupId!=null||p.poseSource==PoseSource.OPENING||p.kind==PhaseKind.PREPARATION
    private fun rest(p:SchedulePhase)=p.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)
    private fun numbers(p:List<SchedulePhase>):List<SchedulePhase> {
        var pose=0;var ordinal=0
        return p.map{v->v.copy(poseNumber=if(v.kind==PhaseKind.POSE)++pose else null,
            breakOrdinal=if(slot(v))++ordinal else null)}
    }
    /** Independently walk configured opening blocks and the native regular sequence.
     * An opening-only legacy plan is recognized. Shared BREAK_FIRST rest is one
     * replaceable ordinal, not an extra group rest. A different final group rest
     * substitutes for the leading regular rest in BREAK_FIRST. */
    fun audit(r:SessionRules,p:List<SchedulePhase>,totalSeconds:Int=r.totalSeconds,mergedReplacementSlots:Set<Int> = emptySet()):Audit {
        val issues=mutableListOf<String>()
        fun check(ok:Boolean,code:String){if(!ok)issues+=code}
        check(p.isNotEmpty()&&p.first().startSeconds==0&&p.last().endSeconds==totalSeconds,"TIMELINE_COVERAGE")
        check(p.map{it.id}.distinct().size==p.size,"DUPLICATE_ID")
        check(p.all{it.durationSeconds>0&&(! (it.kind==PhaseKind.POSE)||it.durationSeconds>=60)},"DURATION")
        check(p.zipWithNext().all{(a,b)->a.endSeconds==b.startSeconds},"CONTIGUITY")
        check(numbers(p)==p,"NUMBERING")
        check(p.all{(it.kind==PhaseKind.POSE)==(it.poseSource!=null)},"POSE_SOURCE")
        val summary=p.filter{it.kind==PhaseKind.SUMMARY}
        check(if(r.summarySeconds==0)summary.isEmpty() else summary.size==1&&summary.single()==p.lastOrNull()&&summary.single().durationSeconds==r.summarySeconds,"SUMMARY")
        val body=p.filter{it.kind!=PhaseKind.SUMMARY}
        var i=0
        fun take(kind:PhaseKind,duration:Int,group:String,source:PoseSource?=null){
            val v=body.getOrNull(i++)
            check(v!=null&&v.kind==kind&&v.durationSeconds==duration&&v.openingGroupId==group&&v.poseSource==source,"OPENING_BLOCK_${i}")
        }
        val lastRest=r.openingGroups.lastOrNull()?.breakAfterSeconds
        val shared=lastRest!=null&&r.cycleStart==CycleStart.BREAK_FIRST&&lastRest==r.shortBreakSeconds
        for((gIndex,g) in r.openingGroups.withIndex()){
            for(j in 0 until g.count){
                take(PhaseKind.POSE,g.poseSeconds,g.id,PoseSource.OPENING)
                if(j+1<g.count&&r.preparationSeconds>0)take(PhaseKind.PREPARATION,r.preparationSeconds,g.id)
            }
            val d=g.breakAfterSeconds
            if(d!=null&&d>0&&!(gIndex==r.openingGroups.lastIndex&&shared))take(PhaseKind.SHORT_BREAK,d,g.id)
        }
        val opening=i
        val suffix=body.drop(i)
        if(suffix.isEmpty())check(lastRest==null&&r.specialBreakCount==0,"OPENING_ONLY_SCOPE")
        else {
            var expectRest=r.cycleStart==CycleStart.BREAK_FIRST&&(lastRest==null||shared)
            for(v in suffix){
                if(expectRest){
                    check(slot(v),"REGULAR_SLOT_${v.id}")
                    if(v.kind==PhaseKind.SHORT_BREAK)check(v.durationSeconds==r.shortBreakSeconds,"ORDINARY_LENGTH_${v.id}")
                    if(v.kind==PhaseKind.SPECIAL_BREAK)check(v.durationSeconds==r.specialBreakSeconds,"SPECIAL_LENGTH_${v.id}")
                }else check(regular(v)&&v.openingGroupId==null,"REGULAR_POSE_${v.id}")
                expectRest=!expectRest
            }
            check(regular(suffix.last()),"TERMINAL_REST")
        }
        val specials=suffix.filter{it.kind==PhaseKind.SPECIAL_BREAK}
        check(mergedReplacementSlots.isEmpty()||r.specialBreakSeconds<=r.shortBreakSeconds,"GENUINE_REPLACEMENT_REMOVED")
        check(specials.size+mergedReplacementSlots.size==r.specialBreakCount,"REPLACEMENT_COUNT_FAMILY")
        if(!r.placement.automatic)check(specials.mapNotNull{it.breakOrdinal}==r.placement.breakOrdinals.filter{it !in mergedReplacementSlots}.sorted(),"MANUAL_SLOT")
        return Audit(issues.toList(),opening,shared,suffix.count(::regular),suffix.count(::slot))
    }
    /** Caller supplies actual native selected target and cursor; no eligibility decision here.
     * Full prefix equality, exact replay, Next target metadata/start, Repeat-B reentry,
     * active-final Resume bounds, fixed openings/summary and ordered replacement IDs.
     * Existing protected metadata is never repaired retroactively. */
    fun project(r:SessionRules,before:List<SchedulePhase>,proposal:List<SchedulePhase>,action:Action,
        currentId:String,targetId:String,cursorMs:Long,totalSeconds:Int,ledger:NativeIdentityLedger31.Ledger?=null):Projection {
        val issues=mutableListOf<String>()
        fun check(ok:Boolean,code:String){if(!ok)issues+=code}
        val current=before.indexOfFirst{it.id==currentId};val target=before.indexOfFirst{it.id==targetId}
        if(current<0||target<0||before.map{it.id}.distinct().size!=before.size||proposal.map{it.id}.distinct().size!=proposal.size)
            return Projection(listOf("CAPTURE_IDENTITY_REVIEW"),null,emptyList())
        val old=before.associateBy{it.id};val raw=proposal.associateBy{it.id}
        val active=before[current];val selected=before[target]
        check(cursorMs>=active.startSeconds*1000L&&cursorMs<active.endSeconds*1000L,"CURSOR_REVIEW")
        val activeFinal=action==Action.RESUME&&regular(active)&&current==before.indexOfLast(::regular)
        val freshReentry=action==Action.REPEAT_LAST&&regular(active)
        val locked=if(activeFinal||freshReentry)current-1 else current
        check(proposal.take(locked+1)==before.take(locked+1),"PROTECTED_PREFIX")
        check(proposal.filter(::fixedOpening)==before.filter(::fixedOpening),"FIXED_OPENING")
        val oldSummary=before.filter{it.kind==PhaseKind.SUMMARY};val newSummary=proposal.filter{it.kind==PhaseKind.SUMMARY}
        check(oldSummary.map{it.copy(startSeconds=0,endSeconds=it.durationSeconds)}==newSummary.map{it.copy(startSeconds=0,endSeconds=it.durationSeconds)},"FIXED_SUMMARY")
        val oldSpecial=before.filter{it.kind==PhaseKind.SPECIAL_BREAK};val newSpecial=proposal.filter{it.kind==PhaseKind.SPECIAL_BREAK}
        val missing=oldSpecial.filter{v->newSpecial.none{it.id==v.id}}
        val collapse=NativeFinalMerge31.eligible(r,before,locked,targetId,if(freshReentry)currentId else null)
        val merged=collapse?.takeIf{missing.map{v->v.id}==listOf(it.restId)&&it.restKind==PhaseKind.SPECIAL_BREAK&&
            NativeFinalMerge31.legal(r,it,proposal)}
        check(oldSpecial.filter{it.id!=merged?.restId}.map{it.id to it.durationSeconds}==newSpecial.map{it.id to it.durationSeconds},"REPLACEMENT_IDENTITY_FAMILY")
        for(v in proposal){val prior=old[v.id]?:continue;check(v.kind==prior.kind&&v.poseSource==prior.poseSource&&v.openingGroupId==prior.openingGroupId,"REUSED_ID_KIND_${v.id}")}
        val t=raw[targetId]
        check(t!=null&&t.kind==selected.kind&&t.startSeconds==selected.startSeconds,"TARGET_ID_KIND_START")
        if(action==Action.RESTART||action==Action.REPEAT_LAST)check(t==selected,"FULL_REPLAY")
        if(freshReentry)check(raw[currentId]?.let(::regular)==true,"REENTRY_IDENTITY")
        if(activeFinal){val a=raw[currentId];check(a!=null&&a.startSeconds==active.startSeconds&&a.durationSeconds<=active.durationSeconds&&a.endSeconds*1000L>cursorMs,"ACTIVE_FINAL_SUFFIX")}
        val normalized=numbers(proposal)
        // Only future metadata can be projected. If old metadata is incomplete or
        // noncanonical, surface research review rather than rewrite observed phases.
        check(normalized.take(locked+1)==before.take(locked+1),"PROTECTED_NUMBERING_REVIEW")
        val nt=normalized.singleOrNull{it.id==targetId}
        check(nt!=null&&nt.poseNumber==selected.poseNumber&&nt.breakOrdinal==selected.breakOrdinal,"TARGET_NUMBERING_REVIEW")
        if(freshReentry||activeFinal){val a=normalized.singleOrNull{it.id==currentId};check(a!=null&&a.poseNumber==active.poseNumber,"CURRENT_NUMBERING_REVIEW")}
        val oldCanonical=numbers(before).associateBy{it.id}
        for(v in normalized.filter{it.kind==PhaseKind.SPECIAL_BREAK}){
            val prior=oldCanonical[v.id]?:continue
            val entered=before.indexOfFirst{it.id==v.id}<=maxOf(current,target)
            if(entered||!r.placement.automatic||action==Action.RESUME||prior.durationSeconds<=r.shortBreakSeconds)
                check(v.breakOrdinal==prior.breakOrdinal,"FIXED_SPECIAL_SLOT_${v.id}")
        }
        val priorMerges=ledger?.collapses?.values.orEmpty().filter{it.restKind==PhaseKind.SPECIAL_BREAK}
        val slots=(priorMerges+listOfNotNull(merged)).mapNotNull{it.oldSlot}.toSet()
        issues+=audit(r,normalized,totalSeconds,slots).issues
        val fresh=normalized.associateBy{it.id}
        val identities=(before.map{it.id}+normalized.map{it.id}).distinct().map{id->
            val a=old[id];val b=fresh[id]
            Identity(id,(a?:b!!).kind,when{a==null->Origin.GENERATED;b==null->Origin.REMOVED;else->Origin.RETAINED},a?.poseNumber,b?.poseNumber,a?.breakOrdinal,b?.breakOrdinal)
        }
        return Projection(issues.distinct(),if(issues.isEmpty())normalized else null,identities)
    }
}

