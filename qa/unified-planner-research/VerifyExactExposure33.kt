package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import java.math.BigInteger as B

/** Exhaustive independently enumerated short integer ranges, risk groups,
 * required positive exposure, unverified/approved scopes, topology changes,
 * fixed/leading Special and exact ending loss. Synthetic oracle, not timer. */
fun main(){
    var checks=0;var slices=0;var candidateCount=0;var riskySlices=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    data class Candidate(val key:String,val phases:List<C.Phase>,val report:C.Report,val loss:Long,val net:Long,val gross:Long,val joint:Long)
    data class Scope(val risk:Set<C.RiskChange>,val unverified:Set<C.RiskChange>,val rel:Set<C.RelationChange>,val dev:Boolean)
    fun scope(c:Candidate)=Scope(c.report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),
        c.report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),c.report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),c.loss!=0L)
    for(nominal in listOf(64L,750L,780L))for(runtime in listOf(false,true))for(rest in listOf(120L,300L))for(approved in listOf(false,true)){
        val lo=nominal-3;val hi=nominal+3;val w=2*nominal+2;val total=w+rest
        val a=U.Phase("a",C.Kind.POSE,lo,hi,C.Source.REGULAR)
        val b=U.Phase("b",C.Kind.POSE,lo,hi,C.Source.REGULAR)
        val s=U.Phase("s",C.Kind.SPECIAL_BREAK,rest,source=C.Source.NONE,genuine=true,ordinal=1)
        val domain=listOf(U.Topology("middle",listOf(a,s,b)),U.Topology("leading",listOf(s,a,b)))
        val before=listOf(C.Phase("a",C.Kind.POSE,nominal+3,C.Source.REGULAR),C.Phase("s",C.Kind.SPECIAL_BREAK,rest,genuine=true),
            C.Phase("b",C.Kind.POSE,nominal+1,C.Source.REGULAR))
        val ar=if(approved)C.exposure(before)else emptyMap()
        val ab=if(approved)C.relations(before,nominal).values.toSet()else emptySet()
        val all=mutableListOf<Candidate>()
        for(t in domain)for(x in lo..hi){val y=w-x;if(y !in lo..hi)continue
            val phases=t.phases.map{p->C.Phase(p.id,p.kind,when(p.id){"a"->x;"b"->y;else->rest},p.source,p.genuine)}
            val prefix=phases.takeWhile{it.id!="s"}.filter{it.kind==C.Kind.POSE}.sumOf{it.seconds}
            val net=kotlin.math.abs(2*prefix-w)
            val gross=kotlin.math.abs((2*prefix+rest)*2-2*total)
            val loss=kotlin.math.abs(x-nominal)+kotlin.math.abs(y-(w-nominal))
            all+=Candidate(t.key,phases,C.compare(before,phases,nominal,ar,ab),loss,net,gross,net*2*total+gross*w)
        }
        candidateCount+=all.size
        val context=U.Context(total,nominal,U.Mode.REMAINDER,grossTotal=total,totalOrdinals=1,runtime=runtime,
            policy=U.Policy.PLACEMENT,budget=50000)
        for((slice,cs) in all.groupBy(::scope)){
            slices++;if(slice.risk.isNotEmpty()||slice.unverified.isNotEmpty())riskySlices++
            val match=ExactExposure33(slice.risk,slice.unverified,slice.rel,slice.dev)
            val result=U.solve(context,domain,before,U.Risk.ANY,U.Structure.ANY,ar,ab,exactScope=match)
            ck(result.status=="COMPLETE","$nominal $runtime $rest $approved $slice ${result.status}")
            val win=result.points.single().plan?:error("missing reference $slice")
            ck(match.matches(win),"out-of-scope reference")
            val expected=cs.minWithOrNull(compareBy({if(runtime)it.net else it.gross},{it.joint},{it.loss}))!!
            ck(win.score.net==B.valueOf(expected.net)&&win.score.gross==B.valueOf(expected.gross)&&win.score.joint==B.valueOf(expected.joint),
                "wrong reference $slice expected=$expected got=$win")
            ck(win.score.loss==B.valueOf(expected.loss))
            // Extra exact scope can exclude all emitted witnesses. Never
            // treat the restricted slice as a product-feasibility proof.
            val none=U.solve(context,domain,before,U.Risk.ANY,U.Structure.ANY,ar,ab,exactScope=match.andAlso{false})
            ck(none.status=="COMPLETE"&&none.points.all{it.plan==null})
        }
    }
    ck(riskySlices>0&&slices>0)
    println("exact_scope_oracle synthetic_candidates=$candidateCount exact_slices=$slices positive_risk_slices=$riskySlices assertions=$checks")
}
