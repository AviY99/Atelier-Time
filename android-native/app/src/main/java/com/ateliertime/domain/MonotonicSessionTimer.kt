package com.ateliertime.domain

/**
 * Monotonic elapsed-time engine. The approved plan is immutable; a separate
 * runtime copy compensates for pauses/stops before its last two regular poses.
 *
 * Pause freezes active phase time; Resume shrinks the last two regular poses
 * to retain the original finish clock. Next skips the CURRENT pose or break
 * and extends/shrinks the final pair according to time gained/lost.
 * A restart after FINISHED begins a fresh whole session and new deadline.
 */
enum class TimerStatus { READY, RUNNING, PAUSED, FINISHED, STOPPED }
enum class TimerCue { POSE_FINISHED, BREAK_FINISHED, SESSION_FINISHED, FREE_TIMER_FINISHED }

data class TimerView(
    val status: TimerStatus,
    val elapsedSeconds: Int,
    val totalSeconds: Int,
    val phase: SchedulePhase?,
    val nextPhase: SchedulePhase?,
    val phaseRemainingSeconds: Int,
    val totalRemainingSeconds: Int,
    val recoveredSeconds: Int = 0,
    /** Precise active phase time for stable wall-clock End (not rounded seconds). */
    val phaseRemainingMillis: Long? = null,
)

data class TimerTick(val view: TimerView, val cue: TimerCue? = null)

internal enum class RuntimeActionKind { NEXT, RESTART, REPEAT_LAST, RESUME }
internal data class RuntimeActionRequest(val kind: RuntimeActionKind, val targetId: String? = null)
internal data class RuntimeReview(
    val action: V4Planning.Action,
    val currentId: String,
    val targetId: String,
    val mode: PlanningMode,
    val options: List<PlanningChoice>,
)
internal data class RuntimeApproval(val review: RuntimeReview, val chosen: PlanningChoice)
internal class RuntimeReviewRequired(val review: RuntimeReview) :
    IllegalArgumentException("Review and explicitly approve the exact calculated plan before continuing.")

/** Versioned by the Android checkpoint store; immutable runtime copy, not preset rules. */
data class ClassTimerSnapshot(
    val status: TimerStatus,
    val originalStartMs: Long,
    val elapsedBeforeRunMs: Long,
    val runningFromMs: Long?,
    val suspendedFromMs: Long?,
    val lostSeconds: Int,
    val lostMillis: Long,
    val initialEndCorrectionSeconds: Int,
    val physicalDeadlineMs: Long,
    val activePhases: List<SchedulePhase>,
    val activeTotalMs: Long,
    val lastPhaseIndex: Int?,
    val classFinishCueIssued: Boolean,
    val nextHasOccurred: Boolean,
    val repeatLockedPhaseId: String?,
    val observedFragments: List<RuntimeTimelineSegment>,
    val fragmentStartMs: Long,
    val pauseRemainderMs: Long,
    val planningMode: PlanningMode? = null,
    val issuedPhaseIds: Set<String> = emptySet(),
    val initialRunPhases: List<SchedulePhase>? = null,
)

