package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.StructuralFrontier4A as F

/** Authorized fixed 20 cases. No random cases, enumeration, legacy solver,
 * or adaptive retries. Expected durations/slots/decisions were written
 * before execution from the approved formulas. */
private fun z(v:Long)=Z.valueOf(v)
private fun eq(actual:Any?,expected:Any?,label:String){
    if(actual!=expected)error("$label expected=$expected actual=$actual")
}
private fun ratio(a:M.Ratio,n:Long,d:Long,label:String){
    if(a.n*z(d)!=z(n)*a.d)error("$label expected=$n/$d actual=${a.n}/${a.d}")
}
// Independent literal quartic of fixed EXPECTED lengths, not a model call.
private fun expectedU(P:Long,ds:List<Long>):Z=ds.fold(Z.ZERO){s,d ->
    val q=(P-kotlin.math.abs(d-P)).coerceAtLeast(0)
    s+z(q).pow(3)*z(4*P-3*q)
}
private fun q(T:Long,Pn:Long=120,B:Long=60,counts:IntRange,ending:M.Ending=M.Ending.EVEN,
    num:Long=1,den:Long=2,sp:List<M.Special> = emptyList(),
    head:List<R.Phase> = emptyList(),foot:List<R.Phase> = emptyList(),
    receipt:R.Receipt=R.Receipt(emptySet(),emptySet()),leading:Boolean=false):R.Boundary{
    val fixed=(head+foot).sumOf{it.seconds}
    val b=M.Budget(T+fixed,fixed,Pn,B,leading,sp)
    return R.Boundary(b,M.EndingRule(ending,num=num,den=den),head,foot,emptyList(),
        (1..b.N).map{"w$it"},(1..(b.N-1+b.lead-sp.size).coerceAtLeast(0)).map{"b$it"},counts,
        approvedRisk=emptyMap(),approvedRelations=emptySet(),receipt=receipt)
}
private fun solution(q:R.Boundary):ClosedExtraction4A.Solution?{
    return when(val d=R.compile(q)){
        is R.Domain.Alternating->d.model.optimize()
        is R.Domain.Empty->null
        else->error("Unexpected domain $d")
    }
}
private fun verify(q:R.Boundary,n:Int,t:Int,ds:List<Long>,slots:List<Int> = emptyList()):ClosedExtraction4A.Solution{
    val s=solution(q)?:error("Expected legal optimal witness; got empty domain")
    eq(s.uniqueCount,n,"unique optimal n")
    eq(s.witness(n,t,slots),true,"mathematical optimal witness")
    eq(s.durations(n,t),ds,"durations")
    val fixed=(q.head+q.foot).filter{it.utilityIncluded}.map{it.seconds}
    eq(s.utility,expectedU(q.budget.nominal,fixed+ds),"exact numerator")
    val after=R.materialize(q,s,n,t,slots)
    eq(after.sumOf{it.seconds},q.budget.remaining,"budget")
    eq(R.matches(q,after),true,"exact laws and receipt")
    println("n=$n t=$t durations=$ds slots=$slots U=${s.utility}/${s.model.denominator}")
    return s
}
private fun sp(slots:Set<Int>?=null)=M.Special("s1",180,true,1,slots)
private fun coords(q:R.Boundary,runtime:Boolean=false,eta:Long=0):P.Coordinates {
    val scale=if(runtime)1000L else 1L
    return P.Coordinates(scale,eta,0,q.budget.remaining*scale,q.budget.specials.size,
        if(runtime)P.Context.RUNTIME else P.Context.EDITOR,
        ordinals=q.budget.specials.mapNotNull{v->v.ordinal?.let{v.id to it}}.toMap())
}
private fun reference(q:R.Boundary,c:P.Coordinates):P.Reference=
    (P.reference(q,c) as? P.Outcome.Ready)?.relation?:error("Expected complete independent placement reference")
