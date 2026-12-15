package com.ateliertime.domain

import com.ateliertime.android.ClassVolumeLevels
import com.ateliertime.android.OpeningDraft
import com.ateliertime.android.freshEditorInput
import org.junit.Assert.*
import org.junit.Test

/** D167: old approved plans remain valid; only Editor's new duration changes. */
class D167VolumeAndPreparationTest {
    private val engine = ScheduleEngine()
    private val draft = freshEditorInput().copy(
        opening = listOf(OpeningDraft(1, "4", "1", "0"),
            OpeningDraft(2, "2", "4", "5")),
        cycleStart = CycleStart.BREAK_FIRST,
    )
    private fun rules(seconds: Int = 10) = draft.toRules().copy(preparationSeconds = seconds)
    private fun approved(seconds: Int = 10): ApprovedSession {
        val candidate = engine.generate(rules(seconds), FinalPoseChoice.remainder())
        assertFalse(candidate.issues.toString(), candidate.hasBlockingIssues)
        return engine.approve(candidate, acknowledgeWarnings = true)
    }

    @Test fun newEditorUsesTenSecondsOnlyForMultipleSessions() {
        assertEquals(10, draft.toRules().preparationSeconds)
        assertEquals(0, draft.copy(opening = emptyList()).toRules().preparationSeconds)
        assertEquals(0, draft.copy(opening = listOf(OpeningDraft(1, "1", "1", "5")))
            .toRules().preparationSeconds)
    }
    @Test fun editorBudgetIncludesAllTenSecondPhasesWithNoNewBoundaryBreaks() {
        val old = approved(5)
        val current = approved()
        val phases = current.phases
        val prep = phases.filter { it.kind == PhaseKind.PREPARATION }
        assertEquals(4, prep.size)
        assertEquals(40, prep.sumOf { it.durationSeconds })
        assertEquals(20, old.phases.filter { it.kind == PhaseKind.PREPARATION }
            .sumOf { it.durationSeconds })
        assertEquals(listOf(60,60,60,60,240,240),
            phases.filter { it.poseSource == PoseSource.OPENING }.map { it.durationSeconds })
        assertTrue(prep.all { it.durationSeconds == 10 && it.breakOrdinal == null })
        for (index in phases.indices.filter { phases[it].kind == PhaseKind.PREPARATION }) {
            assertEquals(PhaseKind.POSE, phases[index - 1].kind)
            assertEquals(PhaseKind.POSE, phases[index + 1].kind)
            assertEquals(phases[index - 1].openingGroupId, phases[index + 1].openingGroupId)
        }
        assertEquals(old.phases.last().endSeconds, phases.last().endSeconds)
        assertEquals(10800, phases.last().endSeconds)
        assertEquals(900, phases.last().durationSeconds)
        phases.zipWithNext().forEach { (a,b) -> assertEquals(a.endSeconds,b.startSeconds) }
        assertEquals(1, phases.count { it.kind == PhaseKind.SPECIAL_BREAK })
    }
    @Test fun invalidDurationAndImpossibleBudgetAreBlockedInEditor() {
        assertTrue(engine.generate(rules(7)).hasBlockingIssues)
        assertTrue(engine.generate(rules().copy(totalSeconds = 5 * 60, summarySeconds = 0))
            .hasBlockingIssues)
    }
    @Test fun savedZeroFiveAndTenRemainExactAndSeparate() {
        for (seconds in listOf(0,5,10)) {
            val storage = object : PresetStore {
                var data = PresetCollection()
                override fun read() = data
                override fun write(value: PresetCollection) { data = value }
            }
            val catalog = PresetCatalog(storage, engine) { "saved-$seconds" }
            val plan = approved(seconds)
            val saved = catalog.save(plan, "Saved $seconds")
            val reopened = catalog.open(saved.id)
            assertEquals(seconds, reopened.rules.preparationSeconds)
            assertEquals(plan.phases, reopened.phases)
            assertEquals(saved.timelineSignature, PresetCatalog.signature(reopened))
        }
    }
    @Test fun tenSecondRepeatPreservesPhysicalDeadline() {
        var now = 20_000L
        val timer = MonotonicSessionTimer(approved()) { now }
        timer.start()
        val deadline = timer.recoverySnapshot().physicalDeadlineMs
        now += 71_000L
        timer.update()
        val prep = timer.repeatLastTargets().first()
        assertEquals(PhaseKind.PREPARATION, prep.kind)
        assertEquals(10, prep.durationSeconds)
        val repeated = timer.repeatLastFullKeepingEndTime(targetPhaseId = prep.id)
        assertEquals(10, repeated.phase?.durationSeconds)
        assertEquals(deadline, timer.recoverySnapshot().physicalDeadlineMs)
        assertEquals(repeated.totalSeconds, timer.activePhasesSnapshot().last().endSeconds)
    }
    @Test fun nextShowsApprovedTenSecondPhaseWithoutRuntimeInjection() {
        var now = 0L
        val plan = approved()
        val timer = MonotonicSessionTimer(plan) { now }
        timer.start()
        assertEquals(plan.phases, timer.activePhasesSnapshot())
        val next = timer.view().nextPhase
        assertEquals(PhaseKind.PREPARATION, next?.kind)
        assertEquals(10, next?.durationSeconds)
        now = 60_000L
        assertEquals(10, timer.update().view.phase?.durationSeconds)
    }
    @Test fun phaseAndNotificationLabelsReflectActualLegacyOrNewDuration() {
        for (seconds in listOf(5,10)) {
            var now = 0L
            val plan = approved(seconds)
            val timer = MonotonicSessionTimer(plan) { now }
            timer.start()
            now = 60_000L
            val view = timer.update().view
            assertEquals("Preparation · $seconds seconds", PhaseDisplayNames.title(view.phase, plan.rules))
            for (rules in listOf(null,plan.rules)) {
                val note = TimerNotificationFormatter.forActiveClass("QA", view, view.totalRemainingSeconds, rules)
                assertTrue(note.summary.contains("Preparation · $seconds seconds"))
            }
        }
    }
    @Test fun protectedAlarmReadbackShowsActualMinimumNotRequestedZero() {
        val actual = ClassVolumeLevels(8,15,1,15,0,1)
        assertEquals(6, actual.alarmPercent())
        assertEquals(1, actual.selectedMin(true))
        assertEquals(1, VolumeSliderMath.selectedTarget(0, actual.alarmMin, actual.alarmMax))
        assertTrue(SoundSettings().afterSelectedStreamVolumeChange(actual.selected(true)).timerSoundsEnabled)
    }
    @Test fun mediaZeroAndZeroCapableAlarmBothReflectActualZero() {
        val actual = ClassVolumeLevels(0,15,0,7,0,0)
        for (alarm in listOf(false,true)) {
            assertEquals(0, actual.selectedMin(alarm))
            assertFalse(SoundSettings().afterSelectedStreamVolumeChange(actual.selected(alarm)).timerSoundsEnabled)
        }
    }
    @Test fun independentHardwareReadbackDoesNotReplaceOtherStream() {
        val before = ClassVolumeLevels(4,15,2,7,0,1)
        val afterAlarm = before.copy(alarm = 7)
        val afterMedia = afterAlarm.copy(media = 3)
        assertEquals(26, afterAlarm.mediaPercent())
        assertEquals(100, afterAlarm.alarmPercent())
        assertEquals(20, afterMedia.mediaPercent())
        assertEquals(100, afterMedia.alarmPercent())
    }
    @Test fun actualClampedOrDelayedReadbackIsNotTheRequestedPercent() {
        val requested = 100
        val actual = ClassVolumeLevels(4,15,3,7,0,1)
        assertEquals(7, VolumeSliderMath.selectedTarget(requested, actual.alarmMin, actual.alarmMax))
        assertEquals(42, actual.alarmPercent())
        assertNotEquals(requested, actual.alarmPercent())
        assertEquals(100, actual.copy(alarm = 7).alarmPercent())
    }
    @Test fun allLegalHardwareStepsRoundTripOnTypicalStreams() {
        for (max in listOf(7,15,25)) for (min in listOf(0,1)) {
            for (index in min..max) {
                assertEquals(index, VolumeSliderMath.selectedTarget(
                    VolumeSliderMath.percent(index,max),min,max))
            }
        }
    }
}
