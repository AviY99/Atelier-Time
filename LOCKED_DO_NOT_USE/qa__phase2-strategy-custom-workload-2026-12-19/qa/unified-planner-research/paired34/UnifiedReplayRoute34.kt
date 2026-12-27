package atelier.research.paired34

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeDecisionBridge33 as B
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.NativeInitialApproval33 as I
import atelier.research.nativebridge.NativeHardBlockage34 as H
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.NativeExactProfileAuthorization33 as V
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U

internal fun makeRoute():ReplayRoute=object:ReplayRoute{
    override fun start(timer:MonotonicSessionTimer,session:ApprovedSession){
        var stored=PresetCollection()
        val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
        val rec=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
        val approval=I.legacy(store,rec.id)?:error("exact historical approval unavailable")
        timer.researchEnableIdentityTracking()
        check(timer.researchStartApproved(approval)!=null)
        check(timer.activePhasesSnapshot()==session.phases)
    }
    override fun attempt(timer:MonotonicSessionTimer,op:Opportunity,target:SchedulePhase?):AttemptResult{
        if(op.action=="PAUSE"){timer.pause();return AttemptResult("ACCEPTED")}
        // Exercise the actual RESUME boundary through the exact decision route;
        // if proof or a choice is missing, stop without using the old solver.
        if(target==null)return AttemptResult("UNAVAILABLE","NO_NATIVE_TARGET")
        val action=when(op.action){"NEXT"->A.Action.NEXT;"RESTART"->A.Action.RESTART;"REPEAT"->A.Action.REPEAT_LAST;"RESUME"->A.Action.RESUME;else->error("unknown input")}
        val q=T.Request(action,target.id,U.Mode.EVEN,U.Risk.ANY,budget=500000)
        val snap=timer.recoverySnapshot()
        val read=timer.researchCapture(q)
        val frame=read.captured?.frame?:return AttemptResult("ENGINEERING_REVIEW",read.status,terminal=true)
        if(target.id !in frame.eligible)return AttemptResult("UNAVAILABLE","NATIVE_CAPTURE_TARGET_NOT_ELIGIBLE")
        val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
        val result=B.runtime(frame,q,review)
        check(timer.recoverySnapshot()==snap){"unified preview mutated owner"}
        val decision=result.decision?:return AttemptResult("ENGINEERING_REVIEW","NO_RUNTIME_DECISION",terminal=true)
        val options=decision.options.map{o->obj("id" to o.id,"scope" to o.scope.name,"phases" to o.payload.choice?.point?.phases?.map{p->obj("id" to p.id,"kind" to p.kind.name,"seconds" to p.durationSeconds)},"required" to o.payload.choice?.required?.toString(),"mode" to o.payload.choice?.request?.mode?.name)}
        if(decision.outcome!=D.Outcome.AUTO_PROPOSAL){
            val kind=when(decision.outcome){
                D.Outcome.USER_CONSENT_OR_MODE_CHOICE,D.Outcome.USER_PLACEMENT_CHOICE,D.Outcome.USER_EQUIVALENT_CHOICE->"USER_CHOICE_REQUIRED"
                D.Outcome.USER_BLOCKED_CHANGE_INPUT_OR_CANCEL->"PROVEN_BLOCKAGE"
                else->"ENGINEERING_REVIEW"
            }
            val proof=if(kind=="PROVEN_BLOCKAGE")H.prove(frame,q)else null
            if(kind=="PROVEN_BLOCKAGE"){
                check(proof!=null){"unbound blockage result"}
                val prior=E.preview(frame,q,review)
                check((listOf(prior.selected)+prior.alternate).all{it.all.isEmpty()}){"hard proof contradicted by exact native witness"}
            }
            val evidence=if(proof==null)options else listOf(obj("proof" to proof.reason,"available_ms" to proof.availableMs,"lower_bound_ms" to proof.minimumMs,"charges" to proof.charges.map{obj("id" to it.id,"ms" to it.millis,"rule" to it.rule)},"exact_gap_s" to proof.exactGapSeconds,"next_cycle_s" to proof.nextCycleSeconds))
            return AttemptResult(kind,decision.outcome.name+":"+decision.reason,terminal=true,options=evidence)
        }
        val chosen=decision.options.single().payload.choice?:error("auto choice lacks native payload")
        check(chosen.required.risk.isEmpty()&&chosen.required.relations.isEmpty()&&!chosen.required.replay&&!chosen.required.reentry&&!chosen.historyReviewRequired)
        var captured:S.Captured?=null
        var writes=0
        val port=object:T.Port{
            override fun capture(request:T.Request):T.Frame=timer.researchCapture(request).captured!!.also{captured=it}.frame
            override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                check(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected))
                return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
            }
        }
        val done=V.confirm(q,T.Receipt(chosen,true,chosen.required),null,null,port,review)
        if(done.status!="COMMITTED_BY_PORT"){
            check(writes==0&&timer.recoverySnapshot()==snap)
            return AttemptResult("ENGINEERING_REVIEW","CONFIRM:"+done.status,terminal=true,options=options)
        }
        check(writes==1)
        return AttemptResult("ACCEPTED","UNIFIED_EXACT_COMMIT",options=options)
    }
}
