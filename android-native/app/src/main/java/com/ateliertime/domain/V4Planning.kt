package com.ateliertime.domain

import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Decisions4A as D
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.StructuralFrontier4A as F

enum class PlanningMode(val displayName: String) {
    OPTIMIZE("Optimize Distribution"),
    PRESERVE("Preserve Session Duration"),
}

/**
 * Direct adapter to the frozen V4 interface. No old solution supplies lengths
 * or counts; the selected witness is installed without post-ranking edits.
 * Missing receipt/decision inputs are integration reviews, never a proof
 * of infeasibility or a license to run the old optimizer.
 */
internal object V4Planning {
    private fun regular(p: SchedulePhase) =
        p.kind == PhaseKind.POSE && p.poseSource == PoseSource.REGULAR
    private fun rest(p: SchedulePhase) =
        p.kind == PhaseKind.SHORT_BREAK || p.kind == PhaseKind.SPECIAL_BREAK

    private fun phase(p: SchedulePhase, r: SessionRules) = R.Phase(
        p.id, when (p.kind) {
            PhaseKind.POSE -> M.PhaseKind.POSE
            PhaseKind.SHORT_BREAK -> M.PhaseKind.ORDINARY_REST
            PhaseKind.SPECIAL_BREAK -> M.PhaseKind.SPECIAL
            else -> M.PhaseKind.OTHER
        }, p.durationSeconds.toLong(), regular(p),
        p.kind == PhaseKind.SPECIAL_BREAK && r.specialBreakSeconds > r.shortBreakSeconds,
    )

    private fun ending(choice: FinalPoseChoice) = when (choice.mode) {
        FinalPoseMode.EVEN_SPLIT -> M.EndingRule(M.Ending.EVEN)
        FinalPoseMode.REMAINDER -> M.EndingRule(M.Ending.REMAINDER)
        FinalPoseMode.CUSTOM_SPLIT -> M.EndingRule(M.Ending.CUSTOM,
            customFirst = requireNotNull(choice.firstPoseSeconds).toLong())
    }

    private fun choose(slice: D.Slice, mode: PlanningMode, context: F.Context): List<R.Phase> {
        val ranked: D.Ranked = when (mode) {
            PlanningMode.OPTIMIZE -> when (val result = D.optimize(listOf(slice))) {
                is D.Optimize.Ready -> result
                is D.Optimize.Empty -> throw IllegalArgumentException("V4 receipt review: ${result.reason}")
                is D.Optimize.OutsideExactExtraction -> throw IllegalArgumentException("V4 integration review: ${result.reason}")
            }
            PlanningMode.PRESERVE -> when (val result = D.preserve(listOf(slice), context)) {
                is D.Preserve.Ready -> result
                is D.Preserve.Empty -> throw IllegalArgumentException("V4 receipt review: ${result.reason}")
                is D.Preserve.OutsideExactExtraction -> throw IllegalArgumentException("V4 integration review: ${result.reason}")
            }
        }
        val result = D.nominate(ranked, context)
        require(result.status == F.Status.SELECTED) { "V4 decision review: ${result.reason}" }
        val selected = requireNotNull(result.selectedPhases)
        check(R.matches(slice.boundary, selected))
        return selected
    }

    private fun materialize(selected: List<R.Phase>, source: List<SchedulePhase>): List<SchedulePhase> {
        val old = source.associateBy { it.id }
        var now = 0
        var pose = 0
        var ordinal = 0
        return selected.map { p ->
            val fixed = old[p.id]
            val kind = when (p.kind) {
                M.PhaseKind.POSE -> PhaseKind.POSE
                M.PhaseKind.ORDINARY_REST -> PhaseKind.SHORT_BREAK
                M.PhaseKind.SPECIAL -> PhaseKind.SPECIAL_BREAK
                M.PhaseKind.OTHER -> requireNotNull(fixed).kind
            }
            val end = Math.addExact(now, Math.toIntExact(p.seconds))
            SchedulePhase(p.id, kind, now, end,
                if (kind == PhaseKind.POSE) ++pose else null,
                if (p.regular) PoseSource.REGULAR else fixed?.poseSource,
                fixed?.openingGroupId,
                if ((kind == PhaseKind.SHORT_BREAK || kind == PhaseKind.SPECIAL_BREAK) &&
                    fixed?.openingGroupId == null) ++ordinal else null
            ).also { now = end }
        }
    }

