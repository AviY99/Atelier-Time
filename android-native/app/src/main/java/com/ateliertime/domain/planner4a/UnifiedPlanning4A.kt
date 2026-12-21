package com.ateliertime.domain.planner4a

import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import com.ateliertime.domain.*

/** Native app-facing preview port. Does not call a legacy optimizer or
 * create ApprovedSession. A complete decision/receipt transaction must
 * own the returned preview before it can replace a live timeline. */
internal object UnifiedPlanning4A {
    sealed interface Preview {
        data class Proposed(
            val selection: ExactPlannerPort4A.Nomination.Selected,
            val phases: List<SchedulePhase>,
        ) : Preview
        data class Review(val reason: String) : Preview
        data class EmptyReceipt(val reason: String) : Preview
        data class OutsideDomain(val reason: String) : Preview
    }

    fun freshEditor(
        rules: SessionRules,
        ending: FinalPoseChoice,
        mode: PlanningMode,
        exactReceipt: R.Receipt,
    ): Preview = when (val captured = FreshEditorBoundary4A.capture(rules, ending, exactReceipt)) {
        is FreshEditorBoundary4A.Capture.Review -> Preview.Review(captured.reason)
        is FreshEditorBoundary4A.Capture.Ready ->
            capturedBoundary(mode, listOf(captured.slice), captured.context,
                mapOf(captured.slice.key to captured.protectedMetadata))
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
        is ExactPlannerPort4A.Nomination.Selected -> Preview.Proposed(result,
            NativePhase4A.materialize(result, protectedMetadataBySlice.getValue(result.slice.key)))
        is ExactPlannerPort4A.Nomination.Review -> Preview.Review(result.reason)
        is ExactPlannerPort4A.Nomination.EmptyReceipt -> Preview.EmptyReceipt(result.reason)
        is ExactPlannerPort4A.Nomination.OutsideDomain -> Preview.OutsideDomain(result.reason)
    }
}
