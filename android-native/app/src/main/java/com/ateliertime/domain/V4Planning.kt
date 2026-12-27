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
 * The adapter installs the selected engine witness and presents engine
 * decision/approval outcomes. It does not independently accept or reject
 * an optimum according to another scheduling calculation.
 */
internal object V4Planning {
    // Scoped to one synchronous worker call. Never retain a plan or an Activity.
    private val stages = ThreadLocal<MutableList<String>>()
    private val calls = java.util.concurrent.atomic.AtomicLong()
    fun <T> measured(label: String, report: (String) -> Unit, block: () -> T): T {
        val parts = mutableListOf<String>()
        val id = calls.incrementAndGet()
        val start = System.nanoTime()
        stages.set(parts)
        try { return block() } finally {
            stages.remove()
            report("$label #$id · " + (System.nanoTime()-start)/1_000_000 + " ms · " + parts.joinToString(" · "))
        }
    }
    private inline fun <T> stage(label: String, block: () -> T): T {
        val parts = stages.get() ?: return block()
        val start = System.nanoTime()
        try { return block() } finally {
            parts.add("$label " + (System.nanoTime()-start)/1_000_000 + " ms")
        }
    }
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
        val ranked: D.Ranked = stage("Rank") { when (mode) {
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
        }
        val result = stage("Select") { D.nominate(ranked, context) }
        require(result.status == F.Status.SELECTED) { "V4 decision review: ${result.reason}" }
        val selected = requireNotNull(result.selectedPhases)
        val slice = slices.single { it.key == requireNotNull(result.selected).sliceKey }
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

    /** Read the already optimal reference relation. No new ranking,
     * candidate-count loop, old solver, or post-nomination relocation.
     * A non-unique coordinate cannot be substituted by an arbitrary witness. */
    private fun placementChoices(slice: D.Slice, phases: List<SchedulePhase>,
                                 automatic: Boolean, r: SessionRules,
                                 source: List<SchedulePhase>,
                                 slices: List<D.Slice> = listOf(slice),
                                 validate: (D.Slice, List<SchedulePhase>) -> Unit): List<PlanningChoice> {
        validate(slice, phases)
        if (!automatic || slice.balance.ordinals.isEmpty()) return emptyList()
        val references = stage("Breaks") { D.independentReference(slices) }
        val nominal = P.nominal(phases.map { phase(it,r) }, slice.balance, automatic, true)
        return when (val decision = stage("Compare") { D.decision(nominal, references) }) {
            P.Decision.KEEP_NOMINAL, P.Decision.NOT_APPLICABLE -> emptyList()
            P.Decision.PRESENT_ALTERNATIVES -> {
                val alternatives = stage("Display") {
                    references.all.asSequence().flatMap { (refSlice, ref) ->
                        val witnesses = when (ref) {
                            is P.Outcome.Ready -> ref.relation.optimalWitnesses().map { w ->
                                requireNotNull(ref.relation.materialize(refSlice.boundary,w)) {
                                    "Unable to display the balanced break plan. Review the Class settings."
                                }
                            }
                            is P.Outcome.Fixed -> sequenceOf(refSlice.boundary.head + refSlice.boundary.foot)
                            else -> error("Missing optimal placement relation")
                        }
                        witnesses.map { witness ->
                            val native = materialize(witness,source)
                            validate(refSlice,native)
                            PlanningChoice("Balanced Special Break placement", native,
                                issues(refSlice.boundary.receipt,native))
                        }
                    }.filterNot { it.phases == phases }.distinctBy { it.phases }.toList()
                }
                require(alternatives.isNotEmpty()) { "No distinct break schedule could be displayed. Review the Class settings." }
                listOf(PlanningChoice("Selected planning mode", phases, issues(slice.boundary.receipt,phases))) + alternatives
            }
            P.Decision.REVIEW -> throw IllegalArgumentException("The break schedules need review. Check the Special Break settings in the Editor.")
        }
    }

    private data class Facts(val risk: Map<String, Long>, val relations: Set<R.Relation>)

    /** Read the original exact classification for concrete facts. Never
     * infer a prospective receipt from a favorable utility score. */
    private fun facts(phases: List<SchedulePhase>, r: SessionRules): Facts {
        val (risk,relations) = R.approvedBaseline(phases.map { phase(it,r) },r.poseSeconds.toLong())
        return Facts(risk,relations)
    }

    private fun receipt(before: List<SchedulePhase>, after: List<SchedulePhase>, approved: Facts,
                        r: SessionRules, actual: R.Actual? = null): R.Receipt =
        R.report(before.map { phase(it,r) },after.map { phase(it,r) },r.poseSeconds.toLong(),
            approved.risk,approved.relations).pending(actual)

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
        receipt.actual?.let { actual ->
            if (actual.historyReview) {
                val unknown = actual.history.filterNot { it.observed }.sumOf { it.seconds }
                add(ScheduleIssue(IssueSeverity.WARNING,
                    "history_review:${actual.replayTarget}",
                    "Recorded unobserved activity: ${unknown}s; unresolved since the last documented qualifying break. " +
                        "Unknown time is not counted as work or rest. Review before repeating."))
            }
            if (actual.replayExcess > 0) add(ScheduleIssue(IssueSeverity.WARNING,
                "replay_25_5:${actual.replayTarget}",
                "25/5: this full repeat exceeds the accumulated work limit by ${actual.replayExcess}s."))
            if ((actual.reentryExcess ?: 0L) > 0L) add(ScheduleIssue(IssueSeverity.WARNING,
                "reentry_25_5:${actual.reentryId}",
                "25/5: full reentry exceeds the accumulated work limit by ${actual.reentryExcess}s."))
        }

    }

