package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*
import java.math.BigInteger as B

fun main(){
    var checks=0;var pairs=0;var eligible=0;var retained=0;var sharp=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    fun ratio(n:Long,d:Long=100)=X.Ratio.of(B.valueOf(n),B.valueOf(d))
    fun bal(net:X.Ratio,gross:X.Ratio)=X.Balance(net,gross,net+gross)
    val zero=ratio(0)
    val rules=SessionRules("decision33","Decision",28*60,60,poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=1)
    val base=NativeEditor32.preview(rules,NativeEditor32.Request())
    ck(base.status=="READY"&&base.points.isNotEmpty())
    val actual=X.editor(base).first()
    // Synthetic coordinates deliberately provide exact boundary cases. They
    // are not executable timer plans or a proof of lawful reference search.
    fun synthetic(gross:X.Ratio,net:X.Ratio=zero,runtime:Boolean=false):X.Vector{
        val v=bal(net,gross)
        return actual.copy(input=X.Input.Diagnostic("boundary"),balance=v,perOrdinal=mapOf(1 to v),runtime=runtime)
    }
    fun state(n:X.Vector,r:X.Vector,complete:Boolean=true)=D.assess(n,r,complete).result
    val ref=synthetic(ratio(12))
    ck(state(synthetic(ratio(20)),ref)==D.Result.KEEP_NOMINAL)
    ck(state(synthetic(ratio(20_000_001,100_000_000)),ref)==D.Result.PRESENT_ALTERNATIVES)
    ck(state(synthetic(ratio(19_999_999,100_000_000)),ref)==D.Result.KEEP_NOMINAL)
    ck(state(synthetic(ratio(14)),ref)==D.Result.KEEP_NOMINAL) // unavoidable baseline
    ck(state(synthetic(ratio(2)),ref)==D.Result.KEEP_NOMINAL)
    ck(state(synthetic(ratio(20)),ref,false)==D.Result.REVIEW_REQUIRED)
    ck(state(synthetic(ratio(20)),ref.copy(input=X.Input.Diagnostic("other")))==D.Result.REVIEW_REQUIRED)
    ck(state(synthetic(ratio(20)),ref.copy(exposure=ref.exposure.copy(replayExcess=1)))==D.Result.REVIEW_REQUIRED)
    ck(state(ref.copy(automatic=false),ref.copy(automatic=false))==D.Result.NOT_APPLICABLE)
    ck(state(ref.copy(perOrdinal=emptyMap()),ref.copy(perOrdinal=emptyMap()))==D.Result.NOT_APPLICABLE)
    ck(state(ref,ref.copy(perOrdinal=emptyMap()))==D.Result.REVIEW_REQUIRED)
    // Same total error, one Special deteriorates by >8pp and the other improves:
    // individual axis must catch it instead of hiding it in the aggregate.
    val aggregate=bal(zero,ratio(25))
    val a=ref.copy(balance=aggregate,perOrdinal=mapOf(1 to bal(zero,ratio(20)),2 to bal(zero,ratio(5))))
    val b=ref.copy(balance=aggregate,perOrdinal=mapOf(1 to bal(zero,ratio(11)),2 to bal(zero,ratio(14))))
    ck(state(a,b)==D.Result.PRESENT_ALTERNATIVES)
    ck(D.assess(a,b,true).axes.single{it.ordinal==null}.additional==zero)
    // Runtime coordinates: net and gross separately, no new D169 rule.
    ck(state(synthetic(ratio(20),ratio(21),true),synthetic(ratio(12),ratio(12),true))==D.Result.PRESENT_ALTERNATIVES)
    ck(state(synthetic(ratio(20),ratio(20),true),synthetic(ratio(12),ratio(12),true))==D.Result.KEEP_NOMINAL)
    ck(state(synthetic(ratio(21),ratio(1),true),synthetic(ratio(12),ratio(20),true))==D.Result.PRESENT_ALTERNATIVES)
    // Exhaustive exact rational boundary cases, no float / second rounding.
    for(baseline in 0L..50)for(extra in -10L..20){
        val n=synthetic(ratio(baseline+extra+20,1000))
        val r=synthetic(ratio(baseline+20,1000))
        ck(state(n,r)==D.Result.KEEP_NOMINAL)
    }
    // Real emitted complete native Editor research previews across counts.
    // The placement policy reference is minimal normalized gross within this
    // exact matching exposure slice of *emitted* vectors; not exhaustive
    // proof of all possible exact exposure slices.
    for(total in listOf(18,28,43,60))for(start in CycleStart.entries)for(count in 0..2){
        val r=rules.copy(totalSeconds=total*60,cycleStart=start,specialBreakCount=count)
        val modes=listOf(U.Policy.MODE,U.Policy.PLACEMENT).map{p->NativeEditor32.preview(r,NativeEditor32.Request(policy=p,risk=U.Risk.SAFE,structure=U.Structure.CLEAN))}
        if(modes.any{it.status!="READY"})continue
        val vs=modes.flatMap(X::editor).distinct()
        for(v in vs){
            ck(v.perOrdinal.values.fold(zero){s,p->s+p.gross}==v.balance.gross)
            ck(v.perOrdinal.values.fold(zero){s,p->s+p.net}==v.balance.net)
            val refs=X.editor(modes.last()).filter{it.exposure==v.exposure&&it.perOrdinal.keys==v.perOrdinal.keys}
            if(refs.isEmpty())continue
            val best=refs.minBy{it.balance.gross};pairs++
            val outcome=D.assess(v,best,true)
            when(outcome.result){
                D.Result.KEEP_NOMINAL->{eligible++;retained++;ck(outcome.axes.all{it.additional<=D.threshold})}
                D.Result.PRESENT_ALTERNATIVES->{eligible++;sharp++;ck(outcome.axes.any{it.additional>D.threshold})}
                D.Result.NOT_APPLICABLE->ck(count==0)
                D.Result.REVIEW_REQUIRED->error("matched reference should be comparable")
            }
        }
    }
    ck(pairs>0&&eligible>0)
    println("exact_8pp_materiality_gate assertions=$checks emitted_editor_reference_pairs=$pairs eligible=$eligible at_most_8pp=$retained above_8pp=$sharp")
}
