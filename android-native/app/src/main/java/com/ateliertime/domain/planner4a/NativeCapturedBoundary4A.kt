package com.ateliertime.domain.planner4a

import atelier.research.math4a.ClosedExtraction4A
import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import com.ateliertime.domain.*

/** Data transfer for an initial-Finish or Runtime boundary established by
 * the native action owner. Does not manufacture action eligibility, receipt
 * or complete topology coverage. Count-dependent identity families, merge
 * cases and active-final boundaries must be supplied by the owner using
 * the existing rules, before ranking. */
internal object NativeCapturedBoundary4A {
    data class Shape(
        val key: String,
        val rules: SessionRules,
        val correctedTotalSeconds: Long,
        val ending: M.EndingRule,
        val before: List<SchedulePhase>,
        val head: List<SchedulePhase>,
        val foot: List<SchedulePhase>,
        val leadingRest: Boolean,
        val specials: List<M.Special>,
        val workIdsByRank: List<String>,
        val ordinaryIdsByRank: List<String>,
        val countRange: IntRange,
        val fixedLengths: Map<String, Long>,
        val fixedOrdinaryIdentities: Map<Int, String>,
        val protectedUtilityIncludedIds: Set<String>,
        val approvedRisk: Map<String, Long>,
        val approvedRelations: Set<R.Relation>,
        val exactReceipt: R.Receipt,
        val coordinates: P.Coordinates,
        val workEndIds: List<String> = emptyList(),
        val ordinaryIdsBySlot: List<String>? = null,
        val legal: (ClosedExtraction4A) -> Unit = {},
    )
    data class Captured(
        val slice: D.Slice,
        val protectedMetadata: Map<String, SchedulePhase>,
    )

    fun transfer(shape: Shape): Captured {
        val r = shape.rules
        val fixed = shape.head + shape.foot
        check(fixed.map { it.id }.distinct().size == fixed.size)
        check(shape.before.map { it.id }.distinct().size == shape.before.size)
        fun convert(p: SchedulePhase) = NativePhase4A.toMath(p, r.shortBreakSeconds, r.specialBreakSeconds)
        fun protected(p: SchedulePhase) = convert(p).copy(
            utilityIncluded = p.id in shape.protectedUtilityIncludedIds)
        val budget = M.Budget(shape.correctedTotalSeconds, fixed.sumOf { it.durationSeconds.toLong() },
            r.poseSeconds.toLong(), r.shortBreakSeconds.toLong(), shape.leadingRest,
            shape.specials.toList())
        val boundary = R.Boundary(budget, shape.ending,
            shape.head.map(::protected), shape.foot.map(::protected), shape.before.map(::convert),
            shape.workIdsByRank.toList(), shape.ordinaryIdsByRank.toList(), shape.countRange,
            shape.fixedLengths.toMap(), shape.fixedOrdinaryIdentities.toMap(),
            shape.approvedRisk.toMap(), shape.approvedRelations.toSet(), shape.exactReceipt, shape.legal,
            shape.workEndIds.toList(), shape.ordinaryIdsBySlot?.toList())
        return Captured(D.Slice(shape.key, boundary, shape.coordinates),
            fixed.associateBy { it.id })
    }
}
