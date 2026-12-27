package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test

/** D164: the three red-dialog choices never silently Resume either timer. */
class D164PauseWarningActionsTest {
    @Test fun firstAlertStillStartsStrictlyAfterSixtySeconds() {
        val tracker = PauseWarningTracker()
        assertFalse(tracker.observe(true, false, 10_000L).showing)
        assertFalse(tracker.observe(true, false, 70_000L).showing)
        assertTrue(tracker.observe(true, false, 70_001L).classWarning)
    }

    @Test fun selectedReminderMinutesAreExactlyTheSixUserChoices() {
        assertEquals(listOf(1, 2, 5, 10, 15, 20),
            PauseWarningTracker.REMINDER_MINUTES)
    }

    @Test fun everyReminderDurationResoundsFromDismissalTime() {
        for (minutes in PauseWarningTracker.REMINDER_MINUTES) {
            val tracker = PauseWarningTracker()
            tracker.observe(true, false, 0L)
            val original = tracker.observe(true, false, 60_001L)
            assertTrue(original.classWarning)
            val choiceTime = 72_345L
            tracker.snoozeVisible(original, minutes, choiceTime)
            val nextDue = choiceTime + minutes * 60_000L
            assertFalse("Snooze ${minutes}m sounded early",
                tracker.observe(true, false, nextDue - 1L).showing)
            assertTrue("Snooze ${minutes}m did not sound at chosen time",
                tracker.observe(true, false, nextDue).classWarning)
        }
    }

    @Test fun pauseWithReminderDoesNotPretendTimerWasResumed() {
        val tracker = PauseWarningTracker()
        tracker.observe(true, false, 0L)
        val warning = tracker.observe(true, false, 61_000L)
        tracker.snoozeVisible(warning, minutes = 5, nowMonotonicMs = 61_000L)
        assertFalse(tracker.observe(true, false, 61_001L).showing)
        assertFalse(tracker.observe(true, false, 360_999L).showing)
        assertTrue(tracker.observe(true, false, 361_000L).showing)
    }

    @Test fun noFurtherAlertUntilPauseEpisodeEnds() {
        val tracker = PauseWarningTracker()
        tracker.observe(true, false, 0L)
        val warning = tracker.observe(true, false, 60_001L)
        tracker.dismissVisible(warning)
        assertFalse(tracker.observe(true, false, 10_000_000L).showing)
        tracker.observe(false, false, 10_000_001L)
        assertFalse(tracker.observe(true, false, 10_000_002L).showing)
        assertTrue(tracker.observe(true, false, 10_060_003L).showing)
    }

    @Test fun secondTimerKeepsItsOwnAlarmDuringOtherTimerSnooze() {
        val tracker = PauseWarningTracker()
        tracker.observe(true, false, 0L)
        tracker.observe(true, true, 40_000L)
        val classFirst = tracker.observe(true, true, 60_001L)
        assertTrue(classFirst.classWarning)
        assertFalse(classFirst.freeWarning)
        tracker.snoozeVisible(classFirst, 2, 60_001L)
        val freeFirst = tracker.observe(true, true, 100_001L)
        assertFalse(freeFirst.classWarning)
        assertTrue(freeFirst.freeWarning)
        tracker.dismissVisible(freeFirst)
        assertFalse(tracker.observe(true, true, 180_000L).showing)
        val classAgain = tracker.observe(true, true, 180_001L)
        assertTrue(classAgain.classWarning)
        assertFalse(classAgain.freeWarning)
    }

    @Test fun singleChoiceAppliesToBothTimersIfBothAreAlreadyAlerting() {
        val tracker = PauseWarningTracker()
        tracker.observe(true, true, 0L)
        val both = tracker.observe(true, true, 60_001L)
        assertTrue(both.classWarning && both.freeWarning)
        tracker.snoozeVisible(both, 1, 60_001L)
        assertFalse(tracker.observe(true, true, 70_000L).showing)
        val bothAgain = tracker.observe(true, true, 120_001L)
        assertTrue(bothAgain.classWarning && bothAgain.freeWarning)
        tracker.dismissVisible(bothAgain)
        assertFalse(tracker.observe(true, true, 1_000_000L).showing)
    }

    @Test fun unsupportedReminderIntervalIsRejectedWithoutChangingWarning() {
        val tracker = PauseWarningTracker()
        tracker.observe(false, true, 0L)
        val alarm = tracker.observe(false, true, 60_001L)
        try {
            tracker.snoozeVisible(alarm, 3, 60_001L)
            fail("Three minutes is not a permitted choice.")
        } catch (_: IllegalArgumentException) { }
        assertTrue(tracker.observe(false, true, 60_002L).freeWarning)
    }
}
