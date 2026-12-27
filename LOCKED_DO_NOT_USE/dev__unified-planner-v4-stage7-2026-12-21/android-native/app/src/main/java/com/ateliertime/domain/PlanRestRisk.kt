package com.ateliertime.domain

/**
 * D165: compare planned 25/5 exposure on a changed timeline, not actual work.
 * This is an acknowledgement gate for a NEW allocation, never an absolute
 * cap or retroactive cancellation of an explicitly approved Editor warning.
 * D144 actual-observed Restart/Repeat Last safety remains independent.
 */
object PlanRestRisk {
    internal fun excess(phases: List<SchedulePhase>): Map<String, Long> {
        var work = 0L
        val result = mutableMapOf<String, Long>()
        for (phase in phases) {
            when (phase.kind) {
                PhaseKind.POSE -> {
                    work += phase.durationSeconds.toLong()
                    result[phase.id] = (work - 25L * SECONDS_PER_MINUTE).coerceAtLeast(0L)
                }
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK ->
                    if (phase.durationSeconds >= 5 * SECONDS_PER_MINUTE) work = 0L
                else -> Unit
            }
        }
        return result
    }

    fun increased(before: List<SchedulePhase>, after: List<SchedulePhase>): Boolean {
        val previous = excess(before)
        return excess(after).any { (id, risk) -> risk > (previous[id] ?: 0L) }
    }
}
