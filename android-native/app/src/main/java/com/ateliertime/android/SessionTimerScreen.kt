package com.ateliertime.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ateliertime.domain.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Presentation only: the root owns timer/clock/audio, allowing Sounds and
 * Editor tabs to be visited without interrupting the running countdown.
 */
@Composable
fun SessionTimerScreen(
    session: ApprovedSession,
    timer: MonotonicSessionTimer,
    view: TimerView,
    wallClockMillis: Long,
    classClockTimes: ClassClockTimes,
    timerError: String?,
    designPalette: DesignPalette,
    eventHistory: List<String>,
    onPauseResume: () -> Unit,
    onRestartSession: (Boolean) -> Unit,
    onRepeatLast: (String?, Boolean) -> Unit,
    onNextPhase: (Boolean) -> Unit,
    onExit: () -> Unit,
    planningBusy: Boolean = false,
) {
    var confirmation by remember { mutableStateOf<String?>(null) }
    var selectedRepeatPhaseId by remember { mutableStateOf<String?>(null) }
    var accept25RestWarning by remember { mutableStateOf(false) }
    // Contextual help keeps the Timer compact on a phone. Nothing is hidden
    // from screen-reader users because each action has its own Help control.
    var helpFor by remember { mutableStateOf<String?>(null) }
    // Class header clocks use minute precision; active Session/Break
    // boundary clocks retain seconds for exact timing review.
    val classTime = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val phaseTime = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    fun showClassTime(value: Long?): String =
        value?.let { classTime.format(Date(it)) } ?: "—"
    fun showPhaseTime(value: Long?): String =
        value?.let { phaseTime.format(Date(it)) } ?: "—"
    val isBreak = view.phase?.kind == PhaseKind.SHORT_BREAK ||
        view.phase?.kind == PhaseKind.SPECIAL_BREAK
    val canRestartSegment = view.phase?.kind == PhaseKind.POSE ||
        view.phase?.kind == PhaseKind.SHORT_BREAK
    val isWork = view.phase?.kind == PhaseKind.POSE
    val isPreparation = view.phase?.kind == PhaseKind.PREPARATION
    val tahini = tahiniFill(designPalette)
    val durationMs = view.phase?.durationSeconds?.toLong()?.times(1_000L) ?: 0L
    val msLeft = view.phaseRemainingMillis ?:
        view.phaseRemainingSeconds.toLong() * 1_000L
    // Single source for presentation progress; never modify real timer math.
    val targetFill = DesignMotion.fillFraction(view.phase?.kind, durationMs, msLeft)
    val targetElapsed = DesignMotion.elapsedFraction(durationMs, msLeft)
    val smoothElapsed by animateFloatAsState(
        targetValue = targetElapsed,
        animationSpec = tween(durationMillis = 210, easing = LinearEasing),
        label = "phaseTimeElapsedFraction",
    )
    val smoothFill by animateFloatAsState(
        targetValue = targetFill.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 210, easing = LinearEasing),
        label = "solidTahiniPhaseProgress",
    )
    val restartTitle = if (isBreak) "Restart break" else "Restart session"
    val repeatTargets = timer.repeatLastTargets()
    val lastTarget = repeatTargets.firstOrNull()
    // A preparation interval is one next phase, but it should be shown
    // together with the Session that follows, not as a separate destination.
    val nextPreparation = view.nextPhase?.takeIf {
        it.kind == PhaseKind.PREPARATION
    }
    val afterPreparation = nextPreparation?.let { prep ->
        val scheduled = timer.activePhasesSnapshot()
        val position = scheduled.indexOfFirst { it.id == prep.id }
        scheduled.getOrNull(position + 1)?.takeIf { it.kind == PhaseKind.POSE }
    }
    fun phaseLabel(phase: SchedulePhase?): String =
        PhaseDisplayNames.title(phase, session.rules)
    val trueClassLengthSeconds = run {
        val start = classClockTimes.classStartEpochMs
        val end = classClockTimes.classEndEpochMs
        if (start != null && end != null) ((end - start) / 1_000L).toInt()
        else view.totalSeconds
    }
    val currentRemainingLabel = when (view.phase?.kind) {
        PhaseKind.POSE -> "Current session remaining"
        PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK, PhaseKind.PREPARATION ->
            phaseLabel(view.phase) + " remaining"
        PhaseKind.SUMMARY -> "Class summary remaining"
        null -> "No current session / break"
    }
    Column(
        // D-147: only a 2dp top inset between the two-row quick controls
        // above and the Timer header; retain the comfortable side/bottom inset.
        modifier = Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Class timer", style = MaterialTheme.typography.titleLarge)
                Text(session.rules.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    when (view.status) {
                        TimerStatus.RUNNING -> "Running"
                        TimerStatus.PAUSED -> "Paused"
                        TimerStatus.READY -> "Ready"
                        TimerStatus.FINISHED -> "Finished"
                        TimerStatus.STOPPED -> "Stopped"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Column(horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Clock  " + showClassTime(wallClockMillis),
                    style = MaterialTheme.typography.headlineSmall)
                // Three matching lines directly under Clock, without
                // extra vertical gaps between start, end and Class length.
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    WallClockRow(
                        "Class start",
                        showClassTime(classClockTimes.classStartEpochMs),
                        enlargeLabel = true, compact = true,
                    )
                    WallClockRow(
                        "Class end",
                        showClassTime(classClockTimes.classEndEpochMs),
                        enlargeLabel = true, compact = true,
                    )
                    WallClockRow(
                        "Class length",
                        formatClassLength(trueClassLengthSeconds),
                        enlargeLabel = true, compact = true,
                    )
                }
            }
        }
        TimelinePhaseChart(
            phases = timer.activePhasesSnapshot(),
            runtimeTimeline = timer.runtimeTimeline(),
            classRemainingSeconds = classClockTimes.classRemainingSeconds
                ?: view.totalRemainingSeconds,
            classElapsedSeconds = classClockTimes.classElapsedSeconds ?: 0,
            currentPhaseId = view.phase?.id,
        )
        // Keep timer frame and actions together: no unrelated header or
        // controls card separating the actions from the countdown.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ElevatedCard(
            modifier = Modifier.fillMaxWidth().testTag("class_timer_face"),
            colors = CardDefaults.elevatedCardColors(
                // Increase contrast against the Night canvas only in the
                // active Timer card. White small text remains > 5:1.
                containerColor = if (designPalette == DesignPalette.NIGHT)
                    Color(0xFF4D7194) else MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Box(modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)) {
                if (isWork || isBreak || isPreparation) {
                    Box(modifier = Modifier.matchParentSize()) {
                        Box(
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(smoothFill.coerceIn(0f, 1f))
                                .background(tahini.copy(alpha = 0.23f)),
                        )
                    }
                }
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top) {
                    Text(phaseLabel(view.phase),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        // Keep the phase's Start/End/Length together as a
                        // compact time-information block with aligned digits.
                        WallClockRow(
                            "Start",
                            showPhaseTime(classClockTimes.currentPhaseStartEpochMs),
                            stabilizeTime = true, compact = true,
                        )
                        WallClockRow(
                            "End",
                            if (classClockTimes.paused) "— (paused)"
                            else showPhaseTime(classClockTimes.currentPhaseEndEpochMs),
                            stabilizeTime = true, compact = true,
                        )
                        view.phase?.let { active ->
                            val lengthLabel = when (active.kind) {
                                PhaseKind.POSE -> "Session length"
                                PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK -> "Break length"
                                PhaseKind.PREPARATION -> "Preparation length"
                                else -> null
                            }
                            lengthLabel?.let { label ->
                                WallClockRow(
                                    label,
                                    formatTime(active.durationSeconds),
                                    stabilizeTime = true, compact = true,
                                )
                            }
                        }
                    }
                }
                Text(formatTime(view.phaseRemainingSeconds),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFeatureSettings = "tnum"
                    ))
                Text(currentRemainingLabel)
                view.phase?.let { phase ->
                    // Session AND Break bars show ELAPSED time, filling from
                    // zero to full. Unlike the bar, the Break background drains.
                    SolidProgressBar(
                        progressFraction = if (isWork || isBreak || isPreparation) smoothElapsed
                            else DesignMotion.elapsedFraction(
                                phase.durationSeconds.toLong(),
                                view.phaseRemainingSeconds.toLong(),
                            ),
                        fillColor = tahini,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                }
                if (nextPreparation != null && afterPreparation != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("Next: Preparation" +
                            " (" + formatTime(nextPreparation.durationSeconds) + ")")
                        Text("Then: " + phaseLabel(afterPreparation) +
                            " (" + formatTime(afterPreparation.durationSeconds) + ")")
                    }
                } else {
                    Text("Next: " + phaseLabel(view.nextPhase) +
                        (view.nextPhase?.let {
                            " (" + formatTime(it.durationSeconds) + ")"
                        } ?: ""))
                }
            }
            }
        }
        // Class controls follow immediately below the timer frame.
        // No redundant "Class controls" title or extra framed card.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
                val underway = view.status == TimerStatus.RUNNING ||
                    view.status == TimerStatus.PAUSED
                // Five actions ALWAYS occupy one horizontal row. At very
                // narrow widths / enlarged accessibility fonts, scroll this
                // single row instead of wrapping or shrinking hit targets.
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()
                    .testTag("class_controls_row")) {
                    val gap = 4.dp
                    val minButtonWidth = if (LocalDensity.current.fontScale >= 1.3f)
                        78.dp else 58.dp
                    val buttonWidth = maxOf((maxWidth - gap * 4) / 5,
                        minButtonWidth)
                    val controlModifier = Modifier.width(buttonWidth)
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // All five actions share the 34dp visual outline of
                        // Awake ON/OFF while retaining 48dp interaction height.
                        SlimTimerAction(
                            label = if (view.status == TimerStatus.RUNNING)
                                "Pause" else "Resume",
                            onClick = onPauseResume,
                            enabled = underway && !planningBusy,
                            filled = true,
                            modifier = controlModifier,
                            tag = "class_control_pause_resume",
                        )
                        SlimTimerAction(
                            label = "Restart",
                            onClick = {
                                accept25RestWarning = false
                                confirmation = "restart"
                            },
                            enabled = underway && canRestartSegment && !planningBusy,
                            modifier = controlModifier,
                            tag = "class_control_restart",
                        )
                        SlimTimerAction(
                            label = "Repeat\nLast",
                            onClick = {
                                accept25RestWarning = false
                                selectedRepeatPhaseId =
                                    if (repeatTargets.size == 1) repeatTargets.first().id
                                    else null
                                confirmation = "repeat"
                            },
                            enabled = underway && lastTarget != null && !planningBusy,
                            modifier = controlModifier,
                            tag = "class_control_repeat_last",
                        )
                        SlimTimerAction(
                            label = "Next",
                            onClick = { accept25RestWarning = false; confirmation = "next" },
                            enabled = underway && !planningBusy,
                            modifier = controlModifier,
                            tag = "class_control_next",
                        )
                        SlimTimerAction(
                            label = "Exit",
                            onClick = { confirmation = "exit" },
                            danger = true,
                            modifier = controlModifier,
                            tag = "class_control_exit",
                        )
                    }
                }
                AtelierTextButton(
                    colors = atelierTextColors(),
                    onClick = { helpFor = "overview" },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.align(Alignment.End).heightIn(min = 40.dp)
                        .testTag("class_controls_help"),
                ) { Text("Help", style = MaterialTheme.typography.labelSmall) }
        }
        } // Timer frame + directly adjacent action row
        // The chart and current-phase clock already explain the plan.
        // Keep scheduler internals in the Run diagnostic report only.
        if (planningBusy) Text("Calculating Class plan…")
        timerError?.let { Text(it, color = atelierErrorTextColor()) }
        if (eventHistory.isNotEmpty()) {
            // Show about five recent actions without expanding the whole page.
            // All events remain available: swipe UP within this list to browse
            // backwards to the Run's Start. It does not discard old entries.
            val actionScroll = rememberLazyListState()
            LaunchedEffect(eventHistory.size) {
                if (actionScroll.firstVisibleItemIndex == 0) {
                    actionScroll.scrollToItem(0)
                }
            }
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Recent Class actions · ${eventHistory.size}",
                        style = MaterialTheme.typography.titleSmall)
                    LazyColumn(
                        state = actionScroll,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .testTag("class_action_history_scroll"),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        items(eventHistory.size,
                            key = { offset -> eventHistory.lastIndex - offset }) { offset ->
                            Text(
                                eventHistory[eventHistory.lastIndex - offset],
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 39.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val choice = confirmation
    if (choice != null) {
        val chosenRepeat = repeatTargets.firstOrNull {
            it.id == selectedRepeatPhaseId
        }
        val requiresRepeatChoice = choice == "repeat" && repeatTargets.size > 1
        // V4 presents exact replay/plan receipts from the actual worker
        // proposal; do not run the legacy generic Next preview in composition.
        val restWarning = if (timer.planningMode != null) false else when (choice) {
            "next" -> timer.nextRequiresRestWarning()
            "restart" -> timer.restartCurrentRequiresRestWarning()
            "repeat" -> chosenRepeat?.let {
                timer.repeatLastRequiresRestWarning(it.id)
            } ?: false
            else -> false
        }
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = {
                Text(when (choice) {
                    "exit" -> "End class and return?"
                    "next" -> if (nextPreparation != null &&
                        afterPreparation != null) {
                        "Skip to preparation (" +
                            formatTime(nextPreparation.durationSeconds) + ")?\n" +
                            "Then " + phaseLabel(afterPreparation) +
                            " (" + formatTime(afterPreparation.durationSeconds) + ")"
                    } else "Skip to " +
                        (view.nextPhase?.let(::phaseLabel) ?: "Class end") + "?"
                    "repeat" -> if (requiresRepeatChoice)
                        "Repeat Last — choose what to repeat"
                    else "Repeat previous " +
                        (chosenRepeat?.let(::phaseLabel) ?: "phase") + " in full?"
                    else -> "Restart current " + (if (isBreak) "break?" else "session?")
                })
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (choice) {
                        "exit" -> "End the current Run and return to saved Classes. " +
                            "The saved approved Class is unchanged."
                        "next" -> "Next immediately skips the remainder of the current " +
                            "phase and enters the next one. It is rejected if the " +
                            "approved fixed finish cannot be preserved."
                        "repeat" -> if (chosenRepeat?.kind == PhaseKind.PREPARATION) {
                            "Repeat the full ${chosenRepeat.durationSeconds}-second preparation, then return to " +
                                "the current Session. The Class finish stays fixed. " +
                                "The repeat is rejected if compensation cannot fit."
                        } else {
                            "Repeat the previous Session/Break for its FULL original " +
                                "length. When this is an opening-group Session, " +
                                "its preparation follows again if included in the approved plan. " +
                                "Past real activity stays recorded and the fixed " +
                                "Class finish is preserved where feasible."
                        }
                        else -> "Restart the CURRENT Session/Break for its FULL length. " +
                            "Actual time already worked remains part of the 25/5 safety " +
                            "calculation. Future Sessions compensate where feasible."
                    })
                    if (requiresRepeatChoice) {
                        Text("Would you like to repeat the " +
                            (repeatTargets.firstOrNull { it.kind == PhaseKind.PREPARATION }?.durationSeconds ?: 0) +
                            "-second preparation " +
                            "or the previous Session?")
                        repeatTargets.forEach { target ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedRepeatPhaseId == target.id,
                                    onClick = {
                                        selectedRepeatPhaseId = target.id
                                        accept25RestWarning = false
                                    },
                                    modifier = Modifier.testTag(
                                        if (target.kind == PhaseKind.PREPARATION)
                                            "repeat_last_choose_preparation"
                                        else "repeat_last_choose_previous_session"
                                    ),
                                )
                                Text(
                                    if (target.kind == PhaseKind.PREPARATION)
                                        "Preparation — " + formatTime(target.durationSeconds)
                                    else phaseLabel(target) + " — " +
                                        formatTime(target.durationSeconds),
                                )
                            }
                        }
                        Text("Repeating the previous Session also includes its " +
                            "preparation afterward. The approved Class " +
                            "finish remains fixed; an impossible repeat is rejected.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (restWarning) {
                        Text(
                            if (choice == "next")
                                "25/5 REST WARNING: this revised future would increase " +
                                    "planned work beyond 25 minutes without a qualifying " +
                                    "5-minute break. Confirm to continue."
                            else "25/5 REST WARNING: this full repeat would exceed 25 " +
                                "accumulated work minutes without an actual break of " +
                                "at least 5 minutes. Confirm that you want to continue.",
                            color = atelierErrorTextColor(),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = accept25RestWarning,
                                onCheckedChange = { accept25RestWarning = it },
                                modifier = Modifier.testTag("runtime_25_5_acknowledge"),
                            )
                            Text("I understand and approve this 25/5 exception.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                AtelierTextButton(
                    colors = atelierTextColors(),
                    enabled = (!requiresRepeatChoice || chosenRepeat != null) &&
                        (!restWarning || accept25RestWarning),
                    onClick = {
                        confirmation = null
                        when (choice) {
                            "exit" -> onExit()
                            "next" -> onNextPhase(restWarning && accept25RestWarning)
                            "repeat" -> onRepeatLast(chosenRepeat?.id, accept25RestWarning)
                            else -> onRestartSession(accept25RestWarning)
                        }
                        accept25RestWarning = false
                    },
                ) { Text("Confirm") }
            },
            dismissButton = {
                AtelierTextButton(colors = atelierTextColors(), onClick = {
                    confirmation = null
                    accept25RestWarning = false
                }) { Text("Cancel") }
            },
        )
    }
    val selectedHelp = helpFor
    if (selectedHelp != null) {
        val title = when (selectedHelp) {
            "overview" -> "Class controls"
            "pause" -> "Pause / Resume"
            "restart" -> restartTitle
            "repeat" -> "Repeat previous Session/Break"
            "exit" -> "Exit class"
            else -> "Next phase"
        }
        val explanation = when (selectedHelp) {
            "overview" ->
                "Pause / Resume: pause and continue the current phase.\n\n" +
                "Restart: repeat the CURRENT regular Session/Break in full.\n\n" +
                "Repeat Last: repeat the PREVIOUS regular Session/Break in full. " +
                    "The button locks until the replay naturally completes or Next " +
                    "successfully skips it; Restart does not clear that lock.\n\n" +
                "Next: advance to the next phase and unlock Repeat Last after " +
                    "a replay.\n\n" +
                "Exit: end this Class with confirmation.\n\n" +
                "An entered Special Break may never be repeated/restarted. " +
                "25/5 warnings, the approved finish and the saved Class are protected."
            "pause" ->
                "Pause holds the current session or break. Resume continues from the same point. " +
                    "Time spent paused is compensated, where feasible, by shortening " +
                    "only the final two regular sessions according to your chosen ending."
            "exit" ->
                "Exit ends the currently running Class now and returns to the saved " +
                    "Class list in Timer. Your saved and approved Class, schedule, " +
                    "sound selections and other saved Classes are not deleted or changed. " +
                    "Exit asks for confirmation and does not play a completion melody."
            "repeat" ->
                "Repeat Last starts the immediately previous Session or Break from its " +
                    "beginning for its FULL length. This is not an Undo-Next action. " +
                    "It returns to the current phase afterward, compensating where " +
                    "possible without moving the approved Class finish. If actual " +
                    "consecutive work plus the repeated Session exceeds 25 minutes " +
                    "without 5 minutes of real rest, user acknowledgement is required. " +
                    "If compensation is impossible, no change is made."
            "restart" ->
                "Restart only the currently active " +
                    (if (isBreak) "Break" else "Session") +
                    ", not the entire Class. Its start clock resets to now, while " +
                    "the Class start and expected finish remain unchanged. The repeat " +
                    "time is balanced against the final two regular Sessions according " +
                    "to the approved ending choice. If the first final Session is already " +
                    "completed, only the second can change. A short future final " +
                    "pair may merge with the intervening break. On success the " +
                    (if (isBreak) "break-end melody B" else "session-end melody A") +
                    " plays. Restart is unavailable in Class summary and rejected " +
                    "without sound if a safe adjustment is impossible."
            else ->
                "Next advances to the next phase of this Class, not another saved Class. " +
                    "Use it even during the final two Sessions: earlier completed work is " +
                    "never rewritten. The live timeline keeps actual past duration; " +
                    "sufficient recovered time inserts a full regular Session and Break " +
                    "before the re-split final two. Next is rejected when it would " +
                    "make the Class finish early, rewrite observed work, or shorten " +
                    "the fixed Summary. Natural entry to Summary plays C once; " +
                    "other successful phase skips play A after a Session and B " +
                    "after a Break. To end the Class early on purpose use Exit. " +
                    "An impossible Next leaves your running and saved Classes unchanged."
        }
        AlertDialog(
            onDismissRequest = { helpFor = null },
            title = { Text(title) },
            text = { Text(explanation) },
            confirmButton = {
                AtelierTextButton(colors = atelierTextColors(), onClick = { helpFor = null }) { Text("Close") }
            },
        )
    }

}

