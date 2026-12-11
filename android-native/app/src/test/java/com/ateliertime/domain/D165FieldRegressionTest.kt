package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Anonymized timing/rule fixtures from six D164 reports; no raw reports. */
class D165FieldRegressionTest {
    private val engine = ScheduleEngine()
    private fun approved(drawing: Boolean = false, choice: FinalPoseChoice = FinalPoseChoice.even()): ApprovedSession {
        val rules = SessionRules("field", "Field fixture", 10800, 900,
            openingGroups = if (drawing) listOf(
                OpeningPoseGroup("opening_1", 4, 60, 0),
                OpeningPoseGroup("opening_2", 4, 240, 300)) else emptyList(),
            poseSeconds = 1500, shortBreakSeconds = 300,
            specialBreakSeconds = 900, specialBreakCount = 1,
            cycleStart = if (drawing) CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,
            preparationSeconds = if (drawing) 5 else 0)
        return engine.approve(engine.generate(rules, choice))
    }

    private fun checkLayout(timer: MonotonicSessionTimer, session: ApprovedSession,
        deadline: Long, now: Long) {
        val plan = timer.activePhasesSnapshot()
        assertEquals(0, plan.first().startSeconds)
        assertTrue(plan.zipWithNext().all { (a, b) -> a.endSeconds == b.startSeconds })
        assertTrue(plan.all { it.durationSeconds > 0 &&
            (it.kind != PhaseKind.POSE || it.durationSeconds >= 60) })
        assertEquals(plan.size, plan.map { it.id }.distinct().size)
        assertEquals(session.rules.summarySeconds, plan.filter { it.kind == PhaseKind.SUMMARY }
            .sumOf { it.durationSeconds })
        assertEquals(session.rules.specialBreakCount, plan.count { it.kind == PhaseKind.SPECIAL_BREAK })
        assertTrue(abs(timer.view().totalRemainingSeconds * 1000L - (deadline - now)) < 2000L)
        assertEquals(session.rules.totalSeconds, session.phases.last().endSeconds)
    }

    @Test fun sculptingNextWithPositiveCumulativeCorrectionRestoresEvenPair() {
        val s = approved()
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start(692, 10108419L)
        assertEquals(listOf(1408), timer.finalEndingDurations())
        now = 941505L
        assertFalse(timer.nextRequiresRestWarning())
        timer.nextPhase()
        assertEquals(listOf(833, 833), timer.finalEndingDurations())
        assertEquals(134, timer.view().recoveredSeconds)
        checkLayout(timer, s, 10108419L, now)
    }

    @Test fun restoredSplitPreservesRemainderAndCustom() {
        for ((choice, expected) in listOf(
            FinalPoseChoice.remainder() to listOf(1500, 166),
            FinalPoseChoice.custom(1200) to listOf(1111, 555))) {
            val s = approved(choice = choice)
            var now = 0L
            val timer = MonotonicSessionTimer(s) { now }
            timer.start(692, 10108419L)
            now = 941505L
            timer.nextPhase()
            assertEquals(expected, timer.finalEndingDurations())
            checkLayout(timer, s, 10108419L, now)
        }
    }

    @Test fun terminalThresholdEqualityAndBelowKeepOldStructure() {
        val s = approved()
        val merged = FinalPairCompensation.reflowInitialFinish(s, 692)
        fun plan(length: Int) = FinalPairCompensation.reflow(s, merged.phases,
            10800 - (7800 + length + 900), allowExtraRegular = true,
            boundary = ReflowBoundary(protectedThroughIndex = 0, nextIndex = 1))
        val below = plan(1859)
        assertFalse(below.phases.any { it.id.startsWith("runtime-tail-break-") })
        assertTrue(PlanRestRisk.increased(merged.phases, below.phases))
        val equal = plan(1860)
        assertEquals(listOf(780, 780), equal.phases.filter {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }.takeLast(2).map { it.durationSeconds })
        assertFalse(PlanRestRisk.increased(merged.phases, equal.phases))
    }

