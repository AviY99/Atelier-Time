package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as S
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

/** Wire the general proof tree to complete exact native witness sets. Only
 * the already-approved nominal and placement criteria can produce a route.
 * The proposed ratio ranking is deliberately NOT called here. No timer
 * writes, UI, invented legal-domain coverage, or automatic consent. */
object NativeDecisionBridge33 {
    data class Result(val decision:D.Result<N.Candidate>?,val searched:Int,val unchanged:List<SchedulePhase> = emptyList())
    private fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    private fun known(s:String)=s=="READY"||s=="NO_WITNESS_IN_DOMAIN"
    private fun materialize(v:E.Candidate)=v.choice.let{N.Candidate(X.runtime(it),it.point.phases,it)}
    // A retained unverified warning is not implicitly covered by a
    // receipt for a different warning. Keep it an engineering validation
    // state unless the exact requirements can actually authorize it.
    private fun consentReceiptEstablished(v:E.Candidate):Boolean {
        val e=v.scope.exposure;val r=v.scope.required
        return e.unverified.isEmpty()&&e.increased.all{r.risk[it.id]==it.after}&&
            e.relations.all{it.relation in r.relations}&&(e.replayExcess==0L||r.replay)&&
            ((e.reentryExcess?:0L)==0L||r.reentry)
    }
    private fun incomplete(reason:String, count:Int=0)=Result(D.Result(D.Outcome.ENGINEERING_PROOF_REQUIRED,reason),count)
    private fun noPref()=D.PreferenceProof(D.Preference.PROOF_INCOMPLETE,emptySet())
    private fun noPlace()=D.PlacementProof(D.Placement.PROOF_INCOMPLETE)
    private fun route(candidates:List<N.Candidate>,exceptions:List<N.Candidate>,before:List<SchedulePhase>,
        requireExceptionComparison:Boolean, reference:(N.Candidate)->P.Result):Result{
        val all=candidates.distinctBy{it.phases}
        val extra=exceptions.distinctBy{it.vector.input to it.phases}
        val options=all.mapIndexed{i,c->D.Option("accepted-$i",c,D.Scope.ACCEPTED)}
        val warnings=extra.mapIndexed{i,c->D.Option("exception-$i",c,D.Scope.EXPLICIT_APPROVAL_REQUIRED)}
        val count=options.size+warnings.size
        fun decide(pref:D.PreferenceProof=noPref(),place:D.PlacementProof=noPlace(),
            ex:D.ExceptionProof=D.ExceptionProof(D.ExceptionComparison.NOT_NEEDED))=
            Result(D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,options,warnings,pref,place,ex),count)
        // Only a genuinely necessary exception is routed. Finding a risky
        // witness when an accepted true ending exists is not a reason to
        // ask the user. Multiple meaningful options need general comparison.
        if(requireExceptionComparison&&warnings.isNotEmpty()){
            if(options.isEmpty()&&warnings.size==1&&warnings.single().payload.choice?.point?.topologyEvidence?.complete==true)
                return decide(ex=D.ExceptionProof(D.ExceptionComparison.REQUIRED,setOf(warnings.single().id)))
            return decide(ex=D.ExceptionProof(D.ExceptionComparison.RULE_UNDEFINED))
        }
        if(all.isEmpty())return decide()
        val n=N.nominate(all,before,true)
        val a=n.chosen?:return decide(pref=D.PreferenceProof(
            if(n.reason=="NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED")D.Preference.RULE_UNDEFINED else D.Preference.PROOF_INCOMPLETE,emptySet()))
        if(a.choice?.point?.topologyEvidence?.complete==false)return incomplete("NOMINATED_TOPOLOGY_NOT_VALIDATED",count)
        val id=options.single{it.payload==a}.id
        val pref=D.PreferenceProof(D.Preference.UNIQUE,setOf(id))
        val p=reference(a)
        val place=when(p.decision.result){
            S.Result.NOT_APPLICABLE->D.PlacementProof(D.Placement.NOT_APPLICABLE)
            S.Result.KEEP_NOMINAL->if(p.tiesCertified)D.PlacementProof(D.Placement.CERTIFIED_WITHIN_8PP)else noPlace()
            S.Result.PRESENT_ALTERNATIVES->{
                // Match every reference timeline back to a validated exact
                // selected-mode witness (no synthetic Choice or receipt).
                val ids=options.filter{it.id!=id&&it.payload.phases in p.timelines&&it.payload.vector.exposure==a.vector.exposure&&
                    it.payload.choice?.point?.topologyEvidence?.complete!=false}.map{it.id}.toSet()
                if(!p.tiesCertified||ids.isEmpty()||p.timelines.any{t->options.none{it.id in ids&&it.payload.phases==t}})noPlace()
                else D.PlacementProof(D.Placement.CERTIFIED_ABOVE_8PP,ids)
            }
            S.Result.REVIEW_REQUIRED->noPlace()
        }
        return decide(pref,place)
    }
    fun editor(rules:SessionRules,q:NativeEditor32.Request):Result{
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeEditor32.precisePreview(rules,request,scope=scope(),topologyWinners=true,profileWinners=true)
        if(!known(p.status)&&p.status!="NO_WITNESS_IN_TIER")return incomplete(p.status)
        val all=X.editor(p).zip(p.points).map{N.Candidate(it.first,it.second.phases)}
        return route(all,emptyList(),emptyList(),false){a->
            P.certify(a.vector,rules.poseSeconds){match->
                val ref=NativeEditor32.precisePreview(rules,request.copy(policy=U.Policy.PLACEMENT),scope=match)
                P.Search(ref.status,X.editor(ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    fun initial(session:ApprovedSession,q:NativeInitialFinish32.Request):Result{
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeInitialFinish32.scopedPreview(session,request,scope(),true,true)
        if(p.status=="UNCHANGED_APPROVED")return Result(null,0,session.phases)
        if(!known(p.status)&&p.status!="NO_WITNESS_IN_TIER")return incomplete(p.status)
        val all=X.initial(session,p).zip(p.points).map{N.Candidate(it.first,it.second.phases)}
        return route(all,emptyList(),session.phases,false){a->
            if(session.rules.specialBreakSeconds<=session.rules.shortBreakSeconds)
                P.Result(S.Decision(S.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
            else P.certify(a.vector,session.rules.poseSeconds){match->
                val ref=NativeInitialFinish32.scopedPreview(session,request.copy(policy=U.Policy.PLACEMENT),match)
                P.Search(ref.status,X.initial(session,ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    fun runtime(frame:T.Frame,q:T.Request,review:T.Review):Result{
        // Preserve existing D169 separate stabilization path; never
        // reinterpret its per-stratum proof in this exact-profile domain.
        if(q.policy!=U.Policy.MODE||q.stabilize)return incomplete("SEPARATE_EXISTING_STABILIZATION")
        val evidence=E.preview(frame,q,review)
        if(evidence.status!="COMPLETE_EXACT_PROFILE_EVIDENCE")return incomplete(evidence.status)
        val all=evidence.selected.accepted.map(::materialize)
        val trueEnding=all.any{it.vector.score.single==0}
        val needsException=!trueEnding&&
            (evidence.selected.all.size>all.size||evidence.alternate.any{it.all.isNotEmpty()})
        val warningEvidence=evidence.selected.all.filter{it !in evidence.selected.accepted}+evidence.alternate.flatMap{it.all}
        val warnings=warningEvidence.map(::materialize)
        if(needsException&&warningEvidence.any{!consentReceiptEstablished(it)})
            return incomplete("EXACT_EXCEPTION_RECEIPT_NOT_ESTABLISHED",all.size+warnings.size)
        // Any missing topology proof in the relevant candidate set is not
        // a hard-invalid option and cannot be silently discarded.
        if((all+(if(needsException)warnings else emptyList())).any{it.choice?.point?.topologyEvidence?.complete!=true})
            return incomplete("RELEVANT_TOPOLOGY_NOT_VALIDATED",all.size+warnings.size)
        return route(all,warnings,frame.capture.phases,needsException){a->
            val chosen=a.choice!!
            P.certify(a.vector,frame.capture.rules.poseSeconds){match->
                val ref=T.scopedPreview(frame,q.copy(policy=U.Policy.PLACEMENT),review,match,chosen)
                P.Search(ref.status,ref.choices.map(X::runtime).zip(ref.choices.map{it.point.phases}))
            }
        }
    }
}
