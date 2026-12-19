package atelier.research.unified
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.AlternatingDomain as D
import java.math.BigInteger as B

/** Independent full original Kotlin solver checks the exact minimum frontier
 * including every tied slot path AND total accepted raw witness count. */
fun main(){
    var inputs=0;var layouts=0L;var all=0L;var optimal=0L;var ties=0;var nodes=0L
    for(mode in U.Mode.entries)for(lead in listOf(false,true))for(nominal in listOf(300L,900L,1500L))
    for(ordinary in listOf(300L,360L))for(specialCount in 1..3)for(seconds in listOf(2400L,3600L,5400L)){
        val head=if(seconds==3600L)listOf(U.Phase("fixed-opening",C.Kind.POSE,180,source=C.Source.OPENING,modeAdjustable=false),
            U.Phase("fixed-rest",C.Kind.SHORT_BREAK,300,modeAdjustable=false))else emptyList()
        val specials=(1..specialCount).map{i->D.Special("s$i",600L,true,i,if(i==2&&seconds==3600L)setOf(2,3)else null)}
        val req=D.Request(seconds,ordinary,head,emptyList(),specials,emptyMap(),emptyMap(),
            {i->"p$i"},{i->"r$i"},500000,lead)
        val baseline=D.generate(req)
        check(baseline.status=="COMPLETE")
        // Native adapter assigns ordinary IDs by ordinary order, not slot.
        val domain=baseline.topologies.map{t->var i=0;t.copy(phases=t.phases.mapIndexed{index,p->
            if(index>=head.size&&p.kind==C.Kind.SHORT_BREAK)p.copy(id="r"+(++i))else p})}
        val ctx=U.Context(seconds,nominal,mode,num=1,den=3,netBefore=-1000,grossBefore=7323,grossTotal=seconds*1000+7323,
            totalOrdinals=specialCount,forecast=if(specialCount==1)300000L else null,runtime=true,scoreScale=1000,budget=500000)
        val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
        val old=U.solve(ctx,domain,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope,
            topologyWinners=true,profileWinners=true,directProfiles=false)
        check(old.status=="COMPLETE")
        val raw=old.points.mapNotNull{pt->pt.plan}
        val expected=raw.groupBy{p->p.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds}}.values.flatMap{g->
            val best=g.minWithOrNull(compareBy({it.score.net},{it.score.joint}))!!
            g.filter{it.score.net==best.score.net&&it.score.joint==best.score.joint}.also{if(it.size>1)ties++}
        }.toSet()
        val fast=CleanSlotDP35.solve(ctx,req,emptyList())
        check(fast.status=="COMPLETE"&&fast.allWitnesses==B.valueOf(raw.size.toLong())&&fast.witnesses.map{it.plan}.toSet()==expected){
            "clean slot DP mismatch mode=$mode lead=$lead nominal=$nominal ordinary=$ordinary specials=$specialCount seconds=$seconds full=${raw.size} counted=${fast.allWitnesses} expected=${expected.size} fast=${fast.witnesses.size} status=${fast.status} missing=${(expected-fast.witnesses.map{it.plan}.toSet()).firstOrNull()} extra=${(fast.witnesses.map{it.plan}.toSet()-expected).firstOrNull()}"
        }
        inputs++;layouts+=domain.size;all+=raw.size;optimal+=expected.size;nodes+=fast.nodes
    }
    // Deliberate symmetry: a genuine Special between equal nominal
    // poses has two mirror placements at slots 1/2 for a 3-pose plan.
    // Net and gross errors coincide, forecast shift need not.
    for(nominal in listOf(300L,900L,1500L))for(ordinary in listOf(300L,600L)){
        val special=ordinary+300;val seconds=3*nominal+ordinary+special
        val req=D.Request(seconds,ordinary,emptyList(),emptyList(),
            listOf(D.Special("s",special,true,1)),emptyMap(),emptyMap(),{i->"p$i"},{i->"r$i"},500000,exactCount=3)
        val c=U.Context(seconds,nominal,U.Mode.EVEN,totalOrdinals=1,forecast=nominal,runtime=true,budget=500000)
        val base=D.generate(req)
        val ds=base.topologies.map{t->var i=0;t.copy(phases=t.phases.map{if(it.kind==C.Kind.SHORT_BREAK)it.copy(id="r"+(++i))else it})}
        val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
        val old=U.solve(c,ds,emptyList(),U.Risk.ANY,U.Structure.ANY,exactScope=scope,topologyWinners=true,profileWinners=true,directProfiles=false)
        val raw=old.points.mapNotNull{it.plan}
        val fast=CleanSlotDP35.solve(c,req,emptyList())
        check(old.status=="COMPLETE"&&raw.size==2&&raw[0].score.net==raw[1].score.net&&raw[0].score.joint==raw[1].score.joint&&
            raw[0].score.shift!=raw[1].score.shift&&fast.status=="COMPLETE"&&fast.allWitnesses==B.TWO&&
            fast.witnesses.map{it.plan}.toSet()==raw.toSet()){"symmetric tie lost nominal=$nominal ordinary=$ordinary"}
        inputs++;layouts+=ds.size;all+=raw.size;optimal+=raw.size;ties++;nodes+=fast.nodes
    }
    println("clean_slot_dp_differential inputs=$inputs original_layouts=$layouts all_accepted=$all optimal_witnesses=$optimal tied_profile_groups=$ties dp_nodes=$nodes mismatches=0")
}
