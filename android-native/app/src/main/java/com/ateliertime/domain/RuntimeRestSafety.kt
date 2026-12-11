package com.ateliertime.domain

/** Independent audit of accumulated planned work. A pause or preparation is not a qualifying rest. */
internal object RuntimeRestSafety {
    private const val LIMIT = 25 * SECONDS_PER_MINUTE
    private const val REST = 5 * SECONDS_PER_MINUTE

    fun violations(phases: List<SchedulePhase>): Map<String, Long> {
        var work = 0L
        val violations = mutableMapOf<String, Long>()
        for (phase in phases) {
            when (phase.kind) {
                PhaseKind.POSE -> {
                    work += phase.durationSeconds
                    if (work > LIMIT) violations[phase.id] = work - LIMIT
                }
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK ->
                    if (phase.durationSeconds >= REST) work = 0L
                else -> Unit
            }
        }
        return violations
    }

    // Existing explicitly approved violations can remain, but cannot get worse.
    // New IDs must not inherit an unrelated approval.
    fun requireNoNewViolation(before: List<SchedulePhase>, after: List<SchedulePhase>) {
        val previous = violations(before)
        val new = violations(after).filter { (id, excess) -> excess > (previous[id] ?: 0L) }
        require(new.isEmpty()) {
            val excess = new.values.maxOrNull() ?: 0L
            "25/5 rest warning: proposed schedule adds $excess seconds beyond the 25-minute work limit. " +
                "No change was applied. Choose another action or finish time."
        }
    }
}
