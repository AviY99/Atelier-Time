package atelier.research.paired34
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.PreservePrefixExperiment as P
fun main(args:Array<String>){
    val mode=args.single()
    check(System.getProperty("atelier.research.planning")==mode)
    val p=1500
    val balanced=listOf(1060,1060,1060)
    val nominal=listOf(1500,840,840)
    val extraRest=listOf(1500,1500,60,60) // distinct work/phase topology, excluded
    val differentWork=listOf(1500,1500,1500)
    val all=listOf(balanced,nominal,extraRest,differentWork)
    check(W.utility(p,balanced)>W.utility(p,nominal))
    check(P.nominalPrefix(p,nominal)==1&&P.nominalPrefix(p,balanced)==0)
    check(P.select(all,listOf(balanced),{it.size to it.sum()},{P.nominalPrefix(p,it)},{W.utility(p,it)})==listOf(nominal))
    // Both shorter sessions are in the concave portion of the approved quartic.
    val a=listOf(1500,1200,1260);val b=listOf(1500,1230,1230)
    check(W.utility(p,b)>W.utility(p,a))
    check(P.select(listOf(a,b),listOf(b),{it.size to it.sum()},{P.nominalPrefix(p,it)},{W.utility(p,it)})==listOf(b))
    // Retain tied optimized layout classes; don't impose a cross-layout rule.
    check(P.select(all,listOf(balanced,differentWork),{it.size to it.sum()},{P.nominalPrefix(p,it)},{W.utility(p,it)}).toSet()==setOf(nominal,differentWork))
    println("planning=$mode pure preference and unchanged quartic probes PASS")
}

