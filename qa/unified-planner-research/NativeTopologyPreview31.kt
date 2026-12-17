package atelier.research.nativebridge

import com.ateliertime.domain.*
import java.util.Collections

/** Stage31b partial: project before the proposal is published, not after commit.
 * Diagnostics do not remove a previously available research candidate. */
object NativeTopologyPreview31 {
    private fun <T> freeze(v:List<T>):List<T> = Collections.unmodifiableList(ArrayList(v))
    data class Evidence(val complete:Boolean,val issues:List<String>,val identities:List<NativeTopology31.Identity>)
    data class Prepared(val phases:List<SchedulePhase>,val evidence:Evidence)
    fun prepare(rules:SessionRules,before:List<SchedulePhase>,raw:List<SchedulePhase>,
        action:NativeTopology31.Action,currentId:String,targetId:String,cursorMs:Long,totalSeconds:Int,ledger:NativeIdentityLedger31.Ledger?=null):Prepared {
        val p=NativeTopology31.project(rules,before,raw,action,currentId,targetId,cursorMs,totalSeconds,ledger)
        if(!p.complete)return Prepared(freeze(raw),Evidence(false,freeze(p.issues),emptyList()))
        return Prepared(freeze(p.phases!!),Evidence(true,emptyList(),freeze(p.identities)))
    }
}

