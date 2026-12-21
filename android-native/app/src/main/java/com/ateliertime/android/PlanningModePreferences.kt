package com.ateliertime.android

import android.content.Context
import com.ateliertime.domain.PlanningMode
import com.ateliertime.domain.RunPlanningSelection

/** Separate from the versioned immutable saved-Class record and run snapshot.
 * Key is the saved preset identity, not the mutable title. Merely opening
 * or cancelling the launch dialog never writes a preference. */
internal class PlanningModePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "atelier_time_planning_modes", Context.MODE_PRIVATE)

    fun read(presetId: String): PlanningMode {
        require(presetId.isNotBlank())
        return prefs.getString(key(presetId), null)?.let { PlanningMode.fromStorage(it) }
            ?: PlanningMode.OPTIMIZE
    }

    /** Call only for a user-confirmed launch; selection remains immutable for
     * that run, even if a later run changes the stored preference. */
    fun rememberConfirmed(selection: RunPlanningSelection) {
        read(selection.presetId) // preserve unreadable or unknown values
        check(prefs.edit().putString(key(selection.presetId), selection.mode.storageKey).commit()) {
            "Could not save Class planning mode."
        }
    }

    private fun key(id: String) = "preset:$id"
}
