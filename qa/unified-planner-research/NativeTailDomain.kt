package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.consent.ScopedFeasibility as F
import atelier.research.nativebridge.NativeBoundaryAdapter as A

/** All ordinary trailing counts after fixed blocks. No native dispatch or ranking.
 * REENTRY_COMPARATOR is explicitly experimental: native Repeat Last parity,
 * not authorization to resize an already-entered attempt. */
object NativeTailDomain {
    enum class Protection { THROUGH_CURRENT, REENTRY_COMPARATOR }
    data class Point(val count:Int,val phases:List<SchedulePhase>,val newRisk:Boolean)
    data class Result(val status:String,val points:List<Point>,val examined:Int)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ordinary(p:SchedulePhase,r:SessionRules)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null&&p.durationSeconds==r.shortBreakSeconds
    fun search(b:A.Boundary,protection:Protection,noIncrease:Boolean,budget:Int=100000):Result {
        require(budget>0)
        val s=b.capture;val p=s.phases;val r=s.rules
        require(protection==Protection.THROUGH_CURRENT||b.action==A.Action.REPEAT_LAST)
        val current=p.indexOfFirst{s.clock.cursorMs>=it.startSeconds*1000L&&s.clock.cursorMs<it.endSeconds*1000L}
        val target=p.indexOfFirst{it.id==b.targetId}
        require(current>=0&&target>=0&&r.shortBreakSeconds>0)
        val lock=if(protection==Protection.REENTRY_COMPARATOR)target else current
        val last=p.indexOfLast(::regular)
        if(last<0||p.drop(last+1).any{it.kind!=PhaseKind.SUMMARY})return Result("OUTSIDE_TAIL_DOMAIN",emptyList(),0)
        var first=last
        while(first-2>lock&&regular(p[first-2])&&ordinary(p[first-1],r))first-=2
        if(first<=lock)return Result("OUTSIDE_TAIL_DOMAIN",emptyList(),0)
        val head=p.take(first);val foot=p.drop(last+1);val template=p.subList(first,last+1)
        val workBudget=b.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
        val max=(workBudget+r.shortBreakSeconds)/(60L+r.shortBreakSeconds)
        val old=A.consentPhases(r,p);val exposure=C.exposure(old)
        val out=mutableListOf<Point>();var examined=0
        val namespace=NativeIdentityPlan31.namespace(p,s.identityLedger,"unified-tail")
            ?:return Result("IDENTITY_LEDGER_MISMATCH",emptyList(),0)
        fun id(kind:String,i:Int)=namespace.id(kind,i)
        val originalCount=(template.size+1)/2
        var n=1L
        while(n<=max){
            if(examined>=budget||n>Int.MAX_VALUE/2)return Result("SEARCH_LIMIT",out,examined)
            examined++
            val blocks=head.toMutableList()
            for(i in 0 until n.toInt()){
                blocks+=if(i<originalCount)template[2*i]else SchedulePhase(id("pose",i),PhaseKind.POSE,0,60,poseSource=PoseSource.REGULAR)
                if(i<n-1)blocks+=if(i<originalCount-1)template[2*i+1]else SchedulePhase(id("rest",i),PhaseKind.SHORT_BREAK,0,r.shortBreakSeconds)
            }
            blocks+=foot
            val bounds=blocks.mapIndexed{i,v->
                if(i in first until blocks.size-foot.size&&regular(v))F.Bound(v.id,C.Kind.POSE,60,b.totalSeconds)
                else F.Bound(v.id,C.Kind.valueOf(v.kind.name),v.durationSeconds.toLong())
            }
            val caps=if(noIncrease)exposure else bounds.filter{it.kind==C.Kind.POSE}.associate{it.id to b.totalSeconds}
            val witness=F.solve(b.totalSeconds,bounds,caps)
            if(witness!=null){
                var start=0;val plan=blocks.zip(witness.durations).map{(v,d)->val end=Math.addExact(start,d.toInt());v.shifted(start,end).also{start=end}}
                check(plan.take(first)==head&&start.toLong()==b.totalSeconds)
                val chosen=plan.single{it.id==b.targetId};val prior=p[target]
                check(chosen.kind==prior.kind&&chosen.startSeconds==prior.startSeconds)
                if(b.action==A.Action.RESTART||b.action==A.Action.REPEAT_LAST)check(chosen==prior)
                if(b.action==A.Action.RESUME)check(b.targetCursorMs<chosen.endSeconds*1000L)
                val risk=PlanRestRisk.increased(p,plan);check(!noIncrease||!risk)
                out+=Point(n.toInt(),plan,risk)
            };n++
        }
        return Result("COMPLETE",out,examined)
    }
}
