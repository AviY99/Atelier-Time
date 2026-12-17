package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityOwner31 as O
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C

/** Actual identity modules with synthetic owner-state transitions, no timer calls. */
fun main(){
    var assertions=0;var cycles=0;var migrations=0;var faults=0
    fun ck(ok:Boolean){assertions++;check(ok){"assertion $assertions"}}
    fun pose(id:String,d:Int=60)=SchedulePhase(id,PhaseKind.POSE,0,d,poseSource=PoseSource.REGULAR)
    val base=listOf(pose("base"));val disabled=O.disabled();val pending=O.pending()
    ck(disabled.ready);ck(!pending.ready);ck(O.start(disabled,base,base)==disabled)
    ck(O.restore(disabled,null,base,base,emptyList())==disabled)
    ck(O.commit(disabled,null,base,base,base,emptyList())==disabled)
    for(i in 1..128){
        var state=O.start(pending,base,base);ck(state.ready&&state.ledger!!.completeFromStart)
        val history=mutableListOf<Pair<String,PhaseKind>>()
        repeat(12){
            val old=state;val ledger=state.ledger!!;val id=L.fresh(ledger,"future-$i");val grown=base+pose(id)
            val next=L.advance(ledger,base,grown).ledger!!
            ck(O.commit(old,null,base,base,grown,history)==null)
            ck(O.commit(old,ledger,base,base,grown,history)==null)
            val accepted=O.commit(old,next,base,base,grown,history)!!
            ck(accepted.ledger==next&&old.ledger==ledger)
            ck(O.track(accepted,base,base,grown,history)==accepted)
            ck(O.restore(disabled,next,base,grown,history)==accepted)
            history+=id to PhaseKind.POSE
            val shrunk=L.advance(next,grown,base).ledger!!
            state=O.commit(accepted,shrunk,base,grown,base,history)!!
            ck(state.ledger==shrunk&&C.extends(next,shrunk))
            ck(O.restore(pending,shrunk,base,base,history)==state)
            ck(O.commit(state,next,base,base,grown,history)==null)
            val fault=O.track(state,base,base,grown,history)
            ck(fault.fault&&!fault.ready&&fault.ledger==shrunk);faults++
            ck(O.track(fault,base,grown,base,history)==fault)
            ck(O.commit(fault,shrunk,base,base,base,history)==null)
            val reset=O.start(O.ended(fault),base,base)
            ck(reset.ready&&reset.ledger!!.completeFromStart&&id !in reset.ledger!!.issued)
            val migrated=O.restore(pending,null,base,base,history)!!
            ck(migrated.ready&&!migrated.ledger!!.completeFromStart&&id in migrated.ledger!!.issued);migrations++
            ck(O.restore(pending,ledger,base,base,history)==null)
            ck(O.restore(pending,shrunk,base,base,history+listOf(id to PhaseKind.SHORT_BREAK))==null)
            val changed=listOf(pose("base",120))
            ck(O.commit(state,shrunk,base,base,changed,history)?.ledger==shrunk)
            cycles++
        }
    }
    println("cycles=$cycles migrations=$migrations detected_faults=$faults assertions=$assertions")
}