    /** The exact native Editor prefix/leading-rest construction from NativeEditor32. */
    fun editor(r: SessionRules, requested: FinalPoseChoice?): ScheduleCandidate {
        val choice = requested ?: FinalPoseChoice.even()
        return try {
            require(r.totalSeconds > 0 && r.summarySeconds in 0 until r.totalSeconds &&
                r.poseSeconds >= 60 && r.shortBreakSeconds > 0 &&
                r.specialBreakSeconds > 0 && r.specialBreakCount >= 0) { "Enter valid Class durations." }
            require((listOf(r.totalSeconds, r.summarySeconds, r.poseSeconds, r.shortBreakSeconds,
                r.specialBreakSeconds) + r.openingGroups.flatMap {
                listOfNotNull(it.poseSeconds, it.breakAfterSeconds)
            }).all { it % 60 == 0 }) { "Initial rules require whole minutes." }
            require(r.openingGroups.all { it.count > 0 && it.poseSeconds >= 60 &&
                it.breakAfterSeconds != null && it.breakAfterSeconds >= 0 } &&
                (r.openingGroups.isEmpty() || requireNotNull(r.openingGroups.last().breakAfterSeconds) > 0)) {
                "Enter explicit opening-group breaks and positive opening durations."
            }
            require(r.preparationSeconds in listOf(0, EDITOR_PREPARATION_SECONDS) &&
                (r.openingGroups.none { it.count > 1 } || r.preparationSeconds == EDITOR_PREPARATION_SECONDS)) {
                "Review the opening preparation setting."
            }
            require(r.tailPoseExtensionSeconds == 0) {
                "V4 integration review: D142 explicit extension is not connected yet."
            }
            require(choice.mode != FinalPoseMode.CUSTOM_SPLIT ||
                (choice.firstPoseSeconds ?: 0) >= 60 && requireNotNull(choice.firstPoseSeconds) % 60 == 0) {
                "Choose a whole-minute Custom first Session."
            }
            val manual = r.placement.breakOrdinals.sorted()
            require(r.placement.automatic || (manual.size == r.specialBreakCount &&
                manual.all { it > 0 } && manual.distinct().size == manual.size)) {
                "Choose distinct positive special break ordinals."
            }
            val lastRest = r.openingGroups.lastOrNull()?.breakAfterSeconds
            val shared = r.cycleStart == CycleStart.BREAK_FIRST && lastRest == r.shortBreakSeconds
            val leading = r.cycleStart == CycleStart.BREAK_FIRST && (lastRest == null || shared)
            var fixedSeconds = 0L
            r.openingGroups.forEachIndexed { i, g ->
                val d = g.count.toLong() * g.poseSeconds + (g.count - 1L) * r.preparationSeconds
                val b = if (shared && i == r.openingGroups.lastIndex) 0 else requireNotNull(g.breakAfterSeconds)
                require(d + b <= r.workSeconds.toLong() - fixedSeconds) { "Opening exceeds available work time." }
                fixedSeconds += d + b
            }
            val head = mutableListOf<SchedulePhase>()
            var now = 0
            var pose = 0
            fun add(kind: PhaseKind, seconds: Int, group: String) {
                val end = Math.addExact(now, seconds)
                head += SchedulePhase("editor-fixed-${head.size + 1}", kind, now, end,
                    if (kind == PhaseKind.POSE) ++pose else null,
                    if (kind == PhaseKind.POSE) PoseSource.OPENING else null, group)
                now = end
            }
            r.openingGroups.forEachIndexed { i, g ->
                repeat(g.count) { j ->
                    add(PhaseKind.POSE, g.poseSeconds, g.id)
                    if (j + 1 < g.count && r.preparationSeconds > 0)
                        add(PhaseKind.PREPARATION, r.preparationSeconds, g.id)
                }
                val b = requireNotNull(g.breakAfterSeconds)
                if (b > 0 && !(shared && i == r.openingGroups.lastIndex)) add(PhaseKind.SHORT_BREAK, b, g.id)
            }
            val foot = if (r.summarySeconds == 0) emptyList() else listOf(
                SchedulePhase("editor-summary", PhaseKind.SUMMARY, r.workSeconds, r.totalSeconds))
            val lead = if (leading) 1 else 0
            val genuine = r.specialBreakSeconds > r.shortBreakSeconds
            val flexible = r.workSeconds.toLong() - fixedSeconds
            val premium = r.specialBreakCount.toLong() * (r.specialBreakSeconds - r.shortBreakSeconds)
            val max = ((flexible + r.shortBreakSeconds.toLong() * (1 - lead) - premium) /
                (60L + r.shortBreakSeconds)).coerceAtLeast(0)
            require(max >= maxOf(1L, r.specialBreakCount.toLong() + 1 - lead)) {
                "V4 boundary review: no alternating regular suffix for these rules."
            }
            val n = Math.toIntExact(max)
            val specials = List(r.specialBreakCount) { i ->
                M.Special("editor-special-${i + 1}", r.specialBreakSeconds.toLong(), genuine, i + 1,
                    if (!r.placement.automatic) setOf(manual[i] - lead)
                    else if (!genuine) ((1 - lead) until n).toSet() else null)
            }
            val budget = M.Budget(r.totalSeconds.toLong(), fixedSeconds + r.summarySeconds,
                r.poseSeconds.toLong(), r.shortBreakSeconds.toLong(), leading, specials)
            val min = maxOf(if (choice.mode == FinalPoseMode.CUSTOM_SPLIT) 2 else 1,
                r.specialBreakCount + 1 - lead)
            val boundary = R.Boundary(budget, ending(choice), head.map { phase(it, r) },
                foot.map { phase(it, r) }, emptyList(),
                List(budget.N) { "editor-pose-${it + 1}" },
                List(maxOf(0, budget.N - 1 + lead - specials.size)) { "editor-rest-${it + 1}" },
                min..budget.N, approvedRisk = emptyMap(), approvedRelations = emptySet(),
                receipt = R.Receipt(emptySet(), emptySet()))
            val coordinates = P.Coordinates(1, 0, 0, r.workSeconds.toLong(), specials.size,
                P.Context.EDITOR, ordinals = specials.associate { it.id to requireNotNull(it.ordinal) })
            val slice = D.Slice("editor", boundary, coordinates)
            val result = choose(slice, PlanningMode.OPTIMIZE, F.Context(true, r.placement.automatic))
            val phases = materialize(result, head + foot)
            check(phases.take(head.size) == head && phases.last().endSeconds == r.totalSeconds)
            // The original V4 independent-reference decision is part of automatic placement.
            // Its nominal input is the selected, comparable exact-receipt witness.
            if (r.placement.automatic && specials.isNotEmpty()) {
                val dn = M.z(phases.filter { it.kind == PhaseKind.POSE }.sumOf { it.durationSeconds.toLong() })
                val count = M.z(specials.size.toLong() + 1)
                val dg = M.z(2L * r.workSeconds)
                val byOrdinal = linkedMapOf<Int, M.Balance>()
                var work = 0L
                for (p in phases) {
                    coordinates.ordinals[p.id]?.let { o ->
                        val oi = M.z(o.toLong())
                        byOrdinal[o] = M.Balance(
                            M.Ratio((M.z(work) * count - dn * oi).abs(), dn * count),
                            M.Ratio((M.z(2L * p.startSeconds + p.durationSeconds) * count - dg * oi).abs(), dg * count))
                    }
                    if (p.kind == PhaseKind.POSE) work += p.durationSeconds
                }
                val zero = M.Ratio(M.z(0), M.z(1))
                val total = M.Balance(byOrdinal.values.fold(zero) { a,b -> a + b.net },
                    byOrdinal.values.fold(zero) { a,b -> a + b.gross })
                val decision = D.decision(P.Nominal(total, byOrdinal, true, true), D.independentReference(listOf(slice)))
                require(decision == P.Decision.KEEP_NOMINAL || decision == P.Decision.NOT_APPLICABLE) {
                    "V4 placement review: ${decision.name}; exact alternatives must be presented before approval."
                }
            }
            val regular = phases.filter(::regular)
            ScheduleCandidate(r, phases, emptyList(), regular.any { it.durationSeconds < r.poseSeconds },
                regular.size >= 2, choice, planningVersion = 4)
        } catch (e: IllegalArgumentException) {
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_review",
                e.message ?: "V4 integration review")), false, false, choice, planningVersion = 4)
        } catch (e: IllegalStateException) {
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_integration",
                "V4 integration invariant: " + (e.message ?: "review required"))),
                false, false, choice, planningVersion = 4)
        }
    }

    /** Existing initial-finish policy explicitly preserves the unchanged approval.
     * Count-dependent final-pair identities cannot be supplied by V4's fixed rank
     * input for a changed finish; never reinterpret those IDs after scoring. */
    fun initial(session: ApprovedSession, correction: Int): CompensatedTimeline {
        require(correction == 0) { "V4 integration review: changed Finish needs count-dependent final-pair identities." }
        return timeline(session.phases, session.rules.totalSeconds, correction)
    }

    enum class Action { NEXT, RESTART, REPEAT_LAST, RESUME, RESTART_CLASS }

    /** NativeSpecialOptimization's ordinary alternating suffix, without a
     * layout/count search. Future special relocation/merge and nonempty
     * prospective receipts must use their exact existing decision paths. */
    fun runtime(session: ApprovedSession, active: List<SchedulePhase>, correction: Int,
                boundary: ReflowBoundary, mode: PlanningMode, action: Action,
                currentIndex: Int, history: List<RuntimeTimelineSegment>,
                issued: Set<String>, now: Long, started: Long, deadline: Long,
                replayAcknowledged: Boolean): CompensatedTimeline {
        val r = session.rules
        val totalLong = r.totalSeconds.toLong() - correction
        require(totalLong in 1L..Int.MAX_VALUE.toLong()) { "V4 time-budget review." }
        val total = totalLong.toInt()
        val cursor = requireNotNull(boundary.virtualCursorMillis)
        require(totalLong * 1000 > cursor) { "V4 time-budget review." }
        require(action != Action.RESTART_CLASS) { "V4 integration review: whole-Class restart identities." }
        val target = boundary.nextIndex ?: boundary.protectedThroughIndex
        require(currentIndex in active.indices && target in active.indices)
        val last = active.indexOfLast(::regular)
        require(last >= 0 && active.drop(last + 1).all { it.kind == PhaseKind.SUMMARY })
        val foot = active.drop(last + 1)
        val activeFinal = action == Action.RESUME && currentIndex == last
        val lock = if (action == Action.REPEAT_LAST && regular(active[currentIndex]))
            currentIndex - 1 else currentIndex
        var first = last
        while (first - 2 > lock && regular(active[first - 2]) &&
            active[first - 1].openingGroupId == null && rest(active[first - 1])) first -= 2
        val terminalZero = !activeFinal && target == currentIndex && regular(active[currentIndex]) &&
            action in listOf(Action.RESUME, Action.RESTART) &&
            totalLong == active[currentIndex].endSeconds.toLong() + r.summarySeconds &&
            active.drop(currentIndex + 1).all { regular(it) || it.kind == PhaseKind.SUMMARY ||
                it.kind == PhaseKind.SHORT_BREAK && it.openingGroupId == null &&
                it.durationSeconds == r.shortBreakSeconds } && first == currentIndex + 2
        val leading = !activeFinal && !terminalZero && r.placement.automatic && action != Action.RESUME &&
            first >= 2 && first - 1 > maxOf(currentIndex, target) &&
            active[first - 2].kind == PhaseKind.POSE && rest(active[first - 1]) &&
            active[first - 1].openingGroupId == null
        if (leading) first--
        val template = if (terminalZero || activeFinal) emptyList() else active.subList(first, last + 1)
        require(template.none { it.kind == PhaseKind.SPECIAL_BREAK }) {
            "V4 integration review: future special placement, 8pp and stabilization need the exact alternative path."
        }
        require(template.none { it.kind == PhaseKind.SHORT_BREAK && it.durationSeconds != r.shortBreakSeconds }) {
            "V4 integration review: nonstandard future rest."
        }
        require(activeFinal || terminalZero || first > lock)
        val targetPhase = active[target]
        val head = when {
            activeFinal -> {
                val p = active[last]
                val d = total - r.summarySeconds - p.startSeconds
                val minimum = maxOf(60L, (cursor - p.startSeconds * 1000L) / 1000 + 1)
                require(d.toLong() in minimum..p.durationSeconds.toLong()) { "V4 active-final budget review." }
                active.take(last) + p.copy(endSeconds = p.startSeconds + d)
            }
            terminalZero -> active.take(currentIndex + 1)
            else -> active.take(first)
        }
        val old = active.map { phase(it, r) }
        // Existing approved revision is the only source of grandfathered scope.
        val approved = session.phases
        val risk = PlanRestRisk.excess(approved)
        val relations = linkedSetOf<R.Relation>()
        val earlierShort = mutableListOf<SchedulePhase>()
        for (p in approved) {
            val kind = when {
                p.kind == PhaseKind.SPECIAL_BREAK && r.specialBreakSeconds > r.shortBreakSeconds -> 'A'
                regular(p) && p.durationSeconds >= r.poseSeconds -> 'B'
                else -> null
            }
            if (kind != null) for (short in earlierShort) relations += R.Relation(
                R.Key(kind, short.id, p.id), short.durationSeconds.toLong(),
                p.durationSeconds.toLong(), r.poseSeconds.toLong())
            if (regular(p) && p.durationSeconds < r.poseSeconds) earlierShort += p
        }
        val fragments = history.map { h -> M.Fragment(when(h.kind) {
            PhaseKind.POSE -> M.PhaseKind.POSE
            PhaseKind.SHORT_BREAK -> M.PhaseKind.ORDINARY_REST
            PhaseKind.SPECIAL_BREAK -> M.PhaseKind.SPECIAL
            else -> M.PhaseKind.OTHER
        }, h.durationSeconds.toLong(), h.observed) }
        val replay = action == Action.RESTART || action == Action.REPEAT_LAST
        val actual = if (replay) {
            require(fragments.all { it.observed }) {
                "V4 integration review: replay history contains an unverified interval."
            }
            val replayExcess = M.replay(fragments, M.Fragment(phase(targetPhase,r).kind,
                targetPhase.durationSeconds.toLong())).longValueExact()
            require(replayExcess == 0L || replayAcknowledged) { "25/5 replay needs explicit confirmation." }
            val reentry = active[currentIndex].takeIf { action == Action.REPEAT_LAST && regular(it) }
            // A positive prospective reentry receipt is not inferred from the
            // previous attempt or authorized by a generic warning.
            R.Actual(fragments, targetPhase.id, replayExcess, reentry?.id,
                reentry?.let { 0L })
        } else null
        val fixed = (head + foot).sumOf { it.durationSeconds.toLong() }
        require(fixed <= totalLong)
        val budget = M.Budget(totalLong, fixed, r.poseSeconds.toLong(),
            r.shortBreakSeconds.toLong(), leading, emptyList())
        val oldWork = template.filter(::regular)
        val oldRest = template.filter { it.kind == PhaseKind.SHORT_BREAK }
        // Never reuse a retired identity; all candidates in this rank use the
        // same free namespace, reserved against every ID issued in this Run.
        var prefix = "runtime-added-v4"
        while (issued.any { it.startsWith("$prefix-") }) prefix += "x"
        val workIds = List(budget.N) { oldWork.getOrNull(it)?.id ?: "$prefix-pose-${it+1}" }
        val ordinaryIds = List(maxOf(0, budget.N - 1 + budget.lead)) {
            oldRest.getOrNull(it)?.id ?: "$prefix-rest-${it+1}"
        }
        val ending = when (session.selectedChoice?.mode) {
            FinalPoseMode.REMAINDER -> M.EndingRule(M.Ending.REMAINDER)
            FinalPoseMode.CUSTOM_SPLIT -> {
                val pair = session.phases.filter(::regular).takeLast(2)
                require(pair.size == 2)
                M.EndingRule(M.Ending.CUSTOM, num = pair.first().durationSeconds.toLong(),
                    den = pair.sumOf { it.durationSeconds.toLong() })
            }
            else -> M.EndingRule(M.Ending.EVEN)
        }
        val q = R.Boundary(budget, ending, head.map {
            phase(it,r).copy(utilityIncluded = regular(it) && it.endSeconds.toLong()*1000 > cursor)
        }, foot.map { phase(it,r) }, old, workIds, ordinaryIds,
            if (activeFinal || terminalZero) 0..0 else 1..budget.N,
            approvedRisk = risk, approvedRelations = relations,
            receipt = R.Receipt(emptySet(), emptySet(), actual))
        val observed = history.filter { it.observed && it.kind == PhaseKind.POSE }
            .sumOf { it.durationSeconds.toLong() } * 1000
        val virtual = active.filter { it.kind == PhaseKind.POSE }.sumOf {
            (minOf(it.endSeconds * 1000L, cursor) - it.startSeconds * 1000L).coerceAtLeast(0L)
        }
        val coordinates = P.Coordinates(1000, observed - virtual, now - started - cursor,
            deadline - started - r.summarySeconds * 1000L, 0, P.Context.RUNTIME,
            ordinals = emptyMap())
        val context = F.Context(false, false,
            prefixExcludedIds = active.take(target).map { it.id }.toSet(),
            begunResumeIds = if (action == Action.RESUME) setOf(targetPhase.id) else emptySet(),
            ordinaryExcludedIds = active.take(target).map { it.id }.toSet())
        val result = choose(D.Slice("runtime", q, coordinates), mode, context)
        val phases = materialize(result, active)
        check(phases.take(head.size) == head && phases.last().endSeconds == total)
        val selectedTarget = phases.getOrNull(target)
        check(selectedTarget != null && selectedTarget.id == targetPhase.id &&
            selectedTarget.kind == targetPhase.kind && selectedTarget.startSeconds == targetPhase.startSeconds)
        if (replay) check(selectedTarget == targetPhase)
        if (action == Action.REPEAT_LAST && regular(active[currentIndex]))
            check(phases.any { it.id == active[currentIndex].id })
        if (action == Action.RESUME) check(cursor < selectedTarget.endSeconds * 1000L)
        return timeline(phases, total, correction)
    }

    private fun timeline(phases: List<SchedulePhase>, total: Int, correction: Int): CompensatedTimeline {
        val pair = phases.filter(::regular).takeLast(2)
        return CompensatedTimeline(phases, total, correction,
            pair.getOrNull(0)?.durationSeconds ?: 0, pair.getOrNull(1)?.durationSeconds ?: 0)
    }
}
