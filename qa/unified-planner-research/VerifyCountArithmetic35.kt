package atelier.research.unified

import kotlin.random.Random
import atelier.research.unified.UnifiedSearch as U
import atelier.research.consent.ScopedConsent as C
import java.math.BigInteger as B

/** Single focused differential gate. Actual original vector functions versus
 * formula; no Android/native timer, repeated shards, or broad replay. */
fun main(){
    System.setProperty("atelier.research.countArithmetic35","true")
    var cases=0;var feasible=0;var clean=0
    fun compare(n:Int,w:Long,p:Long,mode:U.Mode,num:Long,den:Long){
        val expected=CleanDomain35.exactCountVector(n,w,mode,p,num,den)
        val expectedLimit=CleanDomain35.slotLimitVector(n,w,mode,p,num,den)
        val actual=CleanDomain35.exactCount(n,w,mode,p,num,den)
        val limit=CleanDomain35.slotLimit(n,w,mode,p,num,den)
        check(expected==actual&&expectedLimit==limit){"n=$n W=$w P=$p mode=$mode ratio=$num/$den count=$expected/$actual limit=$expectedLimit/$limit"}
        cases++;if(actual)feasible++;if(limit!=null)clean++
    }
    // Exact boundaries, including nominal > 25min (score/exposure only,
    // not a new legal cap), min60, integer remainder, and above nominal.
    for(n in 1..12)for(p in listOf(60L,61L,120L,300L,840L,1499L,1500L,1501L,1800L))
        for(w in setOf(0L,60L*n-1,60L*n,60L*n+1,p*n-1,p*n,p*n+1,1500L*n-1,1500L*n,1500L*n+1,p*(n-1)+59,p*(n-1)+60))
            if(w>=0)for(mode in U.Mode.values())compare(n,w,p,mode,2,3)
    val rng=Random(350441)
    repeat(3500){
        val n=rng.nextInt(1,81)
        val p=rng.nextLong(60,7201)
        val den=rng.nextLong(2,10000);val num=rng.nextLong(1,den)
        val w=when(it%5){0->rng.nextLong(0,60L*n+100);1->rng.nextLong(0,1500L*n+1000);2->maxOf(0,p*n+rng.nextLong(-2L*n,2L*n+1));3->rng.nextLong(0,p*n+1200);else->rng.nextLong(0,43201)}
        compare(n,w,p,U.Mode.values()[it%3],num,den)
    }
    // Extreme valid arithmetic inputs: no vectors materialized.
    check(CleanDomain35.exactCount(Int.MAX_VALUE,Long.MAX_VALUE,U.Mode.EVEN,1500,1,2))
    check(CleanDomain35.slotLimit(Int.MAX_VALUE,60L*Int.MAX_VALUE,U.Mode.EVEN,1500,1,2)==0)
    // Existing direct fixed vector/ordinary count generator is kept;
    // comparing exact topology sequences across both flags is meaningful.
    var domains=0;var layouts=0
    repeat(210){i->
        val lead=i%2==0
        val fixed=if(i%3==0)listOf(AlternatingDomain.Special("sp",300L,true,1,setOf(if(lead)0 else 1))) else emptyList()
        val w=rng.nextLong(0,2800);val p=rng.nextLong(60,1700);val mode=U.Mode.values()[i%3]
        val cleanOnly=i%2==0
        fun generate(on:Boolean):AlternatingDomain.Domain{
            System.setProperty("atelier.research.countArithmetic35",on.toString())
            return AlternatingDomain.generate(AlternatingDomain.Request(w,300,emptyList(),emptyList(),fixed,emptyMap(),emptyMap(),{"p$it"},{"r$it"},1000000,lead,
                cleanSlotLimit=if(cleanOnly)({n,x->CleanDomain35.slotLimit(n,x,mode,p,2,3)})else null,
                exactCountFeasible={n,x->CleanDomain35.exactCount(n,x,mode,p,2,3)}))
        }
        val a=generate(false);val d=generate(true)
        check(a.status=="COMPLETE"&&d.status=="COMPLETE"&&a.topologies==d.topologies){"ordered topology case $i"}
        domains++;layouts+=d.topologies.size
    }
    println("COUNT_ARITHMETIC_EQUIVALENT cases=$cases feasible=$feasible clean=$clean domains=$domains ordered_layouts=$layouts extreme=2")
}
