package com.ateliertime.domain

import com.ateliertime.domain.planner4a.*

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

    // DEV V4 owner entry points. Legacy runs have no V4 state and retain
    // every original route. The UI must choose one generation at launch;
    // all mutation/capture/install for that generation is owner-thread only.
    private var unifiedRun: NativeRunState4A? = null
    private var unifiedOwner: Thread? = null
    private var unifiedWriteInProgress = false

    private fun requireUnifiedOwner() {
        check(!unifiedWriteInProgress && (unifiedOwner == null || unifiedOwner === Thread.currentThread())) {
            "Unified Class owner thread required."
        }
    }

    private fun requireLegacyPlanning() {
        requireUnifiedOwner()
        check(unifiedRun == null) { "This Class requires its captured unified planning mode." }
    }

    internal sealed interface UnifiedCommit {
        data class Applied(val tick: TimerTick) : UnifiedCommit
        data class Review(val reason: String) : UnifiedCommit
    }

    /** A committed generation is recoverable as one timer/state value.
     * The callback must durably compare/write that one checkpoint before
     * returning; throwing leaves the in-memory timer and cues unchanged. */
    internal fun interface UnifiedCheckpointWriter {
        fun write(sampledMs: Long, snapshot: ClassTimerSnapshot, state: NativeRunState4A)
    }

    internal data class UnifiedCheckpoint(
        val sampledMs: Long, val snapshot: ClassTimerSnapshot, val state: NativeRunState4A,
    )

    internal fun unifiedCheckpoint(): UnifiedCheckpoint? {
        requireUnifiedOwner()
        val state = unifiedRun ?: return null
        val snapshot = recoverySnapshot()
        val now = nowMillis()
        check(NativeRunRecovery4A.valid(session,snapshot,now,state)) { "Unified checkpoint boundary pending." }
        return UnifiedCheckpoint(now, snapshot, state)
    }

    /** No FinalPairCompensation call: install precisely the approved start. */
    internal fun startUnified(
        confirmed: NativeLaunch4A.Confirmed, writer: UnifiedCheckpointWriter,
    ): UnifiedCommit {
        requireUnifiedOwner()
        if (status != TimerStatus.READY && status != TimerStatus.FINISHED)
            return UnifiedCommit.Review("OUTSIDE_START_STATE")
        if (unifiedRun?.selection?.generation == confirmed.offer.selection.generation)
            return UnifiedCommit.Review("GENERATION_REUSED")
        val now = nowMillis()
        val (snapshot, state) = NativeLaunch4A.prepare(session, confirmed, now)
            ?: return UnifiedCommit.Review("FRESH_START_APPROVAL_REQUIRED")
        persistUnified(writer,now,snapshot,state)
        installUnified(snapshot, state)
        return UnifiedCommit.Applied(TimerTick(view()))
    }

    /** Main owner captures; worker calculates using only the frozen frame. */
    internal fun captureUnified(request: RuntimeActionFrame4A.Request): RuntimeActionFrame4A.Read {
        requireUnifiedOwner()
        val state = unifiedRun ?: return RuntimeActionFrame4A.Read.Review("UNIFIED_RUN_NOT_ACTIVE")
        if(status !in listOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.STOPPED))
            return RuntimeActionFrame4A.Read.Review("OUTSIDE_ACTIVE_STATE")
        return RuntimeActionFrame4A.capture(session, state.selection, recoverySnapshot(), nowMillis(),
            state.revision,state.scope,state.ledger,request)
    }

    /** Compare and install on the existing owner. The worker never changes
     * live state. Sample once; only the exact existing clock-invariance
     * path can transfer a confirmed plan to that sample. */
    internal fun commitUnified(
        intent: RuntimeActionFrame4A.Intent, writer: UnifiedCheckpointWriter,
    ): UnifiedCommit {
        requireUnifiedOwner()
        val state = unifiedRun ?: return UnifiedCommit.Review("UNIFIED_RUN_NOT_ACTIVE")
        if(status !in listOf(TimerStatus.RUNNING, TimerStatus.PAUSED, TimerStatus.STOPPED))
            return UnifiedCommit.Review("OUTSIDE_ACTIVE_STATE")
        val live = recoverySnapshot()
        val now = nowMillis()
        val rebased = NativeClockRebase4A.rebase(session,state.selection,live,now,
            state.revision,state.scope,state.ledger,intent)
        if(rebased !is NativeClockRebase4A.Result.Ready)
            return UnifiedCommit.Review((rebased as NativeClockRebase4A.Result.Review).reason)
        val prepared = NativeRuntimeTransition4A.prepare(session,state.selection,live,now,
            state.revision,state.scope,state.ledger,rebased.intent)
        if(prepared !is NativeRuntimeTransition4A.Prepared.Ready)
            return UnifiedCommit.Review((prepared as NativeRuntimeTransition4A.Prepared.Review).reason)
        val u = prepared.update
        val next = state.copy(revision=u.revision,scope=u.scope,ledger=u.ledger)
        if(u.selection!=state.selection||!next.valid(session,u.snapshot))
            return UnifiedCommit.Review("INVALID_RUN_STATE")
        // Only this synchronous owner thread can mutate the current
        // generation; no timer updates can interleave the durable write.
        persistUnified(writer,now,u.snapshot,next)
        installUnified(u.snapshot,next)
        return UnifiedCommit.Applied(TimerTick(view(),u.cue))
    }

    /** Recovery of a versioned V4 checkpoint, never legacy auto-Resume.
     * Controller must explicitly authorize Continue and claim the stored
     * generation before supplying this writer. No missed cue is emitted. */
    internal fun restoreUnified(checkpoint:UnifiedCheckpoint,clockShiftMs:Long,
        writer:UnifiedCheckpointWriter):UnifiedCommit {
        requireUnifiedOwner()
        if(status!=TimerStatus.READY||unifiedRun!=null)return UnifiedCommit.Review("RECOVERY_REQUIRES_UNUSED_TIMER")
        val now=nowMillis()
        val restored=NativeRunRecovery4A.restore(session,checkpoint.snapshot,checkpoint.sampledMs,
            checkpoint.state,now,clockShiftMs)?:return UnifiedCommit.Review("RECOVERY_REVIEW")
        val next=checkpoint.state.copy(revision=Math.addExact(checkpoint.state.revision,1))
        persistUnified(writer,now,restored,next)
        installUnified(restored,next)
        return UnifiedCommit.Applied(TimerTick(view()))
    }

    private fun persistUnified(writer:UnifiedCheckpointWriter,now:Long,s:ClassTimerSnapshot,state:NativeRunState4A) {
        check(NativeRunRecovery4A.valid(session,s,now,state)) { "Invalid unified checkpoint." }
        unifiedWriteInProgress=true
        try { writer.write(now,s,state) }
        finally { unifiedWriteInProgress=false }
    }

    /** Apply already validated native state. No clock reflow, generated
     * phase identities, history append or cue delivery inside installation. */
    private fun installUnified(s:ClassTimerSnapshot,state:NativeRunState4A) {
        status=s.status
        originalStartMs=s.originalStartMs
        elapsedBeforeRunMs=s.elapsedBeforeRunMs
        runningFromMs=s.runningFromMs
        suspendedFromMs=s.suspendedFromMs
        lostSeconds=s.lostSeconds
        lostMillis=s.lostMillis
        initialEndCorrectionSeconds=s.initialEndCorrectionSeconds
        physicalDeadlineMs=s.physicalDeadlineMs
        activePhases=s.activePhases.toList()
        activeTotalMs=s.activeTotalMs
        lastPhaseIndex=s.lastPhaseIndex
        classFinishCueIssued=s.classFinishCueIssued
        nextHasOccurred=s.nextHasOccurred
        repeatLockedPhaseId=s.repeatLockedPhaseId
        observedFragments.clear()
        observedFragments.addAll(s.observedFragments)
        fragmentStartMs=s.fragmentStartMs
        pauseRemainderMs=s.pauseRemainderMs
        unifiedRun=state
        unifiedOwner=Thread.currentThread()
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
    ): List<SchedulePhase> = SpecialBreakRebalancer.rebalanceByWork(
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
            val pausedMs = (nowMillis() - (suspendedFromMs ?: nowMillis()))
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
    ): TimerView {
        requireLegacyPlanning()
        if (status == TimerStatus.STOPPED) {
            require(initialCorrectionSeconds == 0) { "Resume an existing Class before changing its end time." }
            return resume()
        }
        check(status == TimerStatus.READY || status == TimerStatus.FINISHED) {
            "Pause, continue or stop before starting again."
        }
        // Compute the entire adjusted plan before mutating timer state.
        // A rejected deadline leaves the Class READY, never half-started.
        val revised = if (initialCorrectionSeconds == 0)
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
        activeTotalMs = adjustedTotalMs
        runningFromMs = nowMillis()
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
        requireLegacyPlanning()
        status = TimerStatus.READY
        runningFromMs = null
        suspendedFromMs = null
        return start()
    }

    /**
     * Stops the current run and begins the SAME session from its first phase.
     * The original monotonic deadline remains fixed; all elapsed wall time
     * since its first start is recovered ONLY from the final two regular poses.
     * Reject impossible compression without altering the live timer.
     */
    fun restartKeepingEndTime(): TimerView {
        requireLegacyPlanning()
        val startAt = originalStartMs ?: return start()
        val now = nowMillis()
        val goneMs = (now - startAt).coerceAtLeast(0L)
        val secondsToRecover = ((goneMs + 999L) / 1000L)
        require(secondsToRecover <= Int.MAX_VALUE.toLong()) {
            "Too much time has elapsed to restart this session."
        }
        val correctionMs = correctionAtCursor(now, 0L)
        val combinedCorrection = correctionSeconds(correctionMs)
        val adjusted = FinalPairCompensation.reflow(session, session.phases,
            combinedCorrection,
            allowExtraRegular = nextHasOccurred,
            boundary = budgetBoundary(now, 0L, locked = -1),
        )
        // Seal the old attempt only AFTER successful feasibility validation.
        view().phase?.let { appendFragment(it, elapsedMs()) }
        if (status == TimerStatus.PAUSED || status == TimerStatus.STOPPED) {
            appendPause((now - (suspendedFromMs ?: now)).coerceAtLeast(0L))
        }
        activePhases = adjusted.phases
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
        requireLegacyPlanning()
        check(status == TimerStatus.RUNNING || status == TimerStatus.PAUSED) {
            "Start the class before restarting a Session or Break."
        }
        val current = view().phase ?: error("There is no active phase to restart.")
        check(current.kind != PhaseKind.SPECIAL_BREAK) {
            "A Special Break that has begun cannot be restarted."
        }
        check(!needsRestWarningBeforeFullAttempt(current) || acknowledgeRestWarning) {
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
        val regularIndices = session.phases.indices.filter {
            session.phases[it].kind == PhaseKind.POSE &&
                session.phases[it].poseSource == PoseSource.REGULAR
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
        val now = nowMillis()
        val elapsedWithinMs = (elapsedMs() -
            current.startSeconds.toLong() * 1_000L).coerceAtLeast(0L)
        val pausedMs = if (status == TimerStatus.PAUSED) {
            (now - (suspendedFromMs ?: now)).coerceAtLeast(0L)
        } else 0L
        val targetCursor = current.startSeconds.toLong() * 1_000L
        val correctionMs = correctionAtCursor(now, targetCursor)
        val correction = correctionSeconds(correctionMs)
        val revised = FinalPairCompensation.reflow(
            session, activePhases, correction, allowExtraRegular = nextHasOccurred,
            boundary = budgetBoundary(now, targetCursor, locked = index,
                preserveExistingTail = nextHasOccurred,
                noActiveTailRebuild = true),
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
        view().phase?.let { needsRestWarningBeforeFullAttempt(it) } ?: false

    fun repeatLastRequiresRestWarning(targetPhaseId: String? = null): Boolean =
        repeatLastTargets().firstOrNull {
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
        requireLegacyPlanning()
        val current = view().phase ?: error("No current Session or Break.")
        val target = repeatLastTargets().firstOrNull {
            targetPhaseId == null || it.id == targetPhaseId
        } ?: error("There is no eligible previous Session/Preparation/Break to repeat.")
        check(!needsRestWarningBeforeFullAttempt(target) || acknowledgeRestWarning) {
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
        val now = nowMillis()
        val pausedMs = if (status == TimerStatus.PAUSED)
            (now - (suspendedFromMs ?: now)).coerceAtLeast(0L) else 0L
        val targetCursor = target.startSeconds.toLong() * 1_000L
        val correctedMs = correctionAtCursor(now, targetCursor)
        val revised = FinalPairCompensation.reflow(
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
        requireUnifiedOwner()
        if (status == TimerStatus.RUNNING) {
            val current = view().phase
            if (current != null) appendFragment(current, elapsedMs())
            elapsedBeforeRunMs = elapsedMs()
            runningFromMs = null
            suspendedFromMs = nowMillis()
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
        requireUnifiedOwner()
        if (status == TimerStatus.RUNNING) pause()
        if (status == TimerStatus.PAUSED) status = TimerStatus.STOPPED
        return view()
    }

    fun resume(): TimerView {
        requireLegacyPlanning()
        if (status != TimerStatus.PAUSED && status != TimerStatus.STOPPED) return view()
        val now = nowMillis()
        val interruptionMs = (now - (suspendedFromMs ?: now)).coerceAtLeast(0L)
        val nextLostMillis = correctionAtCursor(now, elapsedBeforeRunMs)
        val nextLost = correctionSeconds(nextLostMillis)
        if (nextLost != lostSeconds) {
            val originalFinal = session.phases.filter {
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
                FinalPairCompensation.reflow(
                    session, activePhases, nextLost, allowExtraRegular = nextHasOccurred,
                    boundary = budgetBoundary(now, elapsedBeforeRunMs,
                        locked = activeIndex, lastOnly = late || activeFinal,
                        preserveExistingTail = nextHasOccurred || activeFinal,
                        noActiveTailRebuild = true, resumeActiveFinal = activeFinal),
                )
            } catch (error: IllegalArgumentException) {
                if (!activeFinal) throw error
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
        requireUnifiedOwner()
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
        )
    }

    /**
     * Restore once into a fresh timer after explicit user approval.
     * clockShiftMs translates stored elapsedRealtime timestamps across process
     * restart or device reboot, while accounting for elapsed wall-clock time.
     * Missed phase cues are NOT replayed as a burst.
     */
    fun restoreRecovery(snapshot: ClassTimerSnapshot, clockShiftMs: Long): TimerView {
        requireLegacyPlanning()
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
        check(nowMillis() < shiftedDeadline) { "Original Class deadline has passed." }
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

        if (status == TimerStatus.PAUSED || status == TimerStatus.STOPPED) {
            // A recovered Class continues from current real time, not from its
            // frozen phase cursor; Resume compensates against the original end.
            return resume()
        }
        val currentIndex = phaseIndex(view().elapsedSeconds)
        val preceding = lastPhaseIndex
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
        val originalPair = session.phases.filter {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }.takeLast(2)
        // An earlier ordinary ending merge removes the second approved ID;
        // do not mislabel an unrelated previous regular Session as part of
        // the final pair. A later Next split creates a NEW actual final pair.
        val merged = originalPair.size == 2 &&
            regular.none { it.id == originalPair.last().id } &&
            regular.none { it.id.startsWith("runtime-tail-pose-") }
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
        val revision = FinalPairCompensation.reflow(
            session, activePhases, corrected, allowExtraRegular = true,
            boundary = budgetBoundary(now, targetCursor,
                locked = nextIndex - 1, next = nextIndex),
        )
        return revision to recenterFutureSpecials(revision.phases, nextIndex)
    }

    /** Read-only preview. The actual action recomputes and enforces consent. */
    fun nextRequiresRestWarning(): Boolean {
        requireLegacyPlanning()
        return runCatching {
            val current = view().phase ?: return@runCatching false
            val nextIndex = activePhases.indexOfFirst { it.id == current.id } + 1
            val target = activePhases.getOrNull(nextIndex) ?: return@runCatching false
            if (target.kind == PhaseKind.SUMMARY) return@runCatching false
            val now = nowMillis()
            val correction = correctionSeconds(correctionAtCursor(now,
                target.startSeconds.toLong() * 1_000L))
            val (_, proposed) = proposeNext(now, nextIndex, correction)
            PlanRestRisk.increased(activePhases, proposed)
        }.getOrDefault(false)
    }

    fun nextPhase(acknowledgeRestWarning: Boolean = false): TimerTick {
        requireLegacyPlanning()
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
            check(nowMillis() < deadline || previous.totalRemainingSeconds <= 0) {
                "The approved Class finish has already been reached."
            }
        }
        // An optional Summary must never be skipped by Next on the final
        // regular Session. C is played ON ENTERING Summary, never twice.
        if (nextIndex >= activePhases.size) {
            check(deadline == null || nowMillis() >= deadline) {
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

        val now = nowMillis()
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
        }.getOrNull() else null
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
        check(!PlanRestRisk.increased(activePhases, updatedFuture) || acknowledgeRestWarning) {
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
        requireUnifiedOwner()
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
        requireUnifiedOwner()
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

    private fun elapsedMs(): Long {
        val delta = runningFromMs?.let { (nowMillis() - it).coerceAtLeast(0L) } ?: 0L
        // A virtual countdown must never declare FINISHED ahead of its hard
        // monotonic Class deadline. Subsecond plan quantization may otherwise
        // reach zero slightly before the physical clock does.
        val beforeDeadline = status == TimerStatus.RUNNING &&
            physicalDeadlineMs?.let { nowMillis() < it } == true
        val ceiling = if (beforeDeadline && activeTotalMs > 0L)
            activeTotalMs - 1L else activeTotalMs
        return (elapsedBeforeRunMs + delta).coerceIn(0L, ceiling)
    }

    private fun phaseIndex(elapsed: Int): Int? =
        if (elapsed * 1000L >= activeTotalMs) null else
            activePhases.indexOfFirst { elapsed < it.endSeconds }.takeIf { it >= 0 }
}
