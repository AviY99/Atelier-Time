package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test

class D166WakePolicyTest {
    @Test fun noTimersNoWake() {
        assertFalse(TimerWakePolicy.wantsWake(false, false, 0L, 0L, 1L))
        assertNull(TimerWakePolicy.foregroundId(false, false, 0, 0, 1))
    }
    @Test fun eitherTimerIndependentlyProtectsCpu() {
        assertTrue(TimerWakePolicy.wantsWake(true, false, 0, 0, 10))
        assertTrue(TimerWakePolicy.wantsWake(false, true, 0, 0, 10))
    }
    @Test fun classAndFreeCoexistAndPromoteIndependently() {
        assertEquals(107, TimerWakePolicy.foregroundId(true, true, 0, 0, 10))
        assertEquals(109, TimerWakePolicy.foregroundId(false, true, 0, 0, 10))
        assertEquals(107, TimerWakePolicy.foregroundId(true, false, 0, 0, 10))
    }
    @Test fun finiteCueTailRetainsThenReleases() {
        val end = TimerWakePolicy.tailDeadline(1000, TimerWakePolicy.cueTailMs(5))
        assertEquals(9000L, end)
        assertTrue(TimerWakePolicy.wantsWake(false, false, end, 0, end - 1))
        assertFalse(TimerWakePolicy.wantsWake(false, false, end, 0, end))
    }
    @Test fun activeTimerTakesPriorityOverOtherFinishingCue() {
        assertEquals(109, TimerWakePolicy.foregroundId(false, true, 2000, 0, 1000))
        assertEquals(107, TimerWakePolicy.foregroundId(true, false, 0, 2000, 1000))
    }
    @Test fun independentTailsExpireSeparately() {
        assertEquals(107, TimerWakePolicy.foregroundId(false, false, 1000, 2000, 999))
        assertEquals(109, TimerWakePolicy.foregroundId(false, false, 1000, 2000, 1000))
        assertNull(TimerWakePolicy.foregroundId(false, false, 1000, 2000, 2000))
    }
    @Test fun tailsAreBoundedAndExplicitExitHasNoTail() {
        assertEquals(66000L, TimerWakePolicy.tailDeadline(1000, Long.MAX_VALUE))
        assertEquals(1000L, TimerWakePolicy.tailDeadline(1000, 0))
        assertEquals(63000L, TimerWakePolicy.cueTailMs(60))
    }
    @Test fun leaseRenewalRequiresLiveHeartbeatAndHasSafetyMargin() {
        assertTrue(TimerWakePolicy.renew(false, 0, 0))
        assertFalse(TimerWakePolicy.renew(true, 1000, 5999))
        assertTrue(TimerWakePolicy.renew(true, 1000, 6000))
        assertTrue(TimerWakePolicy.LEASE_MS > TimerWakePolicy.RENEW_MS)
        assertEquals(15000L, TimerWakePolicy.LEASE_MS)
    }

    private fun timerSession(): ApprovedSession {
        val engine = ScheduleEngine()
        val rules = SessionRules("wake", "Wake fixture", 10800, 900,
            poseSeconds = 1500, shortBreakSeconds = 300,
            specialBreakSeconds = 900, specialBreakCount = 1)
        return engine.approve(engine.generate(rules, FinalPoseChoice.even()))
    }
    @Test fun observedBoundaryStillEmitsExactlyOneCue() {
        var now = 0L
        val timer = MonotonicSessionTimer(timerSession()) { now }
        timer.start()
        val first = timer.activePhasesSnapshot().first()
        assertEquals(PhaseKind.POSE, first.kind)
        now = first.endSeconds * 1000L
        assertEquals(TimerCue.POSE_FINISHED, timer.update().cue)
        assertNull(timer.lastSuppressedCueReason)
        assertNull(timer.update().cue)
    }
    @Test fun lateBoundaryIsStillSuppressedButNowExplained() {
        var now = 0L
        val timer = MonotonicSessionTimer(timerSession()) { now }
        timer.start()
        val first = timer.activePhasesSnapshot().first()
        now = (first.endSeconds + 6L) * 1000L
        assertNull(timer.update().cue)
        assertTrue(timer.lastSuppressedCueReason?.contains("lateSeconds=6") == true)
        assertNull(timer.update().cue)
        assertNull(timer.lastSuppressedCueReason)
    }
    @Test fun multiPhaseGapIsStillSuppressedAndNeverReplayed() {
        var now = 0L
        val timer = MonotonicSessionTimer(timerSession()) { now }
        timer.start()
        val phases = timer.activePhasesSnapshot()
        now = (phases[1].endSeconds + 1L) * 1000L
        assertNull(timer.update().cue)
        assertTrue(timer.lastSuppressedCueReason?.contains("multiple_phase_gap") == true)
        assertNull(timer.update().cue)
        assertNull(timer.lastSuppressedCueReason)
    }
}
