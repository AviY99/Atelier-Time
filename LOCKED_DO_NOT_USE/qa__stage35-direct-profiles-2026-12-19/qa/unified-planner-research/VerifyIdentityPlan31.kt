package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityPlan31 as P
import atelier.research.consent.ScopedConsent as C

/** Actual ledger and consent engine, synthetic plans; no timer/optimizer execution. */
fun main(){
    var checks=0;var cycles=0;var comparisons=0
    fun ck(b:Boolean){checks++;check(b){"assertion $checks"}}
    fun pose(id:String,d:Int)=SchedulePhase(id,PhaseKind.POSE,0,d,poseSource=PoseSource.REGULAR)
    fun rest(id:String)=SchedulePhase(id,PhaseKind.SHORT_BREAK,0,300)
    fun cp(p:List<SchedulePhase>)=p.map{C.Phase(it.id,C.Kind.valueOf(it.kind.name),it.durationSeconds.toLong(),if(it.kind==PhaseKind.POSE)C.Source.REGULAR else C.Source.NONE)}
    val base=listOf(pose("base",600));val start=L.start(base).ledger!!
    for(prefix in listOf("unified-special","unified-tail"))for(i in 1..80){
        var ledger=start
        repeat(8){
            val ns=P.namespace(base,ledger,prefix)!!
            val ids=listOf(ns.id("pose",i),ns.id("rest",i),ns.id("slot",i))
            ck(ids.distinct().size==3&&ids.none{it in ledger.issued})
            ck(P.namespace(base,ledger,prefix)!!.id("pose",i)==ids[0])
            val expanded=base+listOf(rest(ids[1]),pose(ids[0],1800))
            val old=ledger
            val grown=P.transition(old,old,base,expanded);ck(grown.ready);ck(old.active.keys==setOf("base"));ck(grown.ledger!!.issued.keys.containsAll(ids.take(2)))
            val report=C.compare(cp(base),cp(expanded),1200,mapOf(ids[0] to 300),emptySet());comparisons++
            ck(report.risk.single().state=="NEW_OR_INCREASED");ck(report.structure.single().state=="NEW")
            ledger=P.transition(grown.ledger,grown.ledger,expanded,base).ledger!!
            ck(!P.transition(old,ledger,base,expanded).ready)
            ck(!P.transition(ledger,ledger,base,expanded).ready)
            ck(!P.matches(ledger,expanded));ck(P.namespace(expanded,ledger,prefix)==null)
            val fresh=P.namespace(base,ledger,prefix)!!.id("pose",i)
            ck(fresh!=ids[0]&&fresh !in ledger.issued)
            val new=base+listOf(rest(P.namespace(base,ledger,prefix)!!.id("rest",i)),pose(fresh,1800))
            val next=C.compare(cp(base),cp(new),1200,mapOf(ids[0] to 300),report.structure.map{it.relation}.toSet());comparisons++
            ck(next.risk.single().id==fresh&&next.risk.single().state=="NEW_OR_INCREASED")
            ck(next.structure.single().state=="NEW"&&next.structure.single().relation.key.laterId==fresh)
            ck(P.transition(ledger,ledger,base,new).ready)
            cycles++
        }
    }
    ck(P.transition(null,null,base,base).ready)
    ck(!P.transition(start,null,base,base).ready)
    ck(!P.matches(start,base+base))
    println("cycles=$cycles consent_comparisons=$comparisons assertions=$checks")
}
