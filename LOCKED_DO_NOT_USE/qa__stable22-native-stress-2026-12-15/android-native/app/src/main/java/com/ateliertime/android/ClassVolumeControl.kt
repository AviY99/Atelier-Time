package com.ateliertime.android

import android.content.Context
import android.media.AudioManager
import android.os.Build
import com.ateliertime.domain.MediaSoundRestorePolicy
import com.ateliertime.domain.VolumeSliderMath

internal data class ClassVolumeLevels(
    val media: Int, val mediaMax: Int, val alarm: Int, val alarmMax: Int,
    val mediaMin: Int = 0, val alarmMin: Int = 0,
) {
    fun mediaPercent(): Int = VolumeSliderMath.percent(media, mediaMax)
    fun alarmPercent(): Int = VolumeSliderMath.percent(alarm, alarmMax)
    fun selected(useAlarm: Boolean): Int = if (useAlarm) alarm else media
    fun selectedMin(useAlarm: Boolean): Int = if (useAlarm) alarmMin else mediaMin
    fun selectedMax(useAlarm: Boolean): Int = if (useAlarm) alarmMax else mediaMax
}

/**
 * Phone-wide Android audio streams, changed ONLY by user actions or the
 * approved one-shot Max at confirmed new Class start:
 * the selected stream's slider, one-shot minimum-volume Mute or immediate
 * Max for that selected stream. It never changes the other channel.
 *
 * D156 revised: all volume operations persist as the user's chosen Android
 * stream level. No automatic restore when a timer ends or the Activity exits.
 */
internal class ClassVolumeControl(context: Context) {
    private val audio = context.applicationContext
        .getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val history = context.applicationContext.getSharedPreferences(
        "atelier_time_selected_volume_restore_v1", Context.MODE_PRIVATE)

    private fun stream(useAlarm: Boolean): Int =
        if (useAlarm) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC

    private fun key(useAlarm: Boolean): String =
        if (useAlarm) "alarm_last_positive" else "media_last_positive"

    private fun minIndex(useAlarm: Boolean): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            audio.getStreamMinVolume(stream(useAlarm)) else 0

    fun canMuteSelected(useAlarm: Boolean): Boolean = minIndex(useAlarm) == 0

    // D167: requested index is diagnostic only; it NEVER drives the UI.
    var lastWriteNotice: String? = null
        private set

    private fun rememberPositive(useAlarm: Boolean, index: Int) {
        if (index > 0 && history.getInt(key(useAlarm), -1) != index)
            history.edit().putInt(key(useAlarm), index).apply()
    }

    /**
     * D155: both output channels use exactly the same ON/OFF mechanism.
     * Android alone determines whether the selected channel permits zero.
     * ON restores the previous positive hardware step, otherwise 25%.
     * No other stream or saved app Sound state is changed by this controller.
     */
    fun setSelectedSoundEnabled(useAlarm: Boolean, enabled: Boolean): ClassVolumeLevels {
        val before = levels()
        val current = before.selected(useAlarm)
        val maxIndex = if (useAlarm) before.alarmMax else before.mediaMax
        check(maxIndex > 0) { "Selected device audio stream is unavailable." }
        val minimum = minIndex(useAlarm)
        // OFF requests the lowest level Android permits. On a protected
        // Alarm stream it will remain positive, so Sound stays ON.
        val lastPositive = history.getInt(key(useAlarm), -1)
        val requested = if (!enabled) minimum else if (current > 0) current else
            MediaSoundRestorePolicy.restoreLevel(lastPositive, maxIndex)
                .coerceAtLeast(minimum).coerceAtMost(maxIndex)
        return writeSelected(useAlarm, requested, before)
    }

    /** All actions share one hardware write/readback. Never restore an old
     * index if Android clamps, rejects or delays a request. */
    private fun writeSelected(useAlarm: Boolean, target: Int,
        before: ClassVolumeLevels): ClassVolumeLevels {
        lastWriteNotice = null
        val current = before.selected(useAlarm)
        val label = if (useAlarm) "Alarm" else "Media"
        rememberPositive(useAlarm, current)
        if (target != current) {
            try {
                audio.setStreamVolume(stream(useAlarm), target, 0)
            } catch (failure: Exception) {
                throw IllegalStateException(
                    "Could not adjust $label volume. Check Android volume or Do Not Disturb settings. " +
                        (failure.message ?: ""), failure)
            }
        }
        val actual = levels()
        rememberPositive(useAlarm, actual.selected(useAlarm))
        if (actual.selected(useAlarm) != target) {
            lastWriteNotice = "$label: Android reports " +
                actual.selected(useAlarm) + "/" + actual.selectedMax(useAlarm) +
                " (requested step $target)."
            android.util.Log.w("AtelierVolume", lastWriteNotice.orEmpty())
        }
        return actual
    }


    fun levels(): ClassVolumeLevels = ClassVolumeLevels(
        media = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        mediaMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        alarm = audio.getStreamVolume(AudioManager.STREAM_ALARM),
        alarmMax = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
        mediaMin = minIndex(false), alarmMin = minIndex(true),
    )

    // External hardware changes also update the last-positive restore value.
    fun observe(levels: ClassVolumeLevels) {
        rememberPositive(false, levels.media)
        rememberPositive(true, levels.alarm)
    }

    init { observe(levels()) }

    fun setMediaPercent(percent: Int): ClassVolumeLevels =
        setPercent(AudioManager.STREAM_MUSIC, percent)

    fun setAlarmPercent(percent: Int): ClassVolumeLevels =
        setPercent(AudioManager.STREAM_ALARM, percent)

    private fun setPercent(stream: Int, percent: Int): ClassVolumeLevels {
        val before = levels()
        val media = stream == AudioManager.STREAM_MUSIC
        val max = if (media) before.mediaMax else before.alarmMax
        check(max > 0) { "The Android volume stream is unavailable." }
        val target = VolumeSliderMath.selectedTarget(percent, before.selectedMin(!media), max)
        return writeSelected(!media, target, before)
    }

    /**
     * D156: Max immediately raises ONLY the selected Media/Alarm channel to
     * the Android maximum. The new level persists after Class/Free completion,
     * app navigation and disposal; no confirmation and no automatic restore.
     */
    fun maxSelected(useAlarm: Boolean): ClassVolumeLevels {
        val before = levels()
        val maximum = before.selectedMax(useAlarm)
        check(maximum > 0) { "The selected volume channel is unavailable." }
        return writeSelected(useAlarm, maximum, before)
    }

    /**
     * D156: Mute sets the selected Android stream to the LOWEST volume that
     * the phone permits. A protected Alarm channel may have a positive
     * minimum: Mute MUST lower it to that minimum rather than throw.
     * The screen synchronizes global Sound from the ACTUAL resulting level:
     * zero => OFF, Android-positive minimum => ON. The other stream is intact.
     */
    fun muteSelected(useAlarm: Boolean): ClassVolumeLevels {
        val after = setPercent(stream(useAlarm), 0)
        return after
    }

}
