package com.ateliertime.domain.planner4a

import atelier.research.math4a.IdentityCoordinates4A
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
 * The existing count-dependent non-genuine terminal replacement collapse
 * is a separate symbolic slice alongside the ordinary rank-ID family.
 * Terminal zero and permitted active-final Resize are fixed boundaries. D169 placement stabilization and the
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
        data class Ready(val boundaries: List<NativeCapturedBoundary4A.Captured>, val context: F.Context): Capture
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
            val expectedReentry=input.currentId.takeIf{freshReentry}
            val protected=NativeConsent4A.actual(RuntimeCoordinates4A.history(input.history),
                NativeConsent4A.math(r,p),input.targetId,expectedReentry)
            if (actual == null || protected == null ||
                actual.replayTarget != input.targetId || actual.reentryId != expectedReentry ||
                actual.history != protected.history || actual.replayExcess != protected.replayExcess ||
                actual.historyReview != protected.historyReview)
                return Capture.Review("EXACT_ACTUAL_REPLAY_RECEIPT_REQUIRED")
            // Only reentry's full revised length/excess can depend on the
            // chosen tail. Its exact required value is compiled by V4.
        }else if(actual!=null)return Capture.Review("ACTUAL_RECEIPT_OUTSIDE_REPLAY_ACTION")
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
        val collapseEligible = !activeFinal && !terminalZero && last >= 2 && regular(p[last-2]) &&
            p[last-1].kind == PhaseKind.SPECIAL_BREAK && p[last-1].openingGroupId == null &&
            p[last-1].durationSeconds <= r.shortBreakSeconds && last-2 > lock &&
            target != last-1 && target != last && !(freshReentry && current == last) &&
            template.any { it.id == p[last-1].id }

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
        if (isFixed && budget.T.signum()!=0) return Capture.Review("FIXED_BOUNDARY_BUDGET_REVIEW")
        fun fresh(kind:String, i:Int):String {
            var id = "unified-special-$kind-$i"
            while (id in input.reservedIds) id += "-new"
            return id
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
        val captures = mutableListOf<NativeCapturedBoundary4A.Captured>()
        fun addSlice(key:String, sliceBudget:M.Budget, sliceSpecials:List<M.Special>,
                     prefix:List<SchedulePhase>, endIds:List<String> = emptyList(),
                     requiredFirst:String? = null, fixed:Boolean = false) {
            val minimum = maxOf(1, sliceSpecials.size + 1 - sliceBudget.lead)
            if (!fixed && sliceBudget.N < minimum) return
            val workIds = if(fixed) emptyList() else (1..sliceBudget.N).map {
                prefix.getOrNull(it-1)?.id ?: fresh("pose",it)
            }
            val restIds = if(fixed) emptyList() else
                (1..(sliceBudget.N-1+sliceBudget.lead-sliceSpecials.size).coerceAtLeast(0)).map {
                    originalOrdinary.getOrNull(it-1)?.id ?: fresh("rest",it)
                }
            captures += NativeCapturedBoundary4A.transfer(NativeCapturedBoundary4A.Shape(
                key=key,rules=r,correctedTotalSeconds=input.correctedTotalSeconds,
                ending=input.ending,before=p,head=head,foot=foot,leadingRest=leading&&!fixed,
                specials=sliceSpecials,workIdsByRank=workIds,ordinaryIdsByRank=restIds,
                countRange=if(fixed)0..0 else minimum..sliceBudget.N,
                fixedLengths=emptyMap(),fixedOrdinaryIdentities=emptyMap(),
                protectedUtilityIncludedIds=fixedFutureRegular,approvedRisk=input.approvedRisk,
                approvedRelations=input.approvedRelations,exactReceipt=input.exactReceipt,
                coordinates=coordinates,workEndIds=endIds,legal={ d ->
                    if(endIds.isNotEmpty()){
                        val roles=IdentityCoordinates4A.roles(workIds,endIds,d.N)
                        val survivor=roles.single{it.id==endIds.last()}
                        d.requireCondition(d.rolePresent(survivor))
                        d.requireCondition(d.not(d.roleLengthGe(survivor,r.poseSeconds.toLong()+1)))
                        if(requiredFirst!=null){
                            val firstRole=roles.singleOrNull{it.id==requiredFirst}
                            d.requireCondition(if(firstRole==null)d.constant(d.a.no)else d.roleFirst(firstRole))
                        }
                    }
                }))
        }
        addSlice("native-runtime-alternating",budget,replacements,originalWork,fixed=isFixed)
        if(collapseEligible){
            val survivor=p[last-2].id
            val removed=p[last-1].id
            // A scored Special that has been resized to the ordinary length
            // still needs the owner's explicit comparable-ordinal boundary.
            // Never silently omit its score or its legal alternative.
            if(removed in scoring)return Capture.Review("COLLAPSE_SCORED_SPECIAL_SCOPE_REVIEW")
            val remaining=replacements.filter{it.id!=removed}
            val mergedBudget=M.Budget(input.correctedTotalSeconds, fixed.sumOf{it.durationSeconds.toLong()},
                r.poseSeconds.toLong(),r.shortBreakSeconds.toLong(),leading,remaining)
            // NativeFinalMerge31: unchanged leading IDs, new reserved IDs only
            // for growth; the existing penultimate session is always last.
            val requiredFirst=when{
                freshReentry->input.currentId
                originalWork.any{it.id==input.targetId}->input.targetId
                else->null
            }
            addSlice("native-runtime-terminal-collapse",mergedBudget,remaining,
                originalWork.dropLast(2),listOf(survivor),requiredFirst)
        }
        if(captures.isEmpty())return Capture.Review("EMPTY_ALTERNATING_BUDGET")
        val context = F.Context(freshEditor=false, automaticPlacement=r.placement.automatic,
            prefixExcludedIds=excluded,
            begunResumeIds=if(input.action==Action.RESUME && regular(p[current])) setOf(input.currentId) else emptySet(),
            ordinaryExcludedIds=p.filter { it.openingGroupId!=null }.map { it.id }.toSet(),
            metadataBySlice=captures.associate { c -> c.slice.key to p.associate { it.id to (it.openingGroupId?:"") } },
            previousSlots=previousSlots)
        return Capture.Ready(captures,context)
    }
}
