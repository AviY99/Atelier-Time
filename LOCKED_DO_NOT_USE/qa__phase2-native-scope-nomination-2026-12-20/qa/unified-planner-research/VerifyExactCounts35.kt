package atelier.research.unified
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.AlternatingDomain as D

fun main(){
    var cases=0;var oldLayouts=0;var newLayouts=0;var witnesses=0;var comparisons=0
    for(mode in U.Mode.entries)for(lead in listOf(false,true))for(nominal in listOf(300L,900L,1500L))
    for(ordinary in listOf(180L,300L))for(specialCount in 1..2)for(seconds in listOf(1800L,2700L,3600L)){
        val head=if(seconds==2700L)listOf(U.Phase("fixed-opening",C.Kind.POSE,180,source=C.Source.OPENING,modeAdjustable=false),
            U.Phase("fixed-rest",C.Kind.SHORT_BREAK,300))else emptyList()
        val specials=(1..specialCount).map{i->D.Special("s$i",600L,true,i,
            if(i==2&&seconds==2700L)setOf(2,3)else null)}
        val request=D.Request(seconds,ordinary,head,emptyList(),specials,emptyMap(),emptyMap(),
            {i->"p$i"},{i->"r$i"},500000,lead)
        val old=D.generate(request);val fast=D.generate(request.copy(exactCountFeasible={n,w->CleanDomain35.exactCount(n,w,mode,nominal,1,3)}))
        check(old.status=="COMPLETE"&&fast.status=="COMPLETE")
        val c=U.Context(seconds,nominal,mode,num=1,den=3,totalOrdinals=specialCount,budget=500000)
        fun solve(d:D.Domain,p:U.Policy,scope:ExactExposure33?,profiles:Boolean):List<U.Plan>{
            val r=U.solve(c.copy(policy=p),d.topologies,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope,
                topologyWinners=profiles,profileWinners=profiles,directProfiles=false)
            check(r.status=="COMPLETE");return r.points.mapNotNull{it.plan}
        }
        val a=solve(old,U.Policy.MODE,null,true);val b=solve(fast,U.Policy.MODE,null,true)
        check(a==b){"count pruning changed all-exposure witness set: $mode $lead $nominal $ordinary $specialCount $seconds"}
        witnesses+=a.size;comparisons++
        val scopes=a.map{ExactExposure33.key(it)}.distinct().let{listOfNotNull(it.firstOrNull(),it.lastOrNull()).distinct()}
        for(k in scopes){
            val sc=ExactExposure33(k.increased,k.unverified,k.relations,false)
            check(solve(old,U.Policy.PLACEMENT,sc,false)==solve(fast,U.Policy.PLACEMENT,sc,false))
            comparisons++
        }
        cases++;oldLayouts+=old.topologies.size;newLayouts+=fast.topologies.size
    }
    println("exact_count_differential inputs=$cases comparisons=$comparisons original_layouts=$oldLayouts retained_layouts=$newLayouts exact_witnesses=$witnesses mismatches=0")
}
