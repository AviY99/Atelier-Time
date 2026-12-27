package atelier.research.nativebridge
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeSpecialOptimization as NS
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import com.ateliertime.domain.*
import java.math.BigInteger as B

/** Larger native known-scope query: not a claim about global receipt indexing,
 * Android latency, or proof of cross-consent preference. */
fun main(){
    for(hours in listOf(6,9,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("large-scope","Large scope",hours*3600,900,poseSeconds=1500,shortBreakSeconds=180,
            specialBreakSeconds=900,specialBreakCount=hours/3+1,cycleStart=CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        check(generated.canApprove){"fixture approval hours=$hours"}
        val session=engine.approve(generated,true);val p=session.phases
        var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
        val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
        val approval=NativeInitialApproval33.legacy(store,record.id)!!
        val start=1_000_000L;var now=start
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
        check(timer.researchStartApproved(approval)!=null)
        val current=p.indexOfFirst{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.REGULAR}
        for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
        // Exact observed start of the first regular: no extra work
        // consumed, keeping original approved topology feasible.
        now=start+p[current].startSeconds*1000L;timer.update()
        val snapshot=timer.recoverySnapshot()
        val review=T.constantScopeReview35
        val q=T.Request(A.Action.RESTART,p[current].id,U.Mode.EVEN,U.Risk.ANY,budget=500000)
        val frame=timer.researchCapture(q).captured!!.frame
        val b=A.prepare(frame.capture,q.action,q.targetId).boundary?:error("boundary hours=$hours")
        val begin=System.nanoTime()
        val before=A.consentPhases(rules,p)
        val report=C.compare(before,before,rules.poseSeconds.toLong(),frame.scope.risk,frame.scope.relations)
        val exact=ExactExposure33(report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),false)
        val original=NS.solve(b,q.mode,q.risk,num=q.num,den=q.den,budget=q.budget,
            approvedRisk=frame.scope.risk,approvedRelations=frame.scope.relations,exactScope=exact,topologyWinners=true,profileWinners=true,materialTopology=p)
        check(original.status=="COMPLETE"&&original.points.isNotEmpty()){"anchor hours=$hours status=${original.status}"}
        val point=original.points.first()
        val anchor=T.Choice(q,frame,b,point,T.requirements(point,review))
        val v=X.runtime(anchor)
        val anchorMs=(System.nanoTime()-begin)/1_000_000
        println("LARGE_NATIVE_ANCHOR hours=$hours anchor_ms=$anchorMs")
        val query=ReplayDecision35.proveScopes(frame,q,review)?:error("known scope guard hours=$hours")
        val preparedMs=(System.nanoTime()-begin)/1_000_000-anchorMs
        println("LARGE_NATIVE_PREPARED hours=$hours prepare_ms=$preparedMs")
        val selectStart=System.nanoTime()
        val got=query.select(anchor,W.preservePrefixResearch)
        val ng=got.nominations?:error("empty nomination hours=$hours")
        val rg=got.references?:error("empty reference hours=$hours")
        val selectMs=(System.nanoTime()-selectStart)/1_000_000
        check(got.referenceKeep+got.referencePresent==rg.count)
        var projected=0
        for(f in listOf(ng,rg))for(rank in listOf(B.ZERO,f.count/B.TWO,f.count-B.ONE).distinct()){
            val candidate=f.at(rank)
            check(candidate.vector.exposure==v.exposure&&candidate.choice!!.required==anchor.required&&candidate.choice.historyReviewRequired==anchor.historyReviewRequired)
            projected++
        }
        check(timer.recoverySnapshot()==snapshot)
        println("LARGE_NATIVE_KNOWN_SCOPE_OK hours=$hours preserve=${W.preservePrefixResearch} phases=${p.size} nominations=${ng.count} references=${rg.count} projected=$projected anchor_ms=$anchorMs prepare_ms=$preparedMs select_ms=$selectMs elapsed_ms=${(System.nanoTime()-begin)/1_000_000}")
    }
}
