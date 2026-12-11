package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Minimal, anonymized fixtures from the D164 reports; no original private logs. */
class D165FieldRegressionTest {
    private val engine = ScheduleEngine()
    private fun sculpt(choice: FinalPoseChoice = FinalPoseChoice.even()): ApprovedSession {
        val rules = SessionRules("d165-fixture", "Regression", 10800, 900,
            poseSeconds = 1500, shortBreakSeconds = 300, specialBreakSeconds = 900,
            specialBreakCount = 1)
        return engine.approve(engine.generate(rules, choice), acknowledgeWarnings = false)
    }

    private fun independentAudit(session: ApprovedSession, phases: List<SchedulePhase>) {
        assertEquals(0, phases.first().startSeconds)
        assertEquals(phases.size, phases.map { it.id }.distinct().size)
        assertTrue(phases.zipWithNext().all { (a, b) -> a.endSeconds == b.startSeconds })
        var work = 0
        for (phase in phases) {
            assertTrue(phase.durationSeconds > 0)
            when (phase.kind) {
                PhaseKind.POSE -> {
                    assertTrue(phase.durationSeconds >= 60)
                    work += phase.durationSeconds
                    assertTrue("Unapproved accumulated work: $work seconds at ${phase.id}", work <= 1500)
                }
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK ->
                    if (phase.durationSeconds >= 300) work = 0
                else -> Unit
            }
        }
        assertEquals(session.rules.summarySeconds,
            phases.filter { it.kind == PhaseKind.SUMMARY }.sumOf { it.durationSeconds })
        assertEquals(session.phases.count { it.kind == PhaseKind.SPECIAL_BREAK },
            phases.count { it.kind == PhaseKind.SPECIAL_BREAK })
    }

    @Test fun observedD164MergedTailNextResplitsEvenToThirteenFiftyThree() {
        val session = sculpt()
        val saved = session.phases.toList()
        var now = 0L
        val timer = MonotonicSessionTimer(session) { now }
        timer.start(692, 10_108_419L)
        assertEquals(listOf(1408), timer.finalEndingDurations())
        now = 941_503L
        val result = timer.nextPhase().view
        assertEquals(134, result.recoveredSeconds)
        assertEquals(10666, result.totalSeconds)
        assertEquals(listOf(833, 833), timer.finalEndingDurations())
        val phases = timer.activePhasesSnapshot()
        assertEquals(300, phases[phases.lastIndex - 2].durationSeconds)
        assertEquals(saved.take(2), phases.take(2))
        independentAudit(session, phases)
        assertEquals(saved, session.phases)
        assertTrue(kotlin.math.abs(result.totalRemainingSeconds * 1000L -
            (10_108_419L - now)) < 2000)
    }

    @Test fun mergedTailUsesSavedCustomRatioWithinSafetyCap() {
        val session = sculpt(FinalPoseChoice.custom(1200))
        var now = 0L
        val timer = MonotonicSessionTimer(session) { now }
        timer.start(692)
        now = 941_503L
        timer.nextPhase()
        val pair = timer.finalEndingDurations()
        assertEquals(2, pair.size)
        assertEquals(1666, pair.sum())
        val original = session.phases.filter { it.kind == PhaseKind.POSE }.takeLast(2)
        val expected = kotlin.math.round(1666.0 * original[0].durationSeconds /
            original.sumOf { it.durationSeconds }).toInt()
        assertTrue(kotlin.math.abs(expected - pair.first()) <= 1)
        independentAudit(session, timer.activePhasesSnapshot())
    }

    @Test fun finalSessionResumeShortensOnlyUnperformedRemainder() {
        val session = sculpt()
        var now = 0L
        val timer = MonotonicSessionTimer(session) { now }
        timer.start()
        // Same observed tail durations and pause duration as the field case.
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        now = (final.startSeconds + 40L) * 1000L
        timer.update()
        val frozen = timer.pause()
        val before = timer.activePhasesSnapshot()
        now += 108_000L
        val resumed = timer.resume()
        assertEquals(TimerStatus.RUNNING, resumed.status)
        assertEquals(frozen.elapsedSeconds, resumed.elapsedSeconds)
        assertEquals(frozen.phaseRemainingSeconds - 108, resumed.phaseRemainingSeconds)
        assertEquals(final.id, resumed.phase?.id)
        assertEquals(final.startSeconds, resumed.phase?.startSeconds)
        assertEquals(before.dropLast(2), timer.activePhasesSnapshot().dropLast(2))
        assertEquals(900, timer.activePhasesSnapshot().last().durationSeconds)
        assertEquals(10800L, now / 1000L + resumed.totalRemainingSeconds)
    }

