package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import kotlin.random.Random
import java.math.BigInteger as B

/** A single focused differential of actual original direct exact solver vs
 * compact arithmetic prefix range and indexed vector lookup. Includes the
 * fixed ordinal family used by Resume/manual; no native Android claim. */
fun main(){
    val rand=Random(351523)
    var cases=0;var topologies=0;var points=0;var accepted=0;var checks=0
    var skippedPrefixes=0L
    repeat(1600){
        val n=rand.nextInt(1,200);val p=rand.nextLong(60,2500);val w=rand.nextLong(0,p*n+500)
        val reference=(0 until n).filter{k->B.valueOf(w)-B.valueOf(p)*B.valueOf(k.toLong())>=B.valueOf(60L*(n-k))}
        val limit=U.feasibleEvenPrefixLimit(n,w,p)
        check(reference==(0..limit).toList())
        skippedPrefixes+=n-reference.size;checks++
    }
    System.setProperty("atelier.research.fixedSlots35","true")
    System.setProperty("atelier.research.countArithmetic35","true")
    repeat(240){i->
        val leading=i%2==0;val manual=i%4!=0
        val sp=if(i%5==0)emptyList()else listOf(AlternatingDomain.Special("genuine",rand.nextLong(300,801),true,1,
            if(manual)setOf(rand.nextInt(if(leading)0 else 1,4))else null))
        val p=if(i%11==0)60L else rand.nextLong(60,1701)
        val seconds=rand.nextLong(60,3500)
        val b=rand.nextLong(150,401)
        val prefix=if(i%3==0)listOf(U.Phase("protected-work",C.Kind.POSE,60,source=C.Source.REGULAR,modeAdjustable=false))else emptyList()
        val suffix=if(i%7==0)listOf(U.Phase("summary",C.Kind.SUMMARY,60))else emptyList()
        val domain=AlternatingDomain.generate(AlternatingDomain.Request(seconds,b,prefix,suffix,sp,emptyMap(),emptyMap(),{"p$it"},{"r$it"},1000000,leading))
        check(domain.status=="COMPLETE")
        val mode=U.Mode.values()[i%3]
        val c=U.Context(seconds,p,mode,2,3,totalOrdinals=sp.size,budget=1000000)
        val before=if(i%2==0)emptyList()else domain.topologies.firstOrNull()?.phases?.map{C.Phase(it.id,it.kind,it.lo,it.source,it.genuine)}?:emptyList()
        val risk=U.Risk.values()[i%3];val structure=U.Structure.values()[(i/3)%3]
        val pw=i%2==0
        val scope=if(pw)null else ExactExposure33(emptySet(),emptySet(),emptySet(),false)
        fun solve(enabled:Boolean):U.Result{
            System.setProperty("atelier.research.fixedProfileArithmetic35",enabled.toString())
            return U.solve(c,domain.topologies,before,risk,structure,exactScope=scope,topologyWinners=true,profileWinners=pw,directProfiles=true)
        }
        val old=solve(false);val fresh=solve(true)
        check(old.status=="COMPLETE"&&fresh.status=="COMPLETE"){"incomplete case $i"}
        check(old==fresh){"direct exact mismatch case=$i mode=$mode before=${before.size} layouts=${domain.topologies.size}; nodes ${old.nodes}/${fresh.nodes}"}
        cases++;topologies+=domain.topologies.size;points+=fresh.points.size;accepted+=fresh.points.count{it.plan!=null}
    }
    println("FIXED_PROFILE_ARITHMETIC_EQUIVALENT range_checks=$checks omitted_impossible_prefixes=$skippedPrefixes solver_cases=$cases ordered_topologies=$topologies points=$points witnesses=$accepted")
}
