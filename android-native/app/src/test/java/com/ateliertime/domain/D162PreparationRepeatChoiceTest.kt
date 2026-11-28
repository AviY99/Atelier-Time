package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test

/** D162: repeat selection after a five-second preparation between group Sessions. */
class D162PreparationRepeatChoiceTest {
    private val engine = ScheduleEngine()
    private fun approved(prep: Int = 5): ApprovedSession {
        val rules = SessionRules(
            id = "d162", name = "Preparation repeat",
            totalSeconds = 180 * 60, summarySeconds = 15 * 60,
            openingGroups = listOf(
                OpeningPoseGroup("group-one", 4, 60, breakAfterSeconds = 0),
                OpeningPoseGroup("group-two", 2, 240, breakAfterSeconds = 300),
            ),
            poseSeconds = 25 * 60,
            specialBreakCount = 1,
            cycleStart = CycleStart.BREAK_FIRST,
            preparationSeconds = prep,
        )
        val candidate = engine.generate(rules, FinalPoseChoice.remainder())
        assertFalse(candidate.issues.toString(), candidate.hasBlockingIssues)
        return engine.approve(candidate, acknowledgeWarnings = true)
    }

    @Test fun groupSessionAfterPreparationOffersTwoTargets() {
        var now = 10_000L
        val timer = MonotonicSessionTimer(approved()) { now }
        timer.start()
        now += 66_000L
        timer.update()
        val view = timer.view()
        assertEquals(PhaseKind.POSE, view.phase?.kind)
        assertEquals(2, view.phase?.poseNumber)
        val choices = timer.repeatLastTargets()
        assertEquals(listOf(PhaseKind.PREPARATION, PhaseKind.POSE),
            choices.map { it.kind })
        assertEquals(5, choices[0].durationSeconds)
        assertEquals(60, choices[1].durationSeconds)
        assertEquals(choices[0].openingGroupId, choices[1].openingGroupId)
    }

    @Test fun choosingPreparationReplaysFiveSecondsWithoutMovingClassEnd() {
        var now = 20_000L
        val session = approved()
        val timer = MonotonicSessionTimer(session) { now }
        timer.start()
        val deadline = timer.recoverySnapshot().physicalDeadlineMs
        now += 66_000L
        timer.update()
        val preparation = timer.repeatLastTargets().first()
        val view = timer.repeatLastFullKeepingEndTime(
            targetPhaseId = preparation.id)
        assertEquals(PhaseKind.PREPARATION, view.phase?.kind)
        assertEquals(5, view.phase?.durationSeconds)
        assertEquals(deadline, timer.recoverySnapshot().physicalDeadlineMs)
        assertEquals(180 * 60 - view.recoveredSeconds,
            timer.activePhasesSnapshot().last().endSeconds)
    }

    @Test fun choosingPreviousSessionReplaysItsFullDurationAndPreparation() {
        var now = 30_000L
        val session = approved()
        val timer = MonotonicSessionTimer(session) { now }
        timer.start()
        val deadline = timer.recoverySnapshot().physicalDeadlineMs
        now += 66_000L
        timer.update()
        val previousSession = timer.repeatLastTargets().last()
        assertEquals(PhaseKind.POSE, previousSession.kind)
        val view = timer.repeatLastFullKeepingEndTime(
            targetPhaseId = previousSession.id)
        assertEquals(previousSession.id, view.phase?.id)
        assertEquals(60, view.phase?.durationSeconds)
        val phases = timer.activePhasesSnapshot()
        val index = phases.indexOfFirst { it.id == previousSession.id }
        assertEquals(PhaseKind.PREPARATION, phases[index + 1].kind)
        assertEquals(5, phases[index + 1].durationSeconds)
        assertEquals(deadline, timer.recoverySnapshot().physicalDeadlineMs)
    }

    @Test fun repeatRejectsAnUnlistedTargetWithoutChangingRunningState() {
        var now = 40_000L
        val timer = MonotonicSessionTimer(approved()) { now }
        timer.start()
        now += 66_000L
        timer.update()
        val before = timer.view()
        val phases = timer.activePhasesSnapshot()
        try {
            timer.repeatLastFullKeepingEndTime(targetPhaseId = "invented")
            fail("Target outside the two eligible choices must be rejected")
        } catch (_: IllegalStateException) { }
        assertEquals(before, timer.view())
        assertEquals(phases, timer.activePhasesSnapshot())
    }

    @Test fun oldClassesWithoutPreparationsRetainSinglePreviousSession() {
        var now = 50_000L
        val timer = MonotonicSessionTimer(approved(prep = 0)) { now }
        timer.start()
        now += 61_000L
        timer.update()
        val targets = timer.repeatLastTargets()
        assertEquals(1, targets.size)
        assertEquals(PhaseKind.POSE, targets.single().kind)
    }
}
