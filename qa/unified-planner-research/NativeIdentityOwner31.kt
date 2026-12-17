package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C

/** Pure owner-side identity state. Legacy comparator mode is explicit; a fault
 * in tracked mode never silently disables tracking. This is research wiring,
 * not an action eligibility or production recovery policy. */
object NativeIdentityOwner31 {
    data class State internal constructor(val enabled:Boolean,val ledger:L.Ledger?,val fault:Boolean) {
        val ready get()=!enabled||ledger!=null&&!fault
    }
    fun disabled()=State(false,null,false)
    fun pending()=State(true,null,false)
    private fun failed(state:State)=state.copy(fault=true)
    private fun valid(ledger:L.Ledger,original:List<SchedulePhase>,active:List<SchedulePhase>,history:List<Pair<String,PhaseKind>>):Boolean =
        C.known(ledger,active,history)&&original.all{p->ledger.issued[p.id]==L.Key(p.kind,p.poseSource,p.openingGroupId)}
    fun start(state:State,original:List<SchedulePhase>,active:List<SchedulePhase>):State {
        if(!state.enabled)return state
        val ledger=C.initial(original,active)?:return failed(state)
        return State(true,ledger,false)
    }
    fun restore(state:State,saved:L.Ledger?,original:List<SchedulePhase>,active:List<SchedulePhase>,history:List<Pair<String,PhaseKind>>):State? {
        if(!state.enabled&&saved==null)return state
        val ledger=saved?:L.bootstrap(original,active,history.map{it.first}.toSet()).ledger?:return null
        if(!valid(ledger,original,active,history))return null
        return State(true,ledger,false)
    }
    fun ended(state:State)=if(state.enabled)pending()else state
    /** Legacy operations may still run in the isolated research owner. Do not
     * infer fresh provenance after a fault; only a new generation may reset it.
     * Nested monitored wrappers may already have advanced to the same plan. */
    fun track(state:State,original:List<SchedulePhase>,before:List<SchedulePhase>,after:List<SchedulePhase>,history:List<Pair<String,PhaseKind>>):State {
        if(!state.enabled||state.fault)return state
        val ledger=state.ledger?:return failed(state)
        val next=if(NativeIdentityPlan31.matches(ledger,after))ledger else L.advance(ledger,before,after).ledger?:return failed(state)
        return if(valid(next,original,after,history))State(true,next,false)else failed(state)
    }
    /** Validate the exact pure update before the live owner installs any field. */
    fun commit(state:State,proposed:L.Ledger?,original:List<SchedulePhase>,before:List<SchedulePhase>,after:List<SchedulePhase>,history:List<Pair<String,PhaseKind>>):State? {
        if(!state.enabled)return state.takeIf{proposed==null}
        if(!state.ready||proposed==null)return null
        val exact=L.advance(state.ledger!!,before,after).ledger?:return null
        if(exact!=proposed||!valid(exact,original,after,history))return null
        return State(true,exact,false)
    }
}
