package com.ateliertime.domain

/** User preference, independent of Even/Remainder/Custom ending selection. */
enum class PlanningMode(val storageKey: String, val label: String) {
    OPTIMIZE("optimize", "Optimize Distribution"),
    PRESERVE("preserve", "Preserve Session Duration");

    companion object {
        fun fromStorage(key: String): PlanningMode =
            entries.singleOrNull { it.storageKey == key }
                ?: error("Unknown planning mode; stored data was not changed.")
    }
}

/** Immutable value to be captured by the launch transaction, not read live
 * from the preference during runtime planning or recovery. */
internal data class RunPlanningSelection(val presetId: String, val mode: PlanningMode) {
    init { require(presetId.isNotBlank()) }
}