/** Elapsed-time tahini bar without Material3's trailing stop-indicator dot. */
@Composable
private fun SolidProgressBar(
    progressFraction: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)),
    ) {
        Box(
            modifier = Modifier.fillMaxHeight()
                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                .background(fillColor),
        )
    }
}

/** Fixed-sized phase digits prevent End seconds from making the card jump. */
@Composable
private fun WallClockRow(
    label: String,
    value: String,
    enlargeLabel: Boolean = false,
    stabilizeTime: Boolean = false,
    compact: Boolean = false,
) {
    val small = MaterialTheme.typography.labelSmall
    Row(
        modifier = Modifier.heightIn(min = if (compact) 20.dp else 24.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = (if (enlargeLabel)
                small.copy(fontSize = small.fontSize * 1.3f) else small)
                .let { if (compact) it.copy(lineHeight = 18.sp) else it },
            maxLines = 1,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            value,
            style = (if (stabilizeTime) MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.Monospace
            ) else MaterialTheme.typography.bodyLarge)
                .let { if (compact) it.copy(lineHeight = 20.sp) else it },
            // Monospaced digits keep a ticking clock stable without forcing
            // a wide empty field before shorter values such as "05:00".
            // Every label stays directly beside its value (4dp gap).
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Approved Class length, not the compensated live countdown (hours:minutes). */
private fun formatClassLength(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%02d:%02d".format(safe / 3600, (safe / 60) % 60)
}

private fun formatTime(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe / 60) % 60
    val remain = safe % 60
    return if (hours > 0) {
        "%02d:%02d:%02d".format(hours, minutes, remain)
    } else {
        "%02d:%02d".format(minutes, remain)
    }
}
