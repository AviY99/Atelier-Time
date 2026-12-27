package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U

/** Exact slice of the approved Stage33 comparison domain. Never authorizes
 * an exception; only asks for a placement reference with the same changed
 * risk IDs/amounts, unverified risk, relations and ending-deviation status.
 * Retained approved risk stays within the exact previous approved amount. */
class ExactExposure33(
    increased:Set<C.RiskChange>, unverified:Set<C.RiskChange>,
    relations:Set<C.RelationChange>, val modeDeviation:Boolean,
    private val extra:(U.Plan)->Boolean={true}
){
    private val increased=increased.toSet();private val unverified=unverified.toSet()
    private val relations=relations.toSet()
    internal data class Key(val increased:Set<C.RiskChange>,val unverified:Set<C.RiskChange>,
        val relations:Set<C.RelationChange>,val modeDeviation:Boolean)
    internal val key=Key(this.increased,this.unverified,this.relations,modeDeviation)
    internal companion object {
        fun key(p:U.Plan)=Key(p.report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),
            p.report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),
            p.report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),p.score.loss.signum()!=0)
    }
    internal val requiredRisk=(this.increased+this.unverified).associate{it.id to it.after}
    private val durations=this.relations.flatMap{r->listOf(r.relation.key.shortId to r.relation.shortSeconds,
        r.relation.key.laterId to r.relation.laterSeconds)}.groupBy({it.first},{it.second})
    internal val requiredIds=requiredRisk.keys+durations.keys
    init{
        require(this.increased.all{it.state=="NEW_OR_INCREASED"&&it.after>0})
        require(this.unverified.all{it.state=="RETAINED_UNVERIFIED"&&it.after>0})
        require(requiredRisk.size==this.increased.size+this.unverified.size)
        require(this.relations.all{it.state!="UNCHANGED_APPROVED"})
        require(durations.values.all{it.distinct().size==1})
    }
    internal fun andAlso(next:(U.Plan)->Boolean)=ExactExposure33(increased,unverified,relations,modeDeviation){extra(it)&&next(it)}
    internal fun duration(id:String)=durations[id]?.first()
    internal fun cap(id:String,old:Map<String,Long>,approved:Map<String,Long>):Long=
        requiredRisk[id]?:minOf(old[id]?:0L,approved[id]?:0L)
    internal fun matches(p:U.Plan):Boolean =
        p.report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet()==increased&&
        p.report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet()==unverified&&
        p.report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet()==relations&&
        (p.score.loss.signum()!=0)==modeDeviation&&extra(p)
}
