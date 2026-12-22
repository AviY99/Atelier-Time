package com.ateliertime.android

import android.content.Context
import com.ateliertime.domain.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Entire library is written via ONE SharedPreferences commit.
 * Versioned JSON is local/private and usable offline. Never overwrite
 * unreadable or future-schema data with an empty collection.
 */
class AndroidPresetStore(
    context: Context,
    storageName: String = "atelier_time_presets",
) : PresetStore {
    private val preferences = context.applicationContext.getSharedPreferences(
        storageName, Context.MODE_PRIVATE,
    )

    override fun read(): PresetCollection {
        try {
            // Include getString in the corruption guard: malformed storage can
            // contain a non-String preference value, not only invalid JSON.
            val source = preferences.getString(KEY, null) ?: return PresetCollection()
            val root = JSONObject(source)
            check(root.getInt("version") in 1..VERSION) {
                "Unsupported saved-session version. Data was not changed."
            }
            val array = root.getJSONArray("presets")
            val entries = (0 until array.length()).map { decodePreset(array.getJSONObject(it)) }
            return PresetCollection(
                entries = entries,
                activeId = if (root.isNull("activeId")) null else root.getString("activeId"),
            )
        } catch (e: Exception) {
            throw IllegalStateException(
                "Saved sessions cannot be read. The original local data was preserved.", e,
            )
        }
    }

    override fun write(value: PresetCollection) {
        // Refuse to overwrite unreadable or future-version records even when a
        // caller uses this adapter directly instead of PresetCatalog.state().
        read()
        val root = JSONObject()
            .put("version", if (value.entries.any { it.approvedPhases != null }) VERSION else 1)
            .put("activeId", value.activeId ?: JSONObject.NULL)
            .put("presets", JSONArray().apply {
                value.entries.forEach { put(encodePreset(it)) }
            })
        check(preferences.edit().putString(KEY, root.toString()).commit()) {
            "Could not save sessions to phone storage. Previous data was preserved."
        }
    }

    private fun encodePreset(preset: StoredPreset): JSONObject = JSONObject()
        .put("id", preset.id)
        .put("title", preset.title)
        .put("rules", encodeRules(preset.rules))
        .put("ending", when (preset.ending?.mode) {
            FinalPoseMode.REMAINDER -> JSONObject().put("mode", "REMAINDER")
            FinalPoseMode.EVEN_SPLIT -> JSONObject().put("mode", "EVEN_SPLIT")
            FinalPoseMode.CUSTOM_SPLIT -> JSONObject()
                .put("mode", "CUSTOM_SPLIT")
                .put("firstPoseSeconds", preset.ending.firstPoseSeconds)
            null -> JSONObject.NULL
        })
        .put("acknowledgedRestWarnings", preset.acknowledgedRestWarnings)
        .put("timelineSignature", preset.timelineSignature)
        .apply {
            preset.approvedPhases?.let { phases ->
                put("planningVersion", 4)
                put("approvedPhases", JSONArray().apply { phases.forEach { put(encodePhase(it)) } })
                put("approvedIssues", JSONArray().apply { preset.approvedIssues.forEach { issue ->
                    put(JSONObject().put("severity", issue.severity.name).put("code", issue.code)
                        .put("message", issue.message).put("offsetSeconds", issue.offsetSeconds ?: JSONObject.NULL))
                } })
            }
        }

    private fun encodePhase(p: SchedulePhase) = JSONObject()
        .put("id", p.id).put("kind", p.kind.name)
        .put("startSeconds", p.startSeconds).put("endSeconds", p.endSeconds)
        .put("poseNumber", p.poseNumber ?: JSONObject.NULL)
        .put("poseSource", p.poseSource?.name ?: JSONObject.NULL)
        .put("openingGroupId", p.openingGroupId ?: JSONObject.NULL)
        .put("breakOrdinal", p.breakOrdinal ?: JSONObject.NULL)

    private fun decodePhase(j: JSONObject) = SchedulePhase(
        j.getString("id"), PhaseKind.valueOf(j.getString("kind")),
        j.getInt("startSeconds"), j.getInt("endSeconds"),
        if (j.isNull("poseNumber")) null else j.getInt("poseNumber"),
        if (j.isNull("poseSource")) null else PoseSource.valueOf(j.getString("poseSource")),
        if (j.isNull("openingGroupId")) null else j.getString("openingGroupId"),
        if (j.isNull("breakOrdinal")) null else j.getInt("breakOrdinal"),
    )

    private fun decodePreset(json: JSONObject): StoredPreset {
        val ending = when {
            json.isNull("ending") -> null
            else -> {
                val data = json.getJSONObject("ending")
                when (data.getString("mode")) {
                    "REMAINDER" -> FinalPoseChoice.remainder()
                    "EVEN_SPLIT" -> FinalPoseChoice.even()
                    "CUSTOM_SPLIT" -> FinalPoseChoice.custom(data.getInt("firstPoseSeconds"))
                    else -> error("Unknown saved ending choice.")
                }
            }
        }
        val version = json.optInt("planningVersion", 0)
        check(version == 0 || version == 4)
        check(version == 4 || (!json.has("approvedPhases") && !json.has("approvedIssues")))
        val phases = if (version == 4) json.getJSONArray("approvedPhases").let { a ->
            List(a.length()) { decodePhase(a.getJSONObject(it)) }
        } else null
        val issues = if (version == 4) json.getJSONArray("approvedIssues").let { a ->
            List(a.length()) { i ->
                val j = a.getJSONObject(i)
                ScheduleIssue(IssueSeverity.valueOf(j.getString("severity")), j.getString("code"),
                    j.getString("message"), if (j.isNull("offsetSeconds")) null else j.getInt("offsetSeconds"))
            }
        } else emptyList()
        return StoredPreset(
            id = json.getString("id"),
            title = json.getString("title"),
            rules = decodeRules(json.getJSONObject("rules")),
            ending = ending,
            acknowledgedRestWarnings = json.getBoolean("acknowledgedRestWarnings"),
            timelineSignature = json.getString("timelineSignature"),
            approvedPhases = phases,
            approvedIssues = issues,
        )
    }

    private fun encodeRules(r: SessionRules): JSONObject = JSONObject()
        .put("id", r.id)
        .put("name", r.name)
        .put("totalSeconds", r.totalSeconds)
        .put("summarySeconds", r.summarySeconds)
        .put("poseSeconds", r.poseSeconds)
        .put("shortBreakSeconds", r.shortBreakSeconds)
        .put("specialBreakSeconds", r.specialBreakSeconds)
        .put("specialBreakCount", r.specialBreakCount)
        .put("cycleStart", r.cycleStart.name)
        .apply {
            // No field written for existing saved plans (schema v1 compatible).
            if (r.tailPoseExtensionSeconds > 0) {
                put("tailPoseExtensionSeconds", r.tailPoseExtensionSeconds)
            }
        }
        .apply { if (r.preparationSeconds > 0) put("preparationSeconds", r.preparationSeconds) }
        .put("placementAutomatic", r.placement.automatic)
        .put("placementOrdinals", JSONArray().apply {
            r.placement.breakOrdinals.forEach { put(it) }
        })
        .put("openingGroups", JSONArray().apply {
            r.openingGroups.forEach {
                put(JSONObject().put("id", it.id).put("count", it.count)
                    .put("poseSeconds", it.poseSeconds).apply {
                        // Optional field; old version-1 presets still deserialize.
                        it.breakAfterSeconds?.let { rest ->
                            put("breakAfterSeconds", rest)
                        }
                    })
            }
        })

    private fun decodeRules(data: JSONObject): SessionRules {
        val opening = data.getJSONArray("openingGroups")
        val ordinals = data.getJSONArray("placementOrdinals")
        val replacement = (0 until ordinals.length()).map { ordinals.getInt(it) }
        val placement = if (data.getBoolean("placementAutomatic")) {
            check(replacement.isEmpty()) {
                "An automatic saved preset contains unexpected manual break ordinals."
            }
            SpecialBreakPlacement()
        } else {
            SpecialBreakPlacement.manual(replacement)
        }
        return SessionRules(
            id = data.getString("id"),
            name = data.getString("name"),
            totalSeconds = data.getInt("totalSeconds"),
            summarySeconds = data.getInt("summarySeconds"),
            openingGroups = (0 until opening.length()).map {
                val group = opening.getJSONObject(it)
                OpeningPoseGroup(
                    id = group.getString("id"),
                    count = group.getInt("count"),
                    poseSeconds = group.getInt("poseSeconds"),
                    breakAfterSeconds =
                        if (group.has("breakAfterSeconds"))
                            group.getInt("breakAfterSeconds")
                        else null,
                )
            },
            poseSeconds = data.getInt("poseSeconds"),
            shortBreakSeconds = data.getInt("shortBreakSeconds"),
            specialBreakSeconds = data.getInt("specialBreakSeconds"),
            specialBreakCount = data.getInt("specialBreakCount"),
            cycleStart = CycleStart.valueOf(data.getString("cycleStart")),
            placement = placement,
            tailPoseExtensionSeconds = data.optInt("tailPoseExtensionSeconds", 0),
            preparationSeconds = data.optInt("preparationSeconds", 0),
        )
    }

    private companion object {
        const val KEY = "library_v1"
        const val VERSION = 2
    }
}
