package com.ateliertime.domain.planner4a

import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.nativebridge.DecisionTree33 as Tree
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import atelier.research.nativebridge.NativeTopology31 as T
import com.ateliertime.domain.*

/**
 * Connect the existing decision tree to one independently ranked V4
 * nomination and its complete supplied exact-receipt reference relation.
 * No scope discovery, new exception weights, legacy searches or decisions
 * across different receipts. Engineering review is not a product refusal.
 */
internal object NativeDecision4A {
    data class ReferenceAlternative(val slice:D.Slice,val phases:List<SchedulePhase>,
        val evidence:NativeConsent4A.Evidence,val nextLedger:L.Ledger?)
    data class PlacementProof(val decision:P.Decision,
        val references:D.References?=null,val alternatives:List<ReferenceAlternative> = emptyList(),
        val completeMaterialization:Boolean=true)
    data class Stabilization(val applicable:Boolean,val triggered:Boolean,val shiftMs:Long)

    private fun applicable(v:UnifiedPlanning4A.Preview.Proposed):Boolean{
        val s=v.selection.slice
        if(!v.domain.context.automaticPlacement||s.balance.ordinals.isEmpty())return false
        // NativePlacementReference33.initial: short/equal replacements
        // are not eligible for automatic initial repositioning.
        if(s.key=="native-initial-finish"&&s.boundary.budget.specials.none{it.genuine})return false
        return true
    }

    fun placement(v:UnifiedPlanning4A.Preview.Proposed):PlacementProof{
        if(!applicable(v))return PlacementProof(P.Decision.NOT_APPLICABLE)
        // Remain in the same exact receipt and the whole supplied
        // comparable slice set, not the selected strategy's winners.
        val chosen=v.selection
        val nominal=P.nominal(chosen.phases,chosen.slice.balance,automatic=true,comparable=true)
        val references=D.independentReference(v.domain.slices)
        val decision=D.decision(nominal,references)
        if(decision!=P.Decision.PRESENT_ALTERNATIVES)return PlacementProof(decision,references)
        val alternatives=mutableListOf<ReferenceAlternative>()
        var complete=true
        for((slice,ref) in references.all){
            val q=slice.boundary
            val math=when(ref){
                is P.Outcome.Fixed->q.head+q.foot
                is P.Outcome.Ready->ref.relation.uniqueWitness()?.let{ref.relation.materialize(q,it)}
                else->null
            }
            if(math==null||!R.matches(q,math)){complete=false;continue}
            val evidence=NativeConsent4A.evidence(q,math)
            if(evidence==null||evidence.receipt!=v.consent.receipt){complete=false;continue}
            val phases=NativePhase4A.materialize(q,math,v.domain.protectedMetadata.getValue(slice.key))
            alternatives+=ReferenceAlternative(slice,phases,evidence,null)
        }
        // When the exact relation contains unresolved ties, it stays
        // available as a relation; no arbitrary reference or partial dialog.
        return PlacementProof(decision,references,alternatives.distinctBy{it.phases},complete)
    }

    /** Existing D169 inclusive trigger, measured from the same forecast
     * and physical coordinate as NativeSpecialOptimization. An eligible
     * triggered band must be handled by its approved stabilization path;
     * never silently use the unstabilized raw proposal. */
    fun stabilization(p:RuntimeActionFrame4A.Proposal):Stabilization{
        val i=p.frame.input
        val r=i.rules
        val single=i.before.filter{it.kind==PhaseKind.SPECIAL_BREAK}.singleOrNull()
            ?:return Stabilization(false,false,0)
        val chosen=p.preview.selection.slice
        val eligible=r.placement.automatic&&i.action!=AlternatingRuntimeBoundary4A.Action.RESUME&&
            r.specialBreakSeconds>r.shortBreakSeconds&&
            single.id in chosen.balance.ordinals&&single.startSeconds*1000L>i.currentCursorMs&&
            p.preview.domain.slices.all{s->s.boundary.budget.specials.any{
                it.id==single.id&&it.genuine&&it.allowedSlots==null}}
        if(!eligible)return Stabilization(false,false,0)
        val next=p.preview.phases.singleOrNull{it.id==single.id}
            ?:return Stabilization(true,true,0)
        val oldForecast=i.nowMs-i.originalStartMs+single.startSeconds*1000L-i.currentCursorMs
        val rawForecast=i.nowMs-i.originalStartMs+next.startSeconds*1000L-i.targetCursorMs
        val shift=kotlin.math.abs(rawForecast-oldForecast)
        return Stabilization(true,D.shiftTrigger(true,M.z(shift),r.poseSeconds.toLong(),1000),shift)
    }