    /** The exact native Editor prefix/leading-rest construction from NativeEditor32. */
    fun editor(r: SessionRules, requested: FinalPoseChoice?,
               mode: PlanningMode = PlanningMode.OPTIMIZE,
               approvedOpening: List<SchedulePhase>? = null): ScheduleCandidate {
        val choice = requested ?: FinalPoseChoice.even()
        var nominalGap: TailBreakRemainder? = null
        var hasNativeBoundary = false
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
            // D142 is an existing explicit input/diagnostic, not a second
            // planner. Do not build the old nominal template for successful
            // ordinary V4 requests.
            hasNativeBoundary = true
            val explicit = r.tailPoseExtensionSeconds > 0
            val template = if (explicit) ScheduleEngine().terminalTemplate(r) else null
            nominalGap = template?.gap
            require(!explicit || template?.valid == true) { "The explicit D142 extension is no longer applicable." }
            val templateWork = template?.phases?.filter(::regular).orEmpty()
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
            val boundary = R.Boundary(budget,
                if (explicit) M.EndingRule(M.Ending.REMAINDER) else ending(choice),
                head.map { phase(it, r) }, foot.map { phase(it, r) },
                approvedOpening?.map { phase(it,r) } ?: emptyList(), ids, restIds,
                if (explicit) templateWork.size..templateWork.size else min..budget.N,
                fixedLengths = if (explicit) templateWork.mapIndexed { i,p ->
                    ids[i] to p.durationSeconds.toLong()
                }.toMap() else emptyMap(),
                approvedRisk = baseline.risk, approvedRelations = baseline.relations,
                receipt = receipt(approvedOpening.orEmpty(),head,baseline,r))
            // When the entire legal domain has exactly one flexible Session
            // and its slot is forced, the exact receipt is a fact, not a search.
            val input = if (explicit) {
                // For D142 the preceding nominal work lengths are fixed by
                // the explicit template. Manual positions are facts; for
                // automatic replacement, if reset eligibility is identical,
                // exact exposure is independent of which ordered slots V4 selects.
                val sameReset = (r.shortBreakSeconds >= 300) == (r.specialBreakSeconds >= 300)
                if (!r.placement.automatic || r.specialBreakCount == 0 || sameReset) {
                    val templateFacts = requireNotNull(template).phases.filter { it.kind != PhaseKind.SUMMARY }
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
                    boundary.copy(receipt = receipt(approvedOpening.orEmpty(),native,baseline,r))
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
                boundary.copy(receipt = receipt(approvedOpening.orEmpty(),native,baseline,r))
            } else boundary
            val coordinates = P.Coordinates(1, 0, 0, r.workSeconds.toLong(), specials.size,
                P.Context.EDITOR, ordinals = specials.associate { it.id to requireNotNull(it.ordinal) })
            val slice = D.Slice("editor", input, coordinates)
            val result = choose(slice, mode, F.Context(true, r.placement.automatic))
            val phases = materialize(result, head + foot)
            val alternatives = placementChoices(slice, phases, r.placement.automatic, r, head + foot) { _, p ->
                check(p.take(head.size) == head && p.last().endSeconds == r.totalSeconds)
            }
            val regular = phases.filter(::regular)
            ScheduleCandidate(r, phases, issues(input.receipt, phases),
                !explicit && regular.any { it.durationSeconds < r.poseSeconds },
                !explicit && regular.size >= 2, if (explicit) null else choice, planningVersion = 4,
                planningChoices = alternatives)
        } catch (e: IllegalArgumentException) {
            // Preserve the existing D142 user-facing diagnostic only when
            // the model has not returned a selected plan. It supplies no
            // replacement plan and cannot veto a successful V4 result.
            val reason = e.message.orEmpty()
            val gap = nominalGap ?: if (hasNativeBoundary && r.tailPoseExtensionSeconds == 0 &&
                (reason.startsWith("V4 receipt review:") || reason.startsWith("V4 boundary review:")))
                runCatching { ScheduleEngine().terminalTemplate(r).gap }.getOrNull() else null
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_review",
                e.message ?: "V4 integration review")), false, false, choice,
                tailBreakRemainder = gap, planningVersion = 4)
        } catch (e: IllegalStateException) {
            ScheduleCandidate(r, emptyList(), listOf(ScheduleIssue(IssueSeverity.ERROR, "v4_integration",
                "V4 integration invariant: " + (e.message ?: "review required"))),
                false, false, choice, planningVersion = 4)
        }
    }

    /** Every new Run requests the independently selected V4 mode, even
     * when the requested duration equals the saved revision. The immutable
     * saved revision specifies the approved boundary, not a mode result. */
    fun initial(session: ApprovedSession, correction: Int,
                mode: PlanningMode): CompensatedTimeline {
        // A Run and a changed Finish use the same native identity interface.
        val r = session.rules
        val total = Math.toIntExact(r.totalSeconds.toLong() - correction)
        val before = session.phases
        val work = before.filter(::regular)
        val pair = before.indices.filter { regular(before[it]) }.takeLast(2)
        if (correction != 0) require(pair.size == 2 && pair[1] == pair[0] + 2 && rest(before[pair[0] + 1])) {
            "This Class has no adjustable final Session pair."
        }
        // A Class without flexible work is a fixed V4 domain.
        // Submit the existing approved phases as input, not a legacy solve.
        if (correction == 0 && work.isEmpty()) {
            val scope = facts(before,r)
            val fixed = before.map { phase(it,r) }
            val budget = M.Budget(total.toLong(),total.toLong(),r.poseSeconds.toLong(),
                r.shortBreakSeconds.toLong(),false,emptyList())
            val boundary = R.Boundary(budget,M.EndingRule(M.Ending.REMAINDER),
                fixed,emptyList(),fixed,emptyList(),emptyList(),0..0,
                approvedRisk = scope.risk,approvedRelations = scope.relations,
                receipt = R.Receipt(emptySet(),emptySet()))
            val coordinates = P.Coordinates(1,0,0,r.workSeconds.toLong(),0,
                P.Context.EDITOR,ordinals = emptyMap())
            val slice = D.Slice("initial-fixed",boundary,coordinates)
            return timeline(materialize(choose(slice,mode,F.Context(false,false)),before),total,correction)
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
        val explicitTemplate = correction == 0 && r.tailPoseExtensionSeconds > 0
        val e = if (explicitTemplate) M.EndingRule(M.Ending.REMAINDER) else runtimeEnding(session, before)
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
            before.map { phase(it,r) }, ids, emptyList(),
            if (explicitTemplate) work.size..work.size else minimum..budget.N,
            fixedLengths = if (explicitTemplate) work.associate { it.id to it.durationSeconds.toLong() } else emptyMap(),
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
        val alternatives = placementChoices(slice, phases, automatic, r, before) { _, p ->
            val finalRoles = p.filter(::regular).takeLast(2).map { it.id }
            check(finalRoles == ends.takeLast(finalRoles.size))
            check(p.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds } ==
                before.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds })
            check(p.take(head.size) == head && p.last().endSeconds == total)
        }
        return timeline(phases, total, correction, issues(boundary.receipt,phases), alternatives)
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
                initial: List<SchedulePhase>): CompensatedTimeline {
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
            // NativeHistoryEvidence: an unknown past fragment is neither
            // proof of work nor rest; an observed qualifying rest clears
            // the unresolved-history marker. The receipt carries that fact.
            val historyReview = fragments.fold(false) { unresolved, f ->
                if (!f.observed) true
                else if (f.kind in listOf(M.PhaseKind.ORDINARY_REST,M.PhaseKind.SPECIAL) &&
                    f.seconds >= 300) false else unresolved
            }
            val replayExcess = M.replay(fragments, M.Fragment(phase(targetPhase,r).kind,
                targetPhase.durationSeconds.toLong())).longValueExact()
            val reentry = active[currentIndex].takeIf { action == Action.REPEAT_LAST && regular(it) }
            // A fully protected replay-through-reentry prefix has an exact
            // known amount. A flexible reentry must still obtain its own
            // prospective receipt; zero here requests the clean domain only.
            val protectedReplay = head.dropWhile { it.id != targetPhase.id }
            val fixedReentry = reentry?.let { p ->
                protectedReplay.indexOfFirst { it.id == p.id }.takeIf { it >= 0 }?.let { i ->
                    M.reentry(fragments, protectedReplay.take(i+1).map { v ->
                        M.Fragment(phase(v,r).kind,v.durationSeconds.toLong())
                    }).longValueExact()
                }
            }
            R.Actual(fragments, targetPhase.id, replayExcess, reentry?.id,
                reentry?.let { fixedReentry ?: 0L }, historyReview)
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
            receipt = receipt(active,if (activeFinal || terminalZero) head + foot else head,
                approved,r,actual))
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
                val requiredFirst = when {
                    action == Action.REPEAT_LAST && regular(active[currentIndex]) -> active[currentIndex].id
                    oldWork.any { it.id == targetPhase.id } -> targetPhase.id
                    else -> null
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
        // Use the chosen V4 plan. No second shift-based veto or separate
        // stabilization calculation belongs in this application adapter.
        val alternatives = placementChoices(selectedSlice, phases, movable, r, active, slices) { candidateSlice, candidatePhases ->
            val collapsed = candidateSlice.key == "runtime-terminal-collapse"
            val removed = if (collapsed) requireNotNull(merge) else null
            check(candidatePhases.filter { it.kind == PhaseKind.SPECIAL_BREAK }.map { it.id to it.durationSeconds } ==
                active.filter { it.kind == PhaseKind.SPECIAL_BREAK && it.id != removed?.second?.id }
                    .map { it.id to it.durationSeconds })
            if (removed != null) {
                check(candidatePhases.last(::regular).id == removed.first.id)
                check(candidatePhases.none { it.id == removed.second.id || it.id == removed.third.id })
            }
            check(candidatePhases.take(head.size) == head && candidatePhases.last().endSeconds == total)
            val selectedTarget = candidatePhases.getOrNull(target)
            check(selectedTarget != null && selectedTarget.id == targetPhase.id &&
                selectedTarget.kind == targetPhase.kind && selectedTarget.startSeconds == targetPhase.startSeconds)
            if (replay) check(selectedTarget == targetPhase)
            if (action == Action.REPEAT_LAST && regular(active[currentIndex]))
                check(candidatePhases.any { it.id == active[currentIndex].id })
            if (action == Action.RESUME) check(cursor < selectedTarget.endSeconds * 1000L)
        }
        return timeline(phases, total, correction, issues(selectedSlice.boundary.receipt, phases), alternatives)
    }

    private fun timeline(phases: List<SchedulePhase>, total: Int, correction: Int,
                         approvals: List<ScheduleIssue> = emptyList(),
                         alternatives: List<PlanningChoice> = emptyList()): CompensatedTimeline {
        val pair = phases.filter(::regular).takeLast(2)
        return CompensatedTimeline(phases, total, correction,
            pair.getOrNull(0)?.durationSeconds ?: 0, pair.getOrNull(1)?.durationSeconds ?: 0,
            approvals.filter { it.severity == IssueSeverity.WARNING }, alternatives)
    }
}
