package com.ateliertime.domain.planner4a

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.StructuralFrontier4A as F
import com.ateliertime.domain.*

/**
 * NativeSpecialOptimization's existing alternating-suffix boundary, without
 * its AlternatingDomain.generate or UnifiedSearch. Input is captured after
 * the native action owner has established eligibility, target, correction
 * and exact receipt. This is a boundary builder, not a replacement owner.
 *
 * The existing count-dependent non-genuine replacement terminal collapse is
 * NOT represented by this standard rank-ID family. Return Review rather than
 * falsely asserting the standard slice exhausts the domain. The normal
 * unchanged target, terminal zero, and permitted active-final Resize have
 * explicit boundary representations. D169 placement stabilization and the
 * independent reference/receipt decision still belong to the controller.
 */
internal object AlternatingRuntimeBoundary4A {
    enum class Action { NEXT, RESTART, REPEAT_LAST, RESUME }

    data class Input(
        val action: Action,
        val rules: SessionRules,
        val before: List<SchedulePhase>,
        val history: List<RuntimeTimelineSegment>,
        val currentId: String,
        val targetId: String,
        val currentCursorMs: Long,
        val targetCursorMs: Long,
        val nowMs: Long,
        val originalStartMs: Long,
        val physicalDeadlineMs: Long,
        val correctedTotalSeconds: Long,
        val ending: M.EndingRule,
        /** Must include the owner's complete generation-scoped issued IDs. */
        val reservedIds: Set<String>,
        val approvedRisk: Map<String, Long>,
        val approvedRelations: Set<R.Relation>,
        val exactReceipt: R.Receipt,
    )

    sealed interface Capture {
        data class Ready(val boundary: NativeCapturedBoundary4A.Captured, val context: F.Context): Capture
        data class Review(val reason: String): Capture
    }

    private fun regular(p: SchedulePhase) = p.kind == PhaseKind.POSE && p.poseSource == PoseSource.REGULAR
    private fun rest(p: SchedulePhase, r: SessionRules) = p.openingGroupId == null &&
        (p.kind == PhaseKind.SPECIAL_BREAK || p.kind == PhaseKind.SHORT_BREAK && p.durationSeconds == r.shortBreakSeconds)

