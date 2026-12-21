package com.ateliertime.domain.planner4a

import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import com.ateliertime.domain.PlanningMode
import com.ateliertime.domain.PhaseKind
import com.ateliertime.domain.PoseSource
import com.ateliertime.domain.SchedulePhase

/**
 * Stage 7 integration port, not an action/approval controller.
 *
 * All supplied slices must represent the same exact receipt and ending (the
 * V4 engine verifies that). The caller supplies the complete set of existing
 * legal boundary shapes for that receipt. No legacy candidate enumeration,
 * automatic approval, fallback, or cross-receipt comparison occurs here.
 * A Selected is a nomination, NEVER permission to mutate a timer or preset.
 */
internal object ExactPlannerPort4A {
    sealed interface Nomination {
        data class Selected(
            val mode: PlanningMode,
            val slice: D.Slice,
            val phases: List<R.Phase>,
            val receipt: R.Receipt,
            val witness: F.Witness,
            val endingQuality: Boolean,
        ) : Nomination
        data class Review(val reason: String) : Nomination
        data class EmptyReceipt(val reason: String) : Nomination
        data class OutsideDomain(val reason: String) : Nomination
    }

    fun nominate(
        mode: PlanningMode,
        slices: List<D.Slice>,
        context: F.Context,
    ): Nomination {
        if (slices.isEmpty()) return Nomination.OutsideDomain("NO_CAPTURED_BOUNDARY")
        val ranked: D.Ranked = when (mode) {
            PlanningMode.OPTIMIZE -> when (val result = D.optimize(slices)) {
                is D.Optimize.Ready -> result
                is D.Optimize.Empty -> return Nomination.EmptyReceipt(result.reason)
                is D.Optimize.OutsideExactExtraction -> return Nomination.OutsideDomain(result.reason)
            }
            PlanningMode.PRESERVE -> when (val result = D.preserve(slices, context)) {
                is D.Preserve.Ready -> result
                is D.Preserve.Empty -> return Nomination.EmptyReceipt(result.reason)
                is D.Preserve.OutsideExactExtraction -> return Nomination.OutsideDomain(result.reason)
            }
        }
        val result = D.nominate(ranked, context)
        return when (result.status) {
            F.Status.REVIEW -> Nomination.Review(result.reason)
            F.Status.EMPTY -> Nomination.EmptyReceipt(result.reason)
            F.Status.SELECTED -> {
                val witness = checkNotNull(result.selected)
                val phases = checkNotNull(result.selectedPhases)
                val slice = slices.single { it.key == witness.sliceKey }
                check(result.relation.containsFinal(witness))
                check(R.matches(slice.boundary, phases))
                check(phases.sumOf { it.seconds } == slice.boundary.budget.remaining)
                Nomination.Selected(mode, slice, phases.toList(), slice.boundary.receipt, witness, ranked.quality)
            }
        }
    }

    /** Existing independent 8pp placement reference. This is not Optimize;
     * it is the same-receipt placement-only reference for either mode.
     * The result remains an explicit decision, not automatic authorization. */
    fun placementDecision(
        nominal: P.Nominal,
        completeComparableSlices: List<D.Slice>,
    ): P.Decision {
        if (!nominal.automatic || nominal.perOrdinal.isEmpty()) return P.Decision.NOT_APPLICABLE
        if (!nominal.comparable || completeComparableSlices.isEmpty()) return P.Decision.REVIEW
        return D.decision(nominal, D.independentReference(completeComparableSlices))
    }
}

/** Lossless conversion for the native boundary and final nominated witness.
 * Other means Preparation or Summary only, distinguished by native metadata.
 * IDs are NEVER renamed after scoring or receipt calculation. */
internal object NativePhase4A {
    fun toMath(p: SchedulePhase, nominalRestSeconds: Int, specialSeconds: Int): R.Phase =
        R.Phase(
            id = p.id,
            kind = when (p.kind) {
                PhaseKind.POSE -> M.PhaseKind.POSE
                PhaseKind.SHORT_BREAK -> M.PhaseKind.ORDINARY_REST
                PhaseKind.SPECIAL_BREAK -> M.PhaseKind.SPECIAL
                PhaseKind.PREPARATION, PhaseKind.SUMMARY -> M.PhaseKind.OTHER
            },
            seconds = p.durationSeconds.toLong(),
            regular = p.poseSource == PoseSource.REGULAR && p.kind == PhaseKind.POSE,
            genuine = p.kind == PhaseKind.SPECIAL_BREAK && specialSeconds > nominalRestSeconds,
        )

    /** protectedMetadata includes every head/foot phase, with native source and
     * opening-group metadata. The caller must separately check the protected
     * target, cursor, observed history and deadline before authorization. */
    fun materialize(
        nomination: ExactPlannerPort4A.Nomination.Selected,
        protectedMetadata: Map<String, SchedulePhase>,
    ): List<SchedulePhase> = materialize(nomination.slice.boundary,nomination.phases,protectedMetadata)

    fun materialize(q:R.Boundary,phases:List<R.Phase>,
        protectedMetadata:Map<String,SchedulePhase>):List<SchedulePhase> {
        check(protectedMetadata.keys == (q.head + q.foot).map { it.id }.toSet())
        check((q.head + q.foot).all { p ->
            protectedMetadata[p.id]?.let { native ->
                val kind = when (native.kind) {
                    PhaseKind.POSE -> M.PhaseKind.POSE
                    PhaseKind.SHORT_BREAK -> M.PhaseKind.ORDINARY_REST
                    PhaseKind.SPECIAL_BREAK -> M.PhaseKind.SPECIAL
                    PhaseKind.PREPARATION, PhaseKind.SUMMARY -> M.PhaseKind.OTHER
                }
                kind == p.kind && native.durationSeconds.toLong() == p.seconds &&
                    (native.kind == PhaseKind.POSE && native.poseSource == PoseSource.REGULAR) == p.regular
            } == true
        })
        var cursor = 0
        var pose = 0
        var rest = 0
        val result = phases.map { p ->
            val fixed = protectedMetadata[p.id]
            val kind = when (p.kind) {
                M.PhaseKind.POSE -> PhaseKind.POSE
                M.PhaseKind.ORDINARY_REST -> PhaseKind.SHORT_BREAK
                M.PhaseKind.SPECIAL -> PhaseKind.SPECIAL_BREAK
                M.PhaseKind.OTHER -> checkNotNull(fixed).kind.also {
                    check(it == PhaseKind.PREPARATION || it == PhaseKind.SUMMARY)
                }
            }
            check(fixed == null || fixed.kind == kind)
            val duration = Math.toIntExact(p.seconds)
            check(duration > 0)
            val end = Math.addExact(cursor, duration)
            val phase = SchedulePhase(
                id = p.id, kind = kind, startSeconds = cursor, endSeconds = end,
                poseNumber = if (kind == PhaseKind.POSE) ++pose else null,
                poseSource = if (kind == PhaseKind.POSE) {
                    if (p.regular) PoseSource.REGULAR else checkNotNull(fixed?.poseSource)
                } else null,
                openingGroupId = fixed?.openingGroupId,
                breakOrdinal = if (fixed?.openingGroupId == null &&
                    (kind == PhaseKind.SHORT_BREAK || kind == PhaseKind.SPECIAL_BREAK)) ++rest else null,
            )
            cursor = end
            phase
        }
        check(cursor.toLong() == q.budget.remaining)
        check(result.map { it.id }.distinct().size == result.size)
        return result
    }
}
