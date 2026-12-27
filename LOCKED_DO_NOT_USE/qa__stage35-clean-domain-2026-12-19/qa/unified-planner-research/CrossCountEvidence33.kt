package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativePreviewTransaction as T
import java.math.BigInteger as B

/** Research comparison only. No chosen point, weights, thresholds, auto-consent,
 * feasible-domain pruning, or changes to the established within-stratum solver. */
object CrossCountEvidence33 {
    private fun b(n:Long)=B.valueOf(n)
    private val z=B.ZERO
    data class Ratio private constructor(val num:B,val den:B):Comparable<Ratio>{
        companion object {
            fun of(n:B,d:B):Ratio {require(d.signum()>0);val g=n.gcd(d);return Ratio(n/g,d/g)}
        }
        override fun compareTo(other:Ratio)=(num*other.den).compareTo(other.num*den)
        operator fun plus(other:Ratio)=of(num*other.den+other.num*den,den*other.den)
        operator fun minus(other:Ratio)=of(num*other.den-other.num*den,den*other.den)
        override fun toString()="$num/$den"
    }
    data class Coordinates(val scale:Long,val netOffset:Long,val grossOffset:Long,
        val grossLength:Long,val ordinalCount:Int,val scored:Map<String,Int>,val runtime:Boolean){
        init{require(scale>0&&grossLength>0&&ordinalCount>=0&&scored.values.toSet().size==scored.size&&scored.values.all{it in 1..ordinalCount})}
    }
    data class Balance(val net:Ratio,val gross:Ratio,val joint:Ratio)
    /** Planned risks and changed relationships require exact IDs and amounts.
     * Retained-unverified is kept separately, not silently deemed approved or
     * silently promoted to new product warning. */
    data class Exposure(val increased:Set<C.RiskChange>,val unverified:Set<C.RiskChange>,
        val relations:Set<C.RelationChange>,val replayExcess:Long,val reentryExcess:Long?,
        val modeDeviation:Boolean)
    sealed interface Input {
        data class Editor(val rules:SessionRules,val mode:U.Mode,val customFirst:Int?):Input
        data class Initial(val signature:String,val now:Long,val target:Long):Input
        // Exact shared capture instance; different capture must not be compared
        // as though it were the same sampled clock/history.
        data class Runtime(val frame:T.Frame,val action:NativeBoundaryAdapter.Action,val target:String,val mode:U.Mode,
            val num:Long,val den:Long):Input
        data class Diagnostic(val label:String):Input
    }
    data class Vector(val input:Input,val stratum:U.Stratum,val regular:List<Int>,val workSeconds:Long,
        val restSeconds:Long,val shortRestSeconds:Long,val specialRestSeconds:Long,
        val nominalCount:Int,val ordinarySlots:Int,val introducedRegular:Set<String>,val removedRegular:Set<String>,
        val score:U.Score,val balance:Balance,val runtime:Boolean,val exposure:Exposure,
        val perOrdinal:Map<Int,Balance>,val automatic:Boolean,val coordinates:Coordinates)
    enum class Direction { A_LOWER, B_LOWER, EQUAL }
    data class Difference(val countA:Int,val countB:Int,val workDeltaB:Long,val restDeltaB:Long,
        val identicalExposure:Boolean,val directions:Map<String,Direction>,val axisResult:String)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun seconds(p:List<SchedulePhase>,k:PhaseKind)=p.filter{it.kind==k}.sumOf{it.durationSeconds.toLong()}
    /** Independent direct center/cumulative-work calculation from the emitted
     * exact timeline, not a comparison of raw numerator scores across strata.
     * The old score is retained and checked, never re-ranked inside U.solve. */
    fun vector(input:Input,stratum:U.Stratum,p:List<SchedulePhase>,score:U.Score,report:C.Report,nominal:Int,
        c:Coordinates,before:List<SchedulePhase> = emptyList(),replay:Long=0,reentry:Long?=null,automatic:Boolean=true):Vector{
        require(p.isNotEmpty()&&p.first().startSeconds==0&&p.zipWithNext().all{(a,d)->a.endSeconds==d.startSeconds})
        require(p.map{it.id}.toSet().size==p.size&&p.all{it.durationSeconds>0})
        val work=seconds(p,PhaseKind.POSE);check(work==stratum.work)
        val s=b(c.scale);val f=b(c.ordinalCount.toLong()+1);val tw=b(c.netOffset)+b(work)*s;val tg=b(c.grossLength)*B.TWO
        require(tw.signum()>0)
        var prefix=z;var net=z;var gross=z;val seen=mutableSetOf<String>();val individual=linkedMapOf<Int,Balance>()
        for(v in p){
            val o=c.scored[v.id]
            if(o!=null){
                check(v.kind==PhaseKind.SPECIAL_BREAK);seen+=v.id
                val en=((b(c.netOffset)+prefix*s)*f-tw*b(o.toLong())).abs();net+=en
                val center=(b(c.grossOffset)+b(v.startSeconds.toLong())*s)*B.TWO+b(v.durationSeconds.toLong())*s
                val eg=(center*f-tg*b(o.toLong())).abs();gross+=eg
                val n=Ratio.of(en,tw*f);val g=Ratio.of(eg,tg*f);individual[o]=Balance(n,g,n+g)
            }
            if(v.kind==PhaseKind.POSE)prefix+=b(v.durationSeconds.toLong())
        }
        check(seen==c.scored.keys)
        check(net==score.net&&gross==score.gross&&net*tg+gross*tw==score.joint){"score mismatch: $stratum $net/$gross vs ${score.net}/${score.gross}"}
        val n=Ratio.of(net,tw*f);val g=Ratio.of(gross,tg*f);val j=Ratio.of(score.joint,tw*tg*f)
        check(j==n+g)
        val r=p.filter(::regular);val old=before.filter(::regular).map{it.id}.toSet();val now=r.map{it.id}.toSet()
        val short=seconds(p,PhaseKind.SHORT_BREAK);val special=seconds(p,PhaseKind.SPECIAL_BREAK)
        return Vector(input,stratum,r.map{it.durationSeconds},work,short+special,short,special,
            r.count{it.durationSeconds==nominal},p.count{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null},
            if(before.isEmpty())emptySet()else now-old,old-now,score,Balance(n,g,j),c.runtime,
            Exposure(report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),
                report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),replay,reentry,score.loss.signum()!=0),
            individual.toMap(),automatic,c)
    }
    fun editor(p:NativeEditor32.Preview):List<Vector>{
        if(p.status!="READY")return emptyList()
        val r=p.rules
        return p.points.map{v->
            val scored=v.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.mapIndexed{i,s->s.id to i+1}.toMap()
            vector(Input.Editor(r,p.request.mode,p.request.customFirstSeconds),v.stratum,v.phases,v.score,v.report,r.poseSeconds,
                Coordinates(1,0,0,r.workSeconds.toLong(),r.specialBreakCount,scored,false),automatic=r.placement.automatic)
        }
    }
    fun initial(session:ApprovedSession,p:NativeInitialFinish32.Preview):List<Vector>{
        require(p.sourceSignature==PresetCatalog.signature(session))
        if(p.status!="READY")return emptyList() // unchanged legacy has no optimizer score
        val r=session.rules
        return p.points.map{v->
            val scored=v.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.mapIndexed{i,s->s.id to i+1}.toMap()
            vector(Input.Initial(p.sourceSignature,p.requested.nowMs,p.requested.targetMs),v.stratum,v.phases,v.score!!,v.report,r.poseSeconds,
                Coordinates(1,0,0,p.seconds!!.toLong()-r.summarySeconds,r.specialBreakCount,scored,true),session.phases,automatic=r.placement.automatic)
        }
    }
    fun runtime(choice:T.Choice):Vector{
        val s=choice.frame.capture;val p=choice.point;val r=s.rules;val boundary=choice.boundary
        val current=s.phases.indexOfFirst{s.clock.cursorMs in it.startSeconds*1000L until it.endSeconds*1000L}
        val target=s.phases.indexOfFirst{it.id==choice.request.targetId}
        check(current>=0&&target>=0)
        val genuine=s.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK&&r.specialBreakSeconds>r.shortBreakSeconds}
        val scored=genuine.mapIndexedNotNull{i,v->if(s.phases.indexOf(v)>maxOf(current,target))v.id to i+1 else null}.toMap()
        val virtual=s.phases.filter{it.kind==PhaseKind.POSE}.sumOf{(minOf(it.endSeconds*1000L,boundary.targetCursorMs)-it.startSeconds*1000L).coerceAtLeast(0L)}
        val coordinates=Coordinates(1000,p.observedWorkMs-virtual,s.clock.nowMs-s.clock.originalStartMs-boundary.targetCursorMs,
            s.clock.physicalDeadlineMs-s.clock.originalStartMs-r.summarySeconds*1000L,genuine.size,scored,true)
        check(coordinates.netOffset+p.stratum.work*1000L==p.observedWorkMs+p.futureWorkMs)
        return vector(Input.Runtime(choice.frame,choice.request.action,choice.request.targetId,choice.request.mode,choice.request.num,choice.request.den),p.stratum,p.phases,p.score,p.report,r.poseSeconds,coordinates,s.phases,p.replayExcess,p.reentryRisk?.excess,automatic=r.placement.automatic)
    }
    /** Coordinate-only evaluation of a raw joint-solver witness before
     * native metadata projection. Same exact capture and Special ordinals;
     * caller must still enforce native approval/history scope and materialize
     * a selected reference through the normal adapter. */
    internal fun rawReference(nominal:Vector,plan:U.Plan,nominalSeconds:Int):Vector{
        var cursor=0
        val phases=plan.phases.map{p->
            val end=Math.addExact(cursor,p.seconds.toInt())
            SchedulePhase(p.id,PhaseKind.valueOf(p.kind.name),cursor,end,poseSource=when(p.source){
                C.Source.REGULAR->PoseSource.REGULAR;C.Source.OPENING->PoseSource.OPENING;else->null
            }).also{cursor=end}
        }
        return vector(nominal.input,U.Stratum(0,plan.phases.filter{it.kind==C.Kind.POSE}.sumOf{it.seconds}),
            phases,plan.score,plan.report,nominalSeconds,nominal.coordinates,replay=nominal.exposure.replayExcess,
            reentry=nominal.exposure.reentryExcess,automatic=nominal.automatic)
    }
    private fun direction(cmp:Int)=when{cmp<0->Direction.A_LOWER;cmp>0->Direction.B_LOWER;else->Direction.EQUAL}
    /** Caller compares only points from one exact planning input, action/mode
     * and clock. A result is conditional on named diagnostic axes: no point
     * is discarded. Work/rest/count differences stay neutral, and differing
     * exact consent scopes are explicitly not equivalent even at equal sizes. */
    fun compare(a:Vector,d:Vector):Difference{
        require(a.input==d.input&&a.runtime==d.runtime)
        val dir=linkedMapOf("modeLoss" to direction(a.score.loss.compareTo(d.score.loss)),
            "gross" to direction(a.balance.gross.compareTo(d.balance.gross)),
            "forecastShift" to direction(a.score.shift.compareTo(d.score.shift)))
        if(a.runtime){dir["net"]=direction(a.balance.net.compareTo(d.balance.net));dir["joint"]=direction(a.balance.joint.compareTo(d.balance.joint))}
        val x=Direction.A_LOWER in dir.values;val y=Direction.B_LOWER in dir.values
        return Difference(a.stratum.count,d.stratum.count,d.workSeconds-a.workSeconds,d.restSeconds-a.restSeconds,
            a.exposure==d.exposure,dir,when{ x&&y->"TRADEOFF_ON_MEASURED_AXES";x->"A_LOWER_ON_MEASURED_AXES";y->"B_LOWER_ON_MEASURED_AXES";else->"EQUAL_MEASURED_AXES"})
    }
}