private fun nominate(q:R.Boundary,strategy:F.Strategy,c:P.Coordinates=coords(q),automatic:Boolean=false):F.Result{
    val slices=listOf(D.Slice("fixed-boundary",q,c))
    val ctx=F.Context(freshEditor=c.context==P.Context.EDITOR,automaticPlacement=automatic)
    val ranked:D.Ranked=when(strategy){
        F.Strategy.OPTIMIZE->D.optimize(slices) as? D.Optimize.Ready?:error("Expected Optimize relation")
        F.Strategy.PRESERVE->D.preserve(slices,ctx) as? D.Preserve.Ready?:error("Expected independent Preserve relation")
    }
    return D.nominate(ranked,ctx)
}
private fun selectedWork(r:F.Result,expected:List<Long>){
    eq(r.status,F.Status.SELECTED,"structure status")
    val phases=r.selectedPhases?:error("Missing selected physical sequence")
    eq(phases.filter{it.regular}.map{it.seconds},expected,"selected regular durations")
    println("status=${r.status} witness=${r.selected} phases=${phases.map{it.id to it.seconds}}")
}
fun main(args:Array<String>){
    val id=args.single().toInt()
    require(id in 1..20)
    val start=System.nanoTime()
    println("CASE $id START")
    try {
        when(id){
            // Ending modes, exact second rounding. Fixed n ensures the
            // expected endpoints follow directly from W and the theorem.
            1->verify(q(421,counts=3..3),3,3,listOf(100,100,101))
            2->verify(q(321,counts=2..2),2,2,listOf(130,131))
            3->verify(q(260,counts=2..2,ending=M.Ending.REMAINDER),2,1,listOf(120,80))
            4->verify(q(451,counts=3..3,ending=M.Ending.CUSTOM),3,2,listOf(120,106,105))

            // A/B and exactly quantified 25/5 (not a blanket prohibition).
            5->{
                eq(solution(q(340,counts=2..2,sp=listOf(sp(setOf(1))))),null,"unapproved A")
                println("NO_WITNESS: shortened w1 before genuine s1")
            }
            6->{
                val r=R.Relation(R.Key('A',"w1","s1"),80,180,120)
                verify(q(340,counts=2..2,sp=listOf(sp(setOf(1))),
                    receipt=R.Receipt(emptySet(),setOf(R.RelationChange(r,R.RelationState.NEW)))),2,2,listOf(80,80),listOf(1))
            }
            7->{
                eq(solution(q(330,counts=2..2,ending=M.Ending.CUSTOM,num=1,den=3)),null,"unapproved B 90 then 180")
                println("NO_WITNESS: shortened regular before nominal-or-longer regular")
            }
            8->{
                val head=listOf(R.Phase("protected",M.PhaseKind.POSE,1441))
                val risk=R.Risk("w1",0,1,R.RiskState.NEW_OR_INCREASED)
                verify(q(60,Pn=60,B=300,counts=1..1,head=head,
                    receipt=R.Receipt(setOf(risk),emptySet())),1,1,listOf(60))
            }

            // Independent location: both symmetric ties, Runtime net first,
            // manual location, and exact 8pp relative to a lawful reference.
            9->{
                val b=q(600,counts=3..3,sp=listOf(sp()))
                val r=reference(b,coords(b))
                ratio(r.objective().single(),3,20,"gross reference")
                eq(r.contains(3,1,listOf(1)),true,"left tie")
                eq(r.contains(3,1,listOf(2)),true,"right tie")
                println("gross=3/20 both slots retained")
            }
            10->{
                val b=q(600,counts=3..3,sp=listOf(sp()))
                val r=reference(b,coords(b,true,120000))
                val axes=r.objective();ratio(axes[0],0,1,"net reference");ratio(axes[1],3,20,"joint reference")
                eq(r.contains(3,1,listOf(1)),true,"net first")
                eq(r.contains(3,1,listOf(2)),false,"higher net excluded")
                println("net=0 joint=3/20 slot=1")
            }
            11->{
                val b=q(600,counts=3..3,sp=listOf(sp(setOf(2))))
                val r=reference(b,coords(b))
                ratio(r.objective().single(),3,20,"manual gross")
                eq(r.contains(3,1,listOf(2)),true,"manual kept")
                eq(r.contains(3,1,listOf(1)),false,"manual not relocated")
                println("manual slot=2 gross=3/20")
            }
            12->{
                val b=q(780,counts=4..4,sp=listOf(sp()))
                val r=reference(b,coords(b))
                ratio(r.objective().single(),0,1,"ideal center")
                eq(r.contains(4,1,listOf(2)),true,"centered slot")
                eq(r.contains(4,1,listOf(1)),false,"off-center slot")
                val v=M.Balance(M.Ratio(z(1),z(4)),M.Ratio(z(3),z(13)))
                eq(r.decision(P.Nominal(v,mapOf(1 to v),comparable=true,automatic=true)),P.Decision.PRESENT_ALTERNATIVES,"8pp")
                eq(D.above8pp(M.Ratio(z(8),z(100)),M.Ratio(Z.ZERO,Z.ONE)),false,"8pp inclusive equality")
                println("gross=0 slot=2 alternative requested")
            }

            // Utility / global count and exact tail extraction.
            13->verify(q(780,Pn=60,B=300,counts=1..3),3,1,listOf(60,60,60))
            14->{
                verify(q(180,Pn=180,B=30,counts=1..2),1,1,listOf(180))
                val max=z(120).pow(4)
                eq(M.utilityNumerator(z(120),z(60))*z(16),max*z(5),"half nominal")
                eq(M.utilityNumerator(z(120),z(180))*z(16),max*z(5),"symmetric longer")
            }
            15->{
                val s=verify(q(480,counts=3..3),3,1,listOf(120,120,120))
                eq(s.tailIntervals(3),listOf(1..3),"all equivalent nominal tails")
                println("all exact ties t=1..3")
            }
            16->{
                val s=verify(q(181,Pn=60,B=60,counts=1..2),2,2,listOf(60,61))
                eq(s.contains(2,1),false,"single quality before utility")
                eq(s.tailIntervals(2),listOf(2..2),"quality-filtered tie")
            }

            // Full structural relation incl physical (not encoding) ties.
            17->selectedWork(nominate(q(300,counts=2..2),F.Strategy.OPTIMIZE),listOf(120,120))
            18->selectedWork(nominate(q(421,counts=3..3),F.Strategy.PRESERVE),listOf(120,90,91))
            19->{
                val target=R.Phase("replay",M.PhaseKind.POSE,120,regular=true)
                val reentry=R.Phase("reentry",M.PhaseKind.POSE,120,regular=true)
                val actual=R.Actual(listOf(M.Fragment(M.PhaseKind.POSE,1400)),"replay",20,"reentry",140)
                val b=q(0,counts=0..0,head=listOf(target),foot=listOf(reentry),receipt=R.Receipt(emptySet(),emptySet(),actual))
                val r=nominate(b,F.Strategy.OPTIMIZE)
                selectedWork(r,listOf(120,120))
                eq(R.matches(b,r.selectedPhases!!),true,"actual receipt retained, zero flexible")
            }
            20->{
                val b=q(600,counts=3..3,sp=listOf(sp()))
                val r=nominate(b,F.Strategy.OPTIMIZE,coords(b,true),true)
                eq(r.status,F.Status.REVIEW,"two physically distinct tied plans")
                eq(r.reason,"EXACT_STRUCTURAL_TIE_UNRESOLVED","tie reason")
                eq(r.relation.containsFinal(F.Witness("fixed-boundary",3,1,listOf(1))),true,"left physical tie")
                eq(r.relation.containsFinal(F.Witness("fixed-boundary",3,1,listOf(2))),true,"right physical tie")
                println("REVIEW: both physical reference slots retained")
            }
        }
        println("CASE $id PASS ms=${(System.nanoTime()-start)/1_000_000}")
    } catch(e:Throwable){
        println("CASE $id FAIL ms=${(System.nanoTime()-start)/1_000_000} reason=${e.message}")
        e.printStackTrace()
        kotlin.system.exitProcess(1)
    }
}
