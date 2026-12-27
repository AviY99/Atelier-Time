package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import kotlin.random.Random

/** Synthetic identity transitions using the exact D168 native model. Not timer
 * actions, scheduling feasibility, actual history or checkpoint IO tests. */
fun main(){
    var checks=0;var transitions=0;var restores=0;var retired=0;var stale=0
    fun ck(ok:Boolean){checks++;check(ok){"assertion $checks"}}
    fun pose(id:String,n:Int=1)=SchedulePhase(id,PhaseKind.POSE,0,60,n,PoseSource.REGULAR)
    fun rest(id:String,n:Int=1)=SchedulePhase(id,PhaseKind.SHORT_BREAK,0,300,breakOrdinal=n)
    fun schedule(p:List<SchedulePhase>):List<SchedulePhase>{var s=0;var n=0;var b=0;return p.map{v->
        val end=s+v.durationSeconds;v.copy(startSeconds=s,endSeconds=end,poseNumber=if(v.kind==PhaseKind.POSE)++n else null,breakOrdinal=if(v.kind==PhaseKind.SHORT_BREAK)++b else null).also{s=end}}}
    val seed=schedule(listOf(pose("phase_1"),rest("phase_2"),pose("phase_3")))
    ck(!L.start(seed+seed.first()).ready)
    val initial=L.start(seed).ledger!!
    val p=L.fresh(initial,"unified-special-pose-3");val b=L.fresh(initial,"unified-special-rest-2")
    val expanded=schedule(seed+rest(b)+pose(p))
    val committed=L.advance(initial,seed,expanded).ledger!!
    ck(p !in initial.issued&&b !in initial.issued);ck(p in committed.issued&&b in committed.issued)
    val shrunk=L.advance(committed,expanded,seed).ledger!!
    ck(p in shrunk.issued&&p !in shrunk.active)
    ck(!L.advance(shrunk,seed,expanded).ready)
    ck(!L.advance(shrunk,expanded,seed).ready)
    ck(L.fresh(shrunk,p)=="$p-new");ck(L.fresh(shrunk,p,setOf("$p-new"))=="$p-new-new")
    ck(!L.advance(shrunk,seed,seed.map{if(it.id=="phase_1")it.copy(kind=PhaseKind.SHORT_BREAK,poseSource=null)else it}).ready)
    ck(!L.advance(shrunk,seed,seed+seed.first()).ready)
    ck(!L.restore(shrunk.issued-seed.first().id,seed,true).ready)
    ck(!L.restore(shrunk.issued+mapOf("unknown" to null),seed,true).ready)
    val migrated=L.bootstrap(seed,expanded,setOf("historical-only")).ledger!!
    ck(!migrated.completeFromStart);ck("historical-only" in migrated.issued)
    ck(L.fresh(migrated,"historical-only")!="historical-only")
    ck(!L.advance(migrated,expanded,expanded+pose("historical-only")).ready)
    ck(L.restore(migrated.issued,expanded,false).ledger==migrated)
    // Reentry identity is retained even when new attempt length changes.
    val changed=seed.map{if(it.id=="phase_3")it.copy(endSeconds=it.endSeconds+60)else it}
    ck(L.advance(initial,seed,changed).ledger==initial)
    // A mutable caller cannot rewrite ledger state after restore.
    val supplied=LinkedHashMap(shrunk.issued);val recovered=L.restore(supplied,seed,true,shrunk.collapses).ledger!!
    supplied.clear();ck(recovered==shrunk)
    try{(recovered.issued as MutableMap).clear();error("mutable ledger")}catch(e:UnsupportedOperationException){ck(true)}
    // Independent set oracle over repeated grow/shrink/restore sequences.
    val random=Random(3117)
    repeat(96){
        var active=seed;var ledger=L.start(active).ledger!!;val issued=active.map{it.id}.toMutableSet()
        repeat(120){
            val prev=ledger;val old=active;val oldIds=active.map{it.id}.toSet()
            val oldIssued=issued.toSet()
            val candidate=when{
                active.size<=3||active.size<15&&random.nextBoolean()->{
                    val slot=(active.size+1)/2
                    fun oracle(stem:String):String{var id=stem;while(id in issued)id+="-new";return id}
                    val restStem="unified-special-rest-$slot";val poseStem="unified-special-pose-$slot"
                    val ri=L.fresh(ledger,restStem);val pi=L.fresh(ledger,poseStem)
                    ck(ri==oracle(restStem)&&pi==oracle(poseStem));ck(pi==L.fresh(ledger,poseStem))
                    schedule(active+rest(ri)+pose(pi))
                }
                else->schedule(active.dropLast(2))
            }
            val futureIds=candidate.map{it.id}.toSet();val new=futureIds-oldIds
            ck(new.none{it in oldIssued});ck(ledger==prev&&ledger.issued.keys==oldIssued)
            ledger=L.advance(ledger,active,candidate).ledger!!;active=candidate;transitions++
            issued.addAll(new);ck(ledger.issued.keys==issued);ck(ledger.active.keys==futureIds);ck(ledger.completeFromStart)
            val removed=oldIds-futureIds
            if(removed.isNotEmpty()){
                retired+=removed.size
                ck(!L.advance(ledger,active,old).ready)
                ck(!L.advance(ledger,old,candidate).ready);stale++
            }
            if(random.nextInt(4)==0){
                val restored=L.restore(LinkedHashMap(ledger.issued),active,ledger.completeFromStart,ledger.collapses).ledger!!
                ck(restored==ledger);ledger=restored;restores++
            }
        }
    }
    println("chains=96 transitions=$transitions retired=$retired restore_values=$restores stale_rejections=$stale assertions=$checks")
}