    /** A preferred proposal can be confirmed through this route only
     * once the existing tree actually authorizes offering it. Placement
     * choices, distinct exceptions and triggered D169 remain separate. */
    class Permit internal constructor(val proposal:RuntimeActionFrame4A.Proposal,
        val placement:P.Decision,val alternative:ReferenceAlternative?=null,
        val displayedAlternatives:List<ReferenceAlternative> = emptyList()){
        val phases get()=alternative?.phases?:proposal.preview.phases
        val evidence get()=alternative?.evidence?:proposal.preview.consent
        val ledger get()=alternative?.nextLedger?:proposal.nextLedger
    }
    sealed interface Runtime {
        data class Accepted(val permit:Permit):Runtime
        data class PlacementChoice(val nominal:RuntimeActionFrame4A.Proposal,
            val alternatives:List<ReferenceAlternative>,val proof:PlacementProof):Runtime
        data class Review(val reason:String,val placement:PlacementProof?=null,
            val stabilization:Stabilization?=null):Runtime
    }

    /** The user may retain the nominated strategy plan or select a
     * certified placement reference. Neither path changes the launch mode.
     * The chosen alternative never masquerades as a strategy optimum. */
    fun choosePlacement(choice:Runtime.PlacementChoice,alternative:ReferenceAlternative?,
        accepted:Boolean):Permit?{
        if(!accepted||choice.proof.decision!=P.Decision.PRESENT_ALTERNATIVES||
            !choice.proof.completeMaterialization||choice.alternatives.isEmpty())return null
        if(alternative!=null&&(choice.alternatives.none{it===alternative}||alternative.nextLedger==null))
            return null
        return Permit(choice.nominal,P.Decision.PRESENT_ALTERNATIVES,alternative,choice.alternatives.toList())
    }

    fun runtime(p:RuntimeActionFrame4A.Proposal):Runtime{
        val v=p.preview
        if(v.consent.requiresExplicitReview||!v.selection.endingQuality)
            return Runtime.Review("EXACT_EXCEPTION_OR_ENDING_COMPARISON_REQUIRED")
        val shift=stabilization(p)
        if(shift.triggered)return Runtime.Review("D169_EXISTING_STABILIZATION_REQUIRED",stabilization=shift)
        val placement=placement(v)
        if(placement.decision==P.Decision.REVIEW)return Runtime.Review("PLACEMENT_REFERENCE_REVIEW",placement)
        val nominal=Tree.Option("nominal",v.phases,Tree.Scope.ACCEPTED)
        val pref=Tree.PreferenceProof(Tree.Preference.UNIQUE,setOf(nominal.id))
        val alternatives=mutableListOf<ReferenceAlternative>()
        if(placement.decision==P.Decision.PRESENT_ALTERNATIVES){
            if(!placement.completeMaterialization)
                return Runtime.Review("PLACEMENT_REFERENCE_TIE_REPRESENTATION_REQUIRED",placement)
            val i=p.frame.input
            for(a in placement.alternatives){
                if(a.phases==v.phases)continue
                val topology=T.project(i.rules,i.before,a.phases,T.Action.valueOf(i.action.name),
                    i.currentId,i.targetId,i.currentCursorMs,Math.toIntExact(i.correctedTotalSeconds),p.frame.ledger)
                val identity=L.advance(p.frame.ledger,i.before,a.phases)
                if(!topology.complete||topology.phases!=a.phases||!identity.ready)
                    return Runtime.Review("PLACEMENT_ALTERNATIVE_TOPOLOGY_REVIEW",placement)
                alternatives+=a.copy(nextLedger=identity.ledger)
            }
            if(alternatives.isEmpty())return Runtime.Review("MATERIAL_PLACEMENT_ALTERNATIVE_NOT_PROVEN",placement)
        }
        val options=alternatives.mapIndexed{j,a->Tree.Option("placement-$j",a.phases,Tree.Scope.ACCEPTED)}
        val pp=when(placement.decision){
            P.Decision.NOT_APPLICABLE->Tree.PlacementProof(Tree.Placement.NOT_APPLICABLE)
            P.Decision.KEEP_NOMINAL->Tree.PlacementProof(Tree.Placement.CERTIFIED_WITHIN_8PP)
            P.Decision.PRESENT_ALTERNATIVES->Tree.PlacementProof(Tree.Placement.CERTIFIED_ABOVE_8PP,options.map{it.id}.toSet())
            P.Decision.REVIEW->error("Already reviewed")
        }
        val result=Tree.decide(Tree.Search.COMPLETE,Tree.LegalCoverage.RESEARCH_DOMAIN_ONLY,
            listOf(nominal)+options,emptyList(),pref,pp,Tree.ExceptionProof(Tree.ExceptionComparison.NOT_NEEDED))
        return when(result.outcome){
            Tree.Outcome.AUTO_PROPOSAL->Runtime.Accepted(Permit(p,placement.decision))
            Tree.Outcome.USER_PLACEMENT_CHOICE->Runtime.PlacementChoice(p,alternatives.toList(),placement)
            else->Runtime.Review(result.reason,placement)
        }
    }
}
