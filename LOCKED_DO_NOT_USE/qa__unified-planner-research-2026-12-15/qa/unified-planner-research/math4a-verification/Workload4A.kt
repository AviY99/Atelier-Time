package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.StructuralFrontier4A as F

/** Exactly the eight predeclared workload inputs. One selected strategy
 * + nominate per isolated process (V4 independent Preserve).
 * No random generation, alternative solver, or retries. */
private data class Workload(val minutes:Int,val n:Int,val m:Int,val runtime:Boolean,val strategy:F.Strategy)
private val cases=listOf(
    Workload(60,3,1,false,F.Strategy.OPTIMIZE),
    Workload(60,3,2,true,F.Strategy.OPTIMIZE),
    Workload(120,6,1,false,F.Strategy.OPTIMIZE),
    Workload(120,6,2,true,F.Strategy.PRESERVE),
    Workload(240,12,2,false,F.Strategy.OPTIMIZE),
    Workload(240,12,3,true,F.Strategy.OPTIMIZE),
    Workload(600,30,3,false,F.Strategy.OPTIMIZE),
    Workload(600,30,4,true,F.Strategy.PRESERVE)
)
private const val nominal=900L
private const val rest=300L
private fun eq(v:Any?,expected:Any?,label:String) {
    check(v==expected){"$label expected=$expected actual=$v"}
}
private fun utility(ds:List<Long>):Z=ds.fold(Z.ZERO){acc,d->
    val p=Z.valueOf(nominal)
    val q=Z.valueOf((nominal-kotlin.math.abs(d-nominal)).coerceAtLeast(0L))
    acc+q.pow(3)*(p*Z.valueOf(4)-q*Z.valueOf(3))
}
/** Fixed-count editor cases have a mathematically known n*P^4 optimum
 * (all lengths P). Each gross absolute-error term is affine in j before
 * abs; its nearest integer minimum, earlier on exact equality, is direct.
 * The resulting slots are strictly ordered in the four predeclared cases. */
private fun editorSlots(w:Workload,sp:List<M.Special>):List<Int>{
    val f=(w.m+1).toLong()
    var premium=0L
    return sp.mapIndexed{i,v->
        val target=2L*w.minutes*60*(i+1)+f*(2*rest-2*premium-v.seconds)
        val slope=2*f*(nominal+rest)
        val j=((2*target+slope-1)/(2*slope)).toInt().coerceIn(1,w.n-1)
        premium+=v.seconds-rest
        j
    }.also{check(it.zipWithNext().all{(x,y)->x<y})}
}
fun main(args:Array<String>){
    val id=args.single().toInt()
    val w=cases[id-1];val total=w.minutes*60L
    val sp=(1..w.m).map{M.Special("s$it",rest+300L/w.m,true,it)}
    val b=M.Budget(total,0L,nominal,rest,false,sp)
    val counts=if(w.runtime)1..b.N else w.n..w.n
    val q=R.Boundary(b,M.EndingRule(M.Ending.EVEN),emptyList(),emptyList(),emptyList(),
        (1..b.N).map{"w$it"},(1..(b.N-1-sp.size).coerceAtLeast(0)).map{"b$it"},counts,
        approvedRisk=emptyMap(),approvedRelations=emptySet(),receipt=R.Receipt(emptySet(),emptySet()))
    val scale=if(w.runtime)1000L else 1L
    val c=P.Coordinates(scale,if(w.runtime)120000L else 0L,0L,total*scale,w.m,
        if(w.runtime)P.Context.RUNTIME else P.Context.EDITOR,
        ordinals=sp.associate{it.id to requireNotNull(it.ordinal)})
    val ctx=F.Context(freshEditor=!w.runtime,automaticPlacement=true)
    println("WORKLOAD $id START minutes=${w.minutes} special=${w.m} mode=${w.strategy} context=${c.context} counts=$counts")
    val start=System.nanoTime()
    try{
        val slices=listOf(D.Slice("workload",q,c))
        val ranked:D.Ranked=when(w.strategy){
            F.Strategy.OPTIMIZE->D.optimize(slices) as? D.Optimize.Ready
                ?:error("Expected nonempty Optimize domain (nominal construction is legal)")
            F.Strategy.PRESERVE->D.preserve(slices,ctx) as? D.Preserve.Ready
                ?:error("Expected nonempty independent Preserve domain")
        }
        val tRank=(System.nanoTime()-start)/1_000_000
        println("${w.strategy}_READY ms=$tRank U=${ranked.numerator}/${ranked.denominator} ell=${ranked.nominalPrefix}")
        if(!w.runtime)eq(ranked.numerator,Z.valueOf(nominal).pow(4)*Z.valueOf(w.n.toLong()),"exact nominal utility")
        val result=D.nominate(ranked,ctx)
        val elapsed=(System.nanoTime()-start)/1_000_000
        when(result.status){
            F.Status.SELECTED->{
                val selected=requireNotNull(result.selected)
                val phases=requireNotNull(result.selectedPhases)
                eq(phases.sumOf{it.seconds},total,"budget")
                eq(R.matches(q,phases),true,"approved receipt (including A/B and 25/5)")
                val regular=phases.filter{it.regular}.map{it.seconds}
                eq(regular.size,selected.count,"count")
                eq(phases.filter{it.kind==M.PhaseKind.SPECIAL}.map{it.id to it.seconds},sp.map{it.id to it.seconds},"special identities and lengths")
                eq(result.relation.containsFrontier(selected),true,"frontier witness")
                eq(result.relation.containsFinal(selected),true,"final witness")
                eq(utility(regular)*ranked.denominator,ranked.numerator*Z.valueOf(nominal).pow(4),"independent materialized score")
                if(w.strategy==F.Strategy.PRESERVE)
                    eq(regular.takeWhile{it==nominal}.size,ranked.nominalPrefix,"independent nominal prefix")
                if(!w.runtime){
                    eq(regular,List(w.n){nominal},"nominal duration vector")
                    eq(selected.slots,editorSlots(w,sp),"direct exact editor minimum and earlier tie")
                }
                println("WORKLOAD $id PASS status=SELECTED ms=$elapsed n=${selected.count} slots=${selected.slots}")
            }
            F.Status.REVIEW->{
                check(w.runtime){"Editor analytical winner must be selected"}
                check(result.reason in setOf("NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED","EXACT_STRUCTURAL_TIE_UNRESOLVED"))
                eq(result.selected,null,"no arbitrary review selection")
                eq(result.selectedPhases,null,"no arbitrary review schedule")
                println("WORKLOAD $id REVIEW ms=$elapsed reason=${result.reason}; no selected plan to verify")
            }
            F.Status.EMPTY->error("Unexpected empty nomination: ${result.reason}")
        }
    }catch(e:Throwable){
        println("WORKLOAD $id FAIL ms=${(System.nanoTime()-start)/1_000_000} reason=${e.message}")
        e.printStackTrace()
        kotlin.system.exitProcess(1)
    }
}