    @Test fun pairInsertionStillUsesStrictThreshold() {
        val s = approved()
        val equal = FinalPairCompensation.reflowInitialFinish(s, -1500)
        assertFalse(equal.phases.any { it.id.startsWith("runtime-added-") })
        val above = FinalPairCompensation.reflowInitialFinish(s, -1501)
        assertTrue(above.phases.any { it.id.startsWith("runtime-added-") })
    }

    @Test fun newOverlongNextRequiresExplicitConsentAndIsAtomic() {
        val s = approved()
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start(692, 10108419L)
        now = 1200000L // 300s Next credit -> 1708s unsplit, below 31m threshold.
        val before = timer.activePhasesSnapshot()
        val view = timer.view()
        assertTrue(timer.nextRequiresRestWarning())
        assertTrue(runCatching { timer.nextPhase() }.isFailure)
        assertEquals(before, timer.activePhasesSnapshot())
        assertEquals(view, timer.view())
        timer.nextPhase(acknowledgeRestWarning = true)
        assertEquals(listOf(1708), timer.finalEndingDurations())
        checkLayout(timer, s, 10108419L, now)
    }

    @Test fun observedFinalSessionResumesWithoutRewritingHistory() {
        val s = approved(drawing = true)
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start(411)
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        now = (final.startSeconds + 40L) * 1000L
        timer.update()
        val before = timer.pause()
        val prefix = timer.activePhasesSnapshot().takeWhile { it.id != final.id }
        val history = timer.recoverySnapshot().observedFragments
        now += 108000L
        val after = timer.resume()
        assertEquals(TimerStatus.RUNNING, after.status)
        assertEquals(before.phaseRemainingSeconds - 108, after.phaseRemainingSeconds)
        assertEquals(before.elapsedSeconds, after.elapsedSeconds)
        assertEquals(prefix, timer.activePhasesSnapshot().take(prefix.size))
        assertEquals(history, timer.recoverySnapshot().observedFragments.take(history.size))
        assertEquals(final.startSeconds, after.phase?.startSeconds)
        checkLayout(timer, s, 10389000L, now)
    }

    @Test fun exhaustedFinalSessionRejectsWithoutMutationAndFinishesAtDeadline() {
        val s = approved()
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start()
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        now = (final.startSeconds + 40L) * 1000L
        timer.update(); timer.pause()
        val before = timer.recoverySnapshot()
        now += final.durationSeconds * 1000L
        assertTrue(runCatching { timer.resume() }.isFailure)
        assertEquals(before, timer.recoverySnapshot())
        now = 10800000L
        assertEquals(TimerStatus.FINISHED, timer.finishAtDeadline().view.status)
        assertNull(timer.finishAtDeadline().cue)
    }

    @Test fun repeatedFractionalFinalPausesRespectDeadline() {
        val s = approved()
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start()
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        now = (final.startSeconds + 10L) * 1000L
        timer.update()
        val random = Random(165)
        repeat(100) {
            timer.pause()
            now += random.nextLong(1, 1000)
            timer.resume()
            checkLayout(timer, s, 10800000L, now)
        }
    }

    @Test fun naturalSculptingReportDoesNotChangeApprovedSchedule() {
        val s = approved()
        var now = 0L
        val timer = MonotonicSessionTimer(s) { now }
        timer.start()
        for (offset in listOf(1500158L,1800199L,3300060L,3600096L,5100059L,
            6000080L,7500136L,7800006L,8700161L,9000138L,9900103L)) {
            now = offset
            timer.update()
            checkLayout(timer, s, 10800000L, now)
            assertEquals(s.phases, timer.activePhasesSnapshot())
        }
    }

