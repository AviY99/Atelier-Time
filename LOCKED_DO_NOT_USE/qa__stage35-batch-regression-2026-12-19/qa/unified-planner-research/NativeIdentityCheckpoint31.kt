package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import java.io.DataInputStream
import java.io.DataOutputStream

/** Ledger payload inside the existing checksummed checkpoint, not a second file.
 * No independent generation token; caller must use Stage30 lifecycle CAS. */
object NativeIdentityCheckpoint31 {
    fun write(out:DataOutputStream,ledger:L.Ledger?,withCollapses:Boolean=false) {
        out.writeBoolean(ledger!=null)
        if(ledger==null)return
        out.writeBoolean(ledger.completeFromStart)
        out.writeInt(ledger.issued.size)
        for((id,key) in ledger.issued.toSortedMap()){
            out.writeUTF(id);out.writeBoolean(key!=null)
            if(key!=null){out.writeUTF(key.kind.name);text(out,key.source?.name);text(out,key.group)}
        }
        out.writeInt(ledger.active.size)
        ledger.active.keys.sorted().forEach{out.writeUTF(it)}
        if(withCollapses){
            out.writeInt(ledger.collapses.size)
            for(c in ledger.collapses.toSortedMap().values){
                out.writeUTF(c.restId);out.writeUTF(c.removedPoseId);out.writeUTF(c.survivorId)
                out.writeUTF(c.restKind.name);out.writeInt(c.restSeconds);out.writeInt(c.oldSlot?:-1)
            }
        }else require(ledger.collapses.isEmpty())
    }
    private fun text(out:DataOutputStream,value:String?){out.writeBoolean(value!=null);if(value!=null)out.writeUTF(value)}
    private fun text(input:DataInputStream)=if(input.readBoolean())input.readUTF() else null
    fun read(input:DataInputStream,active:List<SchedulePhase>,withCollapses:Boolean=false):L.Ledger? {
        if(!input.readBoolean())return null
        val complete=input.readBoolean();val n=input.readInt();require(n>=0&&n<=input.available()/3)
        val issued=linkedMapOf<String,L.Key?>()
        repeat(n){
            val id=input.readUTF();require(id !in issued)
            issued[id]=if(input.readBoolean())L.Key(PhaseKind.valueOf(input.readUTF()),text(input)?.let{PoseSource.valueOf(it)},text(input)) else null
        }
        val count=input.readInt();require(count>=0&&count<=input.available()/2)
        val current=linkedSetOf<String>();repeat(count){require(current.add(input.readUTF()))}
        require(current==active.map{it.id}.toSet())
        val collapses=linkedMapOf<String,NativeFinalMerge31.Collapse>()
        if(withCollapses){
            val m=input.readInt();require(m>=0&&m<=input.available()/16)
            repeat(m){
                val id=input.readUTF();val pose=input.readUTF();val survivor=input.readUTF()
                val kind=PhaseKind.valueOf(input.readUTF());val seconds=input.readInt();val slot=input.readInt()
                require(slot==-1||slot>0)
                require(collapses.put(id,NativeFinalMerge31.Collapse(id,pose,survivor,kind,seconds,slot.takeIf{it>0}))==null)
            }
        }
        return requireNotNull(L.restore(issued,active,complete,collapses).ledger)
    }
    /** Reserve known historical phase IDs; pause records have no PhaseKind. */
    fun known(ledger:L.Ledger?,active:List<SchedulePhase>,history:List<Pair<String,PhaseKind>>):Boolean {
        if(ledger==null)return true
        return NativeIdentityPlan31.matches(ledger,active)&&history.all{(id,kind)->
            id in ledger.issued&&(ledger.issued[id]==null||ledger.issued[id]?.kind==kind)
        }
    }
    /** New generation only: reserve saved and actual start identities. */
    fun initial(original:List<SchedulePhase>,active:List<SchedulePhase>):L.Ledger? {
        val seed=L.bootstrap(original,active,emptySet()).ledger?:return null
        return L.restore(seed.issued,active,true).ledger
    }
    /** Existing generation: never lose issued IDs, resurrect retired IDs, change
     * their metadata, erase a ledger, or upgrade incomplete legacy provenance. */
    fun extends(old:L.Ledger?,next:L.Ledger?):Boolean {
        if(old==null)return next?.completeFromStart!=true
        if(next==null||old.completeFromStart!=next.completeFromStart)return false
        return old.issued.all{(id,k)->id in next.issued&&next.issued[id]==k}&&
            next.active.keys.none{it in old.issued&&it !in old.active}&&old.collapses.all{(id,c)->next.collapses[id]==c}
    }
}

