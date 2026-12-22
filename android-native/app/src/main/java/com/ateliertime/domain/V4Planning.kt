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
 * Direct adapter to V4; Android-only native identity coordinates are supplied before ranking. No old solution supplies lengths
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

    private fun choose(slice: D.Slice, mode: PlanningMode, context: F.Context): List<R.Phase> =
        choose(listOf(slice), mode, context).second

    private fun choose(slices: List<D.Slice>, mode: PlanningMode,
                       context: F.Context): Pair<D.Slice, List<R.Phase>> {
        val ranked: D.Ranked = when (mode) {
            PlanningMode.OPTIMIZE -> when (val result = D.optimize(slices)) {
                is D.Optimize.Ready -> result
                is D.Optimize.Empty -> throw IllegalArgumentException("V4 receipt review: ${result.reason}")
                is D.Optimize.OutsideExactExtraction -> throw IllegalArgumentException("V4 integration review: ${result.reason}")
            }
            PlanningMode.PRESERVE -> when (val result = D.preserve(slices, context)) {
                is D.Preserve.Ready -> result
                is D.Preserve.Empty -> throw IllegalArgumentException("V4 receipt review: ${result.reason}")
                is D.Preserve.OutsideExactExtraction -> throw IllegalArgumentException("V4 integration review: ${result.reason}")
            }
        }
        val result = D.nominate(ranked, context)
        require(result.status == F.Status.SELECTED) { "V4 decision review: ${result.reason}" }
        val selected = requireNotNull(result.selectedPhases)
        val slice = slices.single { it.key == requireNotNull(result.selected).sliceKey }
        check(R.matches(slice.boundary, selected))
        return slice to selected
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

    /** Translate the selected physical timeline to the original reference
     * coordinates. No second ranking or post-selection rebalancing. */
    private fun nominal(phases: List<SchedulePhase>, c: P.Coordinates,
                        automatic: Boolean): P.Nominal {
        val zero = M.Ratio(M.zero, M.one)
        if (!automatic || c.ordinals.isEmpty())
            return P.Nominal(M.Balance(zero, zero), emptyMap(), true, automatic)
        val scale = M.z(c.s)
        val factor = M.z(c.originalOrdinals.toLong() + 1)
        val dn = M.z(c.eta) + scale * M.z(phases.filter { it.kind == PhaseKind.POSE }
            .sumOf { it.durationSeconds.toLong() })
        val dg = M.z(2) * M.z(c.grossLength)
        require(dn > M.zero && dg > M.zero) { "V4 reference coordinates are not comparable." }
        val perOrdinal = linkedMapOf<Int, M.Balance>()
        var work = 0L
        for (p in phases) {
            c.ordinals[p.id]?.let { o ->
                val expected = M.z(o)
                perOrdinal[o] = M.Balance(
                    M.Ratio(((M.z(c.eta) + scale * M.z(work)) * factor - dn * expected).abs(), dn * factor),
                    M.Ratio(((M.z(2) * (M.z(c.gamma) + scale * M.z(p.startSeconds)) +
                        scale * M.z(p.durationSeconds)) * factor - dg * expected).abs(), dg * factor))
            }
            if (p.kind == PhaseKind.POSE) work += p.durationSeconds
        }
        require(perOrdinal.keys == c.ordinals.values.toSet())
        return P.Nominal(M.Balance(perOrdinal.values.fold(zero) { a,b -> a + b.net },
            perOrdinal.values.fold(zero) { a,b -> a + b.gross }), perOrdinal, true, automatic)
    }

    private fun confirmPlacement(slice: D.Slice, phases: List<SchedulePhase>, automatic: Boolean,
                                 slices: List<D.Slice> = listOf(slice)) {
        if (!automatic || slice.balance.ordinals.isEmpty()) return
        val decision = D.decision(nominal(phases, slice.balance, automatic),
            D.independentReference(slices))
        require(decision == P.Decision.KEEP_NOMINAL || decision == P.Decision.NOT_APPLICABLE) {
            "V4 placement review: ${decision.name}; exact reference alternatives are not exported by the frozen API."
        }
    }

    private data class Facts(val risk: Map<String, Long>, val relations: Set<R.Relation>)

    /** Existing approved timeline facts, not approval of a new proposal. */
    private fun facts(phases: List<SchedulePhase>, r: SessionRules): Facts {
        val relationships = linkedSetOf<R.Relation>()
        val earlierShort = mutableListOf<SchedulePhase>()
        for (p in phases) {
            val kind = when {
                p.kind == PhaseKind.SPECIAL_BREAK && r.specialBreakSeconds > r.shortBreakSeconds -> 'A'
                regular(p) && p.durationSeconds >= r.poseSeconds -> 'B'
                else -> null
            }
            if (kind != null) for (short in earlierShort) relationships += R.Relation(
                R.Key(kind, short.id, p.id), short.durationSeconds.toLong(),
                p.durationSeconds.toLong(), r.poseSeconds.toLong())
            if (regular(p) && p.durationSeconds < r.poseSeconds) earlierShort += p
        }
        return Facts(PlanRestRisk.excess(phases), relationships)
    }

    /** Form a receipt only for concrete mandatory facts (not discovery of
     * hypothetical scopes or permission to increase exposure). */
    private fun receipt(before: Facts, after: Facts, approved: Facts,
                        actual: R.Actual? = null): R.Receipt {
        val risks = after.risk.filterValues { it > 0 }.mapNotNull { (id, value) ->
            val old = before.risk[id] ?: 0L
            val state = when {
                value > old -> R.RiskState.NEW_OR_INCREASED
                value > (approved.risk[id] ?: 0L) -> R.RiskState.RETAINED_UNVERIFIED
                else -> return@mapNotNull null
            }
            R.Risk(id, old, value, state)
        }.toSet()
        val oldRelations = before.relations.associateBy { it.key }
        val relations = after.relations.mapNotNull { rel ->
            val state = when {
                rel.key !in oldRelations -> R.RelationState.NEW
                oldRelations[rel.key] != rel -> R.RelationState.CHANGED
                rel !in approved.relations -> R.RelationState.UNCHANGED_UNVERIFIED
                else -> return@mapNotNull null
            }
            R.RelationChange(rel, state)
        }.toSet()
        return R.Receipt(risks, relations, actual)
    }

    private fun issues(receipt: R.Receipt, phases: List<SchedulePhase>): List<ScheduleIssue> = buildList {
        val byId = phases.associateBy { it.id }
        for (risk in receipt.risks) {
            val phase = requireNotNull(byId[risk.id])
            add(ScheduleIssue(IssueSeverity.WARNING, "rest_25_5:${risk.id}",
                "25/5: Session ${phase.poseNumber}, planned excess ${risk.after}s (previous ${risk.before}s).",
                phase.endSeconds))
        }
        for (change in receipt.relations) {
            val rel = change.relation
            val first = requireNotNull(byId[rel.key.shortId])
            val later = requireNotNull(byId[rel.key.laterId])
            add(ScheduleIssue(IssueSeverity.WARNING,
                "rule_${rel.key.type}:${rel.key.shortId}:${rel.key.laterId}",
                "Rule ${rel.key.type}: Session ${first.poseNumber} (${rel.shortSeconds}s) before " +
                    (if (later.kind == PhaseKind.POSE) "Session ${later.poseNumber}" else "Special break ${later.breakOrdinal}") +
                    " (${rel.laterSeconds}s), nominal ${rel.nominal}s.", later.startSeconds))
        }
    }

    /** The exact native Editor prefix/leading-rest construction from NativeEditor32. */
    fun editor(r: SessionRules, requested: FinalPoseChoice?,
               mode: PlanningMode = PlanningMode.OPTIMIZE,
               approvedOpening: List<SchedulePhase>? = null): ScheduleCandidate {
        val choice = requested ?: FinalPoseChoice.even()
        var nominalGap: TailBreakRemainder? = null
        return try {
            require(r.totalSeconds > 0 && r.summarySeconds in 0 until r.totalSeconds &&
                r.poseSeconds >= 60 && r.shortBreakSeconds > 0 &&
                r.specialBreakSeconds > 0 && r.specialBreakCount >= 0) { "Enter valid Class durations." }
            require((listOf(r.totalSeconds, r.poseSeconds, r.shortBreakSeconds,
                r.specialBreakSeconds) + r.openingGroups.flatMap {
                listOfNotNull(it.poseSeconds, it.breakAfterSeconds)
            }).all { it % 60 == 0 }) { "Initial rules require whole minutes." }
            require(approvedOpening != null || (r.openingGroups.all { it.count > 0 && it.poseSeconds >= 60 &&
                it.breakAfterSeconds != null && it.breakAfterSeconds >= 0 } &&
                (r.openingGroups.isEmpty() || requireNotNull(r.openingGroups.last().breakAfterSeconds) > 0))) {
                "Enter explicit opening-group breaks and positive opening durations."
            }
            require(approvedOpening != null || (r.preparationSeconds in listOf(0, EDITOR_PREPARATION_SECONDS) &&
                (r.openingGroups.none { it.count > 1 } || r.preparationSeconds == EDITOR_PREPARATION_SECONDS))) {
                "Review the opening preparation setting."
            }
            require(r.tailPoseExtensionSeconds >= 0) { "Final Session extension must be nonnegative." }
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
            val openingPrefix = approvedOpening?.takeWhile {
                it.openingGroupId != null || it.poseSource == PoseSource.OPENING || it.kind == PhaseKind.PREPARATION
            }
            val leading = if (openingPrefix != null) requireNotNull(approvedOpening).getOrNull(openingPrefix.size)?.let {
                rest(it) && it.openingGroupId == null
            } == true else r.cycleStart == CycleStart.BREAK_FIRST && (lastRest == null || shared)
            var fixedSeconds = 0L
            if (openingPrefix != null) fixedSeconds = openingPrefix.sumOf { it.durationSeconds.toLong() }
            else r.openingGroups.forEachIndexed { i, g ->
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
            if (openingPrefix != null) head.addAll(openingPrefix)
            else r.openingGroups.forEachIndexed { i, g ->
                repeat(g.count) { j ->
                    add(PhaseKind.POSE, g.poseSeconds, g.id)
                    if (j + 1 < g.count && r.preparationSeconds > 0)
                        add(PhaseKind.PREPARATION, r.preparationSeconds, g.id)
                }
                val b = requireNotNull(g.breakAfterSeconds)
                if (b > 0 && !(shared && i == r.openingGroups.lastIndex)) add(PhaseKind.SHORT_BREAK, b, g.id)
            }
            val foot = if (r.summarySeconds == 0) emptyList() else listOf(
                SchedulePhase(approvedOpening?.lastOrNull { it.kind == PhaseKind.SUMMARY }?.id ?: "editor-summary",
                    PhaseKind.SUMMARY, r.workSeconds, r.totalSeconds))
            val lead = if (leading) 1 else 0
            // D142 is a typed nominal-template diagnostic, not an oracle
            // for the V4 search space, and never supplies a general plan.
            val template = ScheduleEngine().terminalTemplate(r)
            nominalGap = template.gap
            val explicit = r.tailPoseExtensionSeconds > 0
            require(!explicit || template.valid) { "The explicit D142 extension is no longer applicable." }
            val templateWork = if (explicit) template.phases.filter(::regular) else emptyList()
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
            val min = maxOf(if (choice.mode == FinalPoseMode.CUSTOM_SPLIT && !explicit) 2 else 1,
                r.specialBreakCount + 1 - lead)
            val ids = List(budget.N) { "editor-pose-${it + 1}" }
            val restIds = List(maxOf(0, budget.N - 1 + lead - specials.size)) { "editor-rest-${it + 1}" }
            val baseline = approvedOpening?.let { facts(it,r) } ?: Facts(emptyMap(), emptySet())
            val known = facts(head, r)
            val boundary = R.Boundary(budget,
                if (explicit) M.EndingRule(M.Ending.REMAINDER) else ending(choice),
                head.map { phase(it, r) }, foot.map { phase(it, r) },
                approvedOpening?.map { phase(it,r) } ?: emptyList(), ids, restIds,
                if (explicit) templateWork.size..templateWork.size else min..budget.N,
                fixedLengths = if (explicit) templateWork.mapIndexed { i,p ->
                    ids[i] to p.durationSeconds.toLong()
                }.toMap() else emptyMap(),
                approvedRisk = baseline.risk, approvedRelations = baseline.relations,
                receipt = receipt(baseline, known, baseline))
            // When the entire legal domain has exactly one flexible Session
            // and its slot is forced, the exact receipt is a fact, not a search.
            val input = if (explicit) {
                // For D142 the preceding nominal work lengths are fixed by
                // the explicit template. Manual positions are facts; for
                // automatic replacement, if reset eligibility is identical,
                // exact exposure is independent of which ordered slots V4 selects.
                val sameReset = (r.shortBreakSeconds >= 300) == (r.specialBreakSeconds >= 300)
                if (!r.placement.automatic || r.specialBreakCount == 0 || sameReset) {
                    val templateFacts = template.phases.filter { it.kind != PhaseKind.SUMMARY }
                    var workRank = 0
                    var restRank = 0
                    var specialRank = 0
                    val concrete = mutableListOf<R.Phase>()
                    concrete.addAll(boundary.head)
                    for (p in templateFacts.drop(head.size)) {
                        when {
                            regular(p) -> concrete += R.Phase(ids[workRank++], M.PhaseKind.POSE,
                                p.durationSeconds.toLong(), regular = true)
                            p.kind == PhaseKind.SPECIAL_BREAK -> {
                                val sp = specials[specialRank++]
                                concrete += R.Phase(sp.id, M.PhaseKind.SPECIAL, sp.seconds, genuine = sp.genuine)
                            }
                            p.kind == PhaseKind.SHORT_BREAK -> {
                                // The virtual template has no special slots.
                                // Substitute the first m as an exposure-only
                                // coordinate when resets are identical; no
                                // candidate placement is selected from it.
                                if (r.placement.automatic && specialRank < specials.size) {
                                    val sp = specials[specialRank++]
                                    concrete += R.Phase(sp.id, M.PhaseKind.SPECIAL, sp.seconds, genuine = sp.genuine)
                                } else concrete += R.Phase(restIds[restRank++], M.PhaseKind.ORDINARY_REST,
                                    budget.ordinary)
                            }
                            else -> error("Unexpected D142 flexible phase")
                        }
                    }
                    concrete.addAll(boundary.foot)
                    val native = materialize(concrete, head + foot)
                    check(native.last().endSeconds == r.totalSeconds)
                    boundary.copy(receipt = receipt(baseline, facts(native,r), baseline))
                } else boundary
            } else if (min == 1 && budget.N == 1) {
                val duration = budget.W(1).longValueExact()
                val only = buildList {
                    addAll(boundary.head)
                    if (leading) {
                        val special = specials.singleOrNull()
                        if (special == null) add(R.Phase(boundary.ordinaryIdsByRank.single(),
                            M.PhaseKind.ORDINARY_REST, budget.ordinary))
                        else {
                            require(special.allowedSlots == null || 0 in special.allowedSlots)
                            add(R.Phase(special.id, M.PhaseKind.SPECIAL, special.seconds, genuine = special.genuine))
                        }
                    }
                    add(R.Phase(boundary.workIds.single(), M.PhaseKind.POSE, duration, regular = true))
                    addAll(boundary.foot)
                }
                val native = materialize(only, head + foot)
                boundary.copy(receipt = receipt(baseline, facts(native,r), baseline))
            } else boundary
            val coordinates = P.Coordinates(1, 0, 0, r.workSeconds.toLong(), specials.size,
                P.Context.EDITOR, ordinals = specials.associate { it.id to requireNotNull(it.ordinal) })
            val slice = D.Slice("editor", input, coordinates)
            val result = choose(slice, mode, F.Context(true, r.placement.automatic))
            val phases = materialize(result, head + foot)
            check(phases.take(head.size) == head && phases.last().endSeconds == r.totalSeconds)
            confirmPlacement(slice, phases, r.placement.automatic)
            val regular = phases.filter(::regular)
            ScheduleCandidate(r, phases, issues(input.receipt, phases),
                !explicit && regular.any { it.durationSeconds < r.poseSeconds },
                !explicit && regular.size >= 2, if (explicit) null else choice, planningVersion = 4)
        } catch (e: IllegalArgumentException) {
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_review",
                e.message ?: "V4 integration review")), false, false, choice,
                tailBreakRemainder = nominalGap, planningVersion = 4)
        } catch (e: IllegalStateException) {
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_integration",
                "V4 integration invariant: " + (e.message ?: "review required"))),
                false, false, choice, planningVersion = 4)
        }
    }

    /** A new Run with an explicit mode choice may present a fresh
     * independently calculated proposal from the original rules. Its
     * immutable saved revision is neither edited nor used as a count bound.
     * Unchanged Optimize can reuse its exact approved plan; Preserve always
     * computes its own legal proposal, never a conversion of Optimize. */
    fun initial(session: ApprovedSession, correction: Int,
                mode: PlanningMode): CompensatedTimeline {
        if (correction == 0) {
            if (mode == PlanningMode.OPTIMIZE)
                return timeline(session.phases, session.rules.totalSeconds, 0)
            val proposal = editor(session.rules, session.selectedChoice, mode, session.phases)
            require(proposal.canApprove) {
                proposal.issues.joinToString("; ") { it.message }.ifEmpty { "V4 Run proposal requires review." }
            }
            return timeline(proposal.phases, session.rules.totalSeconds, 0,
                if (proposal.phases == session.phases) emptyList() else proposal.issues)
        }

        // Changed Finish is the original NativeInitialFinish32 operation;
        // protect opening and Summary, retain the old final-pair IDs.
        val r = session.rules
        val total = Math.toIntExact(r.totalSeconds.toLong() - correction)
        val before = session.phases
        val work = before.filter(::regular)
        val pair = before.indices.filter { regular(before[it]) }.takeLast(2)
        require(pair.size == 2 && pair[1] == pair[0] + 2 && rest(before[pair[0] + 1])) {
            "This Class has no adjustable final Session pair."
        }
        val head = before.takeWhile {
            it.openingGroupId != null || it.poseSource == PoseSource.OPENING || it.kind == PhaseKind.PREPARATION
        }
        val foot = before.takeLastWhile { it.kind == PhaseKind.SUMMARY }
        val oldSlots = before.filter { rest(it) && it.openingGroupId == null }
        val leading = before.getOrNull(head.size)?.let { rest(it) && it.openingGroupId == null } == true
        val lead = if (leading) 1 else 0
        val genuine = r.specialBreakSeconds > r.shortBreakSeconds
        val specials = oldSlots.filter { it.kind == PhaseKind.SPECIAL_BREAK }.mapIndexed { i,p ->
            M.Special(p.id, p.durationSeconds.toLong(), genuine, i + 1,
                if (r.placement.automatic && genuine) null else setOf(requireNotNull(p.breakOrdinal) - lead))
        }
        val fixed = (head + foot).sumOf { it.durationSeconds.toLong() }
        require(fixed <= total) { "V4 changed-Finish budget cannot preserve opening and Summary." }
        val e = runtimeEnding(session, before)
        val budget = M.Budget(total.toLong(), fixed, r.poseSeconds.toLong(),
            r.shortBreakSeconds.toLong(), leading, specials)
        val minimum = maxOf(if (e.mode == M.Ending.CUSTOM) 2 else 1, specials.size + 1 - lead,
            (specials.flatMap { it.allowedSlots.orEmpty() }.maxOrNull() ?: 0) + 1)
        require(minimum <= budget.N) { "The selected finish has no alternating boundary." }
        // NativeInitialFinish32's identities are coordinates, not a count
        // restriction: the original last two are anchored to the end and
        // ordinary rests retain their original physical-slot identity.
        var tag = "initial-v4"
        while (before.any { it.id.startsWith("$tag-") }) tag += "x"
        val earlier = work.dropLast(2)
        val ids = List(budget.N) { i ->
            earlier.getOrNull(i)?.id ?: "$tag-pose-${i+1}"
        }
        val ends = work.takeLast(2).map { it.id }
        val ordinaryIds = List((budget.N - 1 + lead).coerceAtLeast(0)) { i ->
            oldSlots.getOrNull(i)?.takeIf { it.kind == PhaseKind.SHORT_BREAK }?.id ?: "$tag-rest-${i+1}"
        }
        val scope = facts(before,r)
        val boundary = R.Boundary(budget, e, head.map { phase(it,r) }, foot.map { phase(it,r) },
            before.map { phase(it,r) }, ids, emptyList(), minimum..budget.N,
            approvedRisk = scope.risk, approvedRelations = scope.relations,
            receipt = R.Receipt(emptySet(),emptySet()), workEndIds = ends,
            ordinaryIdsBySlot = ordinaryIds)
        val coordinates = P.Coordinates(1, 0, 0, total.toLong() - r.summarySeconds,
            specials.size, P.Context.RUNTIME, ordinals = specials.associate { it.id to requireNotNull(it.ordinal) })
        val slice = D.Slice("initial", boundary, coordinates)
        val automatic = genuine && r.placement.automatic
        val context = F.Context(false, automatic, previousSlots = specials.associate { sp ->
            sp.id to before.takeWhile { it.id != sp.id }.count(::regular)
        })
        val phases = materialize(choose(slice, mode, context), before)
        val finalRoles = phases.filter(::regular).takeLast(2).map { it.id }
        check(finalRoles == ends.takeLast(finalRoles.size))
        check(phases.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds } ==
            before.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds })
        confirmPlacement(slice, phases, automatic)
        check(phases.take(head.size) == head && phases.last().endSeconds == total)
        return timeline(phases, total, correction)
    }

    private fun runtimeEnding(session: ApprovedSession, initial: List<SchedulePhase>): M.EndingRule =
        when (session.selectedChoice?.mode) {
            FinalPoseMode.REMAINDER -> M.EndingRule(M.Ending.REMAINDER)
            FinalPoseMode.CUSTOM_SPLIT -> {
                val pair = initial.filter(::regular).takeLast(2)
                require(pair.size == 2)
                M.EndingRule(M.Ending.CUSTOM, num = pair.first().durationSeconds.toLong(),
                    den = pair.sumOf { it.durationSeconds.toLong() })
            }
            else -> M.EndingRule(M.Ending.EVEN)
        }

    enum class Action { NEXT, RESTART, REPEAT_LAST, RESUME, RESTART_CLASS }

    /** NativeSpecialOptimization's ordinary alternating suffix, without a
     * layout/count search. Future special relocation/merge and nonempty
     * prospective receipts must use their exact existing decision paths. */
    fun runtime(session: ApprovedSession, active: List<SchedulePhase>, correction: Int,
                boundary: ReflowBoundary, mode: PlanningMode, action: Action,
                currentIndex: Int, history: List<RuntimeTimelineSegment>,
                issued: Set<String>, now: Long, started: Long, deadline: Long,
                replayAcknowledged: Boolean, currentCursor: Long, initial: List<SchedulePhase>): CompensatedTimeline {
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
        require(template.none { it.kind == PhaseKind.SHORT_BREAK && it.durationSeconds != r.shortBreakSeconds }) {
            "V4 integration review: nonstandard future rest."
        }
        require(activeFinal || terminalZero || first > lock)
        val targetPhase = active[target]
        val genuineIds = active.filter { it.kind == PhaseKind.SPECIAL_BREAK &&
            r.specialBreakSeconds > r.shortBreakSeconds }.map { it.id }
        val scored = genuineIds.mapIndexedNotNull { i, id ->
            if (active.indexOfFirst { it.id == id } > maxOf(currentIndex, target)) id to i + 1 else null
        }.toMap()
        val movable = r.placement.automatic && action != Action.RESUME
        val specials = template.mapIndexedNotNull { i, p ->
            if (p.kind != PhaseKind.SPECIAL_BREAK) null else {
                val slot = if (leading) i / 2 else (i + 1) / 2
                val genuine = p.id in genuineIds
                val move = movable && genuine && p.id in scored && p.durationSeconds == r.specialBreakSeconds
                M.Special(p.id, p.durationSeconds.toLong(), genuine, scored[p.id],
                    if (move) null else setOf(slot))
            }
        }
        // Existing NativeFinalMerge31 eligibility: a non-genuine terminal
        // replacement can disappear only in an additional legal merge shape.
        // Its survivor is end-relative, not a fixed rank. Do not omit that
        // legal shape when eligible merely to make the adapter succeed.
        val merge = if (!activeFinal && !terminalZero && last >= 2) {
            val a = active[last - 2]; val b = active[last - 1]; val c = active[last]
            val mergeEligible = regular(a) && b.kind == PhaseKind.SPECIAL_BREAK &&
                b.openingGroupId == null && b.durationSeconds <= r.shortBreakSeconds &&
                last - 2 > lock && targetPhase.id != b.id && targetPhase.id != c.id &&
                !(action == Action.REPEAT_LAST && regular(active[currentIndex]) && active[currentIndex].id == c.id)
            if (mergeEligible) Triple(a,b,c) else null
        } else null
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
        // The timer installs only explicitly approved or exact clean
        // plans. By induction its active revision is the approved baseline.
        val approved = facts(active, r)
        val risk = approved.risk
        val relations = approved.relations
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
            r.shortBreakSeconds.toLong(), leading, specials)
        val oldWork = template.filter(::regular)
        val oldRest = template.filter { it.kind == PhaseKind.SHORT_BREAK }
        // Never reuse a retired identity; all candidates in this rank use the
        // same free namespace, reserved against every ID issued in this Run.
        var prefix = "runtime-added-v4"
        while (issued.any { it.startsWith("$prefix-") }) prefix += "x"
        val workIds = List(budget.N) { oldWork.getOrNull(it)?.id ?: "$prefix-pose-${it+1}" }
        val ordinaryIds = List(maxOf(0, budget.N - 1 + budget.lead - specials.size)) {
            oldRest.getOrNull(it)?.id ?: "$prefix-rest-${it+1}"
        }
        val ending = runtimeEnding(session, initial)
        val q = R.Boundary(budget, ending, head.map {
            phase(it,r).copy(utilityIncluded = regular(it) && it.endSeconds.toLong()*1000 > cursor)
        }, foot.map { phase(it,r) }, old, workIds, ordinaryIds,
            if (activeFinal || terminalZero) 0..0 else
                maxOf(1, specials.size + 1 - budget.lead)..budget.N,
            approvedRisk = risk, approvedRelations = relations,
            receipt = R.Receipt(emptySet(), emptySet(), actual))
        val observed = history.filter { it.observed && it.kind == PhaseKind.POSE }
            .sumOf { it.durationSeconds.toLong() } * 1000
        val virtual = active.filter { it.kind == PhaseKind.POSE }.sumOf {
            (minOf(it.endSeconds * 1000L, cursor) - it.startSeconds * 1000L).coerceAtLeast(0L)
        }
        val coordinates = P.Coordinates(1000, observed - virtual, now - started - cursor,
            deadline - started - r.summarySeconds * 1000L, genuineIds.size, P.Context.RUNTIME,
            ordinals = scored)
        val previousSlots = scored.keys.associateWith { id ->
            active.takeWhile { it.id != id }.count(::regular)
        }
        val context = F.Context(false, movable,
            prefixExcludedIds = active.take(target).map { it.id }.toSet(),
            begunResumeIds = if (action == Action.RESUME) setOf(targetPhase.id) else emptySet(),
            ordinaryExcludedIds = active.take(target).map { it.id }.toSet(),
            previousSlots = previousSlots)
        val slice = D.Slice("runtime", q, coordinates)
        val slices = buildList {
            add(slice)
            merge?.let { (survivor, removedRest, removedPose) ->
                // The existing terminal-collapse privilege is a second
                // legal shape, not a search over count or placement.
                val mergedSpecials = specials.filterNot { it.id == removedRest.id }
                check(mergedSpecials.size == specials.size - 1 && removedRest.id !in scored)
                val merged = budget.copy(specials = mergedSpecials)
                val earlier = oldWork.dropLast(2)
                val mergedPrefix = List(merged.N) { i ->
                    earlier.getOrNull(i)?.id ?: "$prefix-pose-${i+1}"
                }
                val mergedRests = List((merged.N - 1 + merged.lead - mergedSpecials.size).coerceAtLeast(0)) {
                    oldRest.getOrNull(it)?.id ?: "$prefix-rest-${it+1}"
                }
                val endIds = listOf(survivor.id)
                val requiredFirst = targetPhase.id.takeIf {
                    target == first && regular(targetPhase)
                }
                val min = maxOf(1, mergedSpecials.size + 1 - merged.lead)
                if (merged.N >= min) {
                    val mq = q.copy(budget = merged, countRange = min..merged.N,
                        workIds = mergedPrefix, ordinaryIdsByRank = mergedRests,
                        workEndIds = endIds,
                        legal = { d ->
                            val roles = atelier.research.math4a.IdentityCoordinates4A.roles(mergedPrefix,endIds,d.N)
                            val end = roles.single { it.id == survivor.id }
                            d.requireCondition(d.not(d.roleLengthGe(end,r.poseSeconds.toLong() + 1)))
                            if (requiredFirst != null) {
                                val firstRole = roles.singleOrNull { it.id == requiredFirst }
                                d.requireCondition(if (firstRole == null) d.constant(d.a.no)
                                    else d.roleFirst(firstRole))
                            }
                        })
                    add(D.Slice("runtime-terminal-collapse", mq, coordinates))
                }
                check(removedPose.id !in mergedPrefix && removedRest.id !in mergedRests)
            }
        }
        val (selectedSlice, result) = choose(slices, mode, context)
        val phases = materialize(result, active)
        val collapsed = selectedSlice.key == "runtime-terminal-collapse"
        val removed = if (collapsed) requireNotNull(merge) else null
        check(phases.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds } ==
            active.filter { it.kind == PhaseKind.SPECIAL_BREAK && it.id != removed?.second?.id }
                .map { it.id to it.durationSeconds })
        if (removed != null) {
            check(phases.last(::regular).let { it.id == removed.first.id &&
                it.durationSeconds in 60..r.poseSeconds })
            check(phases.none { it.id == removed.second.id || it.id == removed.third.id })
        }
        // Native D169 applies only to an eligible single unstarted genuine
        // special on the original recenter actions. Use the original trigger.
        val prior = active.singleOrNull { it.id in scored }
        val eligible = movable && genuineIds.size == 1 && prior != null &&
            prior.startSeconds * 1000L > currentCursor &&
            specials.any { it.id == prior.id && it.allowedSlots == null }
        if (eligible && prior != null) {
            val candidate = phases.single { it.id == prior.id }
            val shift = (M.z(candidate.startSeconds * 1000L - cursor) -
                M.z(prior.startSeconds * 1000L - currentCursor)).abs()
            require(!D.shiftTrigger(true, shift, r.poseSeconds.toLong(), 1000L)) {
                "V4 stabilization review: D169 trigger reached; the frozen API checks a supplied alternative but does not extract it."
            }
        }
        confirmPlacement(selectedSlice, phases, movable, slices)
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

    private fun timeline(phases: List<SchedulePhase>, total: Int, correction: Int,
                         approvals: List<ScheduleIssue> = emptyList()): CompensatedTimeline {
        val pair = phases.filter(::regular).takeLast(2)
        return CompensatedTimeline(phases, total, correction,
            pair.getOrNull(0)?.durationSeconds ?: 0, pair.getOrNull(1)?.durationSeconds ?: 0,
            approvals.filter { it.severity == IssueSeverity.WARNING })
    }
}