    fun capture(input: Input): Capture {
        val r = input.rules
        val p = input.before
        val current = p.indexOfFirst { it.id == input.currentId }
        val target = p.indexOfFirst { it.id == input.targetId }
        if (current < 0 || target < 0 || p.map { it.id }.distinct().size != p.size ||
            !input.reservedIds.containsAll(p.map { it.id }))
            return Capture.Review("NATIVE_CAPTURE_OR_IDENTITY_LEDGER_REQUIRED")
        if (r.shortBreakSeconds <= 0 || r.poseSeconds < 60 ||
            input.currentCursorMs !in p[current].startSeconds * 1000L until p[current].endSeconds * 1000L ||
            input.correctedTotalSeconds !in 1L..Int.MAX_VALUE.toLong())
            return Capture.Review("NATIVE_BOUNDARY_REQUIRED")
        val freshReentry = input.action == Action.REPEAT_LAST && regular(p[current])
        val actual = input.exactReceipt.actual
        if (input.action == Action.RESTART || input.action == Action.REPEAT_LAST) {
            if (actual == null || actual.replayTarget != input.targetId ||
                actual.history != RuntimeCoordinates4A.history(input.history) ||
                (freshReentry && actual.reentryId != input.currentId))
                return Capture.Review("EXACT_ACTUAL_REPLAY_RECEIPT_REQUIRED")
        }
        if (input.nowMs >= input.physicalDeadlineMs ||
            input.physicalDeadlineMs-input.originalStartMs-r.summarySeconds*1000L <= 0L)
            return Capture.Review("PHYSICAL_CLOCK_BOUNDARY_REQUIRED")
        val lock = if (freshReentry) current - 1 else current
        val last = p.indexOfLast(::regular)
        val activeFinal = input.action == Action.RESUME && current == last
        if (last < 0 || (!activeFinal && last <= lock) || p.drop(last + 1).any { it.kind != PhaseKind.SUMMARY })
            return Capture.Review("OUTSIDE_ALTERNATING_BOUNDARY")
        var first = last
        while (first - 2 > lock && regular(p[first-2]) && rest(p[first-1], r)) first -= 2
        val terminalZero = !activeFinal && target == current && regular(p[current]) &&
            input.action in listOf(Action.RESUME, Action.RESTART) &&
            input.correctedTotalSeconds == p[current].endSeconds.toLong() + r.summarySeconds &&
            p.drop(current + 1).all { regular(it) || it.kind == PhaseKind.SUMMARY ||
                it.kind == PhaseKind.SHORT_BREAK && rest(it,r) } && first == current + 2
        val leading = terminalZero || !activeFinal && r.placement.automatic && input.action != Action.RESUME &&
            first >= 2 && first - 1 > maxOf(current,target) && p[first-2].kind == PhaseKind.POSE && rest(p[first-1],r)
        if (leading) first--
        val head = p.take(first)
        var foot = p.drop(last+1)
        val template = p.subList(first,last+1)

        // NativeFinalMerge31 eligible() rule for a non-genuine terminal
        // replacement, exactly the missing count-dependent identity family.
        // Do not allow a standard-only result to hide that alternative.
        if (!activeFinal && !terminalZero && last >= 2 && regular(p[last-2]) &&
            p[last-1].kind == PhaseKind.SPECIAL_BREAK && p[last-1].openingGroupId == null &&
            p[last-1].durationSeconds <= r.shortBreakSeconds && last-2 > lock &&
            target != last-1 && target != last && !(freshReentry && current == last) &&
            template.any { it.id == p[last-1].id })
            return Capture.Review("TERMINAL_REPLACEMENT_COLLAPSE_BOUNDARY_REQUIRED")

        val genuine = p.filter { it.kind == PhaseKind.SPECIAL_BREAK && r.specialBreakSeconds > r.shortBreakSeconds }
        val scoring = genuine.mapIndexedNotNull { i,v ->
            (v.id to i+1).takeIf { p.indexOfFirst { q -> q.id == v.id } > maxOf(current,target) }
        }.toMap()
        val movable = r.placement.automatic && input.action != Action.RESUME
        val replacements = if (terminalZero || activeFinal) emptyList() else template.withIndex()
            .filter { it.value.kind == PhaseKind.SPECIAL_BREAK }.map { (i,v) ->
                val j = if (leading) i/2 else (i+1)/2
                val real = genuine.any { it.id == v.id }
                val move = movable && real && v.id in scoring && v.durationSeconds == r.specialBreakSeconds
                M.Special(v.id, v.durationSeconds.toLong(), real, scoring[v.id],
                    if (move) null else setOf(j))
            }
        val originalWork = template.filter(::regular)
        val originalOrdinary = template.filter { it.kind == PhaseKind.SHORT_BREAK }
        if (activeFinal) {
            val existing = p[current]
            val revised = input.correctedTotalSeconds - (head+foot).sumOf { it.durationSeconds.toLong() }
            val minimum = maxOf(60L, (input.currentCursorMs-existing.startSeconds*1000L)/1000+1)
            if (revised !in minimum..existing.durationSeconds.toLong())
                return Capture.Review("ACTIVE_FINAL_BOUNDARY_REVIEW")
            val newEnd = Math.addExact(existing.startSeconds, Math.toIntExact(revised))
            foot = listOf(existing.shifted(existing.startSeconds,newEnd)) + foot
        }
        val fixed = head+foot
        if (fixed.sumOf { it.durationSeconds.toLong() } > input.correctedTotalSeconds)
            return Capture.Review("FIXED_BUDGET_REVIEW")
        val isFixed = terminalZero || activeFinal
        val budget = M.Budget(input.correctedTotalSeconds, fixed.sumOf { it.durationSeconds.toLong() },
            r.poseSeconds.toLong(), r.shortBreakSeconds.toLong(), leading && !isFixed, replacements)
        val min = maxOf(1, replacements.size + 1 - budget.lead)
        if (isFixed && budget.T.signum()!=0) return Capture.Review("FIXED_BOUNDARY_BUDGET_REVIEW")
        if (!isFixed && budget.N < min) return Capture.Review("EMPTY_ALTERNATING_BUDGET")
        fun fresh(kind:String, i:Int):String {
            var id = "unified-special-$kind-$i"
            while (id in input.reservedIds) id += "-new"
            return id
        }
        val workIds = if (isFixed) emptyList() else (1..budget.N).map {
            originalWork.getOrNull(it-1)?.id ?: fresh("pose",it)
        }
        val restIds = if (isFixed) emptyList() else (1..(budget.N-1+budget.lead-replacements.size).coerceAtLeast(0)).map {
            originalOrdinary.getOrNull(it-1)?.id ?: fresh("rest",it)
        }
        val coordinates = RuntimeCoordinates4A.coordinates(p,input.history,input.originalStartMs,
            input.physicalDeadlineMs,input.nowMs,input.targetCursorMs,r.summarySeconds,genuine.size,scoring)
        val fixedFutureRegular = fixed.filter { f ->
            regular(f) && p.indexOfFirst { it.id == f.id } >= target
        }.map { it.id }.toSet()
        val excluded = p.take(target).map { it.id }.toSet()
        val beforeRegular = p.filter(::regular)
        val previousSlots = scoring.keys.associateWith { id ->
            val at = p.indexOfFirst { it.id == id }
            beforeRegular.count { q -> p.indexOfFirst { it.id == q.id } < at }
        }
        val capture = NativeCapturedBoundary4A.transfer(NativeCapturedBoundary4A.Shape(
            key="native-runtime-alternating",rules=r,correctedTotalSeconds=input.correctedTotalSeconds,
            ending=input.ending,before=p,head=head,foot=foot,leadingRest=leading&&!isFixed,
            specials=replacements,workIdsByRank=workIds,ordinaryIdsByRank=restIds,
            countRange=if(isFixed)0..0 else min..budget.N,
            fixedLengths=emptyMap(),fixedOrdinaryIdentities=emptyMap(),
            protectedUtilityIncludedIds=fixedFutureRegular,approvedRisk=input.approvedRisk,
            approvedRelations=input.approvedRelations,exactReceipt=input.exactReceipt,coordinates=coordinates))
        val context = F.Context(freshEditor=false, automaticPlacement=r.placement.automatic,
            prefixExcludedIds=excluded,
            begunResumeIds=if(input.action==Action.RESUME && regular(p[current])) setOf(input.currentId) else emptySet(),
            ordinaryExcludedIds=p.filter { it.openingGroupId!=null }.map { it.id }.toSet(),
            metadataBySlice=mapOf(capture.slice.key to p.associate { it.id to (it.openingGroupId?:"") }),
            previousSlots=previousSlots)
        return Capture.Ready(capture,context)
    }
}
