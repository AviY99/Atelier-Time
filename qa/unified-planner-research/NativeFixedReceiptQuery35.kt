package atelier.research.nativebridge

import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.unified.UnifiedSearch as U
import java.math.BigInteger as B

/** Remaining fixed topology domains: exact canonical duration profiles
 * only, one known placement vector per feasible count/terminal branch.
 * Original native fixed arithmetic/projector handles identity and clock.
 * No search over placement permutations or arbitrary duration assignments;
 * no cross-receipt ranking, no authorization, no product route. */
internal object NativeFixedReceiptQuery35 {
    private data class Key(val exposure:X.Exposure,val required:T.Requirements,val history:Boolean)
    fun prove(frame:T.Frame,q:T.Request,review:T.Review):ReplayDecision35.ScopeQuery?{
        if(review!==T.constantScopeReview35||q.targetId !in frame.eligible||q.stabilize||
            q.policy!=U.Policy.MODE||q.risk!=U.Risk.ANY||q.structure!=U.Structure.ANY)return null
        val b=A.prepare(frame.capture,q.action,q.targetId).boundary?:return null
        val solved=NativeSpecialOptimization.solve(b,q.mode,q.risk,q.structure,q.policy,q.num,q.den,
            budget=q.budget,approvedRisk=frame.scope.risk,approvedRelations=frame.scope.relations,
            topologyWinners=true,profileWinners=true,directFixedScope=true)
        if(solved.status!="COMPLETE"||solved.points.any{it.score.loss.signum()!=0||it.topologyEvidence?.complete!=true})return null
        val candidates=solved.points.map{p->
            val choice=T.Choice(q,frame,b,p,T.requirements(p,review))
            N.Candidate(X.runtime(choice),p.phases,choice)
        }.distinctBy{it.phases}
        fun key(c:N.Candidate)=Key(c.vector.exposure,c.choice!!.required,c.choice.historyReviewRequired)
        val groups=candidates.groupBy(::key)
        val entries=groups.values.toList()
        fun family(xs:List<N.Candidate>):ReplayDecision35.ImprovementFamily?{
            if(xs.isEmpty())return null
            return ReplayDecision35.ImprovementFamily(B.valueOf(xs.size.toLong())){rank->xs[rank.intValueExact()]}
        }
        val select:(T.Choice,Boolean)->ReplayDecision35.ScopeSelection={anchor,preserve->
            require(anchor.frame===frame&&anchor.request==q&&anchor.point.score.loss.signum()==0)
            val v=X.runtime(anchor);val group=groups.getValue(Key(v.exposure,anchor.required,anchor.historyReviewRequired))
            require(group.any{it.phases==anchor.point.phases})
            val pref=N.nominateConsentScope(W.best(frame.capture.rules,group,preserve),frame.capture.phases,true)
            check(pref.reason in listOf("NOMINAL_STRUCTURE_NOMINATED","EXACT_STRUCTURAL_TIE_UNRESOLVED","NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED"))
            val nominees=pref.chosen?.let{listOf(it)}?:pref.candidates
            val applicable=v.automatic&&v.perOrdinal.isNotEmpty()
            val refs=if(applicable){
                val best=group.minWithOrNull(Comparator{a,d->P.comparePlacement(a.vector,d.vector)})!!
                group.filter{P.comparePlacement(it.vector,best.vector)==0}
            }else emptyList()
            val present=refs.count{D.assess(v,it.vector,true).result==D.Result.PRESENT_ALTERNATIVES}
            ReplayDecision35.ScopeSelection(group.minOf{it.vector.score.single},family(nominees),family(refs),
                pref.reason=="NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED",B.valueOf((refs.size-present).toLong()),
                B.valueOf(present.toLong()),applicable)
        }
        return ReplayDecision35.ScopeQuery(select,{B.valueOf(entries.size.toLong())}){rank->
            require(rank.signum()>=0&&rank<B.valueOf(entries.size.toLong()))
            entries[rank.intValueExact()].first().choice!!
        }
    }
}
