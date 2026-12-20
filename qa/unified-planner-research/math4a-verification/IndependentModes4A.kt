package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.StructuralFrontier4A as F

/** The single approved V4 independence case, with fixed expected outputs
 * derived in PHASE2_4A_V4_INDEPENDENT_PLANNING_MODES_2026_12_20.md.
 * Exactly two independent engine calls; no alternate solver or enumeration. */
internal object IndependentModes4A {
    private const val Pn=900L
    private const val B=300L
    private const val total=3420L
    private fun eq(actual:Any?,expected:Any?,label:String){
        check(actual==expected){"$label expected=$expected actual=$actual"}
    }
    private fun utility(ds:List<Long>):Z=ds.fold(Z.ZERO){s,d->
        val q=(Pn-kotlin.math.abs(d-Pn)).coerceAtLeast(0L)
        s+Z.valueOf(q).pow(3)*Z.valueOf(4*Pn-3*q)
    }
    private fun verify(q:R.Boundary,ranked:D.Ranked,r:F.Result,expected:List<Long>,prefix:Int,label:String){
        eq(r.status,F.Status.SELECTED,"$label status")
        val selected=checkNotNull(r.selected)
        val phases=checkNotNull(r.selectedPhases)
        val lengths=phases.filter{it.regular}.map{it.seconds}
        eq(lengths,expected,"$label durations")
        eq(selected.count,expected.size,"$label selected count")
        eq(selected.slots,emptyList<Int>(),"$label no Special")
        eq(lengths.takeWhile{it==Pn}.size,prefix,"$label nominal prefix")
        eq(phases.sumOf{it.seconds},total,"$label exact budget")
        eq(R.matches(q,phases),true,"$label exact legal receipt")
        eq(r.relation.containsFrontier(selected),true,"$label frontier membership")
        eq(r.relation.containsFinal(selected),true,"$label final membership")
        eq(ranked.quality,true,"$label ending quality")
        eq(ranked.numerator*Z.valueOf(Pn).pow(4),utility(expected)*ranked.denominator,"$label independent utility")
        println("$label SELECTED n=${selected.count} durations=$lengths ell=$prefix U=${ranked.numerator}/${ranked.denominator}")
    }
    @JvmStatic fun main(args:Array<String>){
        require(args.isEmpty())
        val b=M.Budget(total,0L,Pn,B,false,emptyList())
        val q=R.Boundary(b,M.EndingRule(M.Ending.EVEN),emptyList(),emptyList(),emptyList(),
            (1..b.N).map{"w$it"},(1..(b.N-1)).map{"b$it"},1..b.N,
            approvedRisk=emptyMap(),approvedRelations=emptySet(),receipt=R.Receipt(emptySet(),emptySet()))
        val ctx=F.Context(freshEditor=false,automaticPlacement=false)
        val c=P.Coordinates(1000L,0L,0L,total*1000L,0,P.Context.RUNTIME,ordinals=emptyMap())
        val slices=listOf(D.Slice("independence",q,c))
        println("INDEPENDENT START total=$total nominal=$Pn rest=$B counts=1..${b.N}")
        // Preserve runs FIRST. It has no Optimize result to consume.
        val p=D.preserve(slices,ctx) as? D.Preserve.Ready?:error("Independent Preserve not ready")
        eq(p.nominalPrefix,2,"Preserve globally maximal prefix")
        verify(q,p,D.nominate(p,ctx),listOf(900L,900L,360L,360L),2,"PRESERVE")
        val o=D.optimize(slices) as? D.Optimize.Ready?:error("Optimize not ready")
        verify(q,o,D.nominate(o,ctx),listOf(940L,940L,940L),0,"OPTIMIZE")
        check(utility(listOf(940L,940L,940L))>utility(listOf(900L,900L,360L,360L)))
        println("INDEPENDENT PASS: Preserve chosen before Optimize; distinct n, same laws and utility")
    }
}
