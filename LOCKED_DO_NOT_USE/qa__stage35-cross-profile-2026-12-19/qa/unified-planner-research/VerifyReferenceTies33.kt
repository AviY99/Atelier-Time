package atelier.research.nativebridge

import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*
import java.math.BigInteger as B

fun main(){
    var checks=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    fun pose(id:String,lo:Long,hi:Long)=U.Phase(id,C.Kind.POSE,lo,hi,C.Source.REGULAR)
    fun special(id:String,o:Int)=U.Phase(id,C.Kind.SPECIAL_BREAK,60,source=C.Source.NONE,genuine=true,ordinal=o)
    val topology=U.Topology("same-stratum",listOf(pose("a",60,240),special("s1",1),pose("b",60,65),special("s2",2),pose("c",60,240)))
    val ctx=U.Context(420,60,U.Mode.REMAINDER,grossTotal=420,totalOrdinals=2,runtime=false,policy=U.Policy.PLACEMENT,budget=100000)
    val coords=X.Coordinates(1,0,0,420,2,mapOf("s1" to 1,"s2" to 2),false)
    fun phases(a:Int,b:Int,c:Int):List<SchedulePhase>{
        var at=0
        val durations=listOf(a,60,b,60,c)
        return topology.phases.mapIndexed{i,p->val end=at+durations[i];SchedulePhase(p.id,PhaseKind.valueOf(p.kind.name),at,end,
            poseSource=if(p.kind==C.Kind.POSE)PoseSource.REGULAR else null).also{at=end}}
    }
    fun vec(a:Int,b:Int,c:Int):X.Vector{
        val ph=phases(a,b,c);val w=a+b+c
        val net=kotlin.math.abs(3*a-w)+kotlin.math.abs(3*(a+b)-2*w)
        val gross=kotlin.math.abs(3*(2*a+60)-840)+kotlin.math.abs(3*(2*(a+60+b)+60)-1680)
        val loss=kotlin.math.abs(a-60)+kotlin.math.abs(b-60)+kotlin.math.abs(c-180)
        val s=U.Score(B.valueOf(loss.toLong()),0,1,B.valueOf(net.toLong()),B.valueOf(gross.toLong()),
            B.valueOf(net*840L+gross*w.toLong()),B.ZERO)
        val r=C.compare(emptyList(),topology.phases.mapIndexed{i,p->C.Phase(p.id,p.kind,ph[i].durationSeconds.toLong(),p.source,p.genuine)},60,emptyMap(),emptySet())
        return X.vector(X.Input.Diagnostic("same-stratum"),U.Stratum(3,300),ph,s,r,60,coords)
    }
    val nominal=vec(96,60,144)
    val keep=vec(110,65,125);val sharp=vec(125,65,110)
    ck(P.comparePlacement(keep,sharp)==0)
    ck(D.assess(nominal,keep,true).result==D.Result.KEEP_NOMINAL)
    ck(D.assess(nominal,sharp,true).result==D.Result.PRESENT_ALTERNATIVES)
    var solves=0
    val result=P.certify(nominal,60){scope->
        solves++
        val r=U.solve(ctx,listOf(topology),emptyList(),U.Risk.SAFE,U.Structure.CLEAN,exactScope=scope)
        val points=r.points.mapNotNull{it.plan}.map{plan->
            val p=plan.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds.toInt()}
            X.rawReference(nominal,plan,60) to phases(p[0],p[1],p[2])
        }
        P.Search(if(r.status!="COMPLETE")r.status else if(points.isEmpty())"NO_WITNESS_IN_TIER" else "READY",points)
    }
    ck(solves==2)
    ck(result.decision.result==D.Result.REVIEW_REQUIRED&&result.decision.reason=="OPTIMAL_REFERENCE_TIE_REQUIRES_REVIEW",
        result.decision.toString())
    ck(result.references.map{D.assess(nominal,it,true).result}.toSet()==setOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES))
    var calls=0
    val limited=P.certify(nominal,60){ _ -> calls++;if(calls==1)P.Search("READY",listOf(keep to phases(110,65,125)))else P.Search("SEARCH_LIMIT",emptyList())}
    ck(limited.decision.result==D.Result.REVIEW_REQUIRED&&!limited.tiesCertified)
    println("reference_tie_oracle assertions=$checks actual_same_stratum_conflicting_equal_optima=true")
}
