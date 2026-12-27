package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as S
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

/** Wire the general proof tree to complete exact native witness sets. Only
 * the owner-approved symmetric effective-work comparison, existing ending
 * quality and same-exposure placement/nominal proofs produce routes.
 * No timer writes, invented legal-domain coverage, or automatic consent. */
object NativeDecisionBridge33 {
    /** A mathematical choice family; a consumer must show/access every
     * indexed member on request, never silently pick index zero. Each member
     * is projected and independently receipt-validated only when requested. */
    class CompactConsentChoices(val id:String,val count:java.math.BigInteger,
        private val materialize:(java.math.BigInteger)->N.Candidate){
        init{require(count>java.math.BigInteger.ONE)}
        fun at(rank:java.math.BigInteger):D.Option<N.Candidate>{
            require(rank.signum()>=0&&rank<count)
            val c=materialize(rank);check(c.choice!!.required.replay)
            return D.Option("$id-$rank",c,D.Scope.EXPLICIT_APPROVAL_REQUIRED)
        }
    }
    data class Result(val decision:D.Result<N.Candidate>?,val searched:Int,val unchanged:List<SchedulePhase> = emptyList(),val detail:String?=null,
        val compactChoices:List<CompactConsentChoices> = emptyList())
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
    private data class Certified(val preferred:List<N.Candidate>,val placement:List<N.Candidate>)
    /** Exact score then existing nominal/identity and placement rules.
     * A tie is certified only when the old comparison established same
     * structure and identical placement objective; incomparable is not equal. */
    private fun certify(rules:SessionRules,all:List<N.Candidate>,before:List<SchedulePhase>,
        consentScope:Boolean,reference:(N.Candidate)->P.Result):Certified?{
        if(all.isEmpty())return null
        val best=W.best(rules,all)
        val n=if(consentScope)N.nominateConsentScope(best,before,true)else N.nominate(best,before,true)
        val preferred=n.chosen?.let{listOf(it)}?:if(n.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")n.candidates else return null
        if(preferred.any{it.choice?.point?.topologyEvidence?.complete==false})return null
        val alternates=mutableListOf<N.Candidate>()
        for(a in preferred){
            val p=reference(a)
            when(p.decision.result){
                S.Result.NOT_APPLICABLE->Unit
                S.Result.KEEP_NOMINAL->if(!p.tiesCertified)return null
                S.Result.PRESENT_ALTERNATIVES->{
                    if(!p.tiesCertified||p.timelines.isEmpty())return null
                    for(t in p.timelines){
                        val matches=all.filter{it.phases==t&&it.vector.exposure==a.vector.exposure&&it.choice?.point?.topologyEvidence?.complete!=false}
                        if(matches.isEmpty())return null
                        alternates+=matches
                    }
                }
                S.Result.REVIEW_REQUIRED->return null
            }
        }
        return Certified(preferred,alternates.distinctBy{it.phases}.filter{v->preferred.none{it.phases==v.phases}})
    }
    private fun route(rules:SessionRules,candidates:List<N.Candidate>,before:List<SchedulePhase>,
        reference:(N.Candidate)->P.Result):Result {
        val all=candidates.distinctBy{it.phases}
        val options=all.mapIndexed{i,c->D.Option("accepted-$i",c,D.Scope.ACCEPTED)}
        if(all.isEmpty())return Result(D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,options,emptyList(),noPref(),noPlace(),D.ExceptionProof(D.ExceptionComparison.NOT_NEEDED)),0)
        val certified=certify(rules,all,before,false,reference)?:return incomplete("EFFECTIVE_WORK_OR_PLACEMENT_PROOF_INCOMPLETE",all.size)
        val prefIds=options.filter{it.payload in certified.preferred}.map{it.id}.toSet()
        val pref=D.PreferenceProof(if(prefIds.size==1)D.Preference.UNIQUE else D.Preference.EQUIVALENT,prefIds)
        val other=options.filter{it.payload in certified.placement}.map{it.id}.toSet()
        val place=if(other.isEmpty())D.PlacementProof(D.Placement.CERTIFIED_WITHIN_8PP)else D.PlacementProof(D.Placement.CERTIFIED_ABOVE_8PP,other)
        return Result(D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,options,emptyList(),pref,place,D.ExceptionProof(D.ExceptionComparison.NOT_NEEDED)),all.size)
    }
    /** Remove only proved dominance within the same requested ending.
     * Distinct exception types or IDs are not assigned a scalar cost.
     * A candidate cannot dominate if any approved placement axis, identity
     * retention, ending quality, or exact consent fact is worse. */
    internal fun dominatesException(rules:SessionRules,a:N.Candidate,b:N.Candidate,before:List<SchedulePhase>):Boolean {
        val ca=a.choice?:return false;val cb=b.choice?:return false
        val x=a.vector;val y=b.vector
        if(ca.request!=cb.request||ca.frame!==cb.frame||x.coordinates.scored!=y.coordinates.scored||
            x.automatic!=y.automatic||x.perOrdinal.keys!=y.perOrdinal.keys)return false
        val sa=E.Scope(x.exposure,ca.required,ca.historyReviewRequired)
        val sb=E.Scope(y.exposure,cb.required,cb.historyReviewRequired)
        if(!E.noGreaterScope(sa,sb)||x.score.single>y.score.single)return false
        val ua=W.utility(rules,a);val ub=W.utility(rules,b)
        if(ua<ub)return false
        fun noMore(l:X.Balance,r:X.Balance)=l.net<=r.net&&l.gross<=r.gross&&l.joint<=r.joint
        if(!noMore(x.balance,y.balance)||x.perOrdinal.any{(id,v)->!noMore(v,y.perOrdinal.getValue(id))})return false
        fun ordinary(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null}.map{it.id}.toSet()
        val old=ordinary(before);val ax=ordinary(a.phases);val by=ordinary(b.phases)
        if(!y.introducedRegular.containsAll(x.introducedRegular)||!y.removedRegular.containsAll(x.removedRegular)||
            !(by-old).containsAll(ax-old)||!(old-by).containsAll(old-ax))return false
        return !E.noGreaterScope(sb,sa)||x.score.single<y.score.single||ua>ub||x.balance!=y.balance||x.perOrdinal!=y.perOrdinal||
            x.introducedRegular!=y.introducedRegular||x.removedRegular!=y.removedRegular||(ax-old)!=(by-old)||(old-ax)!=(old-by)
    }
    /** When an exception is genuinely necessary, compare within each exact
     * consent scope and ending request. Never rank different kinds/IDs of
     * risk by an invented weight; retain separate meaningful alternatives.
     * A clean true ending within an alternate mode makes new risk in that
     * same alternate unnecessary. Do not silently choose a different mode. */
    private fun exceptionRoute(rules:SessionRules,e:E.Result,before:List<SchedulePhase>,
        reference:(N.Candidate)->P.Result):Result{
        val accepted=mutableListOf<N.Candidate>();val warnings=mutableListOf<N.Candidate>()
        var count=0
        for(end in listOf(e.selected)+e.alternate){
            val clean=end.accepted
            val cleanTrue=clean.any{it.choice.point.score.single==0}
            val trueExists=end.all.any{it.choice.point.score.single==0}
            val relevant=end.all.filter{v->v in clean||(!cleanTrue&&(!trueExists||v.choice.point.score.single==0))}
            count+=relevant.size
            if(relevant.any{v->v.choice.point.topologyEvidence?.complete!=true||!consentReceiptEstablished(v)})return incomplete("EXACT_EXCEPTION_RECEIPT_OR_TOPOLOGY_NOT_ESTABLISHED",count)
            // One coherent comparison per exact scope. Distinct exact risk
            // identities remain distinguishable even if their numeric sums match.
            for((scope,group) in relevant.groupBy{it.scope}){
                val isClean=group.all{it in clean}
                val c=certify(rules,group.map(::materialize),before,!isClean,reference)
                    ?:return incomplete("EXCEPTION_PREFERENCE_OR_PLACEMENT_PROOF_INCOMPLETE",count)
                val out=c.preferred+c.placement
                if(end.mode==e.requested&&isClean)accepted+=out else warnings+=out
            }
        }
        val all=accepted+warnings
        val meaningful=warnings.distinctBy{it.vector.input to it.phases}.filter{v->all.none{a->a!==v&&dominatesException(rules,a,v,before)}}
        if(meaningful.isEmpty())return route(rules,accepted,before,reference)
        val a=accepted.distinctBy{it.phases}.mapIndexed{i,v->D.Option("accepted-$i",v,D.Scope.ACCEPTED)}
        val w=meaningful.mapIndexed{i,v->D.Option("exception-$i",v,D.Scope.EXPLICIT_APPROVAL_REQUIRED)}
        return Result(D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,a,w,noPref(),noPlace(),
            D.ExceptionProof(D.ExceptionComparison.REQUIRED,(a+w).map{it.id}.toSet())),count)
    }
    fun editor(rules:SessionRules,q:NativeEditor32.Request):Result{
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeEditor32.precisePreview(rules,request,scope=scope(),topologyWinners=true,profileWinners=true)
        if(!known(p.status)&&p.status!="NO_WITNESS_IN_TIER")return incomplete(p.status)
        val all=X.editor(p).zip(p.points).map{N.Candidate(it.first,it.second.phases)}
        return route(rules,all,emptyList()){a->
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
        return route(session.rules,all,session.phases){a->
            if(session.rules.specialBreakSeconds<=session.rules.shortBreakSeconds)
                P.Result(S.Decision(S.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
            else P.certify(a.vector,session.rules.poseSeconds){match->
                val ref=NativeInitialFinish32.scopedPreview(session,request.copy(policy=U.Policy.PLACEMENT),match)
                P.Search(ref.status,X.initial(session,ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    /** A clean true-ending witness makes exception exploration unnecessary
     * under the EXISTING decision tree. This opt-in attempts the complete
     * accepted scope using necessary domain conditions first. No clean true
     * witness, incomplete proof, or failed placement certificate => original
     * exact all-exposure route (never auto-promote a fallback). */
    private fun cleanRuntime(frame:T.Frame,q:T.Request,review:T.Review):Result?{
        if(q.policy!=U.Policy.MODE||q.stabilize||!frame.capture.rules.placement.automatic||
            frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty()||NativeHardBlockage34.prove(frame,q)!=null)return null
        val batch=if(PlacementBatch35.cleanEnabled||PlacementBatch35.cleanVerify)PlacementBatch35(frame,review,true)else null
        val p=T.acceptedPreview(frame,q,review,scope(),topologyWinners=true,profileWinners=true,cleanPrune=true,batch=batch)
        if(p.status!="READY"||p.choices.none{it.point.score.single==0}){
            Stage35SearchTiming.record("clean_first","action=${q.action},mode=${q.mode}",if(p.status=="READY")"SINGLE_ONLY" else p.status,Stage35SearchTiming.mark(),p.choices.size.toLong(),p.choices.size)
            return null
        }
        val all=p.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
        if(all.any{it.choice?.point?.topologyEvidence?.complete!=true})return null
        val answer=route(frame.capture.rules,all,frame.capture.phases){a->
            val chosen=a.choice!!
            P.certify(a.vector,frame.capture.rules.poseSeconds){match->
                val ref=T.scopedPreview(frame,chosen.request.copy(policy=U.Policy.PLACEMENT),review,match,chosen,batch=batch,cleanPrune=true)
                P.Search(ref.status,ref.choices.map(X::runtime).zip(ref.choices.map{it.point.phases}))
            }
        }
        if(answer.decision?.outcome in listOf(D.Outcome.AUTO_PROPOSAL,D.Outcome.USER_EQUIVALENT_CHOICE,D.Outcome.USER_PLACEMENT_CHOICE))return answer
        Stage35SearchTiming.record("clean_first","action=${q.action},mode=${q.mode}","PLACEMENT_OR_STRUCTURE_"+answer.decision?.reason,Stage35SearchTiming.mark(),p.choices.size.toLong(),p.choices.size)
        return null
    }
    private fun compactRuntime(frame:T.Frame,q:T.Request,review:T.Review):Result?{
        if(NativeHardBlockage34.prove(frame,q)!=null)return null
        val start=Stage35SearchTiming.mark()
        val proof=T.compactCleanProof(frame,q,review)?:return null
        if(proof.choices.none{it.point.score.single==0})return null
        val all=proof.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
        val answer=route(frame.capture.rules,all,frame.capture.phases){a->proof.reference(a.choice!!)}
        Stage35SearchTiming.record("compact_clean_route","action=${q.action},mode=${q.mode}",answer.decision?.outcome.toString(),start,all.size.toLong(),all.size)
        return if(answer.decision?.outcome in listOf(D.Outcome.AUTO_PROPOSAL,D.Outcome.USER_EQUIVALENT_CHOICE,D.Outcome.USER_PLACEMENT_CHOICE))answer else null
    }
    fun runtime(frame:T.Frame,q:T.Request,review:T.Review):Result{
        // Explicit research route only. A common actual replay obligation
        // is not an automatic acceptance. The compact candidate set answers
        // the stated improvement query, not an unrestricted consent frontier.
        if(java.lang.Boolean.getBoolean("atelier.research.replayDecisionResearch35")){
            val started=Stage35SearchTiming.mark()
            val proof=ReplayDecision35.prove(frame,q,review)
            if(proof!=null){
                // A tie is a compact consent family, not a new search or
                // an automatic choice. A future UI must honor compactChoices.
                val compact=proof.improvements.mapIndexedNotNull{i,v->
                    v.family?.takeIf{it.count>java.math.BigInteger.ONE}?.let{f->
                        CompactConsentChoices("replay-family-$i",f.count,f::at)
                    }
                }
                val candidates=(proof.baseline+proof.improvements.mapNotNull{it.witness}).distinctBy{it.phases}
                check(candidates.isNotEmpty()&&candidates.all{it.choice!!.required.replay})
                val choices=candidates.mapIndexed{i,c->D.Option("replay-query-$i",c,D.Scope.EXPLICIT_APPROVAL_REQUIRED)}
                val decision=D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,emptyList(),choices,
                    noPref(),noPlace(),D.ExceptionProof(D.ExceptionComparison.REQUIRED,choices.map{it.id}.toSet()))
                val detail="FIXED_REPLAY_DIRECT_QUERY_ONLY:baseline="+proof.baseline.size+
                    ",improved="+proof.improvements.count{it.witness!=null}+",noImprovement="+proof.improvements.count{it.witness==null}+
                    ",fullConsentFrontier=false"
                Stage35SearchTiming.record("replay_direct_query_route","action=${q.action},mode=${q.mode}","COMPLETE_QUERY",started,candidates.size.toLong(),candidates.size)
                return if(compact.isEmpty())Result(decision,candidates.size,detail=detail)
                else Result(decision.copy(reason="CERTIFIED_COMPACT_CONSENT_FAMILY"),candidates.size,
                    detail=detail+",compactChoices="+compact.joinToString(","){it.count.toString()},compactChoices=compact)
            }
        }
        val mathFirst=java.lang.Boolean.getBoolean("atelier.research.mathFirst35")&&atelier.research.unified.CleanSlotDP35.enabled
        if(mathFirst){
            val start=Stage35SearchTiming.mark()
            val compact=compactRuntime(frame,q,review)
            Stage35SearchTiming.record("math_first_route","action=${q.action},mode=${q.mode}",if(compact==null)"UNSUPPORTED_OR_INSUFFICIENT" else "COMPLETE",start,0,0)
            if(compact!=null)return compact
        }
        if(atelier.research.unified.CleanDomain35.enabled||atelier.research.unified.CleanDomain35.verify){
            val start=Stage35SearchTiming.mark()
            val fast=cleanRuntime(frame,q,review)
            Stage35SearchTiming.record("clean_route","action=${q.action},mode=${q.mode}",if(fast==null)"FALLBACK" else "COMPLETE",start,0,0)
            if(fast!=null){
                if(!mathFirst&&atelier.research.unified.CleanSlotDP35.verify){
                    val compact=compactRuntime(frame,q,review)
                    if(compact!=null){
                        val a=fast.decision!!;val d=compact.decision!!
                        // Candidate indices/search counters refer to different
                        // proof representations. Compare exact visible options,
                        // including native point, scope and receipt, as a set.
                        fun key(x:D.Option<N.Candidate>)=listOf(x.scope,x.payload.phases,x.payload.choice?.point,
                            x.payload.choice?.request,x.payload.choice?.required,x.payload.choice?.historyReviewRequired)
                        check(a.outcome==d.outcome&&a.reason==d.reason&&a.options.map(::key).toSet()==d.options.map(::key).toSet()){
                            "compact native decision mismatch: old=${a.outcome} new=${d.outcome}"
                        }
                        Stage35SearchTiming.record("compact_clean_shadow","action=${q.action},mode=${q.mode}","IDENTICAL",Stage35SearchTiming.mark(),1,d.options.size)
                    }
                }
                if(atelier.research.unified.CleanDomain35.verify){
                    val old=runtimeOriginal(frame,q,review)
                    val a=old.decision;val d=fast.decision!!
                    if(a?.outcome!=D.Outcome.ENGINEERING_PROOF_REQUIRED){
                        check(a!=null&&a.outcome==d.outcome&&a.reason==d.reason&&old.searched==fast.searched&&a.options.size==d.options.size&&
                            a.options.zip(d.options).all{(x,y)->val l=x.payload.choice;val r=y.payload.choice
                                x.id==y.id&&x.scope==y.scope&&x.payload.phases==y.payload.phases&&l?.point==r?.point&&
                                    l?.request==r?.request&&l?.required==r?.required&&l?.historyReviewRequired==r?.historyReviewRequired}){
                            "clean-first decision mismatch: old=${a?.outcome} fast=${d.outcome}"
                        }
                        Stage35SearchTiming.record("clean_shadow","action=${q.action},mode=${q.mode}","IDENTICAL",Stage35SearchTiming.mark(),1,d.options.size)
                    }else{
                        // The legacy limit is NOT an equality proof. Log the
                        // independently completed clean-route result distinctly.
                        Stage35SearchTiming.record("clean_shadow","action=${q.action},mode=${q.mode}","LEGACY_INCOMPLETE",Stage35SearchTiming.mark(),1,d.options.size)
                    }
                }
                return fast
            }
        }
        if(!mathFirst&&atelier.research.unified.CleanSlotDP35.enabled){
            val compact=compactRuntime(frame,q,review)
            if(compact!=null)return compact
        }
        return runtimeOriginal(frame,q,review)
    }
    private fun runtimeOriginal(frame:T.Frame,q:T.Request,review:T.Review):Result{
        // Preserve existing D169 separate stabilization path; never
        // reinterpret its per-stratum proof in this exact-profile domain.
        if(q.policy!=U.Policy.MODE||q.stabilize)return incomplete("SEPARATE_EXISTING_STABILIZATION")
        // An independent all-legal-plans necessary-time proof, not a
        // conclusion from an empty/limited research search.
        val impossible=NativeHardBlockage34.prove(frame,q)
        if(impossible!=null)return Result(D.Result(D.Outcome.USER_BLOCKED_CHANGE_INPUT_OR_CANCEL,
            impossible.reason),0)
        val batch=if(PlacementBatch35.enabled||PlacementBatch35.verify)PlacementBatch35(frame,review)else null
        val compactAlternates=mutableMapOf<T.Request,CompactCleanProof35>()
        val cleanAlternate:((T.Request)->E.Ending?)?=if(atelier.research.unified.CleanSlotDP35.enabled){req->
            val proof=T.compactCleanProof(frame,req,review)
            if(proof==null||proof.choices.none{it.point.score.single==0})null
            else {
                val v=proof.choices.map{c->
                    val x=X.runtime(c)
                    E.Candidate(c,E.Scope(x.exposure,c.required,c.historyReviewRequired),NativeStructuralRatio33.runtime(c))
                }
                compactAlternates[req]=proof
                Stage35SearchTiming.record("compact_clean_alternate","action=${req.action},mode=${req.mode}","COMPLETE",Stage35SearchTiming.mark(),v.size.toLong(),v.size)
                E.Ending(req.mode,"READY",v.groupBy{it.scope}.map{E.Group(it.key,it.value)})
            }
        }else null
        val compactConstants=mutableMapOf<T.Request,CompactConstantScope35>()
        val exactCompact:((T.Request)->E.Ending?)?=if(java.lang.Boolean.getBoolean("atelier.research.compactRemainder35")){req->
            val start=Stage35SearchTiming.mark()
            val proof=T.compactRemainderProof35(frame,req,review)
            if(proof==null)null else {
                compactConstants[req]=proof
                val v=proof.choices.map{c->E.Candidate(c,proof.scope(c),NativeStructuralRatio33.runtime(c))}
                Stage35SearchTiming.record("compact_remainder_scope","action=${req.action},mode=${req.mode}","COMPLETE",start,v.size.toLong(),v.size)
                E.Ending(req.mode,if(v.isEmpty())"NO_WITNESS_IN_DOMAIN" else "READY",v.groupBy{it.scope}.map{E.Group(it.key,it.value)})
            }
        }else null
        val evidence=E.preview(frame,q,review,batch,cleanAlternate,exactCompact,java.lang.Boolean.getBoolean("atelier.research.mathFirst35"))
        if(evidence.status!="COMPLETE_EXACT_PROFILE_EVIDENCE")return incomplete(evidence.status).copy(
            detail="selected:${evidence.selected.mode}:${evidence.selected.status}"+
                evidence.alternate.joinToString(""){",alternate:${it.mode}:${it.status}"})
        val all=evidence.selected.accepted.map(::materialize)
        val trueEnding=all.any{it.vector.score.single==0}
        val needsException=!trueEnding&&
            (evidence.selected.all.size>all.size||evidence.alternate.any{it.all.isNotEmpty()})
        val reference:(N.Candidate)->P.Result={a->
            val chosen=a.choice!!
            val compact=compactAlternates[chosen.request]
            val constant=compactConstants[chosen.request]
            if(compact!=null)compact.reference(chosen) else if(constant!=null)constant.reference(chosen) else P.certify(a.vector,frame.capture.rules.poseSeconds){match->
                val ref=T.scopedPreview(frame,chosen.request.copy(policy=U.Policy.PLACEMENT),review,match,chosen,batch=batch)
                P.Search(ref.status,ref.choices.map(X::runtime).zip(ref.choices.map{it.point.phases}))
            }
        }
        if(needsException)return exceptionRoute(frame.capture.rules,evidence,frame.capture.phases,reference)
        if(all.any{it.choice?.point?.topologyEvidence?.complete!=true})
            return incomplete("RELEVANT_TOPOLOGY_NOT_VALIDATED",all.size)
        return route(frame.capture.rules,all,frame.capture.phases,reference)
    }
}

