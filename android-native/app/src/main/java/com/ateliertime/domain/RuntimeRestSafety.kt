package com.ateliertime.domain

/** Independent audit of accumulated planned work. A pause or preparation is not a qualifying rest. */
internal class RuntimeRestViolation(message: String) : IllegalArgumentException(message)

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
        if (new.isNotEmpty()) {
            val excess = new.values.maxOrNull() ?: 0L
            throw RuntimeRestViolation(
                "25/5 rest warning: the proposed schedule would exceed 25 minutes " +
                    "by ${excess / 60} min ${excess % 60} sec. No change was applied.")
        }
    }

    /** Evaluate real performed fragments + future work, not a skipped virtual Break. */
    private fun projected(observed: List<RuntimeTimelineSegment>,
                          future: List<RuntimeTimelineSegment>): Map<String, Long> {
        var work = 0L
        var restId: String? = null
        var restSeconds = 0L
        val violations = mutableMapOf<String, Long>()
        for (fragment in observed + future) {
            when (fragment.kind) {
                PhaseKind.POSE -> {
                    restId = null
                    restSeconds = 0
                    work += fragment.durationSeconds
                    if (!fragment.observed && work > LIMIT) {
                        val excess = work - LIMIT
                        violations[fragment.phaseId] = maxOf(violations[fragment.phaseId] ?: 0L, excess)
                    }
                }
                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK -> {
                    if (restId != fragment.phaseId) {
                        restId = fragment.phaseId
                        restSeconds = 0
                    }
                    restSeconds += fragment.durationSeconds
                    if (restSeconds >= REST) work = 0
                }
                PhaseKind.PREPARATION -> { restId = null; restSeconds = 0 }
                else -> Unit
            }
        }
        return violations
    }

    fun requireNoNewObservedViolation(observed: List<RuntimeTimelineSegment>,
                                      before: List<RuntimeTimelineSegment>,
                                      after: List<RuntimeTimelineSegment>) {
        val previous = projected(observed, before)
        val changed = projected(observed, after)
            .filter { (id, amount) -> amount > (previous[id] ?: 0L) }
        if (changed.isNotEmpty()) {
            val excess = changed.values.maxOrNull() ?: 0L
            throw RuntimeRestViolation("25/5 rest warning: actual work plus the proposed future " +
                "would exceed 25 minutes by ${excess / 60} min ${excess % 60} sec. " +
                "A skipped or short Break does not reset the work count.")
        }
    }
}
