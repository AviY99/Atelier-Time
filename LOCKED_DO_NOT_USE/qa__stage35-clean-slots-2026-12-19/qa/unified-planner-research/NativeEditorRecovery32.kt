package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U

/** D142 explicit nominal-template recovery and exact legacy compatibility.
 * Frozen generator is used ONLY for this historical explicit template and
 * exact saved revision. It is not the joint domain's feasibility oracle. */
object NativeEditorRecovery32 {
    enum class Choice { EDITOR, FINAL_SESSION, SUMMARY }
    data class Recommendation(val groupIndex:Int,val oldSeconds:Int,val newSeconds:Int)
    data class Option(val choice:Choice,val rules:SessionRules,val phases:List<SchedulePhase>,
        val report:C.Report?,val required:NativeEditor32.Requirements?,val status:String)
    data class Review(val rules:SessionRules,val gap:TailBreakRemainder?,val recommendation:Recommendation?,
        val options:List<Option>,val status:String)
    data class Legacy(val session:ApprovedSession,val signature:String,val preserved:C.Report)
    /** Reopen via frozen catalog with signature check. Legacy C03 consent is
     * carried ONLY on this unchanged exact revision (Q5), never on a new draft. */
    fun openLegacy(store:PresetStore,id:String):Legacy {
        val session=PresetCatalog(store,newId={error("read only")}).open(id)
        val p=NativeEditor32.consent(session.rules,session.phases)
        return Legacy(session,PresetCatalog.signature(session),C.compare(p,p,session.rules.poseSeconds.toLong(),
            C.exposure(p),C.relations(p,session.rules.poseSeconds.toLong()).values.toSet()))
    }
    private fun option(choice:Choice,r:SessionRules,budget:Long,exact:Boolean=false):Option {
        val trial=if(exact)NativeEditor32.exactNominal(r,budget)else NativeEditor32.nominal(r,budget)
        if(trial==null||trial.hasBlockingIssues)
            return Option(choice,r,emptyList(),null,null,if(trial==null)"SEARCH_LIMIT" else "NOMINAL_TEMPLATE_UNAVAILABLE")
        val audit=NativeTopology31.audit(if(r.specialBreakCount==0)r.copy(placement=SpecialBreakPlacement())else r,trial.phases)
        check(audit.matches){audit.issues.toString()}
        val report=C.compare(emptyList(),NativeEditor32.consent(r,trial.phases),r.poseSeconds.toLong(),emptyMap(),emptySet())
        return Option(choice,r,trial.phases,report,NativeEditor32.requirements(report,false),
            if(trial.needsFinalPoseChoice)"FRESH_ENDING_REQUIRED" else "READY")
    }
    fun review(r:SessionRules,budget:Long=500_000):Review {
        val q=NativeEditor32.Request(budget=budget)
        if(NativeEditor32.inputIssues(r,q).isNotEmpty()||r.tailPoseExtensionSeconds!=0)
            return Review(r,null,null,emptyList(),"DRAFT_REVIEW")
        val native=NativeEditor32.nominal(r,budget)
            ?:return Review(r,null,null,emptyList(),"SEARCH_LIMIT")
        val gap=native.tailBreakRemainder?:return Review(r,null,null,emptyList(),"NO_NOMINAL_GAP")
        val residual=gap.remainingSeconds
        check(residual>0&&residual.toLong()<gap.attemptedBreakSeconds.toLong()+60)
        val editor=Option(Choice.EDITOR,r,emptyList(),null,null,"READY")
        if(residual%60!=0)return Review(r,gap,null,listOf(editor,
            Option(Choice.FINAL_SESSION,r,emptyList(),null,null,"EXACT_MINUTE_FIELD_REVIEW"),
            Option(Choice.SUMMARY,r,emptyList(),null,null,"EXACT_MINUTE_FIELD_REVIEW")),"NON_MINUTE_RESIDUAL_REVIEW")
        val recommendation=r.openingGroups.indices.reversed().firstNotNullOfOrNull { i->
            val old=r.openingGroups[i].breakAfterSeconds?:return@firstNotNullOfOrNull null
            if(old.toLong()+residual>Int.MAX_VALUE)return@firstNotNullOfOrNull null
            val changed=r.copy(openingGroups=r.openingGroups.mapIndexed{j,g->if(i==j)g.copy(breakAfterSeconds=old+residual)else g})
            val dry=option(Choice.EDITOR,changed,budget)
            if(dry.status in listOf("READY","FRESH_ENDING_REQUIRED"))Recommendation(i,old,old+residual)else null
        }
        val extended=option(Choice.FINAL_SESSION,r.copy(tailPoseExtensionSeconds=residual),budget)
        val newSummary=r.summarySeconds.toLong()+residual
        val summary=if(newSummary<r.totalSeconds)option(Choice.SUMMARY,r.copy(summarySeconds=newSummary.toInt()),budget)
          else Option(Choice.SUMMARY,r,emptyList(),null,null,"NOMINAL_TEMPLATE_UNAVAILABLE")
        return Review(r,gap,recommendation,listOf(editor,extended,summary),"REVIEW")
    }