    @Test fun drawingPauseNextAndRecoveredPausedReport() {
        val s = approved(drawing = true)
        var now = 0L
        var timer = MonotonicSessionTimer(s) { now }
        timer.start(367, 10433084L)
        now = 2495; timer.pause()
        now = 66722; timer.resume()
        now = 70743; timer.pause()
        now = 75031; timer.nextPhase()
        now = 140190; timer.update()
        now = 261891; timer.pause()
        val snapshot = timer.recoverySnapshot()
        now = 309962
        timer = MonotonicSessionTimer(s) { now }
        timer.restoreRecovery(snapshot, 0)
        checkLayout(timer, s, 10433084L, now)
        for ((pause, resume) in listOf(341571L to 347421L,588908L to 591637L,
            820708L to 831959L,1082171L to 1099350L)) {
            now = pause; timer.update(); timer.pause()
            now = resume; timer.resume()
            checkLayout(timer, s, 10433084L, now)
        }
    }

    @Test fun drawingRestartAndRecoveredRunningReportThenFinalPause() {
        val s = approved(drawing = true)
        var now = 0L
        var timer = MonotonicSessionTimer(s) { now }
        timer.start(258, 10542755L)
        now = 3696; timer.pause()
        now = 9752; timer.resume()
        now = 119270; timer.update(); timer.pause()
        now = 122832; timer.restartCurrentSegmentKeepingEndTime()
        now = 322204; timer.update(); timer.pause()
        now = 333031; timer.resume()
        now = 574057; timer.update(); timer.pause()
        now = 588132; timer.resume()
        now = 1612885; timer.update()
        val snapshot = timer.recoverySnapshot()
        now = 2309462
        timer = MonotonicSessionTimer(s) { now }
        timer.restoreRecovery(snapshot, 0)
        now = 3645554; timer.update(); timer.pause()
        now = 4021856; timer.resume()
        now = 4599004; timer.update(); timer.pause()
        now = 4606709; timer.resume()
        now = 4982659; timer.nextPhase()
        val final = timer.activePhasesSnapshot().last { it.kind == PhaseKind.POSE }
        // Independent of subsecond report-write latency.
        now += (final.startSeconds - timer.view().elapsedSeconds + 40L) * 1000L
        timer.update(); timer.pause()
        now += 108000L
        timer.resume()
        checkLayout(timer, s, 10542755L, now)
    }

    @Test fun plannedRestRiskKeepsExistingApprovalButDetectsNewCumulativeRisk() {
        fun pose(id: String, start: Int, length: Int) =
            SchedulePhase(id, PhaseKind.POSE, start, start + length, poseSource = PoseSource.REGULAR)
        val original = listOf(pose("one", 0, 1200),
            SchedulePhase("rest", PhaseKind.SHORT_BREAK, 1200, 1380),
            pose("two", 1380, 420))
        assertFalse(PlanRestRisk.increased(original, original))
        val changed = original.dropLast(1) + pose("two", 1380, 480)
        assertTrue(PlanRestRisk.increased(original, changed))
        assertFalse(PlanRestRisk.increased(changed, original))
    }

    @Test fun thousandsOfMergedTailBudgetsKeepPrefixSummarySpecialAndEnd() {
        val random = Random(16560)
        val s = approved()
        val merged = FinalPairCompensation.reflowInitialFinish(s, 692)
        val prefix = merged.phases.takeWhile { it.id != "phase_9" }
        assertEquals(7800, prefix.last().endSeconds)
        repeat(2500) {
            val length = random.nextInt(60, 7201)
            val total = 7800 + length + 900
            val proposed = FinalPairCompensation.reflow(s, merged.phases,
                10800 - total, true, ReflowBoundary(protectedThroughIndex = 0, nextIndex = 1))
            assertEquals(prefix, proposed.phases.take(prefix.size))
            assertEquals(total, proposed.totalSeconds)
            assertEquals(total, proposed.phases.last().endSeconds)
            assertEquals(900, proposed.phases.last().durationSeconds)
            assertEquals(1, proposed.phases.count { it.kind == PhaseKind.SPECIAL_BREAK })
            assertEquals(proposed.phases.size, proposed.phases.map { it.id }.distinct().size)
            assertTrue(proposed.phases.zipWithNext().all { (a,b) -> a.endSeconds == b.startSeconds })
            assertTrue(proposed.phases.all { it.durationSeconds > 0 &&
                (it.kind != PhaseKind.POSE || it.durationSeconds >= 60) })
        }
    }
}
