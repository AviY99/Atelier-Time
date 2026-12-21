package com.ateliertime.domain.planner4a

import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import com.ateliertime.domain.*

/**
 * First native boundary adapter: fresh Editor with an explicit ending and
 * one exact receipt supplied by the decision controller. Mirrors the
 * protected-opening and shared-leading-rest construction of NativeEditor32,
 * WITHOUT invoking AlternatingDomain.generate or UnifiedSearch.
 * D142 recovery, missing input/ending and old saved revisions stay with their
 * existing controllers. This adapter does not discover possible receipts or
 * decide that an empty receipt proves the lesson impossible.
 */
internal object FreshEditorBoundary4A {
    sealed interface Capture {
        data class Ready(val slice: D.Slice, val context: F.Context,
            val protectedMetadata: Map<String, SchedulePhase>) : Capture
        data class Review(val reason: String) : Capture
    }

    fun capture(r: SessionRules, choice: FinalPoseChoice, receipt: R.Receipt): Capture {
        if (r.totalSeconds <= 0 || r.summarySeconds !in 0 until r.totalSeconds ||
            r.poseSeconds < 60 || r.shortBreakSeconds <= 0 || r.specialBreakSeconds <= 0 ||
            r.specialBreakCount < 0) return Capture.Review("DRAFT_INPUT")
        if (r.tailPoseExtensionSeconds != 0) return Capture.Review("D142_EXPLICIT_RESOLUTION_REQUIRED")
        if (r.openingGroups.any { it.count <= 0 || it.poseSeconds < 60 ||
                it.breakAfterSeconds == null || it.breakAfterSeconds < 0 } ||
            r.openingGroups.lastOrNull()?.let { checkNotNull(it.breakAfterSeconds) <= 0 } == true)
            return Capture.Review("OPENING_INPUT")
        if ((listOf(r.totalSeconds, r.summarySeconds, r.poseSeconds, r.shortBreakSeconds,
                r.specialBreakSeconds) + r.openingGroups.flatMap { listOf(it.poseSeconds,
                checkNotNull(it.breakAfterSeconds)) }).any { it % 60 != 0 })
            return Capture.Review("MINUTE_PRECISION")
        if (r.preparationSeconds !in listOf(0, 10) ||
            (r.openingGroups.any { it.count > 1 } && r.preparationSeconds != 10))
            return Capture.Review("FRESH_PREPARATION_INPUT")
        if (choice.mode == FinalPoseMode.CUSTOM_SPLIT) {
            if (choice.firstPoseSeconds?.let { it >= 60 && it % 60 == 0 } != true)
                return Capture.Review("CUSTOM_FIRST_INPUT")
        } else if (choice.firstPoseSeconds != null) return Capture.Review("ENDING_INPUT")
        if (!receipt.exactEnding || receipt.actual != null)
            return Capture.Review("RECEIPT_OUTSIDE_FRESH_EDITOR")
        val manual = r.placement.breakOrdinals.sorted()
        if (!r.placement.automatic && r.specialBreakCount > 0 &&
            (manual.size != r.specialBreakCount || manual.any { it <= 0 } ||
                manual.distinct().size != manual.size)) return Capture.Review("MANUAL_ORDINALS")

        val shared = r.cycleStart == CycleStart.BREAK_FIRST &&
            r.openingGroups.lastOrNull()?.breakAfterSeconds == r.shortBreakSeconds
        val leading = r.cycleStart == CycleStart.BREAK_FIRST &&
            (r.openingGroups.isEmpty() || shared)
        val lead = if (leading) 1 else 0
        var opening = 0L
        for ((i, g) in r.openingGroups.withIndex()) {
            val work = g.count.toLong() * g.poseSeconds + (g.count - 1L) * r.preparationSeconds
            val rest = if (shared && i == r.openingGroups.lastIndex) 0L
                else checkNotNull(g.breakAfterSeconds).toLong()
            if (work > r.workSeconds.toLong() - opening ||
                rest > r.workSeconds.toLong() - opening - work)
                return Capture.Review("NO_WITNESS_FIXED_PREFIX")
            opening += work + rest
        }
        val available = r.workSeconds.toLong() - opening
        val premium = r.specialBreakCount.toLong() *
            (r.specialBreakSeconds.toLong() - r.shortBreakSeconds)
        val cap = Math.floorDiv(available + r.shortBreakSeconds.toLong() * (1 - lead) - premium,
            60L + r.shortBreakSeconds)
        val minCount = maxOf(if (choice.mode == FinalPoseMode.CUSTOM_SPLIT) 2L else 1L,
            r.specialBreakCount.toLong() + 1L - lead)
        if (cap < minCount) return Capture.Review("NO_WITNESS_IN_ALTERNATING_BOUNDARY")
        val n = Math.toIntExact(cap)
        val head = mutableListOf<SchedulePhase>()
        var cursor = 0
        var pose = 0
        fun add(kind: PhaseKind, duration: Int, group: String, source: PoseSource? = null) {
            val end = Math.addExact(cursor, duration)
            head += SchedulePhase("editor-fixed-${head.size + 1}", kind, cursor, end,
                if (kind == PhaseKind.POSE) ++pose else null, source, group)
            cursor = end
        }
        for ((i,g) in r.openingGroups.withIndex()) {
            repeat(g.count) { j ->
                add(PhaseKind.POSE, g.poseSeconds, g.id, PoseSource.OPENING)
                if (j + 1 < g.count && r.preparationSeconds > 0)
                    add(PhaseKind.PREPARATION, r.preparationSeconds, g.id)
            }
            val d = checkNotNull(g.breakAfterSeconds)
            if (d > 0 && !(shared && i == r.openingGroups.lastIndex))
                add(PhaseKind.SHORT_BREAK, d, g.id)
        }
        check(cursor.toLong() == opening)
        val foot = if (r.summarySeconds == 0) emptyList() else listOf(
            SchedulePhase("editor-summary", PhaseKind.SUMMARY, r.workSeconds, r.totalSeconds))
        val genuine = r.specialBreakSeconds > r.shortBreakSeconds
        val autoSlots = if (r.placement.automatic && !genuine && r.specialBreakCount > 0)
            ((1-lead) until n).toSet() else null
        val specials = (1..r.specialBreakCount).map { i ->
            M.Special("editor-special-$i", r.specialBreakSeconds.toLong(), genuine, i,
                if (r.placement.automatic) autoSlots else setOf(manual[i-1]-lead))
        }
        val budget = M.Budget(r.totalSeconds.toLong(), opening + r.summarySeconds,
            r.poseSeconds.toLong(), r.shortBreakSeconds.toLong(), leading, specials)
        check(budget.N == n)
        val ending = when (choice.mode) {
            FinalPoseMode.EVEN_SPLIT -> M.EndingRule(M.Ending.EVEN)
            FinalPoseMode.REMAINDER -> M.EndingRule(M.Ending.REMAINDER)
            FinalPoseMode.CUSTOM_SPLIT -> M.EndingRule(M.Ending.CUSTOM,
                customFirst = checkNotNull(choice.firstPoseSeconds).toLong())
        }
        fun convert(p: SchedulePhase) = NativePhase4A.toMath(p, r.shortBreakSeconds, r.specialBreakSeconds)
        val boundary = R.Boundary(budget, ending, head.map(::convert), foot.map(::convert), emptyList(),
            (1..n).map { "editor-pose-$it" },
            (1..(n - 1 + lead - specials.size).coerceAtLeast(0)).map { "editor-rest-$it" },
            minCount.toInt()..n, approvedRisk = emptyMap(), approvedRelations = emptySet(), receipt = receipt)
        val coordinates = P.Coordinates(1, 0, 0, r.workSeconds.toLong(), r.specialBreakCount,
            P.Context.EDITOR, ordinals = specials.associate { it.id to checkNotNull(it.ordinal) })
        return Capture.Ready(D.Slice("fresh-editor", boundary, coordinates),
            F.Context(freshEditor = true, automaticPlacement = r.placement.automatic,
                ordinaryExcludedIds = head.filter { it.kind == PhaseKind.SHORT_BREAK }.map { it.id }.toSet(),
                metadataBySlice = mapOf("fresh-editor" to head.associate { it.id to
                    (it.openingGroupId ?: "") })),
            (head + foot).associateBy { it.id })
    }
}
