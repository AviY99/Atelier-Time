package com.ateliertime.domain

/** D166: CPU protection is independent of sound choice, screen and notification permission.
 * The lease is renewed ONLY by the live countdown loop. No alarm or extra clock. */
object TimerWakePolicy {
    const val LEASE_MS = 15_000L
    const val RENEW_MS = 5_000L
    const val MAX_CUE_TAIL_MS = 65_000L

    fun cueTailMs(seconds: Int): Long =
        (seconds.coerceIn(0, 60) * 1_000L + 3_000L).coerceAtMost(MAX_CUE_TAIL_MS)

    fun tailDeadline(now: Long, requestedMs: Long): Long =
        now + requestedMs.coerceIn(0L, MAX_CUE_TAIL_MS)

    fun wantsWake(classActive: Boolean, freeActive: Boolean,
        classTailUntil: Long, freeTailUntil: Long, now: Long): Boolean =
        classActive || freeActive || classTailUntil > now || freeTailUntil > now

    fun renew(held: Boolean, lastRenewal: Long, now: Long): Boolean =
        !held || now - lastRenewal >= RENEW_MS

    fun foregroundId(classActive: Boolean, freeActive: Boolean,
        classTailUntil: Long, freeTailUntil: Long, now: Long): Int? =
        ActiveTimerNotificationSlots.foregroundId(classActive, freeActive)
            ?: ActiveTimerNotificationSlots.foregroundId(classTailUntil > now, freeTailUntil > now)
}
