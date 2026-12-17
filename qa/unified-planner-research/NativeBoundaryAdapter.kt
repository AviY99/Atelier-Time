package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.consent.ScopedFeasibility as F
import java.util.Collections

/** Research adapter. Native caller must first establish action eligibility.
 * Fixed-layout witness only: never a product rejection or a final ranked plan. */
object NativeBoundaryAdapter {
    enum class Action { NEXT, RESTART, REPEAT_LAST, RESUME }
    enum class State { RUNNING, PAUSED, STOPPED }
    enum class Status { READY, OUTSIDE_ADAPTER, DEADLINE_REACHED, NO_WITNESS_IN_FIXED_LAYOUT, IDENTITY_LEDGER_MISMATCH }
    private fun <T> freeze(v:List<T>):List<T> = Collections.unmodifiableList(ArrayList(v))
    data class Clock(val nowMs:Long,val originalStartMs:Long,val physicalDeadlineMs:Long,
        val cursorMs:Long,val initialCorrectionSeconds:Int)
    class Capture private constructor(val rules:SessionRules,val phases:List<SchedulePhase>,
        val observed:List<C.Fragment>,val clock:Clock,val state:State,val repeatLock:String?,val revision:Long,val historicalGaps:Boolean,val identityLedger:NativeIdentityLedger31.Ledger?) {
        // Old archive inputs include planned future; native snapshot inputs do not.
        val history:List<C.Fragment> get()=if(historicalGaps)observed else observed.takeWhile{it.observed}
        companion object {
            fun of(rules:SessionRules,phases:List<SchedulePhase>,observed:List<C.Fragment>,clock:Clock,
                   state:State,repeatLock:String?,revision:Long,historicalGaps:Boolean=false,identityLedger:NativeIdentityLedger31.Ledger?=null)=Capture(
                rules.copy(openingGroups=freeze(rules.openingGroups),placement=rules.placement.copy(breakOrdinals=freeze(rules.placement.breakOrdinals))),
                freeze(phases),freeze(observed),clock,state,repeatLock,revision,historicalGaps,identityLedger)
        }
        fun same(other:Capture)=rules==other.rules&&phases==other.phases&&observed==other.observed&&
            clock==other.clock&&state==other.state&&repeatLock==other.repeatLock&&revision==other.revision&&historicalGaps==other.historicalGaps&&identityLedger==other.identityLedger
    }
    data class Boundary(val capture:Capture,val action:Action,val targetId:String,val targetCursorMs:Long,
        val correctionMs:Long,val correctedSeconds:Long,val totalSeconds:Long,val physicalRemainingMs:Long,
        val residualMs:Long,val bounds:List<F.Bound>,val replayExcess:Long)
    data class Prepared(val status:Status,val boundary:Boundary?=null)
    data class Preview(val status:Status,val phases:List<SchedulePhase> = emptyList(),val report:C.Report?=null)
    private fun ms(seconds:Int)=seconds.toLong()*1000L
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun kind(k:PhaseKind)=C.Kind.valueOf(k.name)
    fun consentPhases(r:SessionRules,phases:List<SchedulePhase>)=phases.map{p->C.Phase(p.id,kind(p.kind),p.durationSeconds.toLong(),
        when(p.poseSource){PoseSource.OPENING->C.Source.OPENING;PoseSource.REGULAR->C.Source.REGULAR;null->C.Source.NONE},
        p.kind==PhaseKind.SPECIAL_BREAK&&r.specialBreakSeconds>r.shortBreakSeconds)}
    /** The native action, not the adapter, chooses the eligible target and handles cues/locks. */
    fun prepare(s:Capture,action:Action,eligibleTargetId:String):Prepared {
        val out=Prepared(Status.OUTSIDE_ADAPTER)
        val c=s.clock;val p=s.phases;val r=s.rules
        if(!NativeIdentityPlan31.matches(s.identityLedger,p))return Prepared(Status.IDENTITY_LEDGER_MISMATCH)
        if(c.nowMs>=c.physicalDeadlineMs)return Prepared(Status.DEADLINE_REACHED)
        if(c.nowMs<c.originalStartMs||c.cursorMs<0||p.isEmpty()||p.first().startSeconds!=0||
            p.map{it.id}.distinct().size!=p.size||p.any{it.durationSeconds<=0||it.kind==PhaseKind.POSE&&it.durationSeconds<60}||
            p.zipWithNext().any{(a,b)->a.endSeconds!=b.startSeconds}||
            p.filter{it.kind==PhaseKind.SUMMARY}.sumOf{it.durationSeconds.toLong()}!=r.summarySeconds.toLong())return out
        val current=p.indexOfFirst{c.cursorMs>=ms(it.startSeconds)&&c.cursorMs<ms(it.endSeconds)}
        val target=p.indexOfFirst{it.id==eligibleTargetId};val last=p.indexOfLast(::regular)
        if(current<0||target<0)return out
        val t=p[target];val a=p[current]
        val permitted=when(action){
            Action.NEXT->s.state!=State.STOPPED&&target==current+1&&t.kind!=PhaseKind.SUMMARY
            Action.RESTART->s.state!=State.STOPPED&&target==current&&current<last&&a.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)
            Action.REPEAT_LAST->s.state!=State.STOPPED&&target<current&&target<last&&t.kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK,PhaseKind.PREPARATION)
            Action.RESUME->s.state!=State.RUNNING&&target==current
        }
        if(!permitted)return out
        // Native start allows a subsecond physical extension of the integer plan.
        val nominalPhysical=ms(r.totalSeconds)-ms(c.initialCorrectionSeconds)
        val startResidual=Math.subtractExact(Math.subtractExact(c.physicalDeadlineMs,c.originalStartMs),nominalPhysical)
        if(startResidual !in 0..999)return out
        val cursor=if(action==Action.RESUME)c.cursorMs else ms(t.startSeconds)
        val correction=Math.subtractExact(Math.addExact(ms(c.initialCorrectionSeconds),Math.subtractExact(c.nowMs,c.originalStartMs)),cursor)
        val rounded=Math.floorDiv(correction,1000L)+if(Math.floorMod(correction,1000L)==0L)0 else 1
        val total=r.totalSeconds.toLong()-rounded
        if(total !in 1..Int.MAX_VALUE.toLong()||total*1000<=cursor)return out
        val remaining=Math.subtractExact(c.physicalDeadlineMs,c.nowMs)
        val residual=remaining-(total*1000-cursor)
        check(residual==startResidual+rounded*1000-correction&&residual in 0..1998)
        val locked=when(action){Action.NEXT->current;Action.RESTART,Action.REPEAT_LAST,Action.RESUME->current}
        val bounds=p.mapIndexed{i,v->
            val d=v.durationSeconds.toLong()
            when{
                action==Action.RESUME&&i==current&&i==last&&regular(v)->{
                    val min=maxOf(60L,(cursor-ms(v.startSeconds))/1000+1)
                    if(min>d)return out
                    F.Bound(v.id,kind(v.kind),min,d)
                }
                i>locked&&regular(v)->F.Bound(v.id,kind(v.kind),60,maxOf(60L,total))
                else->F.Bound(v.id,kind(v.kind),d)
            }
        }
        val replay=if(action==Action.RESTART||action==Action.REPEAT_LAST)
            NativeHistoryEvidence.replay(s.history,consentPhases(r,listOf(t)).single()) else 0L
        return Prepared(Status.READY,Boundary(s,action,t.id,cursor,correction,rounded,total,remaining,residual,freeze(bounds),replay))
    }
    /** Same native layout and all fixed blocks. Other legal layouts remain unsearched. */
    fun witness(b:Boundary,noIncrease:Boolean,approvedRisk:Map<String,Long> = emptyMap(),
                approvedRelations:Set<C.Relation> = emptySet()):Preview {
        val s=b.capture;val before=consentPhases(s.rules,s.phases)
        val caps=if(noIncrease)C.exposure(before)else b.bounds.filter{it.kind==C.Kind.POSE}.associate{it.id to b.totalSeconds}
        val solution=F.solve(b.totalSeconds,b.bounds,caps)?:return Preview(Status.NO_WITNESS_IN_FIXED_LAYOUT)
        var start=0;val phases=s.phases.zip(solution.durations).map{(p,d)->val end=Math.addExact(start,d.toInt());p.shifted(start,end).also{start=end}}
        check(start.toLong()==b.totalSeconds)
        val target=phases.single{it.id==b.targetId};val old=s.phases.single{it.id==b.targetId}
        check(target.startSeconds==old.startSeconds&&target.kind==old.kind)
        if(b.action==Action.RESTART||b.action==Action.REPEAT_LAST)check(target==old)
        if(b.action==Action.RESUME)check(b.targetCursorMs<ms(target.endSeconds))
        val report=C.compare(before,consentPhases(s.rules,phases),s.rules.poseSeconds.toLong(),approvedRisk,approvedRelations)
        check(report.risk.any{it.state=="NEW_OR_INCREASED"}==PlanRestRisk.increased(s.phases,phases))
        return Preview(Status.READY,freeze(phases),report)
    }
    /** Research stale detector only; caller must recompute and decide material change.
     * No clock freeze, mutation, approval or cue. */
    fun stale(b:Boundary,current:Capture)=!b.capture.same(current)
}
