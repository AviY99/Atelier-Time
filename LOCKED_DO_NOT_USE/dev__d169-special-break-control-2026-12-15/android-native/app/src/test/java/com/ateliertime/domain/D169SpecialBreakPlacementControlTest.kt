package com.ateliertime.domain

import com.ateliertime.android.EditorInput
import com.ateliertime.android.OpeningDraft
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Exact selected native campaign sequences, not a substitute scheduling model. */
class D169SpecialBreakPlacementControlTest {
    private fun approved(ex: String): ApprovedSession {
        val long = ex in listOf("A", "B")
        val editor = EditorInput(name="D169 "+ex,
            totalMinutes=if(long) "180" else "90",
            summaryMinutes=if(long) "15" else "10",
            poseMinutes=if(long) "25" else "14", normalBreakMinutes="5",
            specialBreakMinutes=if(long) "15" else "10", specialCount="1",
            opening=when(ex) {
                "A" -> listOf(OpeningDraft(1,"4","1","0"),OpeningDraft(2,"4","4","5"))
                "D" -> listOf(OpeningDraft(1,"4","1","5"))
                else -> emptyList()
            }, cycleStart=if(ex=="B") CycleStart.POSE_FIRST else CycleStart.BREAK_FIRST,
            automaticPlacement=true, manualOrdinals="3")
        val engine=ScheduleEngine()
        return engine.approve(engine.generate(editor.toRules(),FinalPoseChoice.even()),acknowledgeWarnings=true)
    }

    private class Run(val session: ApprovedSession) {
        var now=0L
        val timer=MonotonicSessionTimer(session){now}
        init { timer.start() }
        fun advance(target:Long) {
            require(target>=now)
            while(now<target) {
                val v=timer.view()
                if(v.status==TimerStatus.PAUSED) { now=target; break }
                check(v.status==TimerStatus.RUNNING)
                val remain=v.phaseRemainingMillis ?: error("No active phase")
                check(remain>0)
                now=minOf(target,now+remain)
                timer.update()
            }
        }
        fun special()=timer.activePhasesSnapshot().single{it.kind==PhaseKind.SPECIAL_BREAK}
        fun forecast():Long {
            val v=timer.view()
            val p=v.phase ?: error("No active phase")
            val cursor=p.endSeconds*1000L-(v.phaseRemainingMillis?:error("No remainder"))
            return now+special().startSeconds*1000L-cursor
        }
        fun next() {
            val before=timer.recoverySnapshot()
            assertFalse(timer.nextRequiresRestWarning())
            assertEquals(before,timer.recoverySnapshot())
            timer.nextPhase()
            verify()
        }
        fun restart() {
            assertFalse(timer.restartCurrentRequiresRestWarning())
            timer.restartCurrentSegmentKeepingEndTime()
            verify()
        }
        fun verify() {
            val p=timer.activePhasesSnapshot()
            assertEquals(session.rules.specialBreakSeconds,special().durationSeconds)
            assertEquals(session.rules.summarySeconds,p.last().durationSeconds)
            assertEquals(session.rules.totalSeconds*1000L,timer.recoverySnapshot().physicalDeadlineMs)
            assertTrue(p.zipWithNext().all{(a,b)->a.endSeconds==b.startSeconds})
            assertEquals(p.size,p.map{it.id}.distinct().size)
        }
    }

    @Test fun thresholdUsesConfiguredRegularPoseCappedAt20Minutes() {
        assertEquals(48000L,SpecialBreakPlacementControl.thresholdMillis(60))
        assertEquals(672000L,SpecialBreakPlacementControl.thresholdMillis(840))
        assertEquals(1200000L,SpecialBreakPlacementControl.thresholdMillis(1500))
        assertEquals(1200000L,SpecialBreakPlacementControl.thresholdMillis(2400))
    }

    @Test fun originalEditorSchedulesUnchanged() {
        for((ex,seconds) in listOf("A" to 4860,"B" to 5100,"C" to 2280,"D" to 2550)) {
            val s=approved(ex)
            assertEquals(seconds,s.phases.single{it.kind==PhaseKind.SPECIAL_BREAK}.startSeconds)
            assertEquals(s.rules.totalSeconds,s.phases.last().endSeconds)
        }
    }

    @Test fun recordedA0665NextReducesThirtyMinuteShiftAndDoesNotAnchorLaterRepeat() {
        val r=Run(approved("A")); val saved=r.session.phases.toList()
        r.advance(1800000L);r.timer.pause()
        r.advance(1892597L);r.next()
        assertEquals("phase_21",r.special().id)
        assertEquals(5492597L,r.forecast())
        r.advance(2175533L)
        val prior=r.forecast()
        assertEquals(5492597L,prior)
        r.next()
        assertEquals(5475533L,r.forecast())
        assertEquals(17064L,abs(r.forecast()-prior))
        r.advance(2363597L)
        val before=r.forecast()
        val target=r.timer.repeatLastTargets().first()
        r.timer.repeatLastFullKeepingEndTime(acknowledgeRestWarning=true,targetPhaseId=target.id)
        // Balance takes priority when no eligible alternative. Large shift survives.
        assertEquals("phase_19",r.special().id)
        assertTrue(abs(r.forecast()-before)>=1200000L)
        r.verify()
        assertEquals(saved,r.session.phases)
    }

    @Test fun recordedC0832NextUsesRelativeThresholdAndPreservesPrefix() {
        val r=Run(approved("C"))
        r.advance(159000L);r.timer.pause()
        r.advance(219000L);r.next()
        r.advance(576550L);r.next()
        r.advance(598788L)
        val before=r.forecast()
        val p=r.timer.activePhasesSnapshot()
        val entered=p.indexOfFirst{it.id==r.timer.view().nextPhase?.id}
        assertTrue(entered>=0)
        r.next()
        assertEquals("phase_5",r.special().id)
        assertEquals(1438788L,r.forecast())
        assertEquals(277762L,abs(r.forecast()-before))
        assertEquals(p.take(entered),r.timer.activePhasesSnapshot().take(entered))
    }

    @Test fun recordedD0792RestartAfterOpeningKeepsSmallShift() {
        val r=Run(approved("D"))
        r.advance(263000L);r.restart()
        r.advance(750402L)
        val before=r.forecast()
        val current=r.timer.view().phase
        r.restart()
        assertEquals("phase_12",r.special().id)
        assertEquals(2730402L,r.forecast())
        assertEquals(127402L,abs(r.forecast()-before))
        assertEquals(current,r.timer.view().phase)
    }

    @Test fun manualEqualDurationAndConsumedSpecialNeverEnterControl() {
        val s=approved("B"); val p=s.phases
        val i=p.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}
        val cursor=p[i].startSeconds*1000L
        fun choose(rules:SessionRules,entered:Int,oldCursor:Long) =
            SpecialBreakPlacementControl.choose(p,p,entered,0L,oldCursor,0L,
                s.rules.totalSeconds*1000L,0L,rules)
        assertSame(p,choose(s.rules.copy(placement=SpecialBreakPlacement.manual(listOf(3))),0,0L))
        assertSame(p,choose(s.rules.copy(specialBreakSeconds=s.rules.shortBreakSeconds),0,0L))
        assertSame(p,choose(s.rules,i,cursor))
    }

    @Test fun pauseResumeDoesNotRelocateSpecialOrMovePhysicalDeadline() {
        val r=Run(approved("C"))
        val id=r.special().id
        r.advance(30000L);r.timer.pause()
        r.advance(35000L);r.timer.resume()
        assertEquals(id,r.special().id)
        r.verify()
    }
}
