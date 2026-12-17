package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U

/** Research-only ordinary suffix domain. Owner-approved fresh Repeat reentry.
 * The fixed planned prefix remains in risk/relationship evaluation, not mode loss.
 * Fixed Special metrics are evaluated on observed work + future time, never old virtual work. */
object NativeTailOptimization {
    data class Placement(val id:String,val ordinal:Int,val netBeforeMs:Long,val netTotalMs:Long,
        val grossCenterTwiceMs:Long,val grossTotalMs:Long)
    data class ReentryRisk(val observedSinceRest:Long,val beforeReentry:Long,val afterReentry:Long,val excess:Long)
    data class Point(val count:Int,val phases:List<SchedulePhase>,val score:U.Score,val report:C.Report,
        val observedWorkSeconds:Long,val futureWorkMs:Long,val replayExcess:Long,val placement:List<Placement>,val reentryRisk:ReentryRisk?)
    data class Result(val status:String,val points:List<Point>,val examined:Int,val nodes:Long)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ordinary(p:SchedulePhase,r:SessionRules)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null&&p.durationSeconds==r.shortBreakSeconds
    /** Projection only, not a new consent predicate. Observations remain immutable.
     * Replay is a full new attempt, so only a completed qualifying future rest resets it. */
    fun reentryRisk(observed:List<C.Fragment>,future:List<SchedulePhase>,reentryId:String):ReentryRisk {
        var work=0L
        fun add(k:C.Kind,d:Long){when(k){
            C.Kind.POSE->work=Math.addExact(work,d)
            C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK->if(d>=300)work=0
            else->Unit
        }}
        for(f in observed.filter{it.observed})add(f.kind,f.seconds)
        val initial=work
        for(p in future){
            val before=work;add(C.Kind.valueOf(p.kind.name),p.durationSeconds.toLong())
            if(p.id==reentryId){require(regular(p));return ReentryRisk(initial,before,work,maxOf(0,work-1500))}
        }
        error("Missing reentry in proposed future")
    }
    fun solve(b:A.Boundary,mode:U.Mode,risk:U.Risk,structure:U.Structure=U.Structure.ANY,
              num:Long=1,den:Long=2,budget:Long=100000,
              approvedRisk:Map<String,Long> = emptyMap(),approvedRelations:Set<C.Relation> = emptySet()):Result {
        require(budget>0)
        val s=b.capture;val p=s.phases;val r=s.rules
        val current=p.indexOfFirst{s.clock.cursorMs>=it.startSeconds*1000L&&s.clock.cursorMs<it.endSeconds*1000L}
        val target=p.indexOfFirst{it.id==b.targetId}
        require(current>=0&&target>=0&&r.shortBreakSeconds>0)
        // B: only the interrupted regular's fresh attempt is released here.
        // The selected replay target and intervening blocks remain fixed.
        val lock=if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))current-1 else current
        val last=p.indexOfLast(::regular)
        if(last<0||p.drop(last+1).any{it.kind!=PhaseKind.SUMMARY})return Result("OUTSIDE_TAIL_DOMAIN",emptyList(),0,0)
        var first=last
        while(first-2>lock&&regular(p[first-2])&&ordinary(p[first-1],r))first-=2
        if(first<=lock)return Result("OUTSIDE_TAIL_DOMAIN",emptyList(),0,0)
        val head=p.take(first);val foot=p.drop(last+1);val template=p.subList(first,last+1)
        val workBudget=b.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
        val max=(workBudget+r.shortBreakSeconds)/(60L+r.shortBreakSeconds)
        val namespace=NativeIdentityPlan31.namespace(p,s.identityLedger,"unified-tail")
            ?:return Result("IDENTITY_LEDGER_MISMATCH",emptyList(),0,0)
        fun id(kind:String,i:Int)=namespace.id(kind,i)
        val originalCount=(template.size+1)/2
        val layouts=linkedMapOf<String,List<SchedulePhase>>();val domain=mutableListOf<U.Topology>();var examined=0;var spent=0L
        var n=1L
        while(n<=max){
            val cost=2*n-1+head.size+foot.size
            if(cost>budget-spent||n>Int.MAX_VALUE/2)return Result("SEARCH_LIMIT",emptyList(),examined,spent)
            spent+=cost;examined++
            val blocks=head.toMutableList()
            for(i in 0 until n.toInt()){
                blocks+=if(i<originalCount)template[2*i]else SchedulePhase(id("pose",i),PhaseKind.POSE,0,60,poseSource=PoseSource.REGULAR)
                if(i<n-1)blocks+=if(i<originalCount-1)template[2*i+1]else SchedulePhase(id("rest",i),PhaseKind.SHORT_BREAK,0,r.shortBreakSeconds)
            }
            blocks+=foot
            val key=n.toString();layouts[key]=blocks
            val phases=blocks.mapIndexed{i,v->
                val editable=i in first until blocks.size-foot.size&&regular(v)
                val d=v.durationSeconds.toLong();val c=A.consentPhases(r,listOf(v)).single()
                U.Phase(v.id,c.kind,if(editable)60 else d,if(editable)b.totalSeconds else d,c.source,c.genuine,modeAdjustable=editable)
            }
            domain+=U.Topology(key,phases);n++
        }
        if(domain.isEmpty())return Result("COMPLETE",emptyList(),examined,spent)
        if(spent>=budget)return Result("SEARCH_LIMIT",emptyList(),examined,spent)
        // The Special slots in this suffix-only family are fixed before the adjustable tail.
        // Their placement is constant within each count; no virtual-prefix score is used.
        val solved=U.solve(U.Context(b.totalSeconds,r.poseSeconds.toLong(),mode,num,den,budget=budget-spent),
            domain,A.consentPhases(r,p),risk,structure,approvedRisk,approvedRelations)
        val observed=NativeHistoryEvidence.assess(s.history).observedWork
        val genuine=p.filter{it.kind==PhaseKind.SPECIAL_BREAK&&r.specialBreakSeconds>r.shortBreakSeconds}
        val futureIds=p.drop(current+1).map{it.id}.toSet()
        val points=solved.points.mapNotNull{it.plan?.let{plan->
            val blocks=layouts.getValue(plan.topology);var start=0
            val phases=blocks.zip(plan.phases).map{(v,d)->val end=Math.addExact(start,d.seconds.toInt());v.shifted(start,end).also{start=end}}
            check(phases.take(first)==head&&start.toLong()==b.totalSeconds)
            val chosen=phases.single{it.id==b.targetId};val prior=p[target]
            check(chosen.kind==prior.kind&&chosen.startSeconds==prior.startSeconds)
            if(b.action==A.Action.RESTART||b.action==A.Action.REPEAT_LAST)check(chosen==prior)
            if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))check(phases.any{it.id==p[current].id&&regular(it)})
            if(b.action==A.Action.RESUME)check(b.targetCursorMs<chosen.endSeconds*1000L)
            val newRisk=PlanRestRisk.increased(p,phases);check(newRisk==plan.report.risk.any{it.state=="NEW_OR_INCREASED"})
            if(risk==U.Risk.NO_INCREASE)check(!newRisk)
            fun futureWork(untilMs:Long)=phases.filter{it.kind==PhaseKind.POSE}.sumOf{v->
                (minOf(v.endSeconds*1000L,untilMs)-maxOf(v.startSeconds*1000L,b.targetCursorMs)).coerceAtLeast(0L)}
            val future=futureWork(b.totalSeconds*1000L);val netTotal=observed*1000L+future
            val grossTotal=s.clock.physicalDeadlineMs-s.clock.originalStartMs-r.summarySeconds*1000L
            val placement=genuine.mapIndexedNotNull{j,v->
                if(v.id !in futureIds)return@mapIndexedNotNull null
                val sp=phases.single{it.id==v.id};val spStart=sp.startSeconds*1000L
                if(spStart<b.targetCursorMs)return@mapIndexedNotNull null
                val netBefore=observed*1000L+futureWork(spStart)
                val grossCenter=2*(s.clock.nowMs-s.clock.originalStartMs+spStart-b.targetCursorMs)+sp.durationSeconds*1000L
                Placement(v.id,j+1,netBefore,netTotal,grossCenter,grossTotal)
            }
            val reentry=if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))
                reentryRisk(s.history,phases.dropWhile{it.id!=b.targetId},p[current].id) else null
            Point(it.stratum.count,phases,plan.score,plan.report,observed,future,b.replayExcess,placement,reentry)
        }}
        return Result(solved.status,points,examined,spent+solved.nodes)
    }
}