    /** An exact non-minute residual is derived only from the verified nominal
     * D142 gap on a valid minute-field draft. Do not offer arbitrary seconds
     * or infer feasibility of the unified domain from this template. */
    internal fun reviewExact(r:SessionRules,budget:Long):Review {
        val old=review(r,budget)
        if(old.status!="NON_MINUTE_RESIDUAL_REVIEW")return old
        val residual=old.gap!!.remainingSeconds
        val extended=option(Choice.FINAL_SESSION,r.copy(tailPoseExtensionSeconds=residual),budget,true)
        val newSummary=r.summarySeconds.toLong()+residual
        val summary=if(newSummary<r.totalSeconds)
            option(Choice.SUMMARY,r.copy(summarySeconds=newSummary.toInt()),budget,true)
            else Option(Choice.SUMMARY,r,emptyList(),null,null,"NOMINAL_TEMPLATE_UNAVAILABLE")
        return old.copy(options=listOf(old.options.first(),extended,summary),status="EXACT_RESIDUAL_REVIEW")
    }
    /** Fresh scope on an explicitly selected plan. No product selection policy
     * imposed: the caller must identify the exact displayed point and scope.
     * This revision is research data, not a write to the legacy PresetStore. */
    data class SavedRevision(val approved:ApprovedSession,val report:C.Report,val required:NativeEditor32.Requirements,
        val signature:String)
    private fun warnings(p:List<SchedulePhase>):List<ScheduleIssue> {
        var work=0;var warned=false;val out=mutableListOf<ScheduleIssue>()
        for(v in p)when(v.kind){
            PhaseKind.POSE->{val prior=work;work+=v.durationSeconds
                if(work>1500&&!warned){out+=ScheduleIssue(IssueSeverity.WARNING,"rest_25_5",
                    "Posing exceeded 25 accumulated minutes without a qualifying rest of at least 5 minutes.",
                    v.startSeconds+(1500-prior).coerceAtLeast(0));warned=true}}
            PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK->if(v.durationSeconds>=300){work=0;warned=false}
            else->Unit
        }
        return out
    }
    /** An explicit in-memory Editor transaction. Apply/Edit/reset invalidates
     * all previous receipts, including a same-value edit; Save must use the
     * current full preview and separate explicit acknowledgement. */
    class Transaction(input:SessionRules,private val preciseEven:Boolean=false) {
        private fun frozen(r:SessionRules)=r.copy(openingGroups=java.util.Collections.unmodifiableList(ArrayList(r.openingGroups)),
            placement=r.placement.copy(breakOrdinals=java.util.Collections.unmodifiableList(ArrayList(r.placement.breakOrdinals))))
        var rules=frozen(input);private set
        private var current:Presented?=null
        private var receipt:Receipt?=null
        private var extensionApplied=false
        private var exactApplied:Choice?=null
        class Presented internal constructor(val rules:SessionRules,val phases:List<SchedulePhase>,
            val report:C.Report,val required:NativeEditor32.Requirements,val ending:FinalPoseChoice?)
        class Receipt internal constructor(internal val point:Presented)
        fun edit(next:SessionRules){rules=frozen(next);current=null;receipt=null;extensionApplied=false;exactApplied=null}
        fun inspect(budget:Long=500_000)=if(preciseEven)reviewExact(rules,budget)else review(rules,budget)
        fun apply(choice:Choice,budget:Long=500_000):Boolean {
            val review=inspect(budget);val option=review.options.singleOrNull{it.choice==choice}?:return false
            if(option.status !in listOf("READY","FRESH_ENDING_REQUIRED"))return false
            edit(option.rules)
            extensionApplied=choice==Choice.FINAL_SESSION
            if(review.status=="EXACT_RESIDUAL_REVIEW"&&choice!=Choice.EDITOR)exactApplied=choice
            return true
        }
        fun preview(q:NativeEditor32.Request)=if(preciseEven)NativeEditor32.precisePreview(rules,q,exactApplied==Choice.SUMMARY)else NativeEditor32.preview(rules,q)
        private fun present(r:SessionRules,p:List<SchedulePhase>,report:C.Report,required:NativeEditor32.Requirements,
            ending:FinalPoseChoice?):Presented {
            val safePhases=java.util.Collections.unmodifiableList(ArrayList(p))
            // Compute again from the exact displayed phases; no inherited approval.
            val checked=C.compare(emptyList(),NativeEditor32.consent(r,safePhases),r.poseSeconds.toLong(),emptyMap(),emptySet())
            check(checked==report&&NativeEditor32.requirements(checked,required.modeDeviation)==required)
            val value=Presented(frozen(r),safePhases,checked,required,ending);current=value;receipt=null;return value
        }
        /** Selection is from a freshly computed joint domain, not caller-made phases.
         * Mode deviation is explicitly surfaced; selected ending remains intent. */
        fun select(q:NativeEditor32.Request,stratum:U.Stratum):Presented? {
            current=null;receipt=null
            val result=preview(q)
            if(result.status!="READY")return null
            val p=result.points.singleOrNull{it.stratum==stratum}?:return null
            val ending=when(q.mode){
              U.Mode.EVEN->FinalPoseChoice.even()
              U.Mode.REMAINDER->FinalPoseChoice.remainder()
              U.Mode.CUSTOM->FinalPoseChoice.custom(q.customFirstSeconds!!)
            }
            return present(rules,p.phases,p.report,p.required,ending)
        }
        /** Approved unified calculation can choose an exact duration profile
         * different from the former per-stratum winner. Recompute complete
         * decision and witness on the current draft before presenting it;
         * do not trust caller-supplied phases, scores or a prior receipt.
         * D142 Apply paths remain separate and explicit.
         */
        fun selectCalculated(q:NativeEditor32.Request,displayed:NativeNominalSelection33.Candidate):Presented? {
            current=null;receipt=null
            if(!preciseEven||extensionApplied||exactApplied!=null||q.policy!=U.Policy.MODE||displayed.choice!=null)return null
            val calculated=NativeDecisionBridge33.editor(rules,q).decision?:return null
            val chosen=calculated.options.singleOrNull{it.payload==displayed}?.payload?:return null
            val exact=NativeEditor32.precisePreview(rules,q,topologyWinners=true,profileWinners=true)
            if(exact.status!="READY")return null
            val verified=CrossCountEvidence33.editor(exact).zip(exact.points).singleOrNull{(v,p)->
                v==chosen.vector&&p.phases==chosen.phases}?.second?:return null
            val ending=when(q.mode){
                U.Mode.EVEN->FinalPoseChoice.even()
                U.Mode.REMAINDER->FinalPoseChoice.remainder()
                U.Mode.CUSTOM->FinalPoseChoice.custom(q.customFirstSeconds!!)
            }
            return present(rules,verified.phases,verified.report,verified.required,ending)
        }
        /** D142 exact extension is an explicit exception, not general ranking.
         * Re-generate after Apply; there is still no save here. */
        fun selectAppliedExtension(budget:Long=500_000):Presented? {
            current=null;receipt=null
            if(!extensionApplied||rules.tailPoseExtensionSeconds<=0)return null
            val exact=exactApplied==Choice.FINAL_SESSION
            val v=option(Choice.FINAL_SESSION,rules,budget,exact)
            if(v.status!="READY")return null
            val native=(if(exact)NativeEditor32.exactNominal(rules,budget)else NativeEditor32.nominal(rules,budget))?:return null
            return present(rules,v.phases,v.report!!,v.required!!,native.selectedChoice)
        }
        /** Explicit exact Summary D142 template; no fresh ending is silently
         * chosen. A valid applied summary may instead enter joint preview. */
        fun selectAppliedExactSummary(budget:Long=500_000):Presented? {
            current=null;receipt=null
            if(exactApplied!=Choice.SUMMARY)return null
            val v=option(Choice.SUMMARY,rules,budget,true)
            if(v.status!="READY")return null
            val native=NativeEditor32.exactNominal(rules,budget)?:return null
            return present(rules,v.phases,v.report!!,v.required!!,native.selectedChoice)
        }
        fun acknowledge(point:Presented,accepted:NativeEditor32.Requirements):Receipt? {
            if(point!==current||accepted!=point.required)return null
            return Receipt(point).also{receipt=it}
        }
        fun save(point:Presented,approval:Receipt):SavedRevision? {
            if(point!==current||approval!==receipt||approval.point!==point||point.rules!=rules)return null
            val p=point.phases
            val report=C.compare(emptyList(),NativeEditor32.consent(rules,p),rules.poseSeconds.toLong(),emptyMap(),emptySet())
            if(report!=point.report||NativeEditor32.requirements(report,point.required.modeDeviation)!=point.required)return null
            val approved=ApprovedSession(ScheduleCandidate(rules,p,warnings(p),false,false,point.ending))
            receipt=null;current=null
            return SavedRevision(approved,report,point.required,PresetCatalog.signature(approved))
        }
    }
}
