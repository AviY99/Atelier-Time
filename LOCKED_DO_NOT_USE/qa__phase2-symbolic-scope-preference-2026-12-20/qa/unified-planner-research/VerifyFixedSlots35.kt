package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import kotlin.random.Random

/** Differential proof check: complete domains only, flag off/on for identical inputs.
 * Fixed budgets here are test resource guards, not product limitations. */
fun main(){
    val rng=Random(3502026)
    var oldSteps=0L;var newSteps=0L;var checked=0;var empty=0;var topologies=0L
    fun compare(r:AlternatingDomain.Request){
        System.setProperty("atelier.research.fixedSlots35","false")
        val old=AlternatingDomain.generate(r)
        System.setProperty("atelier.research.fixedSlots35","true")
        val fresh=AlternatingDomain.generate(r)
        check(old.status=="COMPLETE"&&fresh.status=="COMPLETE"){"incomplete test case ${checked}"}
        check(old.topologies==fresh.topologies){"domain discrepancy at case ${checked}, request=${r}, old=${old.topologies.size}, new=${fresh.topologies.size}"}
        oldSteps+=old.steps;newSteps+=fresh.steps;topologies+=fresh.topologies.size
        if(fresh.topologies.isEmpty())empty++
        checked++
    }
    repeat(10000){i->
        val leading=rng.nextBoolean()
        val first=if(leading)0 else 1
        val ordinary=rng.nextInt(30,151).toLong()
        val specials=(0 until rng.nextInt(0,5)).map{j->AlternatingDomain.Special("s$j",rng.nextInt(1,300).toLong(),rng.nextBoolean(),j+1,setOf(rng.nextInt(first,first+8)))}
        val withFixed=i%4!=0
        val fw=if(withFixed&&rng.nextBoolean())mapOf(rng.nextInt(1,9) to U.Phase("fixed-work",C.Kind.POSE,rng.nextInt(60,400).toLong(),source=C.Source.REGULAR))else emptyMap()
        val fr=if(withFixed&&rng.nextBoolean())mapOf(rng.nextInt(first,first+8) to U.Phase("fixed-rest",C.Kind.SHORT_BREAK,rng.nextInt(1,300).toLong()))else emptyMap()
        val cleanLimit:((Int,Long)->Int?)?=if(!withFixed&&rng.nextBoolean())({n,_->if(n%4==0)null else n-2})else null
        val countFeasible:((Int,Long)->Boolean)?=if(!withFixed&&rng.nextBoolean())({n,w->(n+w)%3!=0L})else null
        val prefix=if(i%7==0) listOf(U.Phase("prefix",C.Kind.POSE,60,source=C.Source.REGULAR))else emptyList()
        val suffix=if(i%9==0) listOf(U.Phase("suffix",C.Kind.SHORT_BREAK,30))else emptyList()
        compare(AlternatingDomain.Request(rng.nextInt(0,2200).toLong(),ordinary,prefix,suffix,specials,fw,fr,{"w$it"},{"r$it"},1000000,leading,if(rng.nextBoolean())rng.nextInt(1,14)else null,cleanLimit,countFeasible))
    }
    for(leading in listOf(false,true))for(seconds in listOf(0L,1L,59L,60L,61L,120L,3600L))compare(AlternatingDomain.Request(seconds,60,emptyList(),emptyList(),emptyList(),emptyMap(),emptyMap(),{"w$it"},{"r$it"},1000000,leading))
    println("FIXED_SLOT_DOMAIN_EQUIVALENT cases=$checked empty=$empty topologies=$topologies old_steps=$oldSteps new_steps=$newSteps")
}