    @Test fun impossibleResumeIsAtomicThenExplicitNewFinishWorks() {
        val session = sculpt()
        var now = 0L
        val timer = MonotonicSessionTimer(session) { now }
        timer.start()
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        now = (final.endSeconds - 20L) * 1000L
        timer.update()
        timer.pause()
        val before = timer.view()
        val phases = timer.activePhasesSnapshot()
        now += 21_000L
        assertTrue(runCatching { timer.resume() }.isFailure)
        assertEquals(before, timer.view())
        assertEquals(phases, timer.activePhasesSnapshot())
        val resumed = timer.resumeWithNewFinish()
        assertEquals(TimerStatus.RUNNING, resumed.status)
        assertEquals(before.phaseRemainingSeconds, resumed.phaseRemainingSeconds)
        assertEquals(phases, timer.activePhasesSnapshot())
        now += resumed.totalRemainingSeconds * 1000L - 1L
        assertEquals(TimerStatus.RUNNING, timer.update().view.status)
        now += 1L
        assertEquals(TimerStatus.FINISHED, timer.update().view.status)
    }

    @Test fun independentAuditRejectsAccumulatedWorkNotOnlySingleLongPose() {
        val before = listOf(
            SchedulePhase("a", PhaseKind.POSE, 0, 1200),
            SchedulePhase("b", PhaseKind.SHORT_BREAK, 1200, 1500),
            SchedulePhase("c", PhaseKind.POSE, 1500, 2100))
        val after = listOf(before[0], before[1].shifted(1200, 1440),
            before[2].shifted(1440, 2040))
        assertTrue(RuntimeRestSafety.violations(before).isEmpty())
        assertEquals(300L, RuntimeRestSafety.violations(after)["c"])
        assertTrue(runCatching { RuntimeRestSafety.requireNoNewViolation(before, after) }.isFailure)
        RuntimeRestSafety.requireNoNewViolation(after, after)
    }

    @Test fun initialEndAndMixedNextPauseResumeStressPreserveBoundaries() {
        val random = Random(1652026)
        var accepted = 0
        var attempts = 0
        for (choice in listOf(FinalPoseChoice.even(), FinalPoseChoice.remainder(),
            FinalPoseChoice.custom(1200))) {
            val session = sculpt(choice)
            repeat(80) {
                var now = 0L
                val timer = MonotonicSessionTimer(session) { now }
                val correction = random.nextInt(-3600, 690)
                if (runCatching { timer.start(correction) }.isFailure) return@repeat
                independentAudit(session, timer.activePhasesSnapshot())
                repeat(16) {
                    if (timer.view().status == TimerStatus.FINISHED) return@repeat
                    now += random.nextLong(100, 2000)
                    timer.update()
                    val before = timer.activePhasesSnapshot()
                    val result = when (random.nextInt(3)) {
                        0 -> runCatching { timer.nextPhase().view }
                        1 -> runCatching { timer.restartCurrentSegmentKeepingEndTime(true) }
                        else -> {
                            timer.pause()
                            now += random.nextLong(100, 4000)
                            runCatching { timer.resume() }
                        }
                    }
                    attempts++
                    if (result.isSuccess) {
                        accepted++
                        val view = result.getOrThrow()
                        independentAudit(session, timer.activePhasesSnapshot())
                        if (view.status == TimerStatus.RUNNING) assertTrue(
                            kotlin.math.abs(view.totalRemainingSeconds * 1000L -
                                ((10800L - correction) * 1000L - now)) < 2000)
                    } else assertEquals(before, timer.activePhasesSnapshot())
                }
            }
        }
        assertTrue("Too few executed operations: $attempts", attempts >= 2000)
        assertTrue("No useful accepted operations", accepted >= 500)
    }

    @Test fun skippingRealBreakNeedsFreshApprovalWhenObservedWorkWouldExceedLimit() {
        val session = sculpt()
        var now = 0L
        val timer = MonotonicSessionTimer(session) { now }
        timer.start()
        now = 1500_000L
        assertEquals(TimerCue.POSE_FINISHED, timer.update().cue)
        val before = timer.activePhasesSnapshot()
        val frozen = timer.view()
        now += 1_000L
        assertTrue(runCatching { timer.nextPhase() }.exceptionOrNull() is RuntimeRestViolation)
        assertEquals(before, timer.activePhasesSnapshot())
        assertEquals(frozen.phase?.id, timer.view().phase?.id)
        assertEquals(PhaseKind.POSE, timer.nextPhase(acknowledgeRestWarning = true).view.phase?.kind)
    }

    @Test fun cuesAreOnceOnlyAndDelayedCueSuppressionIsObservable() {
        var now = 0L
        val timer = MonotonicSessionTimer(sculpt()) { now }
        timer.start()
        now = 1500_000L
        assertEquals(TimerCue.POSE_FINISHED, timer.update().cue)
        assertNull(timer.update().cue)
        now = 1806_000L
        val late = timer.update()
        assertNull(late.cue)
        assertTrue(late.cueSuppressionReason.orEmpty().contains("late"))
        assertNull(timer.update().cue)
        assertNull(timer.update().cueSuppressionReason)
    }
}
