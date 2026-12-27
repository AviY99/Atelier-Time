package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.AlternatingDomain as D

/** Compare every completed accepted exact topology/profile witness against
 * the literal original unpruned domain on diverse small real Kotlin inputs.
 * This is not a simulation of the timer or a large-domain coverage claim. */
fun main(){
    var checks=0;var cases=0;var total=0;var retained=0;var witnesses=0
    for(mode in U.Mode.entries)for(lead in listOf(false,true))for(nominal in listOf(300L,900L,1500L))
        for(ordinary in listOf(180L,300L))for(specialCount in 1..2)for(seconds in listOf(1800L,2700L,3600L)){
        val specials=(1..specialCount).map{i->D.Special("s$i",600L,true,i,
            if(i==2&&seconds==2700L)setOf(2,3)else null)}
        val request=D.Request(seconds,ordinary,emptyList(),emptyList(),specials,emptyMap(),emptyMap(),
            {i->"p$i"},{i->"r$i"},500000,lead)
        val baseline=D.generate(request)
        val filtered=D.generate(request.copy(cleanSlotLimit={n,w->CleanDomain35.slotLimit(n,w,mode,nominal,1,2)}))
        check(baseline.status=="COMPLETE"&&filtered.status=="COMPLETE")
        fun solve(domain:D.Domain):List<U.Plan>{
            val c=U.Context(seconds,nominal,mode,totalOrdinals=specialCount,budget=500000)
            val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
            val result=U.solve(c,domain.topologies,emptyList(),U.Risk.ANY,U.Structure.ANY,
                exactScope=scope,topologyWinners=true,profileWinners=true)
            check(result.status=="COMPLETE")
            return result.points.mapNotNull{it.plan}
        }
        val a=solve(baseline);val b=solve(filtered)
        check(a==b){"clean generator lost/changed exact witness mode=$mode lead=$lead nominal=$nominal ordinary=$ordinary specials=$specialCount seconds=$seconds baseline=${a.size} filtered=${b.size}"}
        checks++;cases++;total+=baseline.topologies.size;retained+=filtered.topologies.size;witnesses+=a.size
    }
    println("clean_domain_differential cases=$cases identical=$checks unpruned_layouts=$total retained_layouts=$retained accepted_witnesses=$witnesses mismatches=0")
}