class MonotonicSessionTimer(
    private val session: ApprovedSession,
    private val nowMillis: () -> Long,
) {
    private var status = TimerStatus.READY
    private var originalStartMs: Long? = null
    private var elapsedBeforeRunMs = 0L
    private var runningFromMs: Long? = null
    private var suspendedFromMs: Long? = null
    private var lostSeconds = 0
    // Exact signed compensation is accumulated once, before rounding for the
    // whole-second schedule engine. Rounding EACH pause made ten 100ms pauses
    // incorrectly consume ten seconds of the final pair.
    private var lostMillis = 0L
    // Initial user-approved end-time shift is part of every later correction.
    private var initialEndCorrectionSeconds = 0
    private var physicalDeadlineMs: Long? = null
    private var activePhases: List<SchedulePhase> = session.phases
    private var activeTotalMs = session.rules.totalSeconds.toLong() * 1000L
    private var lastPhaseIndex: Int? = null
    private var classFinishCueIssued = false
    private var nextHasOccurred = false
    /** One Repeat Last per attempt; unlock on natural finish or successful Next. */
    private var repeatLockedPhaseId: String? = null
    private val observedFragments = mutableListOf<RuntimeTimelineSegment>()
    /** Virtual position where this visible attempt started (after Next/Restart/Pause). */
    private var fragmentStartMs = 0L
    private var pauseRemainderMs = 0L
    var planningMode: PlanningMode? = null
        private set
    private val issuedPhaseIds = linkedSetOf<String>()
    // The approved Run proposal may differ from the saved Editor revision.
    // Legacy timers retain the original source; new runs bind their own
    // exact initial identities and Custom ratio before any live operation.
    private var initialRunPhases: List<SchedulePhase> = session.phases

    private var actionSample: Long? = null
    private fun sampledNow(): Long = actionSample ?: nowMillis()
    private var actionApproval: RuntimeApproval? = null
    private var capturedPlan: RuntimeComputation? = null
    private var availablePlan: RuntimeComputation? = null

    /** All values actually used by V4, taken from the existing owner. The
     * worker receives this frozen input, never the live timer. */
    internal data class RuntimeInput(
        val session: ApprovedSession, val active: List<SchedulePhase>,
        val correction: Int, val boundary: ReflowBoundary, val mode: PlanningMode,
        val action: V4Planning.Action, val currentIndex: Int,
        val history: List<RuntimeTimelineSegment>, val issued: Set<String>,
        val now: Long, val started: Long, val deadline: Long,
        val initial: List<SchedulePhase>,
    ) {
        fun solve(): CompensatedTimeline = V4Planning.runtime(session, active, correction,
            boundary, mode, action, currentIndex, history, issued, now, started,
            deadline, initial)

        /** No time tolerance: an identical whole-second domain and exact
         * replay history suffice only where future placement is not scored.
         * In that case absolute clock time is not a V4 ranking input. */
        fun reusableFor(next: RuntimeInput): Boolean {
            if (this == next) return true
            val target = boundary.nextIndex ?: boundary.protectedThroughIndex
            val scored = session.rules.placement.automatic && action != V4Planning.Action.RESUME &&
                session.rules.specialBreakSeconds > session.rules.shortBreakSeconds &&
                active.drop(maxOf(currentIndex,target)+1).any { it.kind == PhaseKind.SPECIAL_BREAK }
            if (scored) return false
            val replay = action == V4Planning.Action.RESTART || action == V4Planning.Action.REPEAT_LAST
            return copy(boundary = boundary.copy(physicalRemainingMillis = next.boundary.physicalRemainingMillis),
                now = next.now,
                history = if (replay) history else next.history) == next
        }
    }
    internal data class RuntimeComputation(val input: RuntimeInput, val plan: CompensatedTimeline)
    internal data class RuntimeCapture(val source: ClassTimerSnapshot, val sample: Long,
        val request: RuntimeActionRequest, val currentId: String?)
    internal data class PreparedAction(val capture: RuntimeCapture, val calculation: RuntimeComputation?,
        val review: RuntimeReview?)
    internal fun captureAction(request: RuntimeActionRequest): RuntimeCapture {
        check(planningMode != null)
        val sample = nowMillis()
        val phase = activePhases.firstOrNull { elapsedMs(sample) < it.endSeconds * 1000L }
        return RuntimeCapture(recoverySnapshot(), sample, request, phase?.id)
    }
    /** Execute the exact same action on an isolated copy solely to obtain
     * its calculated proposal (and review). The existing owner is not
     * mutated, no cue or checkpoint is emitted. */
    internal fun calculateAction(capture: RuntimeCapture): PreparedAction {
        val scratch = MonotonicSessionTimer(session) { capture.sample }
        scratch.installSnapshot(capture.source,0L)
        val review = try {
            scratch.executeAction(capture.request,capture.sample,null,null)
            null
        } catch (e: RuntimeReviewRequired) { e.review }
        return PreparedAction(capture,scratch.capturedPlan,review)
    }
    /** At confirmation, verify the real owner and sample the actual clock.
     * Reuse the worker result only if its exact relevant material is still
     * current. If it changed, one fresh calculation is required; a changed
     * receipt or placement choice returns to the user rather than consent. */
    internal fun commitAction(prepared: PreparedAction, approval: RuntimeApproval? = null): TimerTick {
        check(recoverySnapshot() == prepared.capture.source) {
            "The Class changed while planning. No action was performed."
        }
        val sample = nowMillis()
        check(activePhases.firstOrNull { elapsedMs(sample) < it.endSeconds * 1000L }?.id ==
            prepared.capture.currentId) { "The active phase changed. Confirm the action again." }
        return executeAction(prepared.capture.request,sample,prepared.calculation,approval)
    }
    internal fun refreshedAction(prepared: PreparedAction, review: RuntimeReview): PreparedAction =
        prepared.copy(calculation = capturedPlan, review = review)
    private fun executeAction(request: RuntimeActionRequest, sample: Long,
                              calculation: RuntimeComputation?, approval: RuntimeApproval?): TimerTick {
        check(actionSample == null)
        actionSample = sample
        actionApproval = approval
        availablePlan = calculation
        capturedPlan = null
        try {
            return when (request.kind) {
                RuntimeActionKind.NEXT -> nextPhase()
                RuntimeActionKind.RESTART -> {
                    val kind = view().phase?.kind
                    val result = restartCurrentSegmentKeepingEndTime()
                    TimerTick(result, when (kind) {
                        PhaseKind.POSE -> TimerCue.POSE_FINISHED
                        PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK -> TimerCue.BREAK_FINISHED
                        else -> null
                    })
                }
                RuntimeActionKind.REPEAT_LAST -> TimerTick(repeatLastFullKeepingEndTime(targetPhaseId = request.targetId))
                RuntimeActionKind.RESUME -> TimerTick(resume())
            }
        } finally {
            actionSample = null
            actionApproval = null
            availablePlan = null
        }
    }

    private fun planFuture(
        session: ApprovedSession, active: List<SchedulePhase>, correctionSeconds: Int,
        allowExtraRegular: Boolean = false, boundary: ReflowBoundary,
        action: V4Planning.Action, now: Long,
    ): CompensatedTimeline {
        val mode = planningMode ?: return FinalPairCompensation.reflow(
            session, active, correctionSeconds, allowExtraRegular, boundary)
        val sampledCursor = elapsedMs(now)
        val current = activePhases.firstOrNull { sampledCursor < it.endSeconds * 1000L }
        val currentIndex = active.indexOfFirst { it.id == current?.id }
        val history = observedFragments.toMutableList()
        current?.let {
            val seconds = ((sampledCursor - fragmentStartMs).coerceAtLeast(0L) / 1000L).toInt()
            if (seconds > 0) history += RuntimeTimelineSegment(it.id, it.kind, seconds, true)
        }
        val input = RuntimeInput(session,active.toList(),correctionSeconds,boundary,mode,
            action,currentIndex,history.toList(),issuedPhaseIds + active.map { it.id },now,
            requireNotNull(originalStartMs),requireNotNull(physicalDeadlineMs),initialRunPhases)
        val raw = availablePlan?.takeIf { it.input.reusableFor(input) }?.plan ?: input.solve()
        capturedPlan = RuntimeComputation(input,raw)
        val options = raw.planningChoices.ifEmpty {
            listOf(PlanningChoice("Calculated plan",raw.phases,raw.requiredApprovals))
        }
        val targetIndex = boundary.nextIndex ?: boundary.protectedThroughIndex
        val exactReview = RuntimeReview(action,requireNotNull(current).id,active[targetIndex].id,mode,options)
        val approval = actionApproval
        if (raw.planningChoices.isNotEmpty() || raw.requiredApprovals.isNotEmpty() || approval != null) {
            if (approval == null || approval.review != exactReview || approval.chosen !in options)
                throw RuntimeReviewRequired(exactReview)
            return if (raw.planningChoices.isEmpty()) raw else raw.choosePlanningOption(approval.chosen)
        }
        return raw
    }

    private fun correctionSeconds(exactMillis: Long): Int {
        // Ceil once over the accumulated signed amount, never once per action.
        // For a negative credit this is conservative by less than one second.
        val full = Math.floorDiv(exactMillis, 1_000L)
        val rounded = full + if (Math.floorMod(exactMillis, 1_000L) == 0L) 0L else 1L
        require(rounded in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            "The time adjustment exceeds the supported range."
        }
        return rounded.toInt()
    }

    /**
     * One signed correction identity for EVERY runtime action:
     *
     * correctionMs = initialCorrectionMs + realElapsedMs - virtualCursorMs
     * virtualTotalMs = originalTotalMs - correctionMs (quantized once)
     * virtualTotalMs - virtualCursorMs ~= approvedDeadlineMs - nowMs
     *
     * Never accumulate a second independent sum of skipped phases; doing so
     * can diverge after repeated Next, Restart and Pause/Resume combinations.
     */
    private fun correctionAtCursor(nowMs: Long, virtualCursorMs: Long): Long {
        val started = originalStartMs ?: error("Class start clock is unavailable.")
        val physicalElapsed = (nowMs - started).coerceAtLeast(0L)
        return Math.subtractExact(
            Math.addExact(initialEndCorrectionSeconds.toLong() * 1_000L,
                physicalElapsed),
            virtualCursorMs,
        )
    }

    private fun budgetBoundary(
        nowMs: Long,
        cursorMs: Long,
        locked: Int,
        next: Int? = null,
        lastOnly: Boolean = false,
        preserveExistingTail: Boolean = false,
        noActiveTailRebuild: Boolean = false,
        resumeActiveFinal: Boolean = false,
    ) = ReflowBoundary(
        protectedThroughIndex = locked,
        nextIndex = next,
        preferActiveFuture = nextHasOccurred,
        lastOnly = lastOnly,
        preserveExistingTail = preserveExistingTail,
        noActiveTailRebuild = noActiveTailRebuild,
        resumeActiveFinal = resumeActiveFinal,
        physicalRemainingMillis = physicalDeadlineMs?.minus(nowMs),
        virtualCursorMillis = cursorMs,
    )

    private fun appendFragment(phase: SchedulePhase, untilMs: Long) {
        val seconds = ((untilMs - fragmentStartMs).coerceAtLeast(0L) / 1_000L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (seconds > 0) observedFragments.add(
            RuntimeTimelineSegment(phase.id, phase.kind, seconds, observed = true))
        fragmentStartMs = untilMs
    }

    /** Only real Pose time, including work already spent in the current attempt. */
    private fun performedWorkSeconds(): Long = runtimeTimeline().segments
        .asSequence().filter { it.observed && it.kind == PhaseKind.POSE }
        .sumOf { it.durationSeconds.toLong() }

    /** A proposed, not-yet-committed timeline may only reposition FUTURE specials. */
    private fun recenterFutureSpecials(
        phases: List<SchedulePhase>, enteredIndex: Int,
    ): List<SchedulePhase> = if (planningMode != null) phases else SpecialBreakRebalancer.rebalanceByWork(
        phases = phases,
        activeIndex = enteredIndex,
        firstUnstartedIndex = enteredIndex + 1,
        workedSeconds = performedWorkSeconds(),
        ordinaryBreakSeconds = session.rules.shortBreakSeconds,
        specialBreakSeconds = session.rules.specialBreakSeconds,
        automatic = session.rules.placement.automatic,
    )

    private fun appendPause(durationMs: Long) {
        val duration = durationMs.coerceAtLeast(0L) + pauseRemainderMs
        val seconds = (duration / 1_000L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        pauseRemainderMs = duration % 1_000L
        if (seconds > 0) observedFragments.add(
            RuntimeTimelineSegment("paused-${observedFragments.size}", null,
                seconds, observed = true))
    }

    /** Never mistake the virtual jump of Next for minutes of work performed. */
    fun runtimeTimeline(): RuntimeTimeline {
        val fragments = observedFragments.toMutableList()
        val phase = view().phase
        val virtualNow = elapsedMs()
        if (phase != null) {
            val performed = ((virtualNow - fragmentStartMs).coerceAtLeast(0L) / 1_000L)
                .toInt()
            if (performed > 0) fragments.add(RuntimeTimelineSegment(
                phase.id, phase.kind, performed, observed = true))
        }
        if (status == TimerStatus.PAUSED || status == TimerStatus.STOPPED) {
            val pausedMs = (sampledNow() - (suspendedFromMs ?: sampledNow()))
                .coerceAtLeast(0L)
            val pausedSeconds = ((pausedMs + 999L) / 1_000L).toInt()
            if (pausedSeconds > 0) fragments.add(RuntimeTimelineSegment(
                "paused-live", null, pausedSeconds, observed = true))
        }
        val completed = fragments.sumOf { it.durationSeconds }
        val start = phase?.let { activePhases.indexOfFirst { current -> current.id == it.id } }
        if (phase != null && start != null && start >= 0) {
            val remaining = ((phase.endSeconds.toLong() * 1_000L - virtualNow)
                .coerceAtLeast(0L) / 1_000L).toInt()
            if (remaining > 0) fragments.add(RuntimeTimelineSegment(
                phase.id, phase.kind, remaining, observed = false))
            activePhases.drop(start + 1).forEach { future ->
                fragments.add(RuntimeTimelineSegment(future.id, future.kind,
                    future.durationSeconds, observed = false))
            }
        } else if (status == TimerStatus.READY) {
            activePhases.forEach { future -> fragments.add(RuntimeTimelineSegment(
                future.id, future.kind, future.durationSeconds, observed = false)) }
        }
        return RuntimeTimeline(fragments, completed)
    }

    fun start(
        initialCorrectionSeconds: Int = 0,
        physicalDurationMillis: Long? = null,
        mode: PlanningMode? = planningMode,
        approvedPlan: CompensatedTimeline? = null,
        acknowledgeExactApprovals: Boolean = false,
    ): TimerView {
        if (status == TimerStatus.STOPPED) {
            require(initialCorrectionSeconds == 0) { "Resume an existing Class before changing its end time." }
            return resume()
        }
        check(status == TimerStatus.READY || status == TimerStatus.FINISHED) {
            "Pause, continue or stop before starting again."
        }
        // Compute the entire adjusted plan before mutating timer state.
        // A rejected deadline leaves the Class READY, never half-started.
        val revised = if (mode != null) {
            val proposal = requireNotNull(approvedPlan) { "Confirm the V4 Run plan before starting." }
            require(proposal.planningChoices.isEmpty()) { "Choose the calculated Run timeline before starting." }
            require(proposal.requiredApprovals.isEmpty() || acknowledgeExactApprovals) {
                "Approve the exact V4 Run exceptions before starting."
            }
            require(proposal.recoveredSeconds == initialCorrectionSeconds &&
                proposal.totalSeconds.toLong() == session.rules.totalSeconds.toLong() - initialCorrectionSeconds)
            proposal
        } else if (initialCorrectionSeconds == 0)
            runCatching { FinalPairCompensation.reflowInitialFinish(session, 0) }.getOrNull()
        else FinalPairCompensation.reflowInitialFinish(session, initialCorrectionSeconds)
        val adjustedTotalMs = (revised?.totalSeconds ?: session.rules.totalSeconds).toLong() * 1_000L
        val exactPhysicalDuration = physicalDurationMillis ?: adjustedTotalMs
        require(exactPhysicalDuration >= adjustedTotalMs &&
            exactPhysicalDuration - adjustedTotalMs < 1_000L) {
            "The approved physical finish must match the whole-second runtime plan."
        }
        elapsedBeforeRunMs = 0L
        initialEndCorrectionSeconds = initialCorrectionSeconds
        lostSeconds = initialCorrectionSeconds
        lostMillis = initialCorrectionSeconds.toLong() * 1_000L
        activePhases = revised?.phases ?: session.phases
        planningMode = mode
        initialRunPhases = if (mode != null) activePhases.toList() else session.phases
        issuedPhaseIds.clear()
        issuedPhaseIds.addAll(activePhases.map { it.id })
        activeTotalMs = adjustedTotalMs
        runningFromMs = sampledNow()
        originalStartMs = runningFromMs
        physicalDeadlineMs = Math.addExact(runningFromMs!!, exactPhysicalDuration)
        suspendedFromMs = null
        lastPhaseIndex = 0
        classFinishCueIssued = false
        nextHasOccurred = false
        repeatLockedPhaseId = null
        observedFragments.clear()
        fragmentStartMs = 0L
        pauseRemainderMs = 0L
        status = TimerStatus.RUNNING
        return view()
    }

    /** Explicitly abandon old progress/deadline and begin a new full session. */
    fun restartFromBeginning(): TimerView {
        val plan = planningMode?.let { V4Planning.initial(session, 0, it) }
        require(plan == null || (plan.requiredApprovals.isEmpty() && plan.planningChoices.isEmpty())) {
            "Confirm the new Run proposal and its exact exceptions before starting again."
        }
        status = TimerStatus.READY
        runningFromMs = null
        suspendedFromMs = null
        return start(approvedPlan = plan)
    }

    /**
     * Stops the current run and begins the SAME session from its first phase.
     * The original monotonic deadline remains fixed; all elapsed wall time
     * since its first start is recovered ONLY from the final two regular poses.
     * Reject impossible compression without altering the live timer.
     */
    fun restartKeepingEndTime(): TimerView {
        val startAt = originalStartMs ?: return start()
        val now = sampledNow()
        val goneMs = (now - startAt).coerceAtLeast(0L)
        val secondsToRecover = ((goneMs + 999L) / 1000L)
        require(secondsToRecover <= Int.MAX_VALUE.toLong()) {
            "Too much time has elapsed to restart this session."
        }
        val correctionMs = correctionAtCursor(now, 0L)
        val combinedCorrection = correctionSeconds(correctionMs)
        val adjusted = planFuture(session, session.phases,
            combinedCorrection,
            allowExtraRegular = nextHasOccurred,
            boundary = budgetBoundary(now, 0L, locked = -1),
            action = V4Planning.Action.RESTART_CLASS, now = now,
        )
        // Seal the old attempt only AFTER successful feasibility validation.
        view().phase?.let { appendFragment(it, elapsedMs()) }
        if (status == TimerStatus.PAUSED || status == TimerStatus.STOPPED) {
            appendPause((now - (suspendedFromMs ?: now)).coerceAtLeast(0L))
        }
        activePhases = adjusted.phases
        issuedPhaseIds.addAll(activePhases.map { it.id })
        activeTotalMs = adjusted.totalSeconds.toLong() * 1000L
        lostSeconds = adjusted.recoveredSeconds
        lostMillis = correctionMs
        elapsedBeforeRunMs = 0L
        runningFromMs = now
        suspendedFromMs = null
        lastPhaseIndex = 0
        classFinishCueIssued = false
        fragmentStartMs = 0L
        status = TimerStatus.RUNNING
        return view()
    }

    /**
     * Repeats only the currently active work Session OR Break.
     *
     * The Class stays in progress and previously completed phases stay done.
     * Seconds already spent on this phase plus paused wall time are recovered
     * from the last two regular work Sessions, without changing the approved
     * stored plan. Existing Next credits are included in the signed correction.
     *
     * Before the final pair starts, honor the user's chosen split with both
     * future Sessions. While restarting the break BETWEEN the final pair,
     * the already-completed first Session is frozen and only the unfinished
     * last Session can be shortened. Reject any impossible change before
     * mutating the running timer. Summary and last final Session cannot restart.
     */
    fun restartCurrentSegmentKeepingEndTime(
        acknowledgeRestWarning: Boolean = false,
    ): TimerView {
        check(status == TimerStatus.RUNNING || status == TimerStatus.PAUSED) {
            "Start the class before restarting a Session or Break."
        }
        val current = view().phase ?: error("There is no active phase to restart.")
        check(current.kind != PhaseKind.SPECIAL_BREAK) {
            "A Special Break that has begun cannot be restarted."
        }
        check(planningMode != null || !needsRestWarningBeforeFullAttempt(current) || acknowledgeRestWarning) {
            "25/5 rest warning: restarting would exceed 25 accumulated work minutes " +
                "without a real 5-minute break. Explicit confirmation required."
        }
        check(current.kind == PhaseKind.POSE ||
            current.kind == PhaseKind.SHORT_BREAK ||
            current.kind == PhaseKind.SPECIAL_BREAK) {
            "The class summary cannot be restarted as a Session or Break."
        }
        val index = activePhases.indexOfFirst { it.id == current.id }
        check(index >= 0) { "Current phase is missing from the class timeline." }
        val regularIndices = initialRunPhases.indices.filter {
            initialRunPhases[it].kind == PhaseKind.POSE &&
                initialRunPhases[it].poseSource == PoseSource.REGULAR
        }.takeLast(2)
        // A merged end can later become splittable after new Next credit.
        // Decide from the ACTUAL unstarted future, not from a missing old
        // "last original" ID or a particular merge/insert history.
        val activeLastIndex = activePhases.indexOfLast {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }
        check(regularIndices.size == 2 && index < activeLastIndex) {
            "The final regular Session has already started. Cannot rewrite " +
                "a previously completed final Session."
        }
        val now = sampledNow()
        val elapsedWithinMs = (elapsedMs() -
            current.startSeconds.toLong() * 1_000L).coerceAtLeast(0L)
        val pausedMs = if (status == TimerStatus.PAUSED) {
            (now - (suspendedFromMs ?: now)).coerceAtLeast(0L)
        } else 0L
        val targetCursor = current.startSeconds.toLong() * 1_000L
        val correctionMs = correctionAtCursor(now, targetCursor)
        val correction = correctionSeconds(correctionMs)
        val revised = planFuture(
            session, activePhases, correction, allowExtraRegular = nextHasOccurred,
            boundary = budgetBoundary(now, targetCursor, locked = index,
                preserveExistingTail = nextHasOccurred,
                noActiveTailRebuild = true),
            action = V4Planning.Action.RESTART, now = now,
        )
        val relocated = recenterFutureSpecials(revised.phases, index)
        val target = relocated[index]
        check(target.id == current.id && target.startSeconds == current.startSeconds &&
            target.kind == current.kind && target.durationSeconds == current.durationSeconds) {
            "The current phase start would change. No restart was performed."
        }
        // Atomic commit: every feasibility check has passed.
        appendFragment(current, elapsedMs())
        if (status == TimerStatus.PAUSED) appendPause(pausedMs)
        activePhases = relocated
        issuedPhaseIds.addAll(activePhases.map { it.id })
        activeTotalMs = revised.totalSeconds.toLong() * 1_000L
        lostSeconds = revised.recoveredSeconds
        lostMillis = correctionMs
        elapsedBeforeRunMs = target.startSeconds.toLong() * 1_000L
        runningFromMs = now
        suspendedFromMs = null
        lastPhaseIndex = index
        fragmentStartMs = target.startSeconds.toLong() * 1_000L
        status = TimerStatus.RUNNING
        return view()
    }

    /**
     * D-144: count ACTUAL observed work since the latest REAL 5-minute Break.
     * Planned/skipped breaks, pauses and future phases never reset this balance.
     * Safe preview is read-only; action methods enforce it again atomically.
     */
    private fun needsRestWarningBeforeFullAttempt(target: SchedulePhase): Boolean {
        if (target.kind != PhaseKind.POSE) return false
        var work = 0L
        runtimeTimeline().segments.takeWhile { it.observed }.forEach { fragment ->
            when (fragment.kind) {
                PhaseKind.POSE -> work += fragment.durationSeconds.toLong()
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK ->
                    if (fragment.durationSeconds >= 5 * SECONDS_PER_MINUTE) work = 0L
                else -> Unit
            }
        }
        return work + target.durationSeconds.toLong() > 25L * SECONDS_PER_MINUTE
    }

    /**
     * Repeat Last may select either the 5-second preparation immediately
     * before the active opening Session OR that group's preceding work Session.
     * Choosing the work Session naturally enters preparation again afterward.
     * Other phases retain the old one-choice Repeat Last behavior.
     */
    fun repeatLastTargets(): List<SchedulePhase> {
        if (status != TimerStatus.RUNNING && status != TimerStatus.PAUSED) return emptyList()
        val current = view().phase ?: return emptyList()
        if (current.kind == PhaseKind.SPECIAL_BREAK ||
            current.kind == PhaseKind.SUMMARY ||
            repeatLockedPhaseId == current.id) return emptyList()
        val index = activePhases.indexOfFirst { it.id == current.id }
        val previous = activePhases.getOrNull(index - 1) ?: return emptyList()
        if (current.kind == PhaseKind.POSE && current.poseSource == PoseSource.OPENING &&
            previous.kind == PhaseKind.PREPARATION &&
            previous.openingGroupId == current.openingGroupId) {
            val priorSession = activePhases.getOrNull(index - 2)
            return if (priorSession?.kind == PhaseKind.POSE &&
                priorSession.poseSource == PoseSource.OPENING &&
                priorSession.openingGroupId == current.openingGroupId) {
                listOf(previous, priorSession)
            } else listOf(previous)
        }
        return listOfNotNull(previous.takeIf {
            it.kind == PhaseKind.POSE || it.kind == PhaseKind.SHORT_BREAK
        })
    }

    /** Backwards-compatible single-target accessor; first is the nearest phase. */
    fun repeatLastTarget(): SchedulePhase? = repeatLastTargets().firstOrNull()

    fun restartCurrentRequiresRestWarning(): Boolean =
        if (planningMode != null) false
        else view().phase?.let { needsRestWarningBeforeFullAttempt(it) } ?: false

    fun repeatLastRequiresRestWarning(targetPhaseId: String? = null): Boolean =
        if (planningMode != null) false
        else repeatLastTargets().firstOrNull {
            targetPhaseId == null || it.id == targetPhaseId
        }?.let { needsRestWarningBeforeFullAttempt(it) } ?: false

    /**
     * Replay the previous Session/Break IN FULL. This deliberately repeats the
     * existing prior runtime slot (and any current work already performed is
     * kept in observed history), NOT "undo Next" or recover unused seconds.
     * The then-current phase is entered again after the prior phase completes.
     *
     * The time cursor rewinds only after compensation feasibility is checked;
     * no phase's original schedule or saved Class is edited. The approved
     * physical class-end remains unchanged. Early phases' repeated performance
     * is recorded as a new observed fragment, not erased from real history.
     */
    fun repeatLastFullKeepingEndTime(
        acknowledgeRestWarning: Boolean = false,
        targetPhaseId: String? = null,
    ): TimerView {
        val current = view().phase ?: error("No current Session or Break.")
        val target = repeatLastTargets().firstOrNull {
            targetPhaseId == null || it.id == targetPhaseId
        } ?: error("There is no eligible previous Session/Preparation/Break to repeat.")
        check(planningMode != null || !needsRestWarningBeforeFullAttempt(target) || acknowledgeRestWarning) {
            "25/5 rest warning: repeat would exceed 25 accumulated work minutes " +
                "without a real 5-minute break. Explicit confirmation required."
        }
        val targetIndex = activePhases.indexOfFirst { it.id == target.id }
        val lastRegular = activePhases.indexOfLast {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }
        check(targetIndex >= 0 && targetIndex < lastRegular) {
            "The final Session has already started or cannot absorb a replay."
        }
        val now = sampledNow()
        val pausedMs = if (status == TimerStatus.PAUSED)
            (now - (suspendedFromMs ?: now)).coerceAtLeast(0L) else 0L
        val targetCursor = target.startSeconds.toLong() * 1_000L
        val correctedMs = correctionAtCursor(now, targetCursor)
        val revised = planFuture(
            session, activePhases, correctionSeconds(correctedMs),
            allowExtraRegular = nextHasOccurred,
            // Repeat Last can need both UNSTARTED final Sessions to absorb
            // the full replay even after Next has already inserted a future
            // cycle. Keep the topology fixed (noActiveTailRebuild), but do not
            // impose Restart's last-only freeze on the still-unstarted pair.
            // The locked prefix and physical deadline remain validated.
            boundary = budgetBoundary(now, targetCursor, locked = targetIndex,
                preserveExistingTail = false,
                noActiveTailRebuild = true),
            action = V4Planning.Action.REPEAT_LAST, now = now,
        )
        val relocated = recenterFutureSpecials(revised.phases, targetIndex)
        val checked = relocated.getOrNull(targetIndex)
        check(checked != null && checked.id == target.id &&
            checked.kind == target.kind &&
            checked.startSeconds == target.startSeconds &&
            checked.durationSeconds == target.durationSeconds) {
            "Repeat cannot preserve the complete previous Session/Break."
        }
        // Commit only after the complete new schedule, safety, and deadline pass.
        appendFragment(current, elapsedMs())
        if (status == TimerStatus.PAUSED) appendPause(pausedMs)
        activePhases = relocated
        issuedPhaseIds.addAll(activePhases.map { it.id })
        activeTotalMs = revised.totalSeconds.toLong() * 1_000L
        lostSeconds = revised.recoveredSeconds
        lostMillis = correctedMs
        repeatLockedPhaseId = target.id
        elapsedBeforeRunMs = targetCursor
        runningFromMs = now
        suspendedFromMs = null
        lastPhaseIndex = targetIndex
        fragmentStartMs = targetCursor
        status = TimerStatus.RUNNING
        return view()
    }

    /** Backwards-compatible work-Session API; never use this to restart a Break. */
    fun restartCurrentSessionKeepingEndTime(
        acknowledgeRestWarning: Boolean = false,
    ): TimerView {
        val phase = view().phase
        check(phase?.kind == PhaseKind.POSE) {
            "This method restarts work Sessions only."
        }
        return restartCurrentSegmentKeepingEndTime(acknowledgeRestWarning)
    }

    fun pause(): TimerView {
        if (status == TimerStatus.RUNNING) {
            val current = view().phase
            if (current != null) appendFragment(current, elapsedMs())
            elapsedBeforeRunMs = elapsedMs()
            runningFromMs = null
            suspendedFromMs = sampledNow()
            status = TimerStatus.PAUSED
        }
        return view()
    }

    /**
     * Stop keeps the current progress; Continue after Stop honors the original
     * deadline via final-pair compression, as does Resume after Pause.
     * No approved/saved rules are rewritten.
     */
    fun stop(): TimerView {
        if (status == TimerStatus.RUNNING) pause()
        if (status == TimerStatus.PAUSED) status = TimerStatus.STOPPED
        return view()
    }

    fun resume(): TimerView {
        if (status != TimerStatus.PAUSED && status != TimerStatus.STOPPED) return view()
        val now = sampledNow()
        val interruptionMs = (now - (suspendedFromMs ?: now)).coerceAtLeast(0L)
        val nextLostMillis = correctionAtCursor(now, elapsedBeforeRunMs)
        val nextLost = correctionSeconds(nextLostMillis)
        if (nextLost != lostSeconds) {
            val originalFinal = initialRunPhases.filter {
                it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
            }.takeLast(2)
            val firstFinal = activePhases.firstOrNull { it.id == originalFinal.firstOrNull()?.id }
            // A split terminal tail can contain later runtime-added Sessions.
            val lastFinal = activePhases.lastOrNull {
                it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
            }
            val insertedAlreadyStarted = activePhases.any { phase ->
                (phase.id.startsWith("runtime-added-") ||
                    phase.id.startsWith("runtime-tail-")) &&
                    elapsedBeforeRunMs >= phase.startSeconds.toLong() * 1_000L
            }
            val late = insertedAlreadyStarted || (firstFinal != null &&
                elapsedBeforeRunMs >= firstFinal.startSeconds.toLong() * 1_000L)
            val activeIndex = activePhases.indexOfFirst {
                elapsedBeforeRunMs < it.endSeconds.toLong() * 1_000L
            }
            val activeFinal = lastFinal != null &&
                activePhases.getOrNull(activeIndex)?.id == lastFinal.id
            if (late && !activeFinal) check(lastFinal != null && elapsedBeforeRunMs <
                lastFinal.startSeconds.toLong() * 1_000L) {
                "No legal Resume can preserve the fixed Summary and Class finish. " +
                    "Stay paused until the approved end, or use Exit to end early."
            }
            val revised = try {
                planFuture(
                    session, activePhases, nextLost, allowExtraRegular = nextHasOccurred,
                    boundary = budgetBoundary(now, elapsedBeforeRunMs,
                        locked = activeIndex, lastOnly = late || activeFinal,
                        preserveExistingTail = nextHasOccurred || activeFinal,
                        noActiveTailRebuild = true, resumeActiveFinal = activeFinal),
                    action = V4Planning.Action.RESUME, now = now,
                )
            } catch (error: IllegalArgumentException) {
                if (!activeFinal || error is RuntimeReviewRequired || planningMode != null) throw error
                throw IllegalArgumentException(
                    "Not enough time remains to resume the final Session with its minimum " +
                    "duration, fixed Summary and Class finish. Stay paused until the " +
                    "approved end, or use Exit to end early.", error)
            }
            // An interruption cannot silently rewrite a completed phase.
            check(activePhases.indices.all { index ->
                activePhases[index].endSeconds.toLong() * 1_000L > elapsedBeforeRunMs ||
                    activePhases[index] == revised.phases[index]
            }) { "A previously completed Session or Break cannot be changed." }
            activePhases = revised.phases
            issuedPhaseIds.addAll(activePhases.map { it.id })
            activeTotalMs = revised.totalSeconds.toLong() * 1_000L
            lostSeconds = revised.recoveredSeconds
        }
        lostMillis = nextLostMillis
        appendPause(interruptionMs)
        suspendedFromMs = null
        runningFromMs = now
        status = TimerStatus.RUNNING
        lastPhaseIndex = phaseIndex((elapsedBeforeRunMs / 1000L).toInt())
        return view()
    }

    fun view(): TimerView {
        val preciseElapsedMs = elapsedMs()
        val elapsed = (preciseElapsedMs / 1000L).toInt()
        val index = phaseIndex(elapsed)
        val phase = index?.let { activePhases[it] }
        val totalSeconds = (activeTotalMs / 1000L).toInt()
        return TimerView(
            status = status,
            elapsedSeconds = elapsed,
            totalSeconds = totalSeconds,
            phase = phase,
            nextPhase = index?.let { activePhases.getOrNull(it + 1) },
            phaseRemainingSeconds = phase?.let { it.endSeconds - elapsed } ?: 0,
            totalRemainingSeconds = totalSeconds - elapsed,
            recoveredSeconds = lostSeconds,
            phaseRemainingMillis = phase?.let {
                (it.endSeconds.toLong() * 1_000L - preciseElapsedMs).coerceAtLeast(0L)
            },
        )
    }

    /**
     * Crash recovery captures the entire effective schedule and time-correction
     * state, including Next/Restart/Repeat. The checkpoint is committed by the
     * Android adapter; this domain engine is independent of storage.
     */
    fun recoverySnapshot(): ClassTimerSnapshot {
        check(status == TimerStatus.RUNNING || status == TimerStatus.PAUSED ||
            status == TimerStatus.STOPPED) { "Only an active Class can be checkpointed." }
        return ClassTimerSnapshot(
            status = status,
            originalStartMs = originalStartMs ?: error("Missing original start."),
            elapsedBeforeRunMs = elapsedBeforeRunMs,
            runningFromMs = runningFromMs,
            suspendedFromMs = suspendedFromMs,
            lostSeconds = lostSeconds,
            lostMillis = lostMillis,
            initialEndCorrectionSeconds = initialEndCorrectionSeconds,
            physicalDeadlineMs = physicalDeadlineMs ?: error("Missing deadline."),
            activePhases = activePhases.toList(),
            activeTotalMs = activeTotalMs,
            lastPhaseIndex = lastPhaseIndex,
            classFinishCueIssued = classFinishCueIssued,
            nextHasOccurred = nextHasOccurred,
            repeatLockedPhaseId = repeatLockedPhaseId,
            observedFragments = observedFragments.toList(),
            fragmentStartMs = fragmentStartMs,
            pauseRemainderMs = pauseRemainderMs,
            planningMode = planningMode,
            issuedPhaseIds = issuedPhaseIds.toSet(),
            initialRunPhases = initialRunPhases.takeIf { planningMode != null },
        )
    }

    /** Persist known observed work through this exact checkpoint sample.
     * Only a checkpoint copy is updated: owner/action snapshots remain raw. */
    fun durableRecoverySnapshot(): ClassTimerSnapshot {
        val raw = recoverySnapshot()
        if (raw.planningMode == null || raw.status != TimerStatus.RUNNING) return raw
        val cursor = elapsedMs(nowMillis())
        val index = raw.lastPhaseIndex ?: return raw
        val current = raw.activePhases.getOrNull(index) ?: return raw
        if (cursor >= current.endSeconds * 1000L) return raw // tick seals transitions
        val seconds = ((cursor - raw.fragmentStartMs).coerceAtLeast(0L) / 1000L).toInt()
        return raw.copy(observedFragments = raw.observedFragments +
            (if (seconds > 0) listOf(RuntimeTimelineSegment(current.id,current.kind,seconds,true)) else emptyList()),
            fragmentStartMs = raw.fragmentStartMs + seconds * 1000L)
    }

    /**
     * Restore once into a fresh timer after explicit user approval.
     * clockShiftMs translates stored elapsedRealtime timestamps across process
     * restart or device reboot, while accounting for elapsed wall-clock time.
     * Missed phase cues are NOT replayed as a burst.
     */
    private fun installSnapshot(snapshot: ClassTimerSnapshot, clockShiftMs: Long) {
        check(status == TimerStatus.READY) { "Recovery requires an unused timer." }
        require(snapshot.status == TimerStatus.RUNNING ||
            snapshot.status == TimerStatus.PAUSED ||
            snapshot.status == TimerStatus.STOPPED) { "Checkpoint is not active." }
        require(snapshot.activePhases.isNotEmpty() &&
            snapshot.activeTotalMs > 0L &&
            snapshot.activePhases.first().startSeconds == 0 &&
            snapshot.activePhases.last().endSeconds.toLong() * 1_000L ==
                snapshot.activeTotalMs &&
            snapshot.activePhases.zipWithNext().all { (a, b) ->
                a.endSeconds == b.startSeconds && a.durationSeconds > 0
            } && snapshot.activePhases.last().durationSeconds > 0) {
            "Checkpoint contains an invalid timeline."
        }
        val shiftedStart = Math.addExact(snapshot.originalStartMs, clockShiftMs)
        val shiftedDeadline = Math.addExact(snapshot.physicalDeadlineMs, clockShiftMs)
        check(sampledNow() < shiftedDeadline) { "Original Class deadline has passed." }
        status = snapshot.status
        originalStartMs = shiftedStart
        elapsedBeforeRunMs = snapshot.elapsedBeforeRunMs
        runningFromMs = snapshot.runningFromMs?.let { Math.addExact(it, clockShiftMs) }
        suspendedFromMs = snapshot.suspendedFromMs?.let { Math.addExact(it, clockShiftMs) }
        lostSeconds = snapshot.lostSeconds
        lostMillis = snapshot.lostMillis
        initialEndCorrectionSeconds = snapshot.initialEndCorrectionSeconds
        physicalDeadlineMs = shiftedDeadline
        activePhases = snapshot.activePhases.toList()
        activeTotalMs = snapshot.activeTotalMs
        lastPhaseIndex = snapshot.lastPhaseIndex
        classFinishCueIssued = snapshot.classFinishCueIssued
        nextHasOccurred = snapshot.nextHasOccurred
        repeatLockedPhaseId = snapshot.repeatLockedPhaseId
        observedFragments.clear()
        observedFragments.addAll(snapshot.observedFragments)
        fragmentStartMs = snapshot.fragmentStartMs
        pauseRemainderMs = snapshot.pauseRemainderMs
        planningMode = snapshot.planningMode
        initialRunPhases = snapshot.initialRunPhases ?: session.phases
        require(initialRunPhases.isNotEmpty() &&
            initialRunPhases.first().startSeconds == 0 &&
            initialRunPhases.zipWithNext().all { (a,b) -> a.endSeconds == b.startSeconds } &&
            initialRunPhases.all { it.durationSeconds > 0 } &&
            initialRunPhases.map { it.id }.distinct().size == initialRunPhases.size) {
            "Checkpoint initial Run proposal is damaged."
        }
        issuedPhaseIds.clear()
        issuedPhaseIds.addAll(snapshot.issuedPhaseIds)
        issuedPhaseIds.addAll(initialRunPhases.map { it.id })
        issuedPhaseIds.addAll(activePhases.map { it.id })

    }

    fun restoreRecovery(snapshot: ClassTimerSnapshot, clockShiftMs: Long): TimerView {
        installSnapshot(snapshot,clockShiftMs)
        if (status == TimerStatus.PAUSED || status == TimerStatus.STOPPED) {
            // A recovered Class continues from current real time, not from its
            // frozen phase cursor; Resume compensates against the original end.
            if (planningMode != null) return view()
            return resume()
        }
        val currentIndex = phaseIndex(view().elapsedSeconds)
        val preceding = lastPhaseIndex
        if (planningMode != null) {
            // The persisted fragmentStart is the observed-through boundary.
            // Activity lost after it is unknown even within the same phase.
            val recoveredCursor = elapsedMs()
            val from = fragmentStartMs
            if (recoveredCursor > from) {
                for (p in activePhases) {
                    val a = maxOf(from,p.startSeconds * 1000L)
                    val b = minOf(recoveredCursor,p.endSeconds * 1000L)
                    val seconds = ((b-a).coerceAtLeast(0L)/1000L).toInt()
                    if (seconds > 0) observedFragments.add(RuntimeTimelineSegment(p.id,p.kind,seconds,false))
                }
                fragmentStartMs = recoveredCursor
            }
            if (preceding != currentIndex) repeatLockedPhaseId = null
            lastPhaseIndex = currentIndex
            return view()
        }
        if (preceding != null && currentIndex != null && currentIndex > preceding) {
            // Lost-process time advances the planned Class clock, but is NOT
            // evidence that the model actually performed a work Session.
            // Preserve prior observed work and mark missed fragments unobserved
            // so later 25/5 safety logic does not invent performed work.
            for (i in preceding until currentIndex) {
                val phase = activePhases[i]
                val from = if (i == preceding) fragmentStartMs
                    else phase.startSeconds.toLong() * 1_000L
                val to = phase.endSeconds.toLong() * 1_000L
                val seconds = ((to - from).coerceAtLeast(0L) / 1_000L).toInt()
                if (seconds > 0) observedFragments.add(
                    RuntimeTimelineSegment(phase.id, phase.kind, seconds,
                        observed = false))
            }
            fragmentStartMs = activePhases[currentIndex].startSeconds.toLong() * 1_000L
        }
        // Suppress every cue missed while Android had no live Activity/process.
        lastPhaseIndex = currentIndex
        return view()
    }

    /** Immutable snapshot of the ACTUAL runtime plan for the live chart. */
    fun activePhasesSnapshot(): List<SchedulePhase> = activePhases.toList()

    /**
     * Show the ACTUAL final two runtime regular Sessions. After Next has
     * divided a previously oversized terminal Session, the true final Session
     * may be runtime-added rather than one of the originally approved IDs.
     * A merged final pair still returns its one remaining regular Session.
     */
    fun finalEndingDurations(): List<Int> {
        val regular = activePhases.filter {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }
        val originalPair = initialRunPhases.filter {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }.takeLast(2)
        // An earlier ordinary ending merge removes the second approved ID;
        // do not mislabel an unrelated previous regular Session as part of
        // the final pair. A later Next split creates a NEW actual final pair.
        val merged = originalPair.size == 2 &&
            regular.none { it.id == originalPair.last().id } &&
            (if (planningMode == null) regular.none { it.id.startsWith("runtime-tail-pose-") }
            else regular.lastOrNull()?.id == originalPair.first().id)
        val selected = if (merged) regular.filter {
            it.id == originalPair.first().id
        } else regular.takeLast(2)
        return selected.map { it.durationSeconds }
    }

    /** Values shown in the timer after a pause/stop changes the selected ending. */
    fun finalTwoPoseDurations(): Pair<Int, Int>? {
        val lengths = finalEndingDurations()
        return if (lengths.size == 2) lengths[0] to lengths[1] else null
    }

    /**
     * Next means the next scheduled PHASE of this same approved session:
     * a pose, regular/special/opening-group break, or final summary.
     *
     * A click finishes the current phase and emits its normal cue (A pose,
     * B break). Skipping remaining phase time GAINs time, therefore the final
     * two regular poses are extended according to the chosen ending mode.
     * If previously paused, paused wall time is deducted first; the net can
     * be positive (shrink), zero or negative (extend).
     *
     * In the final work pair, adjust ONLY the last not-yet-started work Session,
     * preserving observed earlier work; Next on the final work Session or
     * terminal Summary may complete the Class only at its physical deadline.
     * If preserving that deadline is impossible, Next is rejected atomically:
     * no approved or observed phase changes and no cue is issued.
     * One cue per successful action.
     */
    private fun proposeNext(now: Long, nextIndex: Int, corrected: Int): Pair<CompensatedTimeline, List<SchedulePhase>> {
        val targetCursor = activePhases[nextIndex].startSeconds.toLong() * 1_000L
        val revision = planFuture(
            session, activePhases, corrected, allowExtraRegular = true,
            boundary = budgetBoundary(now, targetCursor,
                locked = nextIndex - 1, next = nextIndex),
            action = V4Planning.Action.NEXT, now = now,
        )
        return revision to recenterFutureSpecials(revision.phases, nextIndex)
    }

    /** Read-only preview. The actual action recomputes and enforces consent. */
    fun nextRequiresRestWarning(): Boolean = if (planningMode != null) false else runCatching {
        val current = view().phase ?: return@runCatching false
        val nextIndex = activePhases.indexOfFirst { it.id == current.id } + 1
        val target = activePhases.getOrNull(nextIndex) ?: return@runCatching false
        if (target.kind == PhaseKind.SUMMARY) return@runCatching false
        val now = sampledNow()
        val correction = correctionSeconds(correctionAtCursor(now,
            target.startSeconds.toLong() * 1_000L))
        val (_, proposed) = proposeNext(now, nextIndex, correction)
        PlanRestRisk.increased(activePhases, proposed)
    }.getOrDefault(false)

    fun nextPhase(acknowledgeRestWarning: Boolean = false): TimerTick {
        check(status == TimerStatus.RUNNING || status == TimerStatus.PAUSED) {
            "Start or resume the session before using Next."
        }
        val previous = view()
        val current = previous.phase
            ?: error("There is no active phase to skip.")
        val currentIndex = activePhases.indexOfFirst { it.id == current.id }
        check(currentIndex >= 0) { "Active phase no longer exists." }
        val nextIndex = currentIndex + 1
        val deadline = physicalDeadlineMs
        if (deadline != null) {
            check(sampledNow() < deadline || previous.totalRemainingSeconds <= 0) {
                "The approved Class finish has already been reached."
            }
        }
        // An optional Summary must never be skipped by Next on the final
        // regular Session. C is played ON ENTERING Summary, never twice.
        if (nextIndex >= activePhases.size) {
            check(deadline == null || sampledNow() >= deadline) {
                "Next cannot finish before the approved Class end. Use Exit to end early."
            }
            appendFragment(current, elapsedMs())
            status = TimerStatus.FINISHED
            runningFromMs = null
            suspendedFromMs = null
            elapsedBeforeRunMs = activeTotalMs
            lastPhaseIndex = null
            val cue = if (classFinishCueIssued) null else TimerCue.SESSION_FINISHED
            classFinishCueIssued = true
            return TimerTick(view(), cue)
        }

        val enteringSummary = current.kind == PhaseKind.POSE &&
            current.poseSource == PoseSource.REGULAR &&
            activePhases[nextIndex].kind == PhaseKind.SUMMARY
        check(!enteringSummary || (previous.phaseRemainingMillis ?: 0L) == 0L) {
            "The final Session cannot be skipped while keeping the approved " +
                "Class finish and fixed Summary. Use Exit to end early."
        }

        val now = sampledNow()
        val pausedMs = if (status == TimerStatus.PAUSED) {
            (now - (suspendedFromMs ?: now)).coerceAtLeast(0L)
        } else 0L
        val skippedMs = previous.phaseRemainingMillis ?:
            previous.phaseRemainingSeconds.toLong() * 1_000L
        val targetCursor = activePhases[nextIndex].startSeconds.toLong() * 1_000L
        val correctedMs = correctionAtCursor(now, targetCursor)
        val corrected = correctionSeconds(correctedMs)
        // A Next request is atomic: reject compensation beyond the remaining
        // capacity instead of silently moving the approved Class deadline.
        // Never modify a final Session the user has already entered.
        val proposal = if (!enteringSummary) runCatching {
            proposeNext(now, nextIndex, corrected)
        }.getOrElse { failure -> if (planningMode != null) throw failure else null } else null
        val revision = proposal?.first
        check(revision != null || enteringSummary) {
            "Next cannot preserve the approved Class finish with the remaining " +
                "future Sessions. No phase was skipped."
        }
        // One constraint solver has already allocated ALL unstarted work
        // and Break cycles. Next can only apply approved automatic relocation
        // of genuine unstarted Special Breaks after that atomic plan.
        // The Next target has ALREADY been entered; do not move or retype it.
        // Recompute only future automatic Specials by observed + future POSE work.
        val updatedFuture = proposal?.second ?: activePhases
        check(planningMode != null || !PlanRestRisk.increased(activePhases, updatedFuture) || acknowledgeRestWarning) {
            "25/5 rest warning: Next would create or increase a planned work/rest " +
                "exception. No phase was skipped. Confirm the new warning to continue."
        }
        val target = updatedFuture[nextIndex]
        check(updatedFuture.last().endSeconds.toLong() * 1_000L -
                target.startSeconds.toLong() * 1_000L >= 0L) {
            "The proposed Next has a negative remaining time budget."
        }
        check(target.startSeconds == activePhases[nextIndex].startSeconds) {
            "Rebalancing cannot move the next phase start."
        }
        appendFragment(current, elapsedMs())
        if (status == TimerStatus.PAUSED) appendPause(pausedMs)
        activePhases = updatedFuture
        issuedPhaseIds.addAll(activePhases.map { it.id })
        if (revision != null) {
            activeTotalMs = revision.totalSeconds.toLong() * 1000L
            lostSeconds = revision.recoveredSeconds
            lostMillis = correctedMs
        }
        elapsedBeforeRunMs = target.startSeconds.toLong() * 1000L
        runningFromMs = now
        suspendedFromMs = null
        status = TimerStatus.RUNNING
        lastPhaseIndex = nextIndex
        fragmentStartMs = target.startSeconds.toLong() * 1_000L
        nextHasOccurred = true
        // Next abandons a replay attempt, so Repeat Last is available for
        // the phase just left (unless the previous phase was Special).
        repeatLockedPhaseId = null
        val cue = when {
            enteringSummary -> {
                classFinishCueIssued = true
                TimerCue.SESSION_FINISHED
            }
            current.kind == PhaseKind.POSE -> TimerCue.POSE_FINISHED
            current.kind == PhaseKind.SHORT_BREAK || current.kind == PhaseKind.SPECIAL_BREAK ->
                TimerCue.BREAK_FINISHED
            else -> null
        }
        return TimerTick(view(), cue)
    }

    /** Finish a running Class when its original wall-time deadline is reached. */
    fun finishAtDeadline(): TimerTick {
        if (status != TimerStatus.RUNNING && status != TimerStatus.PAUSED) {
            return TimerTick(view())
        }
        view().phase?.let { appendFragment(it, elapsedMs()) }
        status = TimerStatus.FINISHED
        runningFromMs = null
        suspendedFromMs = null
        elapsedBeforeRunMs = activeTotalMs
        lastPhaseIndex = null
        val cue = if (classFinishCueIssued) null else TimerCue.SESSION_FINISHED
        classFinishCueIssued = true
        return TimerTick(view(), cue)
    }

    /** Diagnostics only: the existing <=5s / adjacent-phase cue rule is unchanged. */
    var lastSuppressedCueReason: String? = null
        private set

    /** One alert per observed phase transition; no stale multi-phase replay. */
    fun update(): TimerTick {
        lastSuppressedCueReason = null
        if (status != TimerStatus.RUNNING) return TimerTick(view())
        val current = view()
        val newIndex = phaseIndex(current.elapsedSeconds)
        val oldIndex = lastPhaseIndex
        if (current.totalRemainingSeconds == 0) {
            if (oldIndex != null && oldIndex in activePhases.indices) {
                appendFragment(activePhases[oldIndex], activePhases[oldIndex].endSeconds.toLong() * 1_000L)
            }
            status = TimerStatus.FINISHED
            runningFromMs = null
            elapsedBeforeRunMs = activeTotalMs
            lastPhaseIndex = null
            val cue = if (classFinishCueIssued) null else TimerCue.SESSION_FINISHED
            classFinishCueIssued = true
            return TimerTick(view(), cue)
        }
        val cue = if (oldIndex != null && newIndex == oldIndex + 1) {
            val justEnded = activePhases[oldIndex]
            if (current.elapsedSeconds - justEnded.endSeconds > 5) {
                lastSuppressedCueReason = "late_transition; phase=${justEnded.id}; lateSeconds=${current.elapsedSeconds - justEnded.endSeconds}"
                null
            } else when (justEnded.kind) {
                PhaseKind.POSE -> if (current.phase?.kind == PhaseKind.SUMMARY &&
                    justEnded.poseSource == PoseSource.REGULAR) {
                    classFinishCueIssued = true
                    TimerCue.SESSION_FINISHED
                } else TimerCue.POSE_FINISHED
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK -> TimerCue.BREAK_FINISHED
                PhaseKind.PREPARATION, PhaseKind.SUMMARY -> null
            }
        } else null
        if (oldIndex != null && newIndex != null && newIndex > oldIndex + 1) {
            lastSuppressedCueReason = "multiple_phase_gap; oldIndex=$oldIndex; newIndex=$newIndex"
        }
        if (oldIndex != null && oldIndex != newIndex) {
            // A naturally completed replay releases its one-shot lock.
            if (activePhases.getOrNull(oldIndex)?.id == repeatLockedPhaseId)
                repeatLockedPhaseId = null
            val endIndex = (newIndex ?: activePhases.size).coerceAtMost(activePhases.size)
            for (i in oldIndex until endIndex) {
                val completed = activePhases[i]
                appendFragment(completed, completed.endSeconds.toLong() * 1_000L)
            }
            fragmentStartMs = newIndex?.let {
                activePhases[it].startSeconds.toLong() * 1_000L
            } ?: activeTotalMs
        }
        lastPhaseIndex = newIndex
        return TimerTick(current, cue)
    }

    private fun elapsedMs(now: Long = sampledNow()): Long {
        val delta = runningFromMs?.let { (now - it).coerceAtLeast(0L) } ?: 0L
        // A virtual countdown must never declare FINISHED ahead of its hard
        // monotonic Class deadline. Subsecond plan quantization may otherwise
        // reach zero slightly before the physical clock does.
        val beforeDeadline = status == TimerStatus.RUNNING &&
            physicalDeadlineMs?.let { now < it } == true
        val ceiling = if (beforeDeadline && activeTotalMs > 0L)
            activeTotalMs - 1L else activeTotalMs
        return (elapsedBeforeRunMs + delta).coerceIn(0L, ceiling)
    }

    private fun phaseIndex(elapsed: Int): Int? =
        if (elapsed * 1000L >= activeTotalMs) null else
            activePhases.indexOfFirst { elapsed < it.endSeconds }.takeIf { it >= 0 }
}
