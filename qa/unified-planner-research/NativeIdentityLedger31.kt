package atelier.research.nativebridge

import com.ateliertime.domain.*
import java.util.Collections

/** Research-only identity ledger for one Class generation. Not an eligibility,
 * allocation or consent policy. Must be stored with the committed snapshot, not
 * advanced on preview. The owner must fence writes using its checkpoint token.
 * No claim of complete pre-ledger provenance when migrating an old checkpoint. */
object NativeIdentityLedger31 {
    data class Key(val kind:PhaseKind,val source:PoseSource?,val group:String?)
    private fun key(p:SchedulePhase)=Key(p.kind,p.poseSource,p.openingGroupId)
    private fun <K,V> freeze(m:Map<K,V>):Map<K,V> = Collections.unmodifiableMap(LinkedHashMap(m))
    private fun <T> freeze(s:Set<T>):Set<T> = Collections.unmodifiableSet(LinkedHashSet(s))
    class Ledger private constructor(issued:Map<String,Key?>,active:Map<String,Key>,val completeFromStart:Boolean) {
        val issued=freeze(issued)
        val active=freeze(active)
        override fun equals(other:Any?)=other is Ledger&&issued==other.issued&&active==other.active&&completeFromStart==other.completeFromStart
        override fun hashCode()=31*(31*issued.hashCode()+active.hashCode())+completeFromStart.hashCode()
        companion object {
            internal fun make(issued:Map<String,Key?>,active:Map<String,Key>,complete:Boolean):Ledger {
                require(active.all{(id,k)->issued[id]==k})
                return Ledger(issued,active,complete)
            }
        }
    }
    data class Result(val issues:List<String>,val ledger:Ledger?=null) { val ready get()=ledger!=null&&issues.isEmpty() }
    private fun index(phases:List<SchedulePhase>):Map<String,Key>? {
        val out=linkedMapOf<String,Key>()
        for(p in phases){if(out.put(p.id,key(p))!=null)return null}
        return out
    }
    /** Only call at a new Class generation before any mutation. */
    fun start(original:List<SchedulePhase>):Result {
        val active=index(original)?:return Result(listOf("DUPLICATE_ACTIVE_ID"))
        return Result(emptyList(),Ledger.make(active,active,true))
    }
    /** Old snapshots cannot prove which unobserved future IDs were retired.
     * Known history IDs are reserved, even if their full phase metadata is gone.
     * This deliberately does not declare complete provenance. */
    fun bootstrap(original:List<SchedulePhase>,activePhases:List<SchedulePhase>,historicalPhaseIds:Set<String>):Result {
        val prior=index(original)?:return Result(listOf("DUPLICATE_ORIGINAL_ID"))
        val active=index(activePhases)?:return Result(listOf("DUPLICATE_ACTIVE_ID"))
        if(active.any{(id,k)->id in prior&&prior[id]!=k})return Result(listOf("KNOWN_ID_KIND_CHANGED"))
        val issued=linkedMapOf<String,Key?>();issued.putAll(prior);issued.putAll(active)
        historicalPhaseIds.forEach{if(it !in issued)issued[it]=null}
        return Result(emptyList(),Ledger.make(issued,active,false))
    }
    /** Deterministic across repeated previews and clock revalidation using the
     * same ledger. Call before optimization/consent, never rename after scoring.
     * Different logical proposed slots must supply distinct stems or reserve
     * their allocated IDs within that candidate. */
    fun fresh(ledger:Ledger,stem:String,alreadyProposed:Set<String> = emptySet()):String {
        var id=stem
        while(id in ledger.issued||id in alreadyProposed)id+="-new"
        return id
    }
    /** Pure compare/advance. The actual owner must atomically publish this value
     * together with the same validated plan, history and consent scope. */
    fun advance(ledger:Ledger,before:List<SchedulePhase>,after:List<SchedulePhase>):Result {
        val old=index(before)?:return Result(listOf("DUPLICATE_BEFORE_ID"))
        val next=index(after)?:return Result(listOf("DUPLICATE_AFTER_ID"))
        if(old!=ledger.active)return Result(listOf("LEDGER_ACTIVE_MISMATCH"))
        val issues=mutableListOf<String>()
        for((id,k) in next){
            if(id in old){if(old[id]!=k)issues+="RETAINED_ID_KIND_CHANGED:$id"}
            else if(id in ledger.issued)issues+="RETIRED_ID_REUSED:$id"
        }
        if(issues.isNotEmpty())return Result(issues.toList())
        val issued=LinkedHashMap(ledger.issued);issued.putAll(next)
        return Result(emptyList(),Ledger.make(issued,next,ledger.completeFromStart))
    }
    /** Validate data reconstructed by the existing generation-scoped checkpoint
     * codec. Caller supplies active snapshot; not a replacement storage codec. */
    fun restore(issued:Map<String,Key?>,activePhases:List<SchedulePhase>,completeFromStart:Boolean):Result {
        val active=index(activePhases)?:return Result(listOf("DUPLICATE_ACTIVE_ID"))
        if(active.any{(id,k)->issued[id]!=k})return Result(listOf("LEDGER_ACTIVE_MISMATCH"))
        if(completeFromStart&&issued.values.any{it==null})return Result(listOf("UNKNOWN_PROVENANCE"))
        return Result(emptyList(),Ledger.make(issued,active,completeFromStart))
    }
}
