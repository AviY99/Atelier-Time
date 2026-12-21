package com.ateliertime.domain.planner4a

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import com.ateliertime.domain.*

/** Projection of captured native facts to the approved V4 coordinates.
 * Equivalent to NativeSpecialOptimization's observed/virtual and physical
 * gross calculations. No time is sampled or frozen by the solver. */
internal object RuntimeCoordinates4A {
    fun history(fragments: List<RuntimeTimelineSegment>): List<M.Fragment> =
        fragments.map { f ->
            M.Fragment(when (f.kind) {
                PhaseKind.POSE -> M.PhaseKind.POSE
                PhaseKind.SHORT_BREAK -> M.PhaseKind.ORDINARY_REST
                PhaseKind.SPECIAL_BREAK -> M.PhaseKind.SPECIAL
                PhaseKind.PREPARATION, PhaseKind.SUMMARY, null -> M.PhaseKind.OTHER
            }, f.durationSeconds.toLong(), f.observed)
        }

    /** Caller captures the observations through the action instant (not merely
     * the last persisted checkpoint). The virtual target may precede the
     * live cursor for Replay; never substitute planned work for history.
     * originalOrdinals and scoredOrdinals come from the existing scope. */
    fun coordinates(
        before: List<SchedulePhase>,
        actual: List<RuntimeTimelineSegment>,
        originalStartMs: Long,
        physicalDeadlineMs: Long,
        nowMs: Long,
        targetCursorMs: Long,
        summarySeconds: Int,
        originalOrdinals: Int,
        scoredOrdinals: Map<String, Int>,
        fixedRestCorrection: Map<Int, Long> = emptyMap(),
    ): P.Coordinates {
        val observed = actual.filter { it.observed && it.kind == PhaseKind.POSE }
            .sumOf { it.durationSeconds.toLong() } * 1000L
        val virtual = before.filter { it.kind == PhaseKind.POSE }.sumOf {
            (minOf(it.endSeconds * 1000L, targetCursorMs) - it.startSeconds * 1000L).coerceAtLeast(0L)
        }
        return P.Coordinates(
            s = 1000, eta = observed - virtual,
            gamma = nowMs - originalStartMs - targetCursorMs,
            grossLength = physicalDeadlineMs - originalStartMs - summarySeconds * 1000L,
            originalOrdinals = originalOrdinals, context = P.Context.RUNTIME,
            fixedRestCorrection = fixedRestCorrection.toMap(), ordinals = scoredOrdinals.toMap(),
        )
    }
}
