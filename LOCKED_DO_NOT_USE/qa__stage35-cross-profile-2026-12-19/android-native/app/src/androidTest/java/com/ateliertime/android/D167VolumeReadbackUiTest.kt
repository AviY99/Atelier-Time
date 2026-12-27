package com.ateliertime.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ateliertime.domain.VolumeSliderMath
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Shared Class/Free presentation with simulated hardware readback.
 * Device bidirectional testing is a separate manual gate; no real audio writes here. */
@RunWith(AndroidJUnit4::class)
class D167VolumeReadbackUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun classAlarmExternalReadbackUpdatesBarAndMuteReflectsPositiveMinimum() {
        var actual by mutableStateOf(ClassVolumeLevels(4,15,7,15,0,1))
        compose.setContent {
            MaterialTheme {
                RunningClassQuickControls(
                    keepScreenAwake = false, onKeepScreenAwakeChange = {},
                    selectedVolumePercent = actual.alarmPercent(), useAlarmVolume = true,
                    onSelectedVolumeChange = { request ->
                        actual = actual.copy(alarm = VolumeSliderMath.selectedTarget(
                            request, actual.alarmMin, actual.alarmMax))
                    },
                    onVolumeMax = { actual = actual.copy(alarm = actual.alarmMax) },
                    onSoundsOff = { actual = actual.copy(alarm = actual.alarmMin) },
                )
            }
        }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("46%")
        compose.runOnUiThread { actual = actual.copy(alarm = 3) }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("20%")
        compose.onNodeWithTag("class_volume_sounds_off").performClick()
        compose.onNodeWithTag("running_volume_percent").assertTextContains("6%")
        compose.runOnIdle { assertEquals(4, actual.media) }
        compose.onNodeWithTag("class_volume_max").performClick()
        compose.onNodeWithTag("running_volume_percent").assertTextContains("100%")
        compose.runOnUiThread { actual = actual.copy(alarm = 6) }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("40%")
    }

    @Test fun freeMediaDragReconcilesWithReturnedStepAndSubsequentExternalReadback() {
        var actual by mutableStateOf(ClassVolumeLevels(0,15,3,7,0,1))
        compose.setContent {
            MaterialTheme {
                RunningClassQuickControls(
                    containerTag = "free_timer_quick_controls",
                    keepScreenAwake = false, onKeepScreenAwakeChange = {},
                    selectedVolumePercent = actual.mediaPercent(), useAlarmVolume = false,
                    onSelectedVolumeChange = { request ->
                        actual = actual.copy(media = VolumeSliderMath.selectedTarget(
                            request, actual.mediaMin, actual.mediaMax))
                    },
                    onVolumeMax = { actual = actual.copy(media = actual.mediaMax) },
                    onSoundsOff = { actual = actual.copy(media = actual.mediaMin) },
                    showZeroVolumeWarning = actual.media == 0,
                )
            }
        }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("0%")
        compose.onNodeWithTag("running_media_volume_slider").performTouchInput {
            swipe(start = Offset(12f, center.y),
                end = Offset(width * 0.6f, center.y), durationMillis = 300)
        }
        compose.waitForIdle()
        val readback = compose.runOnIdle { actual.mediaPercent() }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("$readback%")
        compose.runOnUiThread { actual = actual.copy(media = 2) }
        compose.onNodeWithTag("running_volume_percent").assertTextContains("13%")
        compose.onNodeWithTag("class_volume_sounds_off").performClick()
        compose.onNodeWithTag("running_volume_percent").assertTextContains("0%")
        compose.onNodeWithTag("free_selected_volume_zero_warning").assertExists()
        compose.runOnIdle { assertEquals(3, actual.alarm) }
    }
}
