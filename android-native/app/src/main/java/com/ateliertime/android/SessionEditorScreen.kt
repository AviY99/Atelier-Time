package com.ateliertime.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import java.util.UUID
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import android.os.SystemClock
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.WindowManager
import android.graphics.drawable.ColorDrawable
import androidx.core.view.WindowCompat
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.ateliertime.domain.DesignClock
import com.ateliertime.domain.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Offline Editor is the final-authoring and Save interface.
 * Timer owns the saved-class library, Run and real-time countdown.
 * Style is a neutral Material 3 baseline, NOT final branding.
 */
private enum class MainTab { EDITOR, TIMER, FREE_TIMER, SOUNDS, DESIGN, ABOUT }
private enum class TailRecoveryChoice { EDITOR, FINAL_SESSION, SUMMARY }

/** Pending approval is ephemeral: no Class clock or sound starts before Confirm. */
private data class PendingRunApproval(
    val presetId: String,
    val session: ApprovedSession,
)

@Composable
fun SessionEditorScreen(
    // Android UI tests may inject isolated stores; production defaults unchanged.
    presetStoreOverride: AndroidPresetStore? = null,
    melodyPreferencesOverride: MelodyPreferences? = null,
) {
    val engine = remember { ScheduleEngine() }
    val context = LocalContext.current
    val modePreferences = remember(context, presetStoreOverride) {
        context.applicationContext.getSharedPreferences(
            if (presetStoreOverride == null) "atelier_time_planning_mode"
            else "atelier_time_planning_mode_isolated", Context.MODE_PRIVATE)
    }
    val classStatusNotification = remember(context) { ActiveClassStatusNotification(context) }
    val freeStatusNotification = remember(context) { ActiveFreeStatusNotification(context) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* If accepted, the live Timer tick posts the status notification. */ }
    fun requestClassStatusNotificationPermission() {
        // Instrumentation UI tests use isolated data and do not prompt for
        // runtime notification permissions on the user's actual app.
        if (presetStoreOverride != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    DisposableEffect(classStatusNotification, freeStatusNotification) {
        onDispose {
            classStatusNotification.clear()
            freeStatusNotification.clear()
        }
    }
    val catalog = remember(context, presetStoreOverride) {
        PresetCatalog(presetStoreOverride ?: AndroidPresetStore(context), engine) {
            UUID.randomUUID().toString()
        }
    }
    val designStore = remember(context) { DesignSettingsStore(context) }
    var designPreferences by remember(designStore) {
        mutableStateOf(designStore.load())
    }
    var autoPreviewHour by remember { mutableStateOf<Int?>(null) }
    val melodyPreferences = remember(context, melodyPreferencesOverride) {
        melodyPreferencesOverride ?: MelodyPreferences(context)
    }
    var soundSettings by remember(melodyPreferences) {
        mutableStateOf(melodyPreferences.loadSettings())
    }
    val melodyPlayer = remember(context) { MelodyAudioPlayer(context) }
    val freeMelodyPlayer = remember(context) { MelodyAudioPlayer(context) }
    var melodyError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(melodyPlayer) {
        onDispose { melodyPlayer.close() }
    }
    DisposableEffect(freeMelodyPlayer) {
        onDispose { freeMelodyPlayer.close() }
    }
    fun saveSoundSettings(updated: SoundSettings) {
        try {
            melodyPreferences.saveSettings(updated)
            soundSettings = updated
            melodyError = null
        } catch (failure: Exception) {
            melodyError = failure.message ?: "Unable to save sound settings."
        }
    }

    // The system chooser and the document provider own their respective lists:
    // no storage scan, no filesystem path access, no broad media permission.
    var pickingCue by remember { mutableStateOf<TimerCue?>(null) }
    val androidSoundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cue = pickingCue
        pickingCue = null
        if (result.resultCode == Activity.RESULT_OK && cue != null) {
            @Suppress("DEPRECATION")
            val uri: Uri? = result.data?.getParcelableExtra(
                RingtoneManager.EXTRA_RINGTONE_PICKED_URI
            )
            if (uri == null) {
                melodyError = "Choose an audible system sound."
            } else {
                val title = runCatching {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                }.getOrNull() ?: "Android system sound"
                saveSoundSettings(soundSettings.chooseForVisibleMode(cue, CueSound(
                    source = SoundSource.SYSTEM,
                    melody = soundSettings.soundFor(cue).melody,
                    uri = uri.toString(), displayName = title,
                )))
            }
        }
    }
    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cue = pickingCue
        pickingCue = null
        if (uri != null && cue != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                val title = context.contentResolver.query(
                    uri, arrayOf(OpenableColumns.DISPLAY_NAME),
                    null, null, null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: uri.lastPathSegment ?: "Audio file"
                saveSoundSettings(soundSettings.chooseForVisibleMode(cue, CueSound(
                    source = SoundSource.FILE,
                    melody = soundSettings.soundFor(cue).melody,
                    uri = uri.toString(), displayName = title,
                )))
            } catch (failure: Exception) {
                melodyError = failure.message ?: "Cannot retain access to this audio file."
            }
        }
    }
    val initialEditor = remember { freshEditorInput() }
    var selectedPresetId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(initialEditor.name) }
    var total by remember { mutableStateOf(initialEditor.totalMinutes) }
    var summary by remember { mutableStateOf(initialEditor.summaryMinutes) }
    var pose by remember { mutableStateOf(initialEditor.poseMinutes) }
    var normal by remember { mutableStateOf(initialEditor.normalBreakMinutes) }
    var special by remember { mutableStateOf(initialEditor.specialBreakMinutes) }
    var count by remember { mutableStateOf(initialEditor.specialCount) }
    var cycle by remember { mutableStateOf(initialEditor.cycleStart) }
    var automatic by remember { mutableStateOf(initialEditor.automaticPlacement) }
    var manualOrdinals by remember { mutableStateOf(initialEditor.manualOrdinals) }
    var ending by remember { mutableStateOf<FinalPoseChoice?>(null) }
    var tailExtensionSeconds by remember { mutableIntStateOf(0) }
    var exactSummarySeconds by remember { mutableStateOf<Int?>(null) }
    var showTailRecovery by remember { mutableStateOf(false) }
    var showResetEditorConfirm by remember { mutableStateOf(false) }
    var tailRecoveryChoice by remember { mutableStateOf(TailRecoveryChoice.EDITOR) }
    var acceptedWarning by remember { mutableStateOf(false) }
    var approved by remember { mutableStateOf<ApprovedSession?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var overwriteTarget by remember { mutableStateOf<StoredPreset?>(null) }
    var libraryRevision by remember { mutableIntStateOf(0) }
    var launchRunRequested by remember { mutableStateOf(false) }
    var runStartTargetEpochMs by remember { mutableStateOf<Long?>(null) }
    var runFollowSuggestedFinish by remember { mutableStateOf(false) }
    var runStartRestAcknowledged by remember { mutableStateOf(false) }
    var runStartMode by remember { mutableStateOf<PlanningMode?>(null) }
    var runStartPlan by remember { mutableStateOf<RunEndTimePlan?>(null) }
    var pendingRunApproval by remember { mutableStateOf<PendingRunApproval?>(null) }
    var pendingRecovery by remember { mutableStateOf<StoredClassRunCheckpoint?>(null) }
    var restoringCheckpoint by remember { mutableStateOf<StoredClassRunCheckpoint?>(null) }
    var customFinishEnabled by remember { mutableStateOf(false) }
    var finishPickerVisible by remember { mutableStateOf(false) }
    var customFinishHour by remember { mutableIntStateOf(0) }
    var customFinishMinute by remember { mutableIntStateOf(0) }
    var runApprovalError by remember { mutableStateOf<String?>(null) }
    var runFinishBlockedReason by remember { mutableStateOf<String?>(null) }
    var playingSession by remember { mutableStateOf<ApprovedSession?>(null) }
    var activeTab by remember { mutableStateOf(MainTab.EDITOR) }
    // D-149: Sound ON/OFF comes from persisted SoundSettings, shared by
    // Class, Free Timer, previews and the main Sounds tab.
    val soundEnabled = soundSettings.timerSoundsEnabled
    var keepScreenAwake by remember { mutableStateOf(true) }
    val classVolumeControl = remember(context) { ClassVolumeControl(context) }
    // D156: timer volume choices remain in Android until the user changes them.
    // No restore-on-exit/dispose, and Max no longer needs a confirmation.
    var classVolumeError by remember { mutableStateOf<String?>(null) }
    // D167: ONE hardware snapshot shared by both Timers and Sounds.
    var deviceVolumes by remember(classVolumeControl) { mutableStateOf(classVolumeControl.levels()) }
    var volumeReadbackNotice by remember { mutableStateOf<String?>(null) }
    // D155: one device-volume source of truth for Class, Free and Sounds,
    // regardless of which stream the user selected. Android alone controls
    // whether the selected Media/Alarm channel can actually reach zero.
    fun syncSoundAfterTimerVolume(levels: ClassVolumeLevels) {
        if (deviceVolumes != levels) {
            volumeReadbackNotice = null
            deviceVolumes = levels
            classVolumeControl.observe(levels)
        }
        val updated = soundSettings.afterSelectedStreamVolumeChange(
            levels.selected(soundSettings.classAlertsUseAlarmVolume))
        if (updated != soundSettings) {
            saveSoundSettings(updated)
            if (soundSettings != updated)
                classVolumeError = "Volume changed, but Sound state was not saved."
        }
    }

    fun onSoundTabChange(updated: SoundSettings) {
        val selectedAlarm = updated.classAlertsUseAlarmVolume
        if (selectedAlarm != soundSettings.classAlertsUseAlarmVolume) {
            // Changing output route never changes either phone stream.
            // The Sound toggle reflects the NEW route's actual hardware level.
            val actual = classVolumeControl.levels()
            deviceVolumes = actual
            classVolumeControl.observe(actual)
            volumeReadbackNotice = null
            saveSoundSettings(updated.afterSelectedStreamVolumeChange(actual.selected(selectedAlarm)))
        } else if (updated.timerSoundsEnabled != soundSettings.timerSoundsEnabled) {
            // Sound ON/OFF has EXACTLY the same volume effect as slider/Mute.
            // Do not save a false ON/OFF when Android rejects the volume.
            runCatching {
                classVolumeControl.setSelectedSoundEnabled(
                    selectedAlarm, updated.timerSoundsEnabled)
            }.onSuccess { actual ->
                deviceVolumes = actual
                classVolumeControl.observe(actual)
                classVolumeError = null
                volumeReadbackNotice = classVolumeControl.lastWriteNotice
                saveSoundSettings(updated.afterSelectedStreamVolumeChange(
                    actual.selected(selectedAlarm)))
            }.onFailure {
                syncSoundAfterTimerVolume(classVolumeControl.levels())
                melodyError = it.message ?: "Android did not change selected volume."
            }
        } else {
            saveSoundSettings(updated)
        }
    }

    val freeTimer = remember { FreeCountdownTimer { SystemClock.elapsedRealtime() } }
    var freeTimerView by remember { mutableStateOf(freeTimer.view()) }
    var freeTimerError by remember { mutableStateOf<String?>(null) }
    // A complete scrollable human history and a private append-only diagnostic
    // report are derived from the SAME event, not separate sets of callbacks.
    val eventHistory = remember { mutableStateListOf<String>() }
    val diagnosticArchive = remember(context, presetStoreOverride) {
        if (presetStoreOverride == null) RunDiagnosticsArchive(context) else null
    }
    val classCheckpointStore = remember(context, presetStoreOverride) {
        if (presetStoreOverride == null) ClassRunCheckpointStore(context) else null
    }
    var lastClassCheckpointEpochMs by remember { mutableLongStateOf(0L) }
    var currentReport by remember { mutableStateOf<RunDiagnosticsRecorder?>(null) }
    var diagnosticError by remember { mutableStateOf<String?>(null) }
    val liveTimer = remember(playingSession) {
        playingSession?.let { session ->
            MonotonicSessionTimer(session) { SystemClock.elapsedRealtime() }
        }
    }
    val actionScope = rememberCoroutineScope()
    val latestTimer by rememberUpdatedState(liveTimer)
    var runtimeBusy by remember(liveTimer) { mutableStateOf(false) }
    var runtimeReview by remember(liveTimer) { mutableStateOf<MonotonicSessionTimer.PreparedAction?>(null) }
    var continueRecoveredV4 by remember(liveTimer) { mutableStateOf(false) }
    fun humanPhase(phase: SchedulePhase?): String = when (phase?.kind) {
        PhaseKind.POSE -> "Session" + (phase.poseNumber?.let { " $it" } ?: "")
        PhaseKind.PREPARATION -> "Preparation"
        PhaseKind.SHORT_BREAK -> "Regular Break"
        PhaseKind.SPECIAL_BREAK -> "Special Break"
        PhaseKind.SUMMARY -> "Summary"
        null -> "Class end"
    }
    fun recordClassEvent(
        source: String,
        before: TimerView?,
        after: TimerView?,
        cue: TimerCue? = null,
        beforePhases: List<SchedulePhase>? = null,
        rejectedReason: String? = null,
    ) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            .format(Date(System.currentTimeMillis()))
        val transition = if (before == null)
            " · ${humanPhase(after?.phase)}"
        else if (before.phase != after?.phase || before.status != after?.status)
            " · ${humanPhase(before.phase)} → ${humanPhase(after?.phase)}"
        else " · ${humanPhase(after?.phase)}"
        val cueNote = cue?.let {
            val label = when (it) {
                TimerCue.POSE_FINISHED -> "A"
                TimerCue.BREAK_FINISHED -> "B"
                TimerCue.SESSION_FINISHED -> "C"
                TimerCue.FREE_TIMER_FINISHED -> "Free"
            }
            " · Cue $label " + (if (soundEnabled) "requested" else "disabled")
        } ?: ""
        val result = rejectedReason?.let { " · Rejected: $it" } ?: ""
        eventHistory.add("$stamp · $source$transition$cueNote$result")
        try {
            currentReport?.event(
                action = source, before = before, after = after,
                phasesBefore = beforePhases,
                phasesAfter = liveTimer?.activePhasesSnapshot(),
                cue = cue, alertsEnabled = soundSettings.timerSoundsEnabled,
                sounds = soundSettings, rejectedReason = rejectedReason,
            )
            if (cue != null) {
                val levels = classVolumeControl.levels()
                val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                currentReport?.note("cue_environment", "cue=$cue; soundOn=${soundSettings.timerSoundsEnabled}; " +
                    "alarm=${soundSettings.classAlertsUseAlarmVolume}; media=${levels.media}/${levels.mediaMax}; " +
                    "alarmVolume=${levels.alarm}/${levels.alarmMax}; interactive=${power.isInteractive}")
            }
        } catch (failure: Exception) {
            diagnosticError = "Diagnostic report cannot be saved: " +
                (failure.message ?: "storage error")
        }
    }
    fun closeRunReport(reason: String) {
        try { currentReport?.finish(reason) }
        catch (failure: Exception) {
            diagnosticError = "Diagnostic report cannot be completed: " +
                (failure.message ?: "storage error")
        }
        currentReport = null
        // A deliberate Exit, natural finish or physical deadline ends recovery.
        try { classCheckpointStore?.clear() }
        catch (failure: Exception) {
            diagnosticError = "Could not clear old active Class checkpoint."
        }
    }
    var timerView by remember(liveTimer) { mutableStateOf(liveTimer?.view()) }

    // D156: ONE immediate Max action for Programmed/Class and Free timers.
    // It affects only the currently selected device audio channel, reads back
    // the actual level and preserves that level on every Timer exit.
    fun applySelectedVolumeMax(recordEvent: Boolean = true) {
        val useAlarm = soundSettings.classAlertsUseAlarmVolume
        runCatching {
            classVolumeControl.maxSelected(useAlarm)
        }.onSuccess { changed ->
            classVolumeError = null
            syncSoundAfterTimerVolume(changed)
            volumeReadbackNotice = classVolumeControl.lastWriteNotice
            if (recordEvent && playingSession != null) {
                recordClassEvent("Volume max: selected " +
                    (if (useAlarm) "Alarm" else "Media"), timerView, timerView)
            }
        }.onFailure {
            syncSoundAfterTimerVolume(classVolumeControl.levels())
            classVolumeError = it.message ?: "Could not set selected sound volume to Max."
        }
    }

    var wallClockMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Read-only refresh independent of timer/audio coroutine keys.
    LaunchedEffect(classVolumeControl) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        while (true) {
            syncSoundAfterTimerVolume(classVolumeControl.levels())
            delay(if (owner?.lifecycle?.currentState?.isAtLeast(
                    androidx.lifecycle.Lifecycle.State.STARTED) != false) 250L else 1_000L)
        }
    }
    // Public Android Activity API: physical buttons follow selected stream
    // while this Activity is visible, even when no cue is playing.
    val selectedAlarmRoute = soundSettings.classAlertsUseAlarmVolume
    DisposableEffect(context, selectedAlarmRoute) {
        val host = context as? Activity
        val oldStream = host?.volumeControlStream
        val route = if (selectedAlarmRoute) AudioManager.STREAM_ALARM else AudioManager.STREAM_MUSIC
        host?.volumeControlStream = route
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                host?.volumeControlStream = route
                syncSoundAfterTimerVolume(classVolumeControl.levels())
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            if (oldStream != null) host?.volumeControlStream = oldStream
        }
    }

    val hourOfDay = remember(wallClockMillis / 60_000L) {
        Calendar.getInstance().apply { timeInMillis = wallClockMillis }
            .get(Calendar.HOUR_OF_DAY)
    }
    val realClockPalette = DesignClock.resolve(designPreferences, hourOfDay)
    // The slider must preview Day on the LEFT and Night on the RIGHT,
    // regardless of the real clock. Everywhere outside Design the app still
    // follows the user's saved automatic hour, including overnight.
    val designPalette = if (activeTab == MainTab.DESIGN &&
        designPreferences.mode == com.ateliertime.domain.DesignMode.AUTO) {
        DesignClock.sliderPreview(autoPreviewHour ?: designPreferences.nightStartsAtHour)
    } else realClockPalette
    val classClockTracker = remember(liveTimer) {
        ClassClockTracker { SystemClock.elapsedRealtime() }
    }
    var classClockTimes by remember(liveTimer) { mutableStateOf(ClassClockTimes()) }
    var timerError by remember(liveTimer) { mutableStateOf<String?>(null) }
    /** Store a complete effective runtime checkpoint, never in the saved preset library. */
    fun saveActiveClassCheckpoint() {
        val timer = liveTimer ?: return
        val session = playingSession ?: return
        val id = selectedPresetId ?: return
        val start = classClockTimes.classStartEpochMs ?: return
        val deadline = classClockTimes.classEndEpochMs ?: return
        if (timer.view().status != TimerStatus.RUNNING &&
            timer.view().status != TimerStatus.PAUSED &&
            !(timer.planningMode != null && timer.view().status == TimerStatus.STOPPED)) return
        try {
            classCheckpointStore?.write(id, PresetCatalog.signature(session),
                start, deadline, timer.durableRecoverySnapshot())
            lastClassCheckpointEpochMs = System.currentTimeMillis()
        } catch (error: Exception) {
            diagnosticError = "Class recovery checkpoint was not saved: " +
                (error.message ?: "storage error")
        }
    }
    fun clearActiveClassCheckpoint() {
        try { classCheckpointStore?.clear() }
        catch (error: Exception) {
            diagnosticError = "Class recovery checkpoint could not be cleared: " +
                (error.message ?: "storage error")
        }
    }
    val activity = context as? Activity
    // D-140: system navigation belongs to the CURRENT in-app design palette,
    // not to the one-time parchment splash. This also follows AUTO by clock and
    // the Design tab's live preview without requiring an Activity restart.
    LaunchedEffect(activity, designPalette) {
        val day = designPalette == DesignPalette.DAY
        val barColor = if (day) 0xFFF7F4ED.toInt() else 0xFF304D70.toInt()
        activity?.window?.let { window ->
            // Android 15/16 3-button navigation uses the window background if
            // no bar color is drawn. Keep its backing synchronized as well.
            window.setBackgroundDrawable(ColorDrawable(barColor))
            @Suppress("DEPRECATION")
            window.navigationBarColor = barColor
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Remove the default tinted 3-button contrast scrim so the
                // app's existing full-screen Surface shows its real palette.
                window.isNavigationBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightNavigationBars = day
                isAppearanceLightStatusBars = day
            }
        }
    }
    val activeClass = timerView?.status == TimerStatus.RUNNING ||
        timerView?.status == TimerStatus.PAUSED
    val activeFree = freeTimerView.status == FreeTimerStatus.RUNNING ||
        freeTimerView.status == FreeTimerStatus.PAUSED
    // D161: Class and Free Pause episodes are tracked independently. A single
    // red dialog/beeper is shared, so simultaneous pauses cannot overlap audio.
    val pauseWarningTracker = remember { PauseWarningTracker() }
    var pauseWarning by remember { mutableStateOf(PauseWarningState()) }
    var pauseReminderMinutes by remember { mutableIntStateOf(5) }
    val classPaused = timerView?.status == TimerStatus.PAUSED
    val freePaused = freeTimerView.status == FreeTimerStatus.PAUSED
    LaunchedEffect(classPaused, freePaused, wallClockMillis / 1_000L) {
        pauseWarning = pauseWarningTracker.observe(
            classPaused, freePaused, SystemClock.elapsedRealtime(),
        )
    }
    // Repeat a short beep without a terminal timeout: ONLY dismissing the
    // dialog or leaving Pause stops it. Respect the user's actual Sound OFF.
    LaunchedEffect(pauseWarning.showing, soundEnabled,
        soundSettings.classAlertsUseAlarmVolume) {
        if (pauseWarning.showing && soundEnabled) {
            PauseWarningBeeper(soundSettings.classAlertsUseAlarmVolume).use { beeper ->
                while (true) {
                    beeper.beep()
                    delay(850L)
                }
            }
        }
    }
    DisposableEffect(activity, keepScreenAwake, activeClass, activeFree) {
        if (keepScreenAwake && (activeClass || activeFree)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    val classAlertVolumeMuted = deviceVolumes.selected(soundSettings.classAlertsUseAlarmVolume) == 0
    var helpSection by remember { mutableStateOf<Pair<String, String>?>(null) }
    var nextOpeningId by remember { mutableIntStateOf(1) }
    val opening = remember { mutableStateListOf<OpeningDraft>() }

    fun invalidate() {
        tailExtensionSeconds = 0
        showTailRecovery = false
        tailRecoveryChoice = TailRecoveryChoice.EDITOR
        ending = null
        acceptedWarning = false
        approved = null
        saveError = null
        overwriteTarget = null
    }
    // Swap the Editor button examples only. Historical domain fixtures A/B and
    // already-approved saved class signatures must NEVER change.
    fun applyA() {
        selectedPresetId = null
        name = "Example A"
        total = "180"; summary = "15"; exactSummarySeconds = null; pose = "25"
        normal = "5"; special = "15"; count = "1"
        cycle = CycleStart.POSE_FIRST
        automatic = true
        opening.clear()
        invalidate()
    }
    fun applyB() {
        selectedPresetId = null
        name = "Example B"
        total = "180"; summary = "15"; exactSummarySeconds = null; pose = "25"
        normal = "5"; special = "15"; count = "1"
        cycle = CycleStart.BREAK_FIRST
        automatic = true
        opening.clear()
        opening.add(OpeningDraft(nextOpeningId++, "4", "1", "0"))
        opening.add(OpeningDraft(nextOpeningId++, "4", "4", "5"))
        invalidate()
    }

    /** Reset only the in-memory Editor draft. Never touch saved Classes, Sounds or a running clock. */
    fun resetEditorToStart() {
        selectedPresetId = null
        name = initialEditor.name
        total = initialEditor.totalMinutes
        summary = initialEditor.summaryMinutes
        exactSummarySeconds = null
        pose = initialEditor.poseMinutes
        normal = initialEditor.normalBreakMinutes
        special = initialEditor.specialBreakMinutes
        count = initialEditor.specialCount
        cycle = initialEditor.cycleStart
        automatic = initialEditor.automaticPlacement
        manualOrdinals = initialEditor.manualOrdinals
        opening.clear()
        nextOpeningId = 1
        invalidate() // Drops old tail choice, final-pose split, warning consent and Save approval.
        showResetEditorConfirm = false
    }

    fun loadPreset(preset: StoredPreset, restored: ApprovedSession) {
        val rules = preset.rules
        selectedPresetId = preset.id
        name = preset.title
        total = (rules.totalSeconds / 60).toString()
        summary = (rules.summarySeconds / 60).toString()
        exactSummarySeconds = rules.summarySeconds.takeIf { it % 60 != 0 }
        pose = (rules.poseSeconds / 60).toString()
        normal = (rules.shortBreakSeconds / 60).toString()
        special = (rules.specialBreakSeconds / 60).toString()
        count = rules.specialBreakCount.toString()
        cycle = rules.cycleStart
        automatic = rules.placement.automatic
        manualOrdinals = rules.placement.breakOrdinals.joinToString(",")
        opening.clear()
        rules.openingGroups.forEach {
            opening.add(OpeningDraft(nextOpeningId++,
                it.count.toString(), (it.poseSeconds / 60).toString(),
                it.breakAfterSeconds?.div(60)?.toString(),
                originalGroupId = it.id))
        }
        tailExtensionSeconds = rules.tailPoseExtensionSeconds
        showTailRecovery = false
        tailRecoveryChoice = TailRecoveryChoice.EDITOR
        ending = preset.ending
        acceptedWarning = preset.acknowledgedRestWarnings
        approved = restored
    }

    val draftInput = remember(name, total, summary, pose, normal, special, count,
        opening.toList(), cycle, automatic, manualOrdinals, tailExtensionSeconds, exactSummarySeconds) {
        runCatching {
            EditorInput(name, total, summary, pose, normal, special, count,
                opening.toList(), cycle, automatic, manualOrdinals,
                exactTailExtensionSeconds = tailExtensionSeconds, exactSummarySeconds = exactSummarySeconds).toRules()
        }
    }
    val parseError = if (approved == null) draftInput.exceptionOrNull()?.message else null
    val draftRules = draftInput.getOrNull()
    val savedApproval = approved
    // A saved, unchanged approval is shown verbatim; only changed drafts solve.
    val planningMutex = remember { Mutex() }
    val showTiming = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    var editorTiming by remember { mutableStateOf("") }
    val draftKey = draftRules?.copy(name = "") to ending
    val computed by produceState<Pair<Pair<SessionRules?, FinalPoseChoice?>, ScheduleCandidate>?>(null,
        draftKey, savedApproval) {
        value = null
        if (savedApproval == null && draftRules != null) {
            var timing = ""
            val proposal = planningMutex.withLock {
                withContext(Dispatchers.Default) {
                    V4Planning.measured("Editor", { timing = it }) {
                        V4Planning.editor(draftRules, draftKey.second)
                    }
                }
            }
            editorTiming = timing
            value = draftKey to proposal
        }
    }
    val unselectedCandidate = savedApproval?.let { existing ->
        val regular = existing.phases.filter { it.poseSource == PoseSource.REGULAR }
        ScheduleCandidate(existing.rules, existing.phases, existing.acknowledgedWarnings,
            regular.any { it.durationSeconds != existing.rules.poseSeconds },
            regular.size >= 2, existing.selectedChoice, planningVersion = existing.planningVersion)
    } ?: computed?.takeIf { it.first == draftKey }?.second?.let { p ->
        if (draftRules == null || p.rules == draftRules) p else
            ScheduleCandidate(draftRules, p.phases, p.issues, p.finalPoseIsShort,
                p.canSplitFinalTwo, p.selectedChoice, p.tailBreakRemainder, p.planningVersion, p.planningChoices)
    }
    var editorPlanningChoice by remember(draftKey, computed, savedApproval) {
        mutableStateOf<PlanningChoice?>(null)
    }
    val candidate = unselectedCandidate?.let { proposed ->
        editorPlanningChoice?.takeIf { it in proposed.planningChoices }?.let {
            proposed.choosePlanningOption(it)
        } ?: proposed
    }

    // Run starts only AFTER explicit end-clock approval. Never auto-start
    // while the approval dialog is visible or after its cancellation.
    LaunchedEffect(liveTimer, launchRunRequested, restoringCheckpoint) {
        val clock = liveTimer
        val recovery = restoringCheckpoint
        if (clock != null && recovery != null) {
            try {
                val session = playingSession
                    ?: throw IllegalStateException("Missing selected recovery Class.")
                check(PresetCatalog.signature(session) == recovery.presetSignature) {
                    "The saved Class was changed after the interrupted Run."
                }
                val nowEpoch = System.currentTimeMillis()
                check(recovery.eligibleFor(recovery.presetId,
                    recovery.presetSignature, nowEpoch)) {
                    "The original Class date/end time has passed."
                }
                val shift = recovery.clockShift(nowEpoch,
                    SystemClock.elapsedRealtime(),
                    classCheckpointStore?.bootCount() ?: -1)
                val view = clock.restoreRecovery(recovery.timer, shift)
                classClockTimes = classClockTracker.recoverClass(view,
                    recovery.classStartEpochMs, recovery.classDeadlineEpochMs, nowEpoch)
                currentReport = runCatching {
                    diagnosticArchive?.begin(session, recovery.classStartEpochMs,
                        recovery.classDeadlineEpochMs, soundSettings, soundEnabled)
                }.getOrNull()
                runCatching {
                    currentReport?.note("recovery",
                        "Class resumed after interruption at " + nowEpoch)
                }
                eventHistory.clear()
                recordClassEvent("Recovered after interruption", null, view,
                    beforePhases = session.phases)
                timerView = view
                timerError = null
                runApprovalError = null
                saveActiveClassCheckpoint()
                continueRecoveredV4 = clock.planningMode != null &&
                    view.status in listOf(TimerStatus.PAUSED,TimerStatus.STOPPED)
                // No start check and no missed session/break melodies on recovery.
            } catch (error: Exception) {
                playingSession = null
                timerView = null
                runApprovalError = "Cannot safely continue previous Class: " +
                    (error.message ?: "invalid checkpoint") +
                    ". Start a new Run instead."
                activeTab = MainTab.TIMER
            } finally {
                restoringCheckpoint = null
            }
        }
        if (clock != null && launchRunRequested) {
            try {
                val startEpochMs = System.currentTimeMillis()
                val selectedTarget = runStartTargetEpochMs
                    ?: throw IllegalArgumentException("No confirmed Class finish time.")
                val session = playingSession
                    ?: throw IllegalArgumentException("No approved Class selected.")
                // The calculated finish keeps advancing while approval is open.
                // Recompute it at the actual physical start for ALL Class shapes.
                val target = if (runFollowSuggestedFinish)
                    RunEndTimePlanner.suggestedEndEpochMs(session, startEpochMs)
                else selectedTarget
                // Re-evaluate at ACTUAL start, not button press, to keep the
                // accepted wall-clock deadline after UI/scheduling latency.
                val mode = requireNotNull(runStartMode)
                val confirmed = requireNotNull(runStartPlan)
                val actualSeconds = (target - startEpochMs) / 1000L
                require(actualSeconds == confirmed.adjustedDurationSeconds.toLong()) {
                    "Class finish changed after the preview. Confirm the updated plan."
                }
                val actualPlan = confirmed
                require(actualPlan.adjusted.requiredApprovals.isEmpty() || runStartRestAcknowledged) {
                    "Approve the exceptions returned with this Run proposal."
                }
                val view = clock.start(actualPlan.correctionSeconds,
                    physicalDurationMillis = target - startEpochMs, mode = mode,
                    approvedPlan = actualPlan.adjusted,
                    acknowledgeExactApprovals = runStartRestAcknowledged)
                eventHistory.clear()
                diagnosticError = null
                // Store by immutable preset ID only after the timer starts.
                selectedPresetId?.let { id ->
                    if (!modePreferences.edit().putString(id, mode.name).commit())
                        diagnosticError = "Could not save the planning mode preference."
                }
                // D165: only a confirmed NEW Class resets these defaults.
                // Resume, process recovery and Free Timer start never force Max.
                keepScreenAwake = true
                val volumesBeforeStartMax = classVolumeControl.levels()
                applySelectedVolumeMax(recordEvent = false)
                classClockTimes = classClockTracker.newClass(view, startEpochMs, target)
                currentReport = try {
                    diagnosticArchive?.begin(session, startEpochMs, target,
                        soundSettings, soundSettings.timerSoundsEnabled)
                } catch (failure: Exception) {
                    diagnosticError = "Could not create Run diagnostic report: " +
                        (failure.message ?: "storage error")
                    null
                }
                // Capture an initial Run-end adjustment as a real plan revision.
                // The approved Editor plan is already in run_start; the event
                // records the actual runtime plan whenever those differ.
                recordClassEvent("Start", null, view,
                    beforePhases = session.phases)
                runCatching {
                    val levels = classVolumeControl.levels()
                    currentReport?.note("class_start_defaults",
                        "awake=true; alarm=${soundSettings.classAlertsUseAlarmVolume}; " +
                        "mediaBefore=${volumesBeforeStartMax.media}; alarmBefore=${volumesBeforeStartMax.alarm}; " +
                        "media=${levels.media}/${levels.mediaMax}; alarmVolume=${levels.alarm}/${levels.alarmMax}; " +
                        "mediaMin=${levels.mediaMin}; alarmMin=${levels.alarmMin}; " +
                        "soundOn=${soundSettings.timerSoundsEnabled}; volumeError=$classVolumeError; readbackNotice=$volumeReadbackNotice")
                    if (runStartRestAcknowledged)
                        currentReport?.note("rest_warning_acknowledged", "Initial finish")
                    Unit
                }
                timerView = view
                timerError = null
                saveActiveClassCheckpoint()
                // D-144: a quiet, short three-note sound/volume indicator
                // starts ONLY with a user-confirmed Class, never at splash.
                if (soundSettings.timerSoundsEnabled) {
                    val runReport = currentReport
                    melodyPlayer.playClassStartCheck(
                        useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                        onDiagnostic = { message ->
                            runCatching { runReport?.note("audio_trace_opening", message) }
                        },
                    ) { message ->
                        melodyError = message
                        timerError = message
                        try { runReport?.note("opening_audio_check_failed", message) }
                        catch (ignored: Exception) { diagnosticError = "Audio check error not logged." }
                    }
                }
            } catch (error: IllegalArgumentException) {
                val session = playingSession
                val presetId = selectedPresetId
                if (session != null && presetId != null) {
                    pendingRunApproval = PendingRunApproval(presetId, session)
                    runApprovalError = error.message ?: "Choose another finish time."
                }
                playingSession = null
            } finally {
                launchRunRequested = false
                runStartTargetEpochMs = null
                runFollowSuggestedFinish = false
                runStartRestAcknowledged = false
                runStartMode = null
                runStartPlan = null
            }
        }
    }

    // Existing private diagnostic report, only on changes (not every poll).
    LaunchedEffect(deviceVolumes, soundSettings.classAlertsUseAlarmVolume) {
        val actual = deviceVolumes
        runCatching {
            currentReport?.note("volume_readback",
                "selectedAlarm=${soundSettings.classAlertsUseAlarmVolume}; " +
                "media=${actual.media}/${actual.mediaMax}; mediaMin=${actual.mediaMin}; " +
                "alarm=${actual.alarm}/${actual.alarmMax}; alarmMin=${actual.alarmMin}; " +
                "notice=$volumeReadbackNotice")
        }
    }

    LaunchedEffect(soundSettings, soundEnabled) {
        // Settings changed DURING a Run belong in BOTH representations.
        // The detailed file receives the full sanitized settings snapshot.
        if (currentReport != null) {
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(Date(System.currentTimeMillis()))
            eventHistory.add("$stamp · Sound settings changed")
            try { currentReport?.soundChange(soundSettings, soundEnabled) }
            catch (failure: Exception) {
                diagnosticError = "Could not save sound setting change."
            }
        }
    }

    // D-149: Sound OFF is immediate, even if a long Custom cue or preview
    // is already playing. This applies to both Class and Free players.
    LaunchedEffect(soundEnabled) {
        if (!soundEnabled) {
            melodyPlayer.stop()
            freeMelodyPlayer.stop()
        }
    }

    LaunchedEffect(liveTimer, freeTimer, soundSettings, soundEnabled) {
        var previousTick = SystemClock.elapsedRealtime()
        var previousUptime = SystemClock.uptimeMillis()
        val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        var previousInteractive = power.isInteractive
        var previousLocked = keyguard.isKeyguardLocked
        while (true) {
            ClassNotificationTaskService.heartbeat()
            val tickMono = SystemClock.elapsedRealtime()
            val tickUptime = SystemClock.uptimeMillis()
            val gap = tickMono - previousTick
            val sleep = (gap - (tickUptime - previousUptime)).coerceAtLeast(0L)
            val interactive = power.isInteractive
            val locked = keyguard.isKeyguardLocked
            if (gap > 2_000L || interactive != previousInteractive || locked != previousLocked) {
                runCatching { currentReport?.note("timer_environment", "gapMs=$gap; cpuSleepEstimateMs=$sleep; " +
                    "interactive=$interactive; keyguardLocked=$locked; idle=${power.isDeviceIdleMode}; " +
                    ClassNotificationTaskService.diagnostics()) }
            }
            previousTick = tickMono
            previousUptime = tickUptime
            previousInteractive = interactive
            previousLocked = locked
            val nowEpochMs = System.currentTimeMillis()
            wallClockMillis = nowEpochMs
            val clock = liveTimer
            if (clock != null) {
                // Physical Class deadline is immutable. If a long Pause or
                // uncompensated Next leaves virtual phases, finish exactly
                // when the originally approved wall-time deadline is reached.
                val before = clock.view()
                val phasesBefore = clock.activePhasesSnapshot()
                val deadlineReached = classClockTracker.hasReachedClassDeadline(nowEpochMs) &&
                    (before.status == TimerStatus.RUNNING ||
                        before.status == TimerStatus.PAUSED)
                val tick = if (deadlineReached) clock.finishAtDeadline()
                    else clock.update()
                // view() already reflects elapsed time; compare the last published
                // phase as well to make a late/suppressed transition visible.
                if (!deadlineReached) clock.lastSuppressedCueReason?.let { reason ->
                    runCatching { currentReport?.note("cue_suppressed", reason + "; " +
                        ClassNotificationTaskService.diagnostics()) }
                }
                if (timerView?.phase?.id != tick.view.phase?.id ||
                    before.phase?.id != tick.view.phase?.id ||
                    before.status != tick.view.status || tick.cue != null) {
                    recordClassEvent(if (deadlineReached) "Deadline" else "Automatic",
                        before, tick.view, tick.cue, beforePhases = phasesBefore)
                }
                timerView = tick.view
                classClockTimes = classClockTracker.observe(tick.view, nowEpochMs)
                classStatusNotification.update(
                    playingSession?.rules?.name ?: "Class",
                    tick.view,
                    classClockTimes.classRemainingSeconds ?: tick.view.totalRemainingSeconds,
                    nowEpochMs,
                    playingSession?.rules,
                    cueTailMs = if (tick.view.status == TimerStatus.FINISHED && soundEnabled && tick.cue != null)
                        TimerWakePolicy.cueTailMs(soundSettings.secondsFor(tick.cue)) else 0L,
                )
                if ((tick.view.status == TimerStatus.RUNNING ||
                    tick.view.status == TimerStatus.PAUSED) &&
                    nowEpochMs - lastClassCheckpointEpochMs >= 5_000L) {
                    saveActiveClassCheckpoint()
                }
                if (soundEnabled && tick.cue != null) {
                    // Capture the recorder for an asynchronous audio error:
                    // the Run may have finished by the time playback fails.
                    val cueReport = currentReport
                    melodyPlayer.play(soundSettings.soundFor(tick.cue),
                        soundSettings.secondsFor(tick.cue),
                        useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                        playbackVolumePercent =
                            soundSettings.playbackVolumePercentFor(tick.cue),
                        onDiagnostic = { detail ->
                            runCatching { cueReport?.note("audio_trace_${tick.cue}", detail) }
                        }) { message ->
                        melodyError = message
                        timerError = message
                        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                            .format(Date(System.currentTimeMillis()))
                        eventHistory.add("$stamp · Audio error · $message")
                        try { cueReport?.note("audio_error", message) }
                        catch (ignored: Exception) {
                            diagnosticError = "Could not persist audio error."
                        }
                    }
                }
                if (tick.view.status == TimerStatus.FINISHED) {
                    closeRunReport(if (deadlineReached) "deadline" else "natural_finish")
                    classStatusNotification.clear()
                    // Return to Timer's saved-class HOME once the class ends.
                    playingSession = null
                    activeTab = MainTab.TIMER
                }
            }
            val freeTick = freeTimer.update()
            freeTimerView = freeTick.view
            freeStatusNotification.update(freeTick.view, nowEpochMs,
                cueTailMs = if (freeTick.completedNow && soundEnabled)
                    TimerWakePolicy.cueTailMs(soundSettings.secondsFor(TimerCue.FREE_TIMER_FINISHED)) else 0L)
            if (freeTick.completedNow && soundEnabled) {
                freeMelodyPlayer.play(
                    soundSettings.soundFor(TimerCue.FREE_TIMER_FINISHED),
                    soundSettings.secondsFor(TimerCue.FREE_TIMER_FINISHED),
                    useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                    playbackVolumePercent = soundSettings.playbackVolumePercentFor(
                        TimerCue.FREE_TIMER_FINISHED),
                ) { message -> freeTimerError = message }
            }
            delay(200)
        }
    }

    fun timerAction(block: () -> TimerView) {
        val before = liveTimer?.view()
        val phasesBefore = liveTimer?.activePhasesSnapshot()
        val source = if (before?.status == TimerStatus.RUNNING) "Pause" else "Resume"
        try {
            val updated = block()
            recordClassEvent(source, before, updated, beforePhases = phasesBefore)
            timerView = updated
            classClockTimes = classClockTracker.observe(updated, System.currentTimeMillis())
            timerError = null
            saveActiveClassCheckpoint()
        } catch (review: RuntimeReviewRequired) {
            throw review
        } catch (error: IllegalArgumentException) {
            timerError = error.message ?: "Cannot fit the interruption into the final Sessions."
            recordClassEvent(source, before, liveTimer?.view(), beforePhases = phasesBefore,
                rejectedReason = timerError)
        } catch (error: IllegalStateException) {
            timerError = error.message ?: "Cannot change a Session that has already started."
            recordClassEvent(source, before, liveTimer?.view(), beforePhases = phasesBefore,
                rejectedReason = timerError)
        }
    }

    /** The diagnostic report must never turn an otherwise legal Timer action into a failure. */
    fun runTimedCue(
        restartCurrentSegment: Boolean = false,
        repeatedPrevious: Boolean = false,
        advancedByNext: Boolean = false,
        action: () -> TimerTick,
    ) {
        val source = when {
            repeatedPrevious -> "Repeat Last"
            restartCurrentSegment -> "Restart"
            else -> "Next"
        }
        val before = liveTimer?.view()
        val phasesBefore = liveTimer?.activePhasesSnapshot()
        try {
            val event = action()
            recordClassEvent(source, before, event.view, event.cue,
                beforePhases = phasesBefore)
            timerView = event.view
            val nowEpochMs = System.currentTimeMillis()
            classClockTimes = if (restartCurrentSegment || repeatedPrevious) {
                classClockTracker.restartCurrentSegment(event.view, nowEpochMs)
            } else if (advancedByNext) {
                classClockTracker.afterNext(event.view, nowEpochMs)
            } else {
                classClockTracker.observe(event.view, nowEpochMs)
            }
            timerError = null
            saveActiveClassCheckpoint()
            if (soundEnabled && event.cue != null) {
                val cueReport = currentReport
                melodyPlayer.play(soundSettings.soundFor(event.cue),
                    soundSettings.secondsFor(event.cue),
                    useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                    playbackVolumePercent =
                        soundSettings.playbackVolumePercentFor(event.cue),
                    onDiagnostic = { detail ->
                        runCatching { cueReport?.note("audio_trace_${event.cue}", detail) }
                    }) { error ->
                    melodyError = error
                    val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                        .format(Date(System.currentTimeMillis()))
                    eventHistory.add("$stamp · Audio error · $error")
                    try { cueReport?.note("audio_error", error) }
                    catch (ignored: Exception) { diagnosticError = "Audio error not logged." }
                }
            }
            if (event.view.status == TimerStatus.FINISHED) {
                closeRunReport("natural_finish")
                classStatusNotification.clear(if (soundEnabled && event.cue != null)
                    TimerWakePolicy.cueTailMs(soundSettings.secondsFor(event.cue)) else 0L)
                playingSession = null
                activeTab = MainTab.TIMER
            }
        } catch (review: RuntimeReviewRequired) {
            throw review
        } catch (error: IllegalArgumentException) {
            timerError = error.message ?: "The final Sessions cannot absorb this change."
            recordClassEvent(source, before, liveTimer?.view(), beforePhases = phasesBefore,
                rejectedReason = timerError)
        } catch (error: IllegalStateException) {
            timerError = error.message ?: "This phase cannot be skipped safely."
            recordClassEvent(source, before, liveTimer?.view(), beforePhases = phasesBefore,
                rejectedReason = timerError)
        }
    }

    /** All V4 action entry points use the existing timer owner and its
     * diagnostic/audio/checkpoint callbacks. Only the immutable proposal
     * calculation runs on the worker. */
    fun commitRuntime(owner: MonotonicSessionTimer, prepared: MonotonicSessionTimer.PreparedAction,
                      approval: RuntimeApproval? = null) {
        if (latestTimer !== owner) return
        runtimeReview = null
        try {
            when (prepared.capture.request.kind) {
                RuntimeActionKind.RESUME -> timerAction { owner.commitAction(prepared,approval).view }
                RuntimeActionKind.NEXT -> runTimedCue(advancedByNext = true) { owner.commitAction(prepared,approval) }
                RuntimeActionKind.RESTART -> runTimedCue(restartCurrentSegment = true) { owner.commitAction(prepared,approval) }
                RuntimeActionKind.REPEAT_LAST -> runTimedCue(repeatedPrevious = true) { owner.commitAction(prepared,approval) }
            }
        } catch (required: RuntimeReviewRequired) {
            runtimeReview = owner.refreshedAction(prepared,required.review)
        }
    }

    fun dispatchRuntime(owner: MonotonicSessionTimer, request: RuntimeActionRequest) {
        if (runtimeBusy || runtimeReview != null || latestTimer !== owner) return
        val capture = runCatching { owner.captureAction(request) }.getOrElse {
            timerError = it.message ?: "Action no longer available."; return
        }
        runtimeBusy = true
        timerError = null
        actionScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    runCatching { owner.calculateAction(capture) }
                }
                if (latestTimer !== owner) return@launch
                val prepared = result.getOrElse {
                    timerError = it.message ?: "Unable to calculate action."
                    return@launch
                }
                if (prepared.review != null) runtimeReview = prepared
                else commitRuntime(owner,prepared)
            } finally {
                if (latestTimer === owner) runtimeBusy = false
            }
        }
    }

    LaunchedEffect(continueRecoveredV4,liveTimer) {
        if (continueRecoveredV4 && liveTimer != null) {
            continueRecoveredV4 = false
            dispatchRuntime(liveTimer,RuntimeActionRequest(RuntimeActionKind.RESUME))
        }
    }

    fun finalSave(overwriteId: String?) {
        val current = candidate ?: return
        try {
            val exact = engine.approve(current, acknowledgeWarnings = acceptedWarning)
            val record = catalog.save(exact, name, overwriteId = overwriteId)
            selectedPresetId = record.id
            approved = catalog.open(record.id)
            overwriteTarget = null
            saveError = null
            libraryRevision += 1
            // The Timer tab is the home for saved classes, not an auto-run screen.
            activeTab = MainTab.TIMER
        } catch (failure: Exception) {
            saveError = failure.message ?: "The class could not be saved."
        }
    }

    fun requestFinalSave() {
        try {
            val id = ClassSaveTarget.existingId(catalog.state().entries, name)
            val existing = catalog.state().entries.firstOrNull { it.id == id }
            if (existing == null) finalSave(null)
            else overwriteTarget = existing
        } catch (failure: Exception) {
            saveError = failure.message ?: "Cannot read saved classes."
        }
    }

    // Keep the tab bar BELOW Android status icons/notch and content ABOVE
    // gesture navigation in edge-to-edge mode. All tabs share these insets.
    AtelierDesignTheme(designPalette) {
    // A plain Column does NOT set Material3 LocalContentColor; text outside
    // Cards inherited the Android default (black) even on Night. Surface
    // supplies the correct onBackground color for all root sections.
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        // All six destinations remain visible. Longer labels get enough of the
        // available width; a fixed 46dp box with inherited bodyLarge lineHeight
        // clipped two-line titles on the actual Samsung phone. Supply an
        // explicit lineHeight and breathing room for font scaling.
        // LTR is intentional even when the device uses a Hebrew locale.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // Keep the accepted compact layout under normal font scaling.
            // At large text settings allow horizontal tab scrolling instead
            // of shrinking readable labels to unusable font sizes.
            val largeNavigationText = LocalDensity.current.fontScale >= 1.3f
            Row(modifier = Modifier.fillMaxWidth().then(
                if (largeNavigationText) Modifier.horizontalScroll(rememberScrollState())
                else Modifier
            )) {
                MainTab.entries.forEach { tab ->
                    val label = when (tab) {
                        MainTab.EDITOR -> "Editor"
                        MainTab.TIMER -> "Programed Timer"
                        MainTab.FREE_TIMER -> "Free Timer"
                        MainTab.SOUNDS -> "Sound"
                        MainTab.DESIGN -> "Design"
                        MainTab.ABOUT -> "About"
                    }
                    val selected = activeTab == tab
                    val selectedColor = if (atelierNightActive()) Color.White
                        else MaterialTheme.colorScheme.primary
                    val contentColor = if (selected) selectedColor
                        else if (atelierNightActive()) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    val tabWeight = when (tab) {
                        MainTab.TIMER -> 1.60f
                        MainTab.FREE_TIMER -> 1.10f
                        MainTab.EDITOR, MainTab.DESIGN -> 0.85f
                        MainTab.SOUNDS, MainTab.ABOUT -> 0.80f
                    }
                    Column(
                        modifier = (if (largeNavigationText) Modifier.widthIn(min = 104.dp)
                            else Modifier.weight(tabWeight))
                            .testTag("top-tab-$label").selectable(
                            selected = selected, onClick = { activeTab = tab },
                            role = Role.Tab,
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center) {
                            val displayLabel = when (tab) {
                                MainTab.TIMER -> "Programed\nTimer"
                                MainTab.FREE_TIMER -> "Free\nTimer"
                                else -> label
                            }
                            if (largeNavigationText) {
                                Text(displayLabel, color = contentColor,
                                    modifier = Modifier.fillMaxWidth(),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2, softWrap = true,
                                    textAlign = TextAlign.Center)
                            } else {
                                Text(displayLabel, color = contentColor,
                                    modifier = Modifier.fillMaxWidth(),
                                    lineHeight = 14.sp,
                                    autoSize = TextAutoSize.StepBased(
                                        minFontSize = 8.sp, maxFontSize = 11.sp,
                                        stepSize = 0.5.sp,
                                    ),
                                    maxLines = 2, softWrap = false,
                                    textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Visible)
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(
                            if (selected) selectedColor else Color.Transparent))
                    }
                }
            }
        }
        when (activeTab) {
            MainTab.DESIGN -> DesignSettingsPanel(
                settings = designPreferences,
                currentPalette = designPalette,
                currentClockMillis = wallClockMillis,
                onPreviewHourChange = { autoPreviewHour = it },
                onChange = { updated ->
                    designPreferences = updated
                    designStore.save(updated)
                    autoPreviewHour = null
                },
            )
            MainTab.ABOUT -> AtelierAboutPanel()
            MainTab.FREE_TIMER -> Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Free timer", style = MaterialTheme.typography.headlineSmall)
                // Class and Free share the selected-stream slider, immediate Max
                // and Mute; volume never automatically reverts on exit.
                val freeVolumes = deviceVolumes
                RunningClassQuickControls(
                    containerTag = "free_timer_quick_controls",
                    keepScreenAwake = keepScreenAwake,
                    onKeepScreenAwakeChange = { keepScreenAwake = it },
                    selectedVolumePercent = if (soundSettings.classAlertsUseAlarmVolume)
                        freeVolumes.alarmPercent() else freeVolumes.mediaPercent(),
                    useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                    showZeroVolumeWarning = classAlertVolumeMuted,
                    onSelectedVolumeChange = { percent ->
                        runCatching {
                            if (soundSettings.classAlertsUseAlarmVolume)
                                classVolumeControl.setAlarmPercent(percent)
                            else classVolumeControl.setMediaPercent(percent)
                        }.onSuccess { changed ->
                            classVolumeError = null
                            syncSoundAfterTimerVolume(changed)
                            volumeReadbackNotice = classVolumeControl.lastWriteNotice
                        }.onFailure {
                            syncSoundAfterTimerVolume(classVolumeControl.levels())
                            classVolumeError = it.message ?:
                                "Could not adjust selected sound volume."
                        }
                    },
                    onVolumeMax = { applySelectedVolumeMax() },
                    onSoundsOff = {
                        runCatching {
                            classVolumeControl.muteSelected(
                                soundSettings.classAlertsUseAlarmVolume)
                        }.onSuccess { changed ->
                            classVolumeError = null
                            syncSoundAfterTimerVolume(changed)
                            volumeReadbackNotice = classVolumeControl.lastWriteNotice
                        }.onFailure {
                            syncSoundAfterTimerVolume(classVolumeControl.levels())
                            classVolumeError = it.message ?:
                                "Could not mute selected sound volume."
                        }
                    },
                )
                (classVolumeError ?: volumeReadbackNotice)?.let {
                    Text(it, color = atelierErrorTextColor())
                }
                FreeCountdownSection(
                    view = freeTimerView,
                    onStart = { hours, minutes, seconds ->
                        requestClassStatusNotificationPermission()
                        freeMelodyPlayer.stop()
                        runCatching { freeTimer.start(hours, minutes, seconds) }
                            .onSuccess {
                                freeTimerView = it
                                freeStatusNotification.update(it, System.currentTimeMillis())
                                freeTimerError = null
                            }
                            .onFailure { freeTimerError = it.message }
                    },
                    onPauseResume = {
                        freeTimerView = if (freeTimerView.status == FreeTimerStatus.RUNNING)
                            freeTimer.pause() else freeTimer.resume()
                        freeStatusNotification.update(freeTimerView, System.currentTimeMillis())
                    },
                    onExit = {
                        freeMelodyPlayer.stop()
                        freeTimerView = freeTimer.exit()
                        freeStatusNotification.clear()
                        // Also cancel an already-finishing cue tail on explicit Exit.
                        ClassNotificationTaskService.dismissFree(context)
                        freeTimerError = null
                    },
                )
                freeTimerError?.let { Text(it, color = atelierErrorTextColor()) }
            }
            MainTab.EDITOR -> Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Class editor", style = MaterialTheme.typography.headlineMedium)
        // D-143: one compact row, Reset first with a distinct Day/Night-safe background.
        Row(modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AtelierButton(
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier.weight(1.2f).testTag("editor_reset_button"),
                onClick = { showResetEditorConfirm = true },
            ) { Text("Reset Editor", maxLines = 1,
                style = MaterialTheme.typography.labelMedium) }
            AtelierOutlinedButton(
                colors = atelierOutlinedColors(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).testTag("editor_example_a_button"),
                onClick = { applyA() },
            ) { Text("Example A", maxLines = 1,
                style = MaterialTheme.typography.labelMedium) }
            AtelierOutlinedButton(
                colors = atelierOutlinedColors(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).testTag("editor_example_b_button"),
                onClick = { applyB() },
            ) { Text("Example B", maxLines = 1,
                style = MaterialTheme.typography.labelMedium) }
        }
        OutlinedTextField(colors = atelierInputColors(),
            value = name, onValueChange = { name = it; invalidate() },
            label = { Text("Class title") }, modifier = Modifier.fillMaxWidth()
                .testTag("editor_class_title"),
            singleLine = true,
        )
        AdaptiveMinuteInputPair(
            "Total class duration (min)", total, { total = it; invalidate() },
            "End-of-class summary (min)", summary, { summary = it; exactSummarySeconds = null; invalidate() },
        )
        exactSummarySeconds?.let { seconds ->
            Text("Exact Summary selected: ${seconds / 60} min ${seconds % 60} sec",
                style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Opening session groups", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f))
            AtelierTextButton(colors = atelierTextColors(), onClick = {
                helpSection = "Opening session groups" to
                    "Each group is an ordered set of equal-duration opening sessions. " +
                    "Every group has a configurable break after it. Zero minutes is allowed " +
                    "between groups; the last group requires at least one minute. " +
                    "A break-first regular cycle can share its initial break with the " +
                    "last group's configured rest, so it is not counted twice."
            }) { Text("Help") }
        }
        if (opening.isNotEmpty()) {
            Text("A $EDITOR_PREPARATION_SECONDS-second preparation phase is included between consecutive Sessions " +
                "inside each opening group. These seconds are already included in " +
                "the Editor timeline and do not extend the Class finish.",
                style = MaterialTheme.typography.bodySmall)
        }
        opening.toList().forEachIndexed { index, group ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Opening session group " + (index + 1), modifier = Modifier.weight(1f))
                AtelierTextButton(colors = atelierTextColors(), onClick = {
                    helpSection = "Opening session group " + (index + 1) to
                        "Number of sessions means how many consecutive work sessions this group contains. " +
                        "Each session duration sets the time of one work session in minutes. " +
                        "Set Break after group to 0 for no break between opening groups. " +
                        "The last group requires at least 1 minute of rest. If it equals " +
                        "the initial regular break, only one break occurs."
                }) { Text("Help") }
            }
            AdaptiveMinuteInputPair(
                "Number of sessions", group.count, {
                    opening[index] = group.copy(count = it); invalidate()
                },
                "Each session duration (min)", group.minutes, {
                    opening[index] = group.copy(minutes = it); invalidate()
                },
            )
            MinuteInput(
                "Break after group (min)" +
                    if (index == opening.lastIndex) " · required" else " · 0 allowed",
                group.breakAfterMinutes ?: if (
                    index == opening.lastIndex && cycle == CycleStart.BREAK_FIRST
                ) normal else "0",
                { opening[index] = group.copy(breakAfterMinutes = it); invalidate() },
                Modifier.fillMaxWidth(),
            )
            if (group.breakAfterMinutes == null) {
                Text(
                    "Legacy saved group: this value is a display suggestion. " +
                        "Edit the break field to apply the new rule.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierTextButton(colors = atelierTextColors(), onClick = {
                    if (index > 0) {
                        opening[index] = opening[index - 1].also { opening[index - 1] = group }
                        invalidate()
                    }
                }, enabled = index > 0) { Text("Up") }
                AtelierTextButton(colors = atelierTextColors(), onClick = {
                    if (index < opening.lastIndex) {
                        opening[index] = opening[index + 1].also { opening[index + 1] = group }
                        invalidate()
                    }
                }, enabled = index < opening.lastIndex) { Text("Down") }
                AtelierTextButton(colors = atelierTextColors(), onClick = { opening.removeAt(index); invalidate() }) {
                    Text("Remove")
                }
            }
        }
        AtelierOutlinedButton(colors = atelierOutlinedColors(), onClick = {
            opening.add(OpeningDraft(nextOpeningId++, breakAfterMinutes = normal)); invalidate()
        }) { Text("Add opening session group") }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Regular sessions", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f))
            AtelierTextButton(colors = atelierTextColors(), onClick = {
                helpSection = "Regular sessions" to
                    "One repeating work session lasts the configured number of minutes. " +
                    "It is separate from regular and special break settings."
            }) { Text("Help") }
        }
        MinuteInput("Regular session duration (min)", pose,
            { pose = it; invalidate() }, Modifier.fillMaxWidth())

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Regular breaks", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f))
            AtelierTextButton(colors = atelierTextColors(), onClick = {
                helpSection = "Regular breaks" to
                    "Regular breaks repeat between work sessions. Set their normal duration " +
                    "here, independently of special-break duration and placement. " +
                    "An opening-group break is configured next to its opening group."
            }) { Text("Help") }
        }
        MinuteInput("Regular break duration (min)", normal,
            { normal = it; invalidate() }, Modifier.fillMaxWidth())
        Text("Standard repeating order", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierFilterChip(colors = atelierChipColors(), 
                selected = cycle == CycleStart.POSE_FIRST,
                onClick = { cycle = CycleStart.POSE_FIRST; invalidate() },
                label = { Text("Session first") },
            )
            AtelierFilterChip(colors = atelierChipColors(), 
                selected = cycle == CycleStart.BREAK_FIRST,
                onClick = { cycle = CycleStart.BREAK_FIRST; invalidate() },
                label = { Text("Break first") },
            )
        }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Special breaks", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f))
            AtelierTextButton(colors = atelierTextColors(), onClick = {
                helpSection = "Special breaks" to
                    "Special breaks REPLACE selected numbered regular breaks; they are " +
                    "not extra breaks. Choose their own duration, count and automatic " +
                    "or manual placement. Manual positions refer only to numbered " +
                    "regular-break slots, not opening-group rests. While running, " +
                    "automatic special breaks can move to a future regular-break " +
                    "slot after Next to keep their centers near the physical Class " +
                    "midpoint (or evenly spaced for several). An already-started " +
                    "Break or a manually placed Break is never moved."
            }) { Text("Help") }
        }
        AdaptiveMinuteInputPair(
            "Special break duration (min)", special, { special = it; invalidate() },
            "Number of special breaks", count, { count = it; invalidate() },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Place special breaks automatically", modifier = Modifier.weight(1f))
            AtelierOnOffButton(
                checked = automatic,
                onCheckedChange = { automatic = it; invalidate() },
                modifier = Modifier.testTag("editor_auto_special_break_toggle"),
                description = "Place special breaks automatically",
            )
        }
        if (!automatic && count.toIntOrNull() != 0) {
            OutlinedTextField(colors = atelierInputColors(), 
                value = manualOrdinals,
                onValueChange = { manualOrdinals = it; invalidate() },
                label = { Text("Regular breaks to replace (e.g. 2,4)") },
                supportingText = { Text("Enter positions, not a break count. Example: 3 replaces regular break #3 with a special break.") },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Complete class timeline", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            AtelierTextButton(colors = atelierTextColors(), onClick = {
                helpSection = "Complete class timeline" to
                    "All timestamps are elapsed time from class start, not wall-clock time. " +
                    "The total class includes the end-of-class summary. A rest advisory " +
                    "after more than 25 minutes of cumulative sessions without a qualifying " +
                    "5-minute break requires acknowledgment before Save."
            }) { Text("Help") }
        }
        if (tailExtensionSeconds > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Final Session: +${formatOffset(tailExtensionSeconds, true)} (user-selected)",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                AtelierTextButton(onClick = { invalidate() }) { Text("Remove") }
            }
        }
        if (showTiming && savedApproval == null && candidate != null && editorTiming.isNotEmpty())
            Text(editorTiming, style = MaterialTheme.typography.bodySmall)
        if (parseError != null) {
            Text(parseError ?: "", color = atelierErrorTextColor())
        } else if (candidate == null) {
            Text("Calculating Class plan…")
        } else if (candidate != null) {
            val choices = unselectedCandidate?.planningChoices.orEmpty()
            if (choices.isNotEmpty()) {
                PlanningChoiceRows(choices, editorPlanningChoice, candidate.rules) { selected ->
                    editorPlanningChoice = selected
                    acceptedWarning = false
                    approved = null
                }
            }
            candidate.issues.filter { it.severity == IssueSeverity.ERROR }.forEach {
                Text(it.message, color = atelierErrorTextColor())
            }
            candidate.tailBreakRemainder?.let { tail ->
                val remainderText = if (tail.remainingSeconds % 60 == 0)
                    "${tail.remainingSeconds / 60} min" else
                    "${tail.remainingSeconds / 60} min ${tail.remainingSeconds % 60} sec"
                Text(
                    "The final $remainderText cannot fit the next " +
                        "${tail.attemptedBreakSeconds / SECONDS_PER_MINUTE}-min break " +
                        "and another 1-min Session.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                AtelierOutlinedButton(
                    colors = atelierOutlinedColors(),
                    modifier = Modifier.testTag("tail_remainder_options"),
                    onClick = {
                        tailRecoveryChoice = TailRecoveryChoice.EDITOR
                        showTailRecovery = true
                    },
                ) { Text("Choose how to resolve the final $remainderText") }
            }
            if (candidate.finalPoseIsShort && !candidate.hasBlockingIssues) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Final sessions", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f))
                    AtelierTextButton(colors = atelierTextColors(), onClick = {
                        helpSection = "Final sessions" to
                            "Last gets remaining time preserves the first Session. " +
                            "Even divides the remaining work equally; Custom lets you " +
                            "choose the first Session length. Even is the default when possible."
                    }) { Text("Help") }
                }
                // Keep all three ending choices visible without horizontal scrolling.
                // The longest option deliberately occupies two text lines on phones.
                Row(modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AtelierFilterChip(colors = atelierChipColors(), 
                        modifier = Modifier.weight(1.5f),
                        selected = ending?.mode == FinalPoseMode.REMAINDER,
                        onClick = {
                            ending = FinalPoseChoice.remainder()
                            acceptedWarning = false; approved = null
                        },
                        label = {
                            Text("Last gets\nremaining time",
                                maxLines = 2, textAlign = TextAlign.Center)
                        },
                    )
                    AtelierFilterChip(colors = atelierChipColors(), 
                        modifier = Modifier.weight(0.8f),
                        selected = (ending ?: candidate.selectedChoice)?.mode == FinalPoseMode.EVEN_SPLIT,
                        enabled = candidate.canSplitFinalTwo,
                        onClick = {
                            ending = FinalPoseChoice.even()
                            acceptedWarning = false; approved = null
                        },
                        label = { Text("Even") },
                    )
                    AtelierFilterChip(colors = atelierChipColors(), 
                        modifier = Modifier.weight(1.1f),
                        selected = ending?.mode == FinalPoseMode.CUSTOM_SPLIT,
                        enabled = candidate.canSplitFinalTwo,
                        onClick = {
                            val regular = candidate.phases.filter {
                                it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
                            }
                            val minutes = if (regular.size >= 2)
                                (regular.takeLast(2).sumOf { it.durationSeconds } / 120)
                            else 1
                            ending = FinalPoseChoice.custom(minutes * SECONDS_PER_MINUTE)
                            acceptedWarning = false; approved = null
                        },
                        label = { Text("Custom") },
                    )
                }
                if (ending?.mode == FinalPoseMode.CUSTOM_SPLIT &&
                    candidate.canSplitFinalTwo
                ) {
                    val regular = candidate.phases.filter {
                        it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
                    }
                    val available = regular.takeLast(2).sumOf { it.durationSeconds } / 60
                    if (available > 2) {
                        val first = ((ending?.firstPoseSeconds ?: 60) / 60)
                            .coerceIn(1, available - 1)
                        Text("First session: " + first + " min; last: " +
                            (available - first) + " min")
                        AtelierSlimSlider(
                            value = first.toFloat(),
                            onValueChange = {
                                ending = FinalPoseChoice.custom(
                                    it.toInt().coerceIn(1, available - 1) * 60
                                )
                                acceptedWarning = false; approved = null
                            },
                            valueRange = 1f..(available - 1).toFloat(),
                            steps = (available - 2).coerceAtLeast(0),
                        )
                    }
                }
            }
            if (!candidate.hasBlockingIssues) {
                val warningCount = candidate.issues.count {
                    it.severity == IssueSeverity.WARNING
                }
                if (warningCount > 0) {
                    candidate.issues.filter { it.severity == IssueSeverity.WARNING }.forEach {
                        Text(
                            (if (candidate.planningVersion == 4) "" else "Rest recommendation: ") + it.message,
                            color = atelierErrorTextColor(),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = acceptedWarning, onCheckedChange = {
                            acceptedWarning = it; approved = null
                        })
                        Text(if (candidate.planningVersion == 4)
                            "I approve the listed exact exceptions for this timeline"
                            else "I acknowledge the 25/5 rest warning")
                    }
                }
                val prepSeconds = candidate.phases.filter {
                    it.kind == PhaseKind.PREPARATION
                }.sumOf { it.durationSeconds }
                val sessionSeconds = candidate.phases.filter {
                    it.kind == PhaseKind.POSE
                }.sumOf { it.durationSeconds }
                val sessionDurationText = (sessionSeconds / 60).toString() + " min" +
                    (if (sessionSeconds % 60 > 0)
                        " " + (sessionSeconds % 60).toString() + " sec" else "")
                Text(
                    "Sessions: " + sessionDurationText +
                        " · Rest: " + candidate.phases.filter {
                            it.kind == PhaseKind.SHORT_BREAK ||
                                it.kind == PhaseKind.SPECIAL_BREAK
                        }.sumOf { it.durationSeconds } / 60 + " min" +
                        (if (prepSeconds > 0) " · Preparation: $prepSeconds sec" else ""),
                )
                // Keep the chronological text timeline compact without changing
                // its timestamps, phase labels, order, or the chart below it.
                val showExactSeconds = candidate.phases.any {
                    it.startSeconds % 60 != 0 || it.endSeconds % 60 != 0
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    candidate.phases.forEach { phase ->
                        val label = when (phase.kind) {
                            PhaseKind.POSE -> "Session " + phase.poseNumber
                            PhaseKind.PREPARATION -> "Preparation · ${phase.durationSeconds} seconds"
                            PhaseKind.SHORT_BREAK ->
                                if (phase.openingGroupId != null)
                                    "Break · opening group"
                                else "Break · regular #" + phase.breakOrdinal
                            PhaseKind.SPECIAL_BREAK -> "Break · special #" + phase.breakOrdinal
                            PhaseKind.SUMMARY -> "End-of-class summary"
                        }
                        val durationText = if (phase.kind == PhaseKind.PREPARATION)
                            phase.durationSeconds.toString() + " sec" else
                            (phase.durationSeconds / 60).toString() + " min" +
                                (if (phase.durationSeconds % 60 > 0)
                                    " " + (phase.durationSeconds % 60).toString() + " sec" else "")
                        Text(
                            formatOffset(phase.startSeconds, showExactSeconds) + "–" +
                                formatOffset(phase.endSeconds, showExactSeconds) + "  " + label +
                                "  (" + durationText + ")",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                TimelinePhaseChart(candidate.phases)
                saveError?.let {
                    Text(it, color = atelierErrorTextColor())
                }
                AtelierButton(colors = atelierFilledColors(), 
                    onClick = { requestFinalSave() },
                    enabled = candidate.canApprove &&
                        (!candidate.needsSafetyAcknowledgement || acceptedWarning),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save class")
                }
            }
        }
    }
            MainTab.SOUNDS -> Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MelodySettingsSection(
                    settings = soundSettings,
                    onSettingsChange = { updated -> onSoundTabChange(updated) },
                    canMuteSelectedAudio = deviceVolumes.selectedMin(
                        soundSettings.classAlertsUseAlarmVolume) == 0,
                    onChooseSystemSound = { cue ->
                        pickingCue = cue
                        val selected = soundSettings.soundFor(cue)
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,
                                RingtoneManager.TYPE_ALL)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,
                                "Select Android sound")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                if (selected.source == SoundSource.SYSTEM)
                                    selected.uri?.let { Uri.parse(it) }
                                else RingtoneManager.getDefaultUri(
                                    RingtoneManager.TYPE_NOTIFICATION))
                        }
                        runCatching { androidSoundPicker.launch(intent) }
                            .onFailure {
                                pickingCue = null
                                melodyError = it.message ?: "Android sound picker unavailable."
                            }
                    },
                    onChooseAudioFile = { cue ->
                        pickingCue = cue
                        runCatching { documentPicker.launch(arrayOf("audio/*")) }
                            .onFailure {
                                pickingCue = null
                                melodyError = it.message ?: "Audio file picker unavailable."
                            }
                    },
                    onPreview = { cue ->
                        if (!soundEnabled) {
                            melodyError = "Sound is OFF. Enable Sound to hear a preview."
                        } else {
                            melodyError = null
                            melodyPlayer.play(soundSettings.soundFor(cue),
                                soundSettings.secondsFor(cue),
                                useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                                playbackVolumePercent =
                                    soundSettings.playbackVolumePercentFor(cue)) { message ->
                                melodyError = message
                            }
                        }
                    },
                    onError = { message -> melodyError = message },
                )
                if (melodyError != null) {
                    Text(melodyError ?: "", color = atelierErrorTextColor())
                }
                if (!soundEnabled) Text("Sound is OFF for all timers.",
                    style = MaterialTheme.typography.bodySmall)
            }
            MainTab.TIMER -> {
                val session = playingSession
                val timer = liveTimer
                val view = timerView
                val runningClass = view != null && (
                    view.status == TimerStatus.RUNNING ||
                        view.status == TimerStatus.PAUSED)
                Column(modifier = Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(
                        if (runningClass) 2.dp else 8.dp)) {
                // D-149: compact Sound-style controls. Class and Free Timer
                // share one audio output route; each slider changes just
                // the matching Android Media/Alarm volume.
                if (runningClass) {
                    val volumes = deviceVolumes
                    timer?.planningMode?.let { Text(it.displayName,
                        modifier = Modifier.testTag("active_planning_mode"),
                        style = MaterialTheme.typography.labelMedium) }
                    RunningClassQuickControls(
                        keepScreenAwake = keepScreenAwake,
                        onKeepScreenAwakeChange = { keepScreenAwake = it },
                        selectedVolumePercent = if (soundSettings.classAlertsUseAlarmVolume)
                            volumes.alarmPercent() else volumes.mediaPercent(),
                        useAlarmVolume = soundSettings.classAlertsUseAlarmVolume,
                        showZeroVolumeWarning = classAlertVolumeMuted,
                        onSelectedVolumeChange = { percent ->
                            runCatching {
                                if (soundSettings.classAlertsUseAlarmVolume)
                                    classVolumeControl.setAlarmPercent(percent)
                                else classVolumeControl.setMediaPercent(percent)
                            }.onSuccess { changed ->
                                classVolumeError = null
                                syncSoundAfterTimerVolume(changed)
                                volumeReadbackNotice = classVolumeControl.lastWriteNotice
                                recordClassEvent(
                                    "Selected sound volume " +
                                        (if (soundSettings.classAlertsUseAlarmVolume)
                                            changed.alarmPercent().toString() + "% Alarm"
                                        else changed.mediaPercent().toString() + "% Media"),
                                    timerView, timerView)
                            }.onFailure { failure ->
                                syncSoundAfterTimerVolume(classVolumeControl.levels())
                                classVolumeError = failure.message ?:
                                    "Could not adjust selected sound volume."
                            }
                        },
                        onVolumeMax = { applySelectedVolumeMax() },
                        onSoundsOff = {
                            runCatching {
                                classVolumeControl.muteSelected(
                                    soundSettings.classAlertsUseAlarmVolume)
                            }.onSuccess { changed ->
                                classVolumeError = null
                                syncSoundAfterTimerVolume(changed)
                                volumeReadbackNotice = classVolumeControl.lastWriteNotice
                                recordClassEvent(
                                    "Mute: selected " +
                                        (if (soundSettings.classAlertsUseAlarmVolume)
                                            "Alarm" else "Media") + " volume " +
                                        changed.selected(soundSettings.classAlertsUseAlarmVolume) +
                                        " (Android permitted minimum)",
                                    timerView, timerView)
                            }.onFailure { failure ->
                                syncSoundAfterTimerVolume(classVolumeControl.levels())
                                classVolumeError = failure.message ?:
                                    "Could not mute selected sound volume."
                            }
                        },
                    )
                } else {
                    // Preserve the detailed battery warning before Class start.
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Keep screen awake during timers",
                                style = MaterialTheme.typography.titleSmall)
                            Text("Uses more battery",
                                style = MaterialTheme.typography.labelSmall)
                        }
                        AtelierOnOffButton(
                            checked = keepScreenAwake,
                            onCheckedChange = { keepScreenAwake = it },
                            modifier = Modifier.testTag("keep_screen_awake"),
                            visualTag = "keep_screen_awake_visual",
                            description = "Keep screen awake during timers; uses more battery",
                        )
                    }
                }
                // During a Class run the warning is rendered right under the
                // shared slider. Before starting, retain the same one-line text.
                if (!runningClass && classAlertVolumeMuted) {
                    TimerVolumeZeroWarning(
                        tag = "class_selected_volume_zero_warning",
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                if (runningClass) {
                    (classVolumeError ?: volumeReadbackNotice)?.let {
                        Text(it, color = atelierErrorTextColor(),
                            modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                if (session == null || timer == null || view == null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Timer · saved classes",
                            style = MaterialTheme.typography.headlineSmall)
                        PresetLibrarySection(
                            catalog = catalog,
                            refreshKey = libraryRevision,
                            onEdit = { record, restored ->
                                loadPreset(record, restored)
                                activeTab = MainTab.EDITOR
                            },
                            onRun = { record, restored ->
                                requestClassStatusNotificationPermission()
                                customFinishEnabled = false
                                finishPickerVisible = false
                                runApprovalError = null
                                runFinishBlockedReason = null
                                // Only a Run on the SAME interrupted saved Class
                                // can offer Continue. Do not auto-run at startup.
                                val lookup = runCatching { classCheckpointStore?.read() }
                                val checkpoint = lookup.getOrNull()?.takeIf {
                                    it.eligibleFor(record.id,
                                        PresetCatalog.signature(restored),
                                        System.currentTimeMillis())
                                }
                                if (checkpoint != null) {
                                    pendingRecovery = checkpoint
                                    pendingRunApproval = null
                                } else {
                                    lookup.exceptionOrNull()?.let { problem ->
                                        runApprovalError = problem.message
                                    }
                                    pendingRunApproval = PendingRunApproval(record.id, restored)
                                }
                            },
                            onDeleted = { id ->
                                if (selectedPresetId == id) {
                                    selectedPresetId = null
                                    approved = null
                                }
                                libraryRevision += 1
                            },
                        )
                        diagnosticArchive?.let { RunDiagnosticsLibrary(it) }
                    }
                } else {
                    SessionTimerScreen(
                        session = session,
                        timer = timer,
                        view = view,
                        wallClockMillis = wallClockMillis,
                        classClockTimes = classClockTimes,
                        timerError = timerError ?: diagnosticError,
                        planningBusy = runtimeBusy,
                        designPalette = designPalette,
                        eventHistory = eventHistory.toList(),
                        onPauseResume = {
                            val suspended = timer.view().status in listOf(TimerStatus.PAUSED,TimerStatus.STOPPED)
                            if (suspended && timer.planningMode != null)
                                dispatchRuntime(timer,RuntimeActionRequest(RuntimeActionKind.RESUME))
                            else timerAction { if (suspended) timer.resume() else timer.pause() }
                        },
                        onRestartSession = { restAcknowledged ->
                            if (timer.planningMode != null)
                                dispatchRuntime(timer,RuntimeActionRequest(RuntimeActionKind.RESTART))
                            else {
                            val currentKind = timer.view().phase?.kind
                            runTimedCue(restartCurrentSegment = true) {
                                val updated = timer.restartCurrentSegmentKeepingEndTime(restAcknowledged)
                                val cue = when (currentKind) {
                                    PhaseKind.POSE -> TimerCue.POSE_FINISHED
                                    PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK ->
                                        TimerCue.BREAK_FINISHED
                                    else -> null
                                }
                                TimerTick(updated, cue)
                            }
                            }
                        },
                        onRepeatLast = { selectedPhaseId, restAcknowledged ->
                            if (timer.planningMode != null)
                                dispatchRuntime(timer,RuntimeActionRequest(RuntimeActionKind.REPEAT_LAST,selectedPhaseId))
                            else {
                            // Choice is validated in the domain; fixed finish and
                            // 25/5 checks apply to the selected Session or prep.
                            runTimedCue(repeatedPrevious = true) {
                                TimerTick(timer.repeatLastFullKeepingEndTime(
                                    restAcknowledged, selectedPhaseId))
                            }
                            }
                        },
                        onNextPhase = { restAcknowledged ->
                            if (timer.planningMode != null)
                                dispatchRuntime(timer,RuntimeActionRequest(RuntimeActionKind.NEXT))
                            else runTimedCue(advancedByNext = true) {
                                timer.nextPhase(restAcknowledged).also {
                                    if (restAcknowledged) runCatching {
                                        currentReport?.note("rest_warning_acknowledged", "Next")
                                    }
                                }
                            }
                        },
                        onExit = {
                            recordClassEvent("Exit", timer.view(), timer.view())
                            closeRunReport("user_exit")
                            classStatusNotification.clear()
                            ClassNotificationTaskService.dismissClass(context)
                            playingSession = null
                            launchRunRequested = false
                            activeTab = MainTab.TIMER
                        },
                    )
                }
                }
            }
        }
    }

    // D156: the Max action runs immediately from either shared Timer control,
    // without an alert dialog and without restoring the prior volume.

    // D-143: explicit confirmation protects unsaved draft edits; Saved Classes remain intact.
    if (showResetEditorConfirm) {
        AlertDialog(
            modifier = Modifier.testTag("editor_reset_dialog"),
            onDismissRequest = { showResetEditorConfirm = false },
            title = { Text("Reset Editor?") },
            text = { Text("Return every Editor field and choice to the original starting " +
                "values? Unsaved Editor changes will be lost. Saved Classes, Sounds " +
                "and a running timer will not be changed.") },
            confirmButton = {
                AtelierTextButton(
                    colors = atelierTextColors(),
                    modifier = Modifier.testTag("editor_reset_confirm"),
                    onClick = { resetEditorToStart() },
                ) { Text("Reset Editor") }
            },
            dismissButton = {
                AtelierTextButton(
                    colors = atelierTextColors(),
                    modifier = Modifier.testTag("editor_reset_cancel"),
                    onClick = { showResetEditorConfirm = false },
                ) { Text("Cancel") }
            },
        )
    }

    // D-142: show choices only for a diagnosed terminal-break mismatch.
    // Every proposed change is regenerated by the domain engine first.
    val tailProblem = candidate?.tailBreakRemainder
    if (showTailRecovery && tailProblem != null && candidate != null) {
        val rules = candidate.rules
        val residual = tailProblem.remainingSeconds
        val durationText = if (residual % 60 == 0) "${residual / 60} min"
            else "${residual / 60} min ${residual % 60} sec"
        data class TailOptions(
            val recommended: Triple<Int, Int, Int>?,
            val extended: ScheduleCandidate, val reallocated: ScheduleCandidate?,
        )
        val options by produceState<TailOptions?>(null, rules, residual) {
            value = null
            value = withContext(Dispatchers.Default) {
                val recommended = if (residual % 60 != 0) null else
                    rules.openingGroups.indices.reversed().firstNotNullOfOrNull { index ->
                        val old = rules.openingGroups[index].breakAfterSeconds
                            ?: return@firstNotNullOfOrNull null
                        if (old < 0 || old.toLong() + residual > Int.MAX_VALUE)
                            return@firstNotNullOfOrNull null
                        val revised = rules.copy(openingGroups = rules.openingGroups.mapIndexed { i, group ->
                            if (i == index) group.copy(breakAfterSeconds = old + residual) else group
                        })
                        val trial = V4Planning.editor(revised, null)
                        if (!trial.hasBlockingIssues) Triple(index, old / 60, (old + residual) / 60)
                        else null
                    }
                val extended = V4Planning.editor(rules.copy(tailPoseExtensionSeconds = residual), null)
                val newSummary = rules.summarySeconds.toLong() + residual
                val reallocated = if (newSummary >= 0 && newSummary < rules.totalSeconds) {
                    V4Planning.editor(rules.copy(summarySeconds = newSummary.toInt()), null)
                } else null
                TailOptions(recommended, extended, reallocated)
            }
        }
        val ready = options
        if (ready != null) {
        val recommended = ready.recommended
        val extended = ready.extended
        val reallocated = ready.reallocated
        val validExtension = !extended.hasBlockingIssues
        val validSummary = reallocated != null && !reallocated.hasBlockingIssues
        val selection = tailRecoveryChoice
        val preview = when (selection) {
            TailRecoveryChoice.EDITOR -> null
            TailRecoveryChoice.FINAL_SESSION -> extended.takeIf { validExtension }
            TailRecoveryChoice.SUMMARY -> reallocated?.takeIf { validSummary }
        }
        val canApply = selection == TailRecoveryChoice.EDITOR ||
            (selection == TailRecoveryChoice.FINAL_SESSION && validExtension) ||
            (selection == TailRecoveryChoice.SUMMARY && validSummary)
        AlertDialog(
            onDismissRequest = { showTailRecovery = false },
            title = { Text("Resolve final $durationText") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                        .testTag("tail_remainder_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "The next break needs ${tailProblem.attemptedBreakSeconds / 60} " +
                            "minutes plus at least 1 minute of Session. " +
                            "$durationText remain. The class end time will not change."
                    )
                    AtelierOutlinedButton(
                        colors = atelierOutlinedColors(),
                        onClick = { tailRecoveryChoice = TailRecoveryChoice.EDITOR },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("1 · Return to Editor (manual update)") }
                    Text(
                        recommended?.let {
                            "Suggested: Opening group ${it.first + 1} break " +
                                "${it.second} → ${it.third} min (validated)."
                        } ?: "No safe one-field opening-break recommendation. " +
                            "Edit the settings manually and review the timeline.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    AtelierOutlinedButton(
                        colors = atelierOutlinedColors(),
                        enabled = validExtension,
                        onClick = { tailRecoveryChoice = TailRecoveryChoice.FINAL_SESSION },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("2 · Extend last Session by $durationText")
                    }
                    if (!validExtension) Text(
                        "Last Session extension cannot preserve all selected breaks.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    AtelierOutlinedButton(
                        colors = atelierOutlinedColors(),
                        enabled = validSummary,
                        onClick = { tailRecoveryChoice = TailRecoveryChoice.SUMMARY },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("3 · Extend Summary by $durationText")
                    }
                    if (!validSummary) Text(
                        "Summary change cannot preserve the required schedule.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Selected: " + when (selection) {
                            TailRecoveryChoice.EDITOR -> "Return to Editor; nothing changes."
                            TailRecoveryChoice.FINAL_SESSION -> "Last Session +$durationText."
                            TailRecoveryChoice.SUMMARY ->
                                "Summary ${rules.summarySeconds / 60} → " +
                                    "${formatOffset(rules.summarySeconds + residual, true)}."
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    preview?.let { trial ->
                        Text("Preview — final phases:", style = MaterialTheme.typography.labelLarge)
                        trial.phases.takeLast(5).forEach { phase ->
                            Text(
                                formatOffset(phase.startSeconds) + "–" +
                                    formatOffset(phase.endSeconds) + " · " +
                                    phase.kind.name.replace('_', ' ') +
                                    " (${phase.durationSeconds / 60} min)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        trial.issues.filter { it.severity == IssueSeverity.WARNING }.forEach {
                            Text(it.message, color = atelierErrorTextColor())
                        }
                        if (trial.needsSafetyAcknowledgement) Text(
                            "Approve the exact exceptions in the Editor before Save.",
                            color = atelierErrorTextColor())
                    }
                    Text(
                        "No change is saved until you confirm the new full timeline " +
                            "in the Editor and press Save class.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                AtelierTextButton(
                    enabled = canApply,
                    modifier = Modifier.testTag("tail_remainder_apply"),
                    onClick = {
                        if (selection == TailRecoveryChoice.FINAL_SESSION && validExtension) {
                            tailExtensionSeconds = residual
                        } else if (selection == TailRecoveryChoice.SUMMARY && validSummary) {
                            val newSummary = rules.summarySeconds + residual
                            summary = (newSummary / 60).toString()
                            exactSummarySeconds = newSummary.takeIf { it % 60 != 0 }
                            tailExtensionSeconds = 0
                        }
                        ending = null
                        acceptedWarning = false
                        approved = null
                        saveError = null
                        overwriteTarget = null
                        showTailRecovery = false
                    },
                ) {
                    Text(if (selection == TailRecoveryChoice.EDITOR)
                        "Return to Editor" else "Apply to Editor")
                }
            },
            dismissButton = {
                AtelierTextButton(onClick = { showTailRecovery = false }) { Text("Cancel") }
            },
        )
        } else {
            AlertDialog(onDismissRequest = { showTailRecovery = false },
                title = { Text("Resolve final remainder") },
                text = { Text("Calculating the explicit options…") },
                confirmButton = {
                    AtelierTextButton(onClick = { showTailRecovery = false }) { Text("Cancel") }
                })
        }
    }

    pendingRecovery?.let { previous ->
        val endFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }
        AlertDialog(
            modifier = Modifier.testTag("run_interrupted_class_recovery_dialog"),
            onDismissRequest = { pendingRecovery = null },
            title = { Text("Previous Class was interrupted") },
            text = {
                Text(
                    "The previous Run has not reached its approved finish (" +
                    endFormat.format(Date(previous.classDeadlineEpochMs)) + "). " +
                    "Continue from the current actual time, keeping that finish, " +
                    "or start the Class again with new Run confirmation?"
                )
            },
            confirmButton = {
                AtelierTextButton(onClick = {
                    try {
                        val restored = catalog.activate(previous.presetId)
                        check(PresetCatalog.signature(restored) == previous.presetSignature)
                        selectedPresetId = previous.presetId
                        playingSession = restored
                        restoringCheckpoint = previous
                        pendingRecovery = null
                        activeTab = MainTab.TIMER
                        runApprovalError = null
                    } catch (error: Exception) {
                        pendingRecovery = null
                        runApprovalError = "Cannot safely recover this Class: " +
                            (error.message ?: "checkpoint invalid")
                    }
                }) { Text("Continue") }
            },
            dismissButton = {
                Row {
                    AtelierTextButton(onClick = { pendingRecovery = null }) {
                        Text("Cancel")
                    }
                    AtelierTextButton(onClick = {
                        try {
                            pendingRunApproval = PendingRunApproval(
                                previous.presetId, catalog.open(previous.presetId))
                            pendingRecovery = null
                        } catch (error: Exception) {
                            pendingRecovery = null
                            runApprovalError = error.message
                        }
                    }) { Text("Start again") }
                }
            },
        )
    }

    runtimeReview?.let { prepared ->
        val review = prepared.review
        val owner = liveTimer
        val rules = playingSession?.rules
        if (review != null && owner != null && rules != null) {
            var selected by remember(prepared) { mutableStateOf<PlanningChoice?>(review.options.singleOrNull()) }
            var accepted by remember(prepared,selected) { mutableStateOf(false) }
            val chosen = selected
            AlertDialog(
                onDismissRequest = { runtimeReview = null },
                title = { Text("Review calculated Class plan") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(review.mode.displayName + " · " + review.action.name.replace('_',' '))
                        if (review.options.size > 1)
                            PlanningChoiceRows(review.options,chosen,rules) { selected = it }
                        chosen?.let { option ->
                            option.phases.forEach { p ->
                                Text(formatOffset(p.startSeconds,true) + "–" + formatOffset(p.endSeconds,true) +
                                    "  " + PhaseDisplayNames.title(p,rules), style = MaterialTheme.typography.bodySmall)
                            }
                            option.issues.forEach { Text(it.message,color = atelierErrorTextColor()) }
                            if (option.issues.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = accepted,onCheckedChange = { accepted = it })
                                Text("I approve these exact exceptions.")
                            }
                        }
                    }
                },
                confirmButton = {
                    AtelierTextButton(enabled = chosen != null && (chosen.issues.isEmpty() || accepted),
                        onClick = {
                            val selectedOption = requireNotNull(chosen)
                            commitRuntime(owner,prepared,RuntimeApproval(review,selectedOption))
                        }) { Text("Confirm") }
                },
                dismissButton = {
                    AtelierTextButton(onClick = { runtimeReview = null }) { Text("Cancel") }
                },
            )
        }
    }
    pendingRunApproval?.let { request ->
        var chosenMode by remember(request) {
            mutableStateOf(modePreferences.getString(request.presetId, null)?.let { saved ->
                PlanningMode.entries.firstOrNull { it.name == saved }
            } ?: PlanningMode.OPTIMIZE)
        }
        val clockFormat = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }
        val now = wallClockMillis
        val calculatedFinish = RunEndTimePlanner.suggestedEndEpochMs(request.session, now)
        val calculatedClock = Calendar.getInstance().apply { timeInMillis = calculatedFinish }
        val hour = if (customFinishEnabled) customFinishHour
            else calculatedClock.get(Calendar.HOUR_OF_DAY)
        val minute = if (customFinishEnabled) customFinishMinute
            else calculatedClock.get(Calendar.MINUTE)
        var sampleEpoch by remember(request) { mutableLongStateOf(now) }
        val previewEpoch = if (customFinishEnabled) sampleEpoch else now
        val chosen = if (customFinishEnabled) {
            RunEndTimePlanner.nextOccurrence(
                "%02d:%02d".format(Locale.US, hour, minute), previewEpoch
            )
        } else calculatedFinish
        val requestedDuration = (chosen - previewEpoch) / 1000L
        val previewKey = Triple(request, chosenMode, requestedDuration)
        // Cache only requested duration results for this request/mode.
        // The wheel submits a requested step to V4 on interaction, never
        // speculative neighboring plans. An invalid step cannot be selected.
        val capturedMode = chosenMode
        val runCalculations = remember(request,capturedMode) { mutableStateMapOf<Long,Result<RunEndTimePlan>>() }
        val runTimes = remember(request,capturedMode) { mutableStateMapOf<Long,String>() }
        suspend fun calculateRunAt(epoch: Long, target: Long): Result<RunEndTimePlan> =
            planningMutex.withLock {
                val seconds = (target-epoch)/1000L
                var timing = ""
                runCalculations[seconds] ?: withContext(Dispatchers.Default) {
                    V4Planning.measured("Run", { timing = it }) {
                        runCatching { RunEndTimePlanner.plan(request.session,epoch,target,capturedMode) }
                    }
                }.also {
                    runTimes[seconds] = timing
                    runCalculations[seconds] = it
                }
            }
        val computedRun by produceState<Pair<Triple<PendingRunApproval, PlanningMode, Long>, Result<RunEndTimePlan>>?>(
            null, previewKey) {
            value = null
            value = previewKey to calculateRunAt(previewEpoch,chosen)
        }
        val trial = computedRun?.takeIf { it.first == previewKey }?.second
        val unselectedPlan = trial?.getOrNull()
        val runChoices = unselectedPlan?.adjusted?.planningChoices.orEmpty()
        var chosenRunOption by remember(previewKey, unselectedPlan) {
            mutableStateOf<PlanningChoice?>(null)
        }
        val plan = unselectedPlan?.let { p ->
            chosenRunOption?.takeIf { it in runChoices }?.let {
                p.copy(adjusted = p.adjusted.choosePlanningOption(it))
            } ?: p
        }
        val isValid = plan != null
        val canConfirmRun = isValid && plan?.adjusted?.planningChoices.orEmpty().isEmpty()
        val exactApprovals = plan?.adjusted?.requiredApprovals.orEmpty()
        val needsRunApproval = exactApprovals.isNotEmpty()
        var acceptRunRestWarning by remember(previewKey, plan?.adjusted) { mutableStateOf(false) }
        fun clockTarget(candidateHour: Int,candidateMinute: Int): Long =
            RunEndTimePlanner.nextOccurrence(
                "%02d:%02d".format(Locale.US,candidateHour,candidateMinute),now)
        var pendingClock by remember(request,capturedMode) { mutableStateOf<Pair<Int,Int>?>(null) }
        var lastClockDuration by remember(request,capturedMode) { mutableStateOf<Long?>(null) }
        fun selectClock(candidateHour: Int, candidateMinute: Int, epoch: Long) {
            sampleEpoch = epoch
            customFinishHour = candidateHour
            customFinishMinute = candidateMinute
            customFinishEnabled = true
            runApprovalError = null
            runFinishBlockedReason = null
        }
        fun checkClock(candidateHour: Int,candidateMinute: Int): Result<RunEndTimePlan>? {
            val seconds = (clockTarget(candidateHour,candidateMinute)-now)/1000L
            return if (seconds == requestedDuration && trial != null) trial else runCalculations[seconds]
        }
        fun canSelectClock(candidateHour: Int, candidateMinute: Int): Boolean =
            checkClock(candidateHour, candidateMinute)?.isSuccess == true
        fun finishMessage(error: Throwable?): String {
            val msg = error?.message ?: return "Unable to prepare this schedule."
            return if (msg.startsWith("V4 ")) "Review the session lengths and breaks in the Editor before starting."
                else msg
        }
        fun requestClock(candidateHour: Int, candidateMinute: Int) {
            val cached = checkClock(candidateHour,candidateMinute)
            if (cached?.isSuccess == true) selectClock(candidateHour,candidateMinute,now)
            else if (cached != null) {
                val attempted = "%02d:%02d".format(Locale.US,candidateHour,candidateMinute)
                runFinishBlockedReason = "Cannot select $attempted: " + finishMessage(cached.exceptionOrNull())
            } else if (pendingClock == null) {
                pendingClock = candidateHour to candidateMinute
                runFinishBlockedReason = null
            }
        }
        LaunchedEffect(request,capturedMode,finishPickerVisible,pendingClock) {
            val requested = pendingClock ?: return@LaunchedEffect
            if (!finishPickerVisible) {
                pendingClock = null
                return@LaunchedEffect
            }
            val epoch = System.currentTimeMillis()
            val attempted = "%02d:%02d".format(Locale.US,requested.first,requested.second)
            val target = RunEndTimePlanner.nextOccurrence(attempted,epoch)
            lastClockDuration = (target-epoch)/1000L
            val result = calculateRunAt(epoch,target)
            // A mode/picker change cancels this effect; do not apply an
            // obsolete result to a different user request.
            if (result.isSuccess) selectClock(requested.first,requested.second,epoch)
            else runFinishBlockedReason = "Cannot select $attempted: " + finishMessage(result.exceptionOrNull())
            pendingClock = null
        }
        LaunchedEffect(previewKey,pendingClock,lastClockDuration) {
            // Bound the presentation cache, without invoking the solver.
            // Only the selected and actual requested step can be retained.
            val keep = listOfNotNull(requestedDuration,lastClockDuration,pendingClock?.let {
                (clockTarget(it.first,it.second)-now)/1000L
            }).toSet()
            runCalculations.keys.toList().filterNot { it in keep }.forEach {
                runCalculations.remove(it)
                runTimes.remove(it)
            }
        }
        val dark = atelierNightActive()
        val calculating = trial == null || pendingClock != null
        val reviewNeeded = trial?.exceptionOrNull()?.message?.let {
            it.contains("review", ignoreCase = true) || it.startsWith("Unable to display") ||
                it.startsWith("No distinct break")
        } == true
        val neutral = calculating || reviewNeeded
        val statusColor = if (neutral) MaterialTheme.colorScheme.onSurface else if (isValid) {
            if (dark) Color(0xFF91F0B7) else Color(0xFF166E39)
        } else atelierErrorTextColor()
        val pickerBackground = if (neutral) MaterialTheme.colorScheme.surfaceVariant else if (isValid) {
            if (dark) Color(0xFF20543B) else Color(0xFFDEF3E4)
        } else {
            if (dark) Color(0xFF773342) else Color(0xFFFFE5E5)
        }
        AlertDialog(
            onDismissRequest = {
                pendingRunApproval = null
                runApprovalError = null
            },
            title = { Text("Confirm Class finish time") },
            text = {
                Column(
                    modifier = Modifier.testTag("run_end_dialog")
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (classAlertVolumeMuted) {
                        Text((if (soundSettings.classAlertsUseAlarmVolume)
                            "Alarm" else "Media") + " volume is at zero. Class cues " +
                            "may be silent until you raise it.",
                            color = atelierErrorTextColor(),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Planning mode", style = MaterialTheme.typography.titleMedium)
                    PlanningMode.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().selectable(
                            selected = chosenMode == option, onClick = {
                                if (option != chosenMode && customFinishEnabled) sampleEpoch = System.currentTimeMillis()
                                chosenMode = option
                                runFinishBlockedReason = null
                                runApprovalError = null
                            }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = chosenMode == option, onClick = null)
                            Text(option.displayName)
                        }
                    }
                    Text("The saved Class stays unchanged. Confirm the actual Run timeline below.",
                        style = MaterialTheme.typography.bodySmall)
                    // Restore the original uniform D158 Calculated finish line.
                    Text(
                        "Calculated finish: " + clockFormat.format(Date(calculatedFinish)),
                        modifier = Modifier.testTag("run_end_calculated"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (finishPickerVisible) {
                        Text(
                            if (pendingClock != null) "Calculating selected finish…"
                                else "Select an adjacent value to plan. Red values cannot be selected.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Surface(
                            color = pickerBackground,
                            contentColor = if (neutral) MaterialTheme.colorScheme.onSurfaceVariant else if (dark) Color.White
                                else if (isValid) Color(0xFF155D30) else Color(0xFF941B27),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().testTag("run_end_wheels"),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    when {
                                        calculating -> "Calculating…"
                                        reviewNeeded -> "Review required"
                                        isValid -> "Valid finish"
                                        else -> "Invalid finish"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    EndClockWheel(
                                        label = "Hour", value = hour, limit = 24,
                                        tag = "run_end_hour",
                                        readOnly = pendingClock != null,
                                        canSelect = { candidateHour ->
                                            canSelectClock(candidateHour, minute)
                                        },
                                        isPending = { candidateHour -> checkClock(candidateHour,minute) == null },
                                        onBlocked = { candidateHour ->
                                            requestClock(candidateHour, minute)
                                        },
                                        onChange = { next ->
                                            requestClock(next, minute)
                                        },
                                    )
                                    Text(":", style = MaterialTheme.typography.headlineMedium)
                                    EndClockWheel(
                                        label = "Minute", value = minute, limit = 60,
                                        tag = "run_end_minute",
                                        readOnly = pendingClock != null,
                                        canSelect = { candidateMinute ->
                                            canSelectClock(hour, candidateMinute)
                                        },
                                        isPending = { candidateMinute -> checkClock(hour,candidateMinute) == null },
                                        onBlocked = { candidateMinute ->
                                            requestClock(hour, candidateMinute)
                                        },
                                        onChange = { next ->
                                            requestClock(hour, next)
                                        },
                                    )
                                }
                            }
                        }
                        runFinishBlockedReason?.let { reason ->
                            Text(
                                reason,
                                modifier = Modifier.testTag("run_end_blocked_reason"),
                                color = atelierErrorTextColor(),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    Text(
                        "Selected finish: " + clockFormat.format(Date(chosen)),
                        color = statusColor,
                        modifier = Modifier.testTag("run_end_selected"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (showTiming) runTimes[requestedDuration]?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    if (runChoices.isNotEmpty()) {
                        PlanningChoiceRows(runChoices, chosenRunOption, request.session.rules) { chosenRunOption = it }
                    }
                    if (plan != null) {
                        val adjusted = plan.adjusted
                        Text(
                            "Final two Sessions: " +
                                "%02d:%02d + %02d:%02d".format(
                                    Locale.US,
                                    adjusted.firstFinalPoseSeconds / 60,
                                    adjusted.firstFinalPoseSeconds % 60,
                                    adjusted.lastFinalPoseSeconds / 60,
                                    adjusted.lastFinalPoseSeconds % 60,
                                ),
                            color = statusColor,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (adjusted.phases != request.session.phases) {
                            Text("Proposed Run timeline", style = MaterialTheme.typography.titleSmall)
                            adjusted.phases.forEach { phase ->
                                Text("${formatOffset(phase.startSeconds, true)}–${formatOffset(phase.endSeconds, true)}  " +
                                    PhaseDisplayNames.title(phase, request.session.rules) +
                                    " · ${phase.durationSeconds / 60} min ${phase.durationSeconds % 60} sec",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else if (trial == null) {
                        Text("Calculating the selected mode…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            finishMessage(trial.exceptionOrNull()),
                            color = statusColor,
                            modifier = Modifier.testTag("run_end_invalid"),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (needsRunApproval) {
                        exactApprovals.forEach { Text(it.message, color = atelierErrorTextColor()) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = acceptRunRestWarning,
                                onCheckedChange = { acceptRunRestWarning = it },
                                modifier = Modifier.testTag("run_end_25_5_acknowledge"))
                            Text("I approve the listed exceptions for this exact Run timeline.")
                        }
                    }
                    runApprovalError?.let { Text(it, color = atelierErrorTextColor()) }
                }
            },
            confirmButton = {
                // All three choices are visible in a dedicated bottom action
                // area. A two-row arrangement prevents truncated button labels
                // on narrow phones; it also keeps actions out of wheel scrolling.
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testTag("run_end_actions"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AtelierOutlinedButton(
                        modifier = Modifier.fillMaxWidth()
                            .testTag("run_end_change_finish"),
                        onClick = {
                            if (finishPickerVisible) {
                                // Back closes the wheels and resumes the live
                                // calculated finish, including after edits.
                                finishPickerVisible = false
                                customFinishEnabled = false
                            } else {
                                // Opening alone never freezes the live finish.
                                finishPickerVisible = true
                                customFinishEnabled = false
                            }
                            runApprovalError = null
                            runFinishBlockedReason = null
                        },
                    ) {
                        Text(if (finishPickerVisible) "Back" else "Change finish time",
                            maxLines = 1)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AtelierOutlinedButton(
                            modifier = Modifier.weight(1f)
                                .testTag("run_end_cancel"),
                            onClick = {
                                pendingRunApproval = null
                                runApprovalError = null
                            },
                        ) { Text("Cancel", maxLines = 1) }
                        AtelierButton(
                            modifier = Modifier.weight(1f)
                                .testTag("run_end_confirm"),
                            enabled = pendingClock == null && canConfirmRun && (!needsRunApproval || acceptRunRestWarning),
                            onClick = {
                        val actualNow = System.currentTimeMillis()
                        try {
                            val actualTarget = if (customFinishEnabled)
                                RunEndTimePlanner.nextOccurrence(
                                    "%02d:%02d".format(
                                        Locale.US, customFinishHour, customFinishMinute
                                    ), actualNow,
                                )
                            else RunEndTimePlanner.suggestedEndEpochMs(
                                request.session, actualNow
                            )
                            val approvedPlan = requireNotNull(plan)
                            if (customFinishEnabled && actualTarget != chosen)
                                throw IllegalArgumentException("This finish has passed. Choose a new time.")
                            if ((actualTarget - actualNow) / 1000L != approvedPlan.adjustedDurationSeconds.toLong()) {
                                sampleEpoch = actualNow
                                throw IllegalArgumentException("Time remaining changed. Review the updated schedule.")
                            }
                            require(approvedPlan.adjusted.requiredApprovals.isEmpty() || acceptRunRestWarning) {
                                "Approve the exceptions returned with this Run proposal."
                            }
                            runStartRestAcknowledged = needsRunApproval && acceptRunRestWarning
                            // Never activate/run an invalid finish.
                            val checkedSession = catalog.open(request.presetId)
                            require(PresetCatalog.signature(checkedSession) == PresetCatalog.signature(request.session)) {
                                "The saved Class changed. Review the new approved revision."
                            }
                            val activatedSession = catalog.activate(request.presetId)
                            selectedPresetId = request.presetId
                            runStartTargetEpochMs = actualTarget
                            runStartMode = chosenMode
                            runStartPlan = approvedPlan
                            runFollowSuggestedFinish = !customFinishEnabled
                            playingSession = activatedSession
                            launchRunRequested = true
                            pendingRunApproval = null
                            runApprovalError = null
                            activeTab = MainTab.TIMER
                        } catch (error: IllegalArgumentException) {
                            runApprovalError = error.message ?: "Choose a feasible finish time."
                        } catch (error: IllegalStateException) {
                            runApprovalError = error.message ?: "This saved Class is no longer available."
                        }
                            },
                        ) {
                            Text(
                                "Confirm & Run",
                                maxLines = 1,
                                softWrap = false,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 11.sp, maxFontSize = 14.sp,
                                    stepSize = 0.5.sp,
                                ),
                            )
                        }
                    }
                }
            },
            dismissButton = {},
        )
    }

    overwriteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { overwriteTarget = null },
            title = { Text("Replace saved class?") },
            text = { Text("A saved class named '${target.title}' already exists. " +
                "Saving now will overwrite that class and its approved timeline. " +
                "This cannot be undone. Continue?") },
            confirmButton = {
                AtelierTextButton(colors = atelierTextColors(), onClick = { finalSave(target.id) }) {
                    Text("Overwrite class")
                }
            },
            dismissButton = {
                AtelierTextButton(colors = atelierTextColors(), onClick = { overwriteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (pauseWarning.showing) {
        val affected = when {
            pauseWarning.classWarning && pauseWarning.freeWarning ->
                "Class + Free Timer"
            pauseWarning.classWarning -> "Class Timer"
            else -> "Free Timer"
        }

        // Keep the alarm ringing until the user CHOOSES an action.
        // Only timers whose warnings are shown are affected; the other timer
        // keeps its own pause episode and planned reminder time.
        fun choosePauseWarning(action: String) {
            val currentWarning = pauseWarning
            when (action) {
                "remind" -> pauseWarningTracker.snoozeVisible(
                    currentWarning, pauseReminderMinutes, SystemClock.elapsedRealtime())
                else -> pauseWarningTracker.dismissVisible(currentWarning)
            }
            // Silence the audible loop immediately, before any Resume work.
            pauseWarning = PauseWarningState()
            if (action == "resume") {
                if (currentWarning.classWarning &&
                    liveTimer?.view()?.status == TimerStatus.PAUSED) {
                    val owner = requireNotNull(liveTimer)
                    if (owner.planningMode != null)
                        dispatchRuntime(owner,RuntimeActionRequest(RuntimeActionKind.RESUME))
                    else timerAction { owner.resume() }
                }
                if (currentWarning.freeWarning &&
                    freeTimer.view().status == FreeTimerStatus.PAUSED) {
                    freeTimerView = freeTimer.resume()
                    freeStatusNotification.update(
                        freeTimerView, System.currentTimeMillis())
                }
            }
            pauseWarning = pauseWarningTracker.observe(
                liveTimer?.view()?.status == TimerStatus.PAUSED,
                freeTimer.view().status == FreeTimerStatus.PAUSED,
                SystemClock.elapsedRealtime(),
            )
        }

        AlertDialog(
            modifier = Modifier.testTag("pause_over_one_minute_red_warning"),
            // Do not dismiss without making one of the three explicit choices.
            onDismissRequest = {},
            containerColor = Color(0xFFB3261E),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Pause alert") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(affected, style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = { choosePauseWarning("resume") },
                        modifier = Modifier.fillMaxWidth()
                            .testTag("pause_alert_resume"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF8C201C),
                        ),
                    ) { Text("Resume timer") }

                    Text("Alert again in:", color = Color.White,
                        style = MaterialTheme.typography.bodySmall)
                    PauseWarningTracker.REMINDER_MINUTES.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            row.forEach { minutes ->
                                FilterChip(
                                    selected = pauseReminderMinutes == minutes,
                                    onClick = { pauseReminderMinutes = minutes },
                                    modifier = Modifier.weight(1f)
                                        .testTag("pause_alert_minutes_$minutes"),
                                    label = { Text("${minutes}m") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.Transparent,
                                        labelColor = Color.White,
                                        selectedContainerColor = Color.White,
                                        selectedLabelColor = Color(0xFF8C201C),
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp, Color.White),
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { choosePauseWarning("remind") },
                        modifier = Modifier.fillMaxWidth()
                            .testTag("pause_alert_remind"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color.White),
                    ) { Text("Stay paused · remind in ${pauseReminderMinutes}m") }
                    OutlinedButton(
                        onClick = { choosePauseWarning("silence") },
                        modifier = Modifier.fillMaxWidth()
                            .testTag("pause_alert_no_reminder"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, Color.White),
                    ) { Text("Stay paused · no alerts") }
                }
            },
            confirmButton = {},
        )
    }

    val openHelp = helpSection
    if (openHelp != null) {
        AlertDialog(
            onDismissRequest = { helpSection = null },
            title = { Text(openHelp.first) },
            text = { Text(openHelp.second) },
            confirmButton = {
                AtelierTextButton(colors = atelierTextColors(), onClick = { helpSection = null }) { Text("Close") }
            },
        )
    }
    }
    }
}

/**
 * Keep two-column Editor inputs on approved normal-width displays, but prevent
 * clipped long labels when Android font scaling is large or the screen is narrow.
 * Pure layout adaptation: values, callbacks, validation and persistence are unchanged.
 */
@Composable
private fun AdaptiveMinuteInputPair(
    firstLabel: String,
    firstValue: String,
    onFirstChange: (String) -> Unit,
    secondLabel: String,
    secondValue: String,
    onSecondChange: (String) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stackFields = LocalDensity.current.fontScale >= 1.3f || maxWidth < 320.dp
        if (stackFields) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MinuteInput(firstLabel, firstValue, onFirstChange, Modifier.fillMaxWidth())
                MinuteInput(secondLabel, secondValue, onSecondChange, Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MinuteInput(firstLabel, firstValue, onFirstChange, Modifier.weight(1f))
                MinuteInput(secondLabel, secondValue, onSecondChange, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MinuteInput(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(colors = atelierInputColors(), 
        value = value, onValueChange = onChange,
        label = { Text(label) }, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}

private fun formatOffset(seconds: Int, includeSeconds: Boolean = false): String {
    val hours = seconds / 3600
    val minutes = (seconds / 60) % 60
    val basic = hours.toString().padStart(2, '0') + ":" +
        minutes.toString().padStart(2, '0')
    return if (includeSeconds) basic + ":" +
        (seconds % 60).toString().padStart(2, '0') else basic
}

/** Shared exact material-choice presentation. No option is selected for the user. */
@Composable
private fun PlanningChoiceRows(
    choices: List<PlanningChoice>,
    selected: PlanningChoice?,
    rules: SessionRules,
    onSelect: (PlanningChoice) -> Unit,
) {
    Text("Choose the calculated plan", style = MaterialTheme.typography.titleSmall)
    choices.forEach { option ->
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().selectable(selected = selected == option,
                onClick = { onSelect(option) }, role = Role.RadioButton)) {
            RadioButton(selected = selected == option, onClick = null)
            Column(modifier = Modifier.padding(start = 6.dp)) {
                Text(option.label)
                val regular = option.phases.filter {
                    it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
                }
                Text("Sessions: " + regular.joinToString(" / ") {
                    formatOffset(it.durationSeconds, true)
                }, style = MaterialTheme.typography.bodySmall)
                option.phases.filter { it.kind == PhaseKind.SPECIAL_BREAK }.forEach { p ->
                    Text(PhaseDisplayNames.title(p, rules) + " at " + formatOffset(p.startSeconds, true),
                        style = MaterialTheme.typography.bodySmall)
                }
                option.issues.filter { it.severity == IssueSeverity.WARNING }.forEach {
                    Text(it.message, style = MaterialTheme.typography.bodySmall, color = atelierErrorTextColor())
                }
            }
        }
    }
}
