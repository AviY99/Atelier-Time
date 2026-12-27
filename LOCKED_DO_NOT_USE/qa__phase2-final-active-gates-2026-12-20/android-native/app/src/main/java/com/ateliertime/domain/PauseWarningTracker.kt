package com.ateliertime.domain

/**
 * Each Class / Free Pause episode has an independent audible warning.
 * First warning: STRICTLY more than 60 seconds after Pause.
 * Snooze: exactly N minutes from the user's acknowledgement.
 * "No reminder" silences this Pause episode, not future episodes.
 *
 * The caller owns Android beeping and the warning dialog; the alarm must
 * continue while the red dialog is shown and stop on a user action.
 */
data class PauseWarningState(
    val classWarning: Boolean = false,
    val freeWarning: Boolean = false,
) {
    val showing: Boolean get() = classWarning || freeWarning
}

class PauseWarningTracker {
    companion object {
        val REMINDER_MINUTES = listOf(1, 2, 5, 10, 15, 20)
        private const val FIRST_ALARM_MS = 60_001L
    }

    private data class PauseEpisode(
        var pausedAtMs: Long? = null,
        var nextAlarmAtMs: Long? = null,
        var silenced: Boolean = false,
    ) {
        fun update(paused: Boolean, nowMs: Long): Boolean {
            if (!paused) {
                pausedAtMs = null
                nextAlarmAtMs = null
                silenced = false
                return false
            }
            if (pausedAtMs == null) {
                pausedAtMs = nowMs
                nextAlarmAtMs = nowMs + FIRST_ALARM_MS
                silenced = false
            }
            return !silenced && nextAlarmAtMs?.let { nowMs >= it } == true
        }

        fun dismiss() {
            silenced = true
            nextAlarmAtMs = null
        }

        fun snooze(nowMs: Long, minutes: Int) {
            silenced = false
            nextAlarmAtMs = nowMs + minutes.toLong() * 60_000L
        }
    }

    private val classEpisode = PauseEpisode()
    private val freeEpisode = PauseEpisode()

    fun observe(
        classPaused: Boolean,
        freePaused: Boolean,
        nowMonotonicMs: Long,
    ): PauseWarningState = PauseWarningState(
        classWarning = classEpisode.update(classPaused, nowMonotonicMs),
        freeWarning = freeEpisode.update(freePaused, nowMonotonicMs),
    )

    /** Choose "Pause without reminders" for currently alerted timers only. */
    fun dismissVisible(state: PauseWarningState) {
        if (state.classWarning) classEpisode.dismiss()
        if (state.freeWarning) freeEpisode.dismiss()
    }

    /** Choose "Pause + reminder" (timer remains paused); reset delay from now. */
    fun snoozeVisible(
        state: PauseWarningState,
        minutes: Int,
        nowMonotonicMs: Long,
    ) {
        require(minutes in REMINDER_MINUTES) {
            "Choose a reminder interval of 1, 2, 5, 10, 15 or 20 minutes."
        }
        if (state.classWarning) classEpisode.snooze(nowMonotonicMs, minutes)
        if (state.freeWarning) freeEpisode.snooze(nowMonotonicMs, minutes)
    }

    fun reset() {
        classEpisode.update(false, 0L)
        freeEpisode.update(false, 0L)
    }
}
