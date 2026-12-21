package com.ateliertime.domain.planner4a

import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import atelier.research.nativebridge.NativeTopology31 as T
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import com.ateliertime.domain.*

/** Native app-facing preview port. Does not call a legacy optimizer or
 * create ApprovedSession. A complete decision/receipt transaction must
 * own the returned preview before it can replace a live timeline. */
internal object UnifiedPlanning4A {
    data class Domain(val slices:List<D.Slice>,val context:F.Context,
        val protectedMetadata:Map<String,Map<String,SchedulePhase>>)

    sealed interface Preview {
        data class Proposed(
            val selection: ExactPlannerPort4A.Nomination.Selected,
            val phases: List<SchedulePhase>,
            val consent: NativeConsent4A.Evidence,
            val domain: Domain,
        ) : Preview
        data class UnchangedApproved(val phases: List<SchedulePhase>) : Preview
        data class Review(val reason: String) : Preview
        data class ActualReview(val evidence: NativeConsent4A.Clean.ActualReview) : Preview
        data class EmptyReceipt(val reason: String) : Preview
        data class OutsideDomain(val reason: String) : Preview
    }

    fun freshEditor(
        rules: SessionRules,
        ending: FinalPoseChoice,
        mode: PlanningMode,
        exactReceipt: R.Receipt = NativeConsent4A.cleanEditor(),
    ): Preview = when (val captured = FreshEditorBoundary4A.capture(rules, ending, exactReceipt)) {
        is FreshEditorBoundary4A.Capture.Review -> Preview.Review(captured.reason)
        is FreshEditorBoundary4A.Capture.Ready -> {
            val proposed=capturedBoundary(mode,listOf(captured.slice),captured.context,
                mapOf(captured.slice.key to captured.protectedMetadata))
            auditInitialOrEditor(rules,emptyList(),proposed)
        }
    }

    /** Initial Finish preview; unchanged approval is distinct from V4 ranking. */
    fun initialFinish(mode:PlanningMode,input:InitialFinishBoundary4A.Input):Preview =
        when(val captured=InitialFinishBoundary4A.capture(input)){
            is InitialFinishBoundary4A.Capture.Review->Preview.Review(captured.reason)
            is InitialFinishBoundary4A.Capture.UnchangedApproved->Preview.UnchangedApproved(captured.phases)
            is InitialFinishBoundary4A.Capture.Ready->{
                val c=captured.boundary
                val proposed=capturedBoundary(mode,listOf(c.slice),captured.context,
                    mapOf(c.slice.key to c.protectedMetadata))
                auditInitialOrEditor(input.session.rules,input.session.phases,proposed)
            }
        }

    private fun auditInitialOrEditor(rules:SessionRules,before:List<SchedulePhase>,v:Preview):Preview{
        if(v !is Preview.Proposed)return v
        val r=if(rules.specialBreakCount==0)rules.copy(placement=SpecialBreakPlacement())else rules
        val audit=T.audit(r,v.phases,Math.toIntExact(v.selection.slice.boundary.budget.remaining))
        val identities=C.initial(if(before.isEmpty())v.phases else before,v.phases)
        return if(!audit.matches||identities==null)Preview.Review("NATIVE_INITIAL_OR_EDITOR_TOPOLOGY_REVIEW:"+audit.issues.joinToString(","))
            else v
    }

    /** First attempt in the existing clean/accepted receipt. Positive
     * protected replay exposure or unresolved actual evidence is shown
     * separately; it cannot be solved away by a different tail. */
    fun cleanRuntime(mode:PlanningMode,input:AlternatingRuntimeBoundary4A.Input):Preview =
        when(val clean=NativeConsent4A.cleanRuntime(input.action,input.history,input.rules,
            input.before,input.currentId,input.targetId)){
            is NativeConsent4A.Clean.Ready->alternatingRuntime(mode,input.copy(exactReceipt=clean.receipt))
            is NativeConsent4A.Clean.ActualReview->Preview.ActualReview(clean)
            is NativeConsent4A.Clean.Review->Preview.Review(clean.reason)
        }

