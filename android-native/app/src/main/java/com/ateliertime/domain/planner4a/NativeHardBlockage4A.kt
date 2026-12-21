package com.ateliertime.domain.planner4a

import atelier.research.nativebridge.NativeIdentityPlan31
import com.ateliertime.domain.*

/** Existing NativeHardBlockage34 proof with the V4 native frame as input.
 * Constructive NON-feasibility certificates independent of finite search.
 * No product rule is added: H04 fixed Summary, H06 full replay target,
 * H07 genuine Special and fixed openings, H10 no terminal rest-only block,
 * H14 active-final Resume unperformed suffix, Q2 no idle and 60s minimum
 * planned work. A deliberately relaxed lower bound can only prove blockage
 * when even the relaxation exceeds the actual available physical time.
 * A null result is not evidence of feasibility or infeasibility. */
internal object NativeHardBlockage4A {
    data class Charge(val id:String,val millis:Long,val rule:String)
    data class Proof(val reason:String,val availableMs:Long,val minimumMs:Long,
        val charges:List<Charge>,val exactGapSeconds:Long?=null,val nextCycleSeconds:Long?=null) {
        init{
            if(exactGapSeconds==null)require(minimumMs>availableMs)
            else require(nextCycleSeconds!=null&&exactGapSeconds>0&&exactGapSeconds<nextCycleSeconds)
        }
    }
    private fun ms(d:Int)=d.toLong()*1000
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ordinary(p:SchedulePhase)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null
    /** Same eligible actual frame, not a caller-supplied approximate countdown. */
    fun prove(frame:RuntimeActionFrame4A.Frame):Proof? {
        val q=frame.request
        if(q.targetId !in frame.eligible)return null
        val c=frame.input;val p=c.before;val r=c.rules
        if(p.isEmpty()||p.first().startSeconds!=0||p.zipWithNext().any{(a,b)->a.endSeconds!=b.startSeconds}||
            p.map{it.id}.distinct().size!=p.size||p.any{it.durationSeconds<=0||it.kind==PhaseKind.POSE&&it.durationSeconds<60}||
            p.filter{it.kind==PhaseKind.SUMMARY}.sumOf{it.durationSeconds}!=r.summarySeconds||
            r.shortBreakSeconds<=0||c.nowMs<c.originalStartMs||c.nowMs>=c.physicalDeadlineMs||
            !NativeIdentityPlan31.matches(frame.ledger,p))return null
        val current=p.indexOfFirst{c.currentCursorMs>=ms(it.startSeconds)&&c.currentCursorMs<ms(it.endSeconds)}
        val target=p.indexOfFirst{it.id==q.targetId}
        if(current<0||target<0)return null
        val last=p.indexOfLast(::regular)
        val t=p[target]
        val eligible=when(q.action){
            AlternatingRuntimeBoundary4A.Action.NEXT->frame.snapshot.status!=TimerStatus.STOPPED&&target==current+1&&t.kind!=PhaseKind.SUMMARY
            AlternatingRuntimeBoundary4A.Action.RESTART->frame.snapshot.status!=TimerStatus.STOPPED&&target==current&&target<last&&t.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)
            AlternatingRuntimeBoundary4A.Action.REPEAT_LAST->frame.snapshot.status!=TimerStatus.STOPPED&&target<current&&target<last&&t.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK,PhaseKind.PREPARATION)
            AlternatingRuntimeBoundary4A.Action.RESUME->frame.snapshot.status!=TimerStatus.RUNNING&&target==current
        }
        if(!eligible)return null
        val remain=c.physicalDeadlineMs-c.nowMs
        val spent=if(q.action==AlternatingRuntimeBoundary4A.Action.RESUME)c.currentCursorMs-ms(t.startSeconds)else 0L
        val targetMin=when{
            q.action==AlternatingRuntimeBoundary4A.Action.RESUME&&target==last&&regular(t)->maxOf(1L,60_000L-spent)
            q.action==AlternatingRuntimeBoundary4A.Action.RESUME->ms(t.durationSeconds)-spent
            q.action==AlternatingRuntimeBoundary4A.Action.NEXT&&regular(t)->60_000L
            else->ms(t.durationSeconds)
        }
        if(targetMin<=0)return null
        val charges=mutableListOf(Charge(t.id,targetMin,when(q.action){AlternatingRuntimeBoundary4A.Action.RESUME->"REMAINING_PROTECTED_TARGET_OR_H14_MINIMUM";AlternatingRuntimeBoundary4A.Action.NEXT->"NEXT_TARGET_MINIMUM";else->"FULL_REPLAY_TARGET"}))
        val fixedPoseAfter=mutableListOf<Int>()
        // Ignore optional regular and ordinary rest blocks, including the
        // interrupted regular reentry, unless independently protected by
        // opening/preparation or a genuine Special. This relaxes Q2/B.
        for(i in target+1 until p.size){
            val v=p[i]
            val rule=when{
                v.kind==PhaseKind.SUMMARY->"FIXED_SUMMARY"
                v.kind==PhaseKind.SPECIAL_BREAK&&r.specialBreakSeconds>r.shortBreakSeconds->"GENUINE_SPECIAL"
                v.kind==PhaseKind.PREPARATION||v.openingGroupId!=null||v.poseSource==PoseSource.OPENING->"FIXED_OPENING_PREPARATION"
                else->null
            }
            if(rule!=null){charges+=Charge(v.id,ms(v.durationSeconds),rule);if(v.kind==PhaseKind.POSE)fixedPoseAfter+=i}
        }
        // A protected rest cannot be the final work-period block before
        // Summary. If no fixed future pose was already charged, the least
        // possible next work is 60s. Ignore other required rests: still a
        // lower bound over every legal action plan, not just this layout.
        if(t.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&fixedPoseAfter.isEmpty())
            charges+=Charge("required-work-after-target-rest",60_000L,"NO_TERMINAL_REST_ONLY")
        // A protected regular target is followed by alternating rest/work slots.
        // Each still-required genuine Special must be followed by >=60s work.
        // Resume retains the actual Special ordinal, hence all intervening
        // ordinary slots before the last required Special are also necessary.
        val future=p.drop(target+1)
        val homogeneous=future.all{regular(it)||ordinary(it)||it.kind==PhaseKind.SUMMARY||
            it.kind==PhaseKind.SPECIAL_BREAK&&it.durationSeconds==r.specialBreakSeconds&&r.specialBreakSeconds>r.shortBreakSeconds}
        if(homogeneous&&regular(t)&&target==current&&q.action in listOf(AlternatingRuntimeBoundary4A.Action.RESUME,AlternatingRuntimeBoundary4A.Action.RESTART)){
            val specials=future.filter{it.kind==PhaseKind.SPECIAL_BREAK}
            if(specials.isNotEmpty()){
                val requiredOrdinary=if(q.action==AlternatingRuntimeBoundary4A.Action.RESUME)
                    future.takeWhile{it.id!=specials.last().id}.count(::ordinary) else 0
                if(requiredOrdinary>0)charges+=Charge("required-ordinary-before-fixed-special",requiredOrdinary.toLong()*ms(r.shortBreakSeconds),"RESUME_FIXED_SPECIAL_ORDINAL")
                charges+=Charge("required-work-after-required-slots",(specials.size.toLong()+requiredOrdinary)*60_000L,"ALTERNATING_REQUIRED_REST_WORK")
            }
        }
        val minimum=charges.sumOf{it.millis}
        if(minimum>remain)return Proof("FIXED_TIME_MINIMUM_EXCEEDS_PHYSICAL_REMAINING",remain,minimum,charges.toList())
        // Exact integer-second gap certificate. Only homogeneous suffixes
        // after a FULL regular replay are covered. All future work is
        // optional in this relaxation; if there is any, it requires at least
        // one ordinary break and one 60s session. No transfer to Summary,
        // idle, or extension/shortening of the replay target is authorized.
        val protectedResume=q.action==AlternatingRuntimeBoundary4A.Action.RESUME&&target==current&&target<last
        if((q.action !in listOf(AlternatingRuntimeBoundary4A.Action.RESTART,AlternatingRuntimeBoundary4A.Action.REPEAT_LAST)&&!protectedResume)||!regular(t)||
            p.drop(target+1).any{!regular(it)&&!ordinary(it)&&it.kind!=PhaseKind.SUMMARY})return null
        if(p.drop(target+1).any{it.openingGroupId!=null||it.poseSource==PoseSource.OPENING})return null
        val exactLeft=c.correctedTotalSeconds-t.startSeconds.toLong()-t.durationSeconds-r.summarySeconds
        val nextCycle=r.shortBreakSeconds.toLong()+60L
        // 0 is potentially feasible; positive gap less than a complete
        // cycle is impossible independent of number and ending mode.
        if(exactLeft in 1L until nextCycle)
            return Proof(if(protectedResume)"PROTECTED_RESUME_EXACT_RESIDUE_CANNOT_FORM_WORK_REST_CYCLE" else "FULL_REPLAY_EXACT_RESIDUE_CANNOT_FORM_WORK_REST_CYCLE",remain,minimum,charges.toList(),exactLeft,nextCycle)
        return null
    }
}
