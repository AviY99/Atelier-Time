package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import java.io.*

/** Native model + real binary ledger payload, not a timer or outer CAS test. */
fun main(){
    var checks=0;var rounds=0;var truncated=0
    fun ck(ok:Boolean){checks++;check(ok){"check $checks"}}
    fun pose(id:String)=SchedulePhase(id,PhaseKind.POSE,0,60,poseSource=PoseSource.REGULAR)
    fun encode(l:L.Ledger?):ByteArray=ByteArrayOutputStream().also{b->DataOutputStream(b).use{C.write(it,l)}}.toByteArray()
    fun decode(b:ByteArray,p:List<SchedulePhase>):L.Ledger?=DataInputStream(ByteArrayInputStream(b)).use{val l=C.read(it,p);require(it.available()==0);l}
    fun rejects(block:()->Unit):Boolean=try{block();false}catch(e:IOException){true}catch(e:IllegalArgumentException){true}
    val base=listOf(pose("phase_1"));val start=C.initial(base,base)!!
    ck(start.completeFromStart);ck(decode(encode(null),base)==null)
    ck(C.extends(null,null));ck(!C.extends(null,start));ck(!C.extends(start,null))
    val legacy=L.bootstrap(base,base,setOf("history-only")).ledger!!
    ck(C.extends(null,legacy));ck(decode(encode(legacy),base)==legacy)
    ck(C.known(legacy,base,listOf("history-only" to PhaseKind.POSE)))
    ck(!C.known(start,base,listOf("missing" to PhaseKind.POSE)))
    ck(!C.known(start,base,listOf("phase_1" to PhaseKind.SHORT_BREAK)))
    ck(!C.extends(legacy,start));ck(!C.extends(start,legacy))
    for(i in 1..100)for(complete in listOf(true,false)){
        var ledger=if(complete)start else legacy
        repeat(8){
            val id=L.fresh(ledger,"future-$i")
            val p=base+pose(id);val grown=L.advance(ledger,base,p).ledger!!
            ck(C.extends(ledger,grown));ck(decode(encode(grown),p)==grown)
            val shrunk=L.advance(grown,p,base).ledger!!
            ck(C.extends(grown,shrunk));ck(!C.extends(shrunk,grown));ck(!C.extends(shrunk,ledger))
            ck(C.known(shrunk,base,listOf(id to PhaseKind.POSE)))
            val b=encode(shrunk);val restored=decode(b,base)!!
            ck(restored==shrunk);ck(id in restored.issued&&id !in restored.active)
            ck(L.fresh(restored,"future-$i")!=id);ck(!L.advance(restored,base,p).ready)
            ck(rejects{decode(b.copyOf(b.size-1),base)});truncated++
            ck(rejects{decode(b,p)});ck(encode(restored).contentEquals(b))
            ledger=restored;rounds++
        }
    }
    println("rounds=$rounds truncated=$truncated assertions=$checks")
}
