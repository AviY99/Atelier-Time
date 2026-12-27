package atelier.research.consent

/** Research-only proposal comparison. No selection, persistence or timer mutation. */
object ScopedConsent {
    enum class Kind { POSE, SHORT_BREAK, SPECIAL_BREAK, PREPARATION, SUMMARY, OTHER }
    enum class Source { REGULAR, OPENING, NONE }
    data class Phase(val id:String,val kind:Kind,val seconds:Long,val source:Source=Source.NONE,
        val genuine:Boolean=false,val planned:Boolean=true)
    data class Fragment(val kind:Kind,val seconds:Long,val observed:Boolean)
    data class Key(val type:Char,val shortId:String,val laterId:String)
    data class Relation(val key:Key,val shortSeconds:Long,val laterSeconds:Long,val nominal:Long)
    data class RiskChange(val id:String,val before:Long,val after:Long,val state:String)
    data class RelationChange(val relation:Relation,val state:String)
    data class Report(val risk:List<RiskChange>,val structure:List<RelationChange>,val removed:Set<Key>)

    /** D165 cumulative excess at each planned pose end, not sum of excess. */
    fun exposure(phases:List<Phase>):Map<String,Long> {
        require(phases.map{it.id}.distinct().size==phases.size && phases.all{it.seconds>=0})
        var work=0L;val result=linkedMapOf<String,Long>()
        for(p in phases)if(p.planned)when(p.kind){
            Kind.POSE->{work=Math.addExact(work,p.seconds);result[p.id]=maxOf(0L,work-1500)}
            Kind.SHORT_BREAK,Kind.SPECIAL_BREAK->if(p.seconds>=300)work=0
            else->Unit
        }
        return result
    }
    /** A/B relationships retain both IDs and durations; actual-only fragments excluded. */
    fun relations(phases:List<Phase>,nominal:Long):Map<Key,Relation> {
        require(nominal>=60 && phases.map{it.id}.distinct().size==phases.size && phases.all{it.seconds>=0})
        val short=mutableListOf<Phase>();val result=linkedMapOf<Key,Relation>()
        for(p in phases)if(p.planned){
            val regular=p.kind==Kind.POSE&&p.source==Source.REGULAR
            val type=when{p.kind==Kind.SPECIAL_BREAK&&p.genuine->'A';regular&&p.seconds>=nominal->'B';else->null}
            if(type!=null)for(s in short){val k=Key(type,s.id,p.id);result[k]=Relation(k,s.seconds,p.seconds,nominal)}
            if(regular&&p.seconds<nominal)short+=p
        }
        return result
    }
    /** Explicit caller-supplied scope; never infer approval from a proposal. */
    fun compare(before:List<Phase>,after:List<Phase>,nominal:Long,
        approvedRisk:Map<String,Long>,approvedRelations:Set<Relation>):Report {
        val old=exposure(before);val new=exposure(after)
        val a=relations(before,nominal);val b=relations(after,nominal)
        val risk=new.filterValues{it>0}.map{(id,v)->
            val previous=old[id]?:0L
            RiskChange(id,previous,v,when{
                v>previous->"NEW_OR_INCREASED"
                (approvedRisk[id]?:0L)>=v->"RETAINED_APPROVED"
                else->"RETAINED_UNVERIFIED"
            })
        }
        val structural=b.values.map{r->RelationChange(r,when{
            r.key !in a->"NEW"
            a[r.key]!=r->"CHANGED"
            r in approvedRelations->"UNCHANGED_APPROVED"
            else->"UNCHANGED_UNVERIFIED"
        })}
        return Report(risk,structural,a.keys-b.keys)
    }
    /** D144 full attempt: observed whole-second prefix, independent of planned approval. */
    fun replayExcess(observed:List<Fragment>,target:Phase):Long {
        require(target.seconds>=0 && observed.all{it.seconds>=0})
        if(target.kind!=Kind.POSE)return 0
        var work=0L
        for(f in observed.takeWhile{it.observed})when(f.kind){
            Kind.POSE->work=Math.addExact(work,f.seconds)
            Kind.SHORT_BREAK,Kind.SPECIAL_BREAK->if(f.seconds>=300)work=0
            else->Unit
        }
        return maxOf(0L,Math.addExact(work,target.seconds)-1500)
    }
}