    /** Standard alternating runtime boundary. Still a proposal, and must
     * receive complete exact receipt/placement/owner review before commit. */
    fun alternatingRuntime(
        mode: PlanningMode,
        input: AlternatingRuntimeBoundary4A.Input,
    ): Preview = when (val captured = AlternatingRuntimeBoundary4A.capture(input)) {
        is AlternatingRuntimeBoundary4A.Capture.Review -> Preview.Review(captured.reason)
        is AlternatingRuntimeBoundary4A.Capture.Ready -> {
            val proposal = capturedBoundary(mode, captured.boundaries.map { it.slice }, captured.context,
                captured.boundaries.associate { it.slice.key to it.protectedMetadata })
            if (proposal !is Preview.Proposed) proposal
            else {
                val before = input.before
                val a = before.single { it.id == input.currentId }
                val t = before.single { it.id == input.targetId }
                val current = before.indexOf(a)
                val activeFinal = input.action == AlternatingRuntimeBoundary4A.Action.RESUME &&
                    a.kind == PhaseKind.POSE && a.poseSource == PoseSource.REGULAR &&
                    current == before.indexOfLast { it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR }
                val reentry = input.action == AlternatingRuntimeBoundary4A.Action.REPEAT_LAST &&
                    a.kind == PhaseKind.POSE && a.poseSource == PoseSource.REGULAR
                val protectedThrough = if (activeFinal || reentry) current-1 else current
                val after = proposal.phases
                val chosen = after.singleOrNull { it.id == t.id }
                val replay = input.action in listOf(AlternatingRuntimeBoundary4A.Action.RESTART,
                    AlternatingRuntimeBoundary4A.Action.REPEAT_LAST)
                val targetOk = chosen != null && chosen.kind == t.kind &&
                    chosen.startSeconds == t.startSeconds && chosen.poseNumber == t.poseNumber &&
                    chosen.breakOrdinal == t.breakOrdinal &&
                    (!replay || chosen == t) &&
                    (input.action != AlternatingRuntimeBoundary4A.Action.RESUME ||
                        input.targetCursorMs < chosen.endSeconds*1000L)
                val reentryOk = !reentry || after.any { it.id == a.id &&
                    it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR && it.poseNumber == a.poseNumber }
                if (!targetOk || !reentryOk ||
                    after.take(protectedThrough+1) != before.take(protectedThrough+1)) {
                    Preview.Review("NATIVE_PROTECTED_TARGET_PROJECTION_REVIEW")
                } else proposal
            }
        }
    }

    /** The same port for initial Finish and all Runtime action boundaries.
     * No new rule to reduce the lawful caller-supplied shape/receipt domain.
     * Must run off the main thread once wired into the launch/timer controller. */
    fun capturedBoundary(
        mode: PlanningMode,
        slices: List<D.Slice>,
        context: F.Context,
        protectedMetadataBySlice: Map<String, Map<String, SchedulePhase>>,
    ): Preview = when (val result = ExactPlannerPort4A.nominate(mode, slices, context)) {
        is ExactPlannerPort4A.Nomination.Selected -> {
            val consent=NativeConsent4A.evidence(result.slice.boundary,result.phases)
            if(consent==null)Preview.Review("NATIVE_EXACT_CONSENT_PROJECTION_REVIEW")
            else Preview.Proposed(result,
                NativePhase4A.materialize(result, protectedMetadataBySlice.getValue(result.slice.key)),consent,
                Domain(slices.toList(),context,protectedMetadataBySlice.toMap()))
        }
        is ExactPlannerPort4A.Nomination.Review -> Preview.Review(result.reason)
        is ExactPlannerPort4A.Nomination.EmptyReceipt -> Preview.EmptyReceipt(result.reason)
        is ExactPlannerPort4A.Nomination.OutsideDomain -> Preview.OutsideDomain(result.reason)
    }
}
