package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L

/** Generation-scoped ID allocation and pure transaction validation. The null
 * ledger is the pre-31D research comparator path, not complete provenance. */
object NativeIdentityPlan31 {
    fun matches(ledger:L.Ledger?,before:List<SchedulePhase>):Boolean {
        if(ledger==null)return true
        if(before.map{it.id}.distinct().size!=before.size)return false
        return ledger.active==before.associate{it.id to L.Key(it.kind,it.poseSource,it.openingGroupId)}
    }
    class Namespace internal constructor(private val reserved:Set<String>,private val prefix:String) {
        /** Canonical kind and positive/index-zero slot; the decimal stems are disjoint. */
        fun id(kind:String,index:Int):String {
            require(kind in setOf("pose","rest","slot")&&index>=0)
            var id="$prefix-$kind-$index"
            while(id in reserved)id+="-new"
            return id
        }
    }
    fun namespace(before:List<SchedulePhase>,ledger:L.Ledger?,prefix:String):Namespace? {
        if(!matches(ledger,before))return null
        return Namespace(before.map{it.id}.toSet()+(ledger?.issued?.keys?:emptySet()),prefix)
    }
    data class Transition(val ready:Boolean,val ledger:L.Ledger?=null,val issues:List<String> = emptyList())
    fun transition(expected:L.Ledger?,live:L.Ledger?,before:List<SchedulePhase>,after:List<SchedulePhase>):Transition {
        if(expected!=live)return Transition(false,issues=listOf("STALE_IDENTITY_LEDGER"))
        if(live==null)return Transition(true)
        val advanced=L.advance(live,before,after)
        return Transition(advanced.ready,advanced.ledger,advanced.issues)
    }
}
