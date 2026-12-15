package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test

/** Exact anonymized D167 Next fixture; no private report copied. */
class D168EvenThreeFallbackTest {
    private val engine = ScheduleEngine()
    private fun session(choice: FinalPoseChoice = FinalPoseChoice.even()) =
        engine.approve(engine.generate(SessionRules("qa","QA",10800,900,
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,
            specialBreakCount=1),choice), acknowledgeWarnings=true)
    private fun plan(s: ApprovedSession, credit: Int,
        boundary: ReflowBoundary = ReflowBoundary(protectedThroughIndex=0,nextIndex=1)) =
        FinalPairCompensation.reflow(s,s.phases,-credit,true,boundary)
    private fun regular(phases: List<SchedulePhase>) =
        phases.filter { it.kind==PhaseKind.POSE && it.poseSource==PoseSource.REGULAR }
    private fun assertSafe(s: ApprovedSession, phases: List<SchedulePhase>, credit: Int) {
        assertEquals(s.rules.totalSeconds+credit, phases.last().endSeconds)
        assertEquals(900, phases.last().durationSeconds)
        assertEquals(s.phases.take(2), phases.take(2))
        assertEquals(s.phases.filter { it.kind==PhaseKind.SPECIAL_BREAK }.map { it.id },
            phases.filter { it.kind==PhaseKind.SPECIAL_BREAK }.map { it.id })
        assertEquals(phases.size, phases.map { it.id }.distinct().size)
        assertTrue(phases.zipWithNext().all { (a,b)->a.endSeconds==b.startSeconds })
    }
    @Test fun reportedNextCreditUsesThreeEqualSessionsAndTwoFiveMinuteBreaks() {
        val s=session()
        val p=plan(s,1492).phases
        assertEquals(listOf(997,997,998), regular(p).takeLast(3).map { it.durationSeconds })
        val tail=p.dropWhile { it.id!=regular(p).takeLast(3).first().id }.dropLast(1)
        assertEquals(listOf(997,300,997,300,998),tail.map { it.durationSeconds })
        assertEquals(3592,tail.sumOf { it.durationSeconds })
        assertFalse(PlanRestRisk.increased(s.phases,p))
        assertSafe(s,p,1492)
    }
    @Test fun exactTwentyFiveMinutePairStaysUnchanged() {
        val s=session()
        val p=plan(s,1200).phases
        assertEquals(s.phases.map { it.id },p.map { it.id })
        assertEquals(listOf(1500,1500),regular(p).takeLast(2).map { it.durationSeconds })
        assertSafe(s,p,1200)
    }
    @Test fun oneSecondOverPairLimitUsesThreeAndRoundingIsExact() {
        val s=session()
        val p=plan(s,1201).phases
        assertEquals(listOf(900,900,901),regular(p).takeLast(3).map { it.durationSeconds })
        assertSafe(s,p,1201)
        assertFalse(PlanRestRisk.increased(s.phases,p))
    }
    @Test fun existingWholeCycleInsertionStillPreferredWhenSafe() {
        val s=session()
        val p=plan(s,1501).phases
        assertEquals(listOf(1500,750,751),regular(p).takeLast(3).map { it.durationSeconds })
        assertSafe(s,p,1501)
    }
    @Test fun remainderAndCustomNeverUseEvenFallback() {
        for (choice in listOf(FinalPoseChoice.remainder(),FinalPoseChoice.custom(1200))) {
            val s=session(choice)
            val p=plan(s,1492).phases
            assertEquals(s.phases.map { it.id },p.map { it.id })
            assertTrue(PlanRestRisk.increased(s.phases,p))
            assertSafe(s,p,1492)
        }
    }
    @Test fun initialFinishRemainsOriginalAndNoRebuildOnResume() {
        val s=session()
        val initial=FinalPairCompensation.reflowInitialFinish(s,-1492).phases
        assertEquals(listOf(1646,1646),regular(initial).takeLast(2).map { it.durationSeconds })
        val locked=plan(s,1492,ReflowBoundary(noActiveTailRebuild=true)).phases
        assertEquals(s.phases.map { it.id },locked.map { it.id })
        assertTrue(PlanRestRisk.increased(s.phases,locked))
    }
    @Test fun actualNextPreviewAndCommitAgreeWithoutConsentAndDeadlineMovesNever() {
        val s=session()
        var now=0L
        val timer=MonotonicSessionTimer(s){now}
        timer.start()
        val deadline=timer.recoverySnapshot().physicalDeadlineMs
        now=7788L
        assertFalse(timer.nextRequiresRestWarning())
        assertEquals(PhaseKind.SHORT_BREAK,timer.nextPhase().view.phase?.kind)
        val p=timer.activePhasesSnapshot()
        assertEquals(listOf(997,997,998),regular(p).takeLast(3).map { it.durationSeconds })
        assertEquals(deadline,timer.recoverySnapshot().physicalDeadlineMs)
        assertTrue(kotlin.math.abs(timer.view().totalRemainingSeconds*1000L-(deadline!!-now))<2000)
        assertEquals(10800,s.phases.last().endSeconds)
        assertEquals(900,p.last().durationSeconds)
        val before=p.map{it.id}
        timer.pause();now+=5000;timer.resume()
        assertEquals(before,timer.activePhasesSnapshot().map{it.id})
        assertEquals(deadline,timer.recoverySnapshot().physicalDeadlineMs)
    }
    @Test fun insufficientOrdinaryRestKeepsOriginalPairAndWarning() {
        val s=engine.approve(engine.generate(SessionRules("short-rest","QA",
            10500,900,poseSeconds=1500,shortBreakSeconds=240,
            specialBreakSeconds=900,specialBreakCount=1),
            FinalPoseChoice.even()),acknowledgeWarnings=true)
        val pair=regular(s.phases).takeLast(2)
        val credit=3100-pair.sumOf { it.durationSeconds }
        assertTrue(credit>0)
        val p=plan(s,credit).phases
        assertEquals(s.phases.map { it.id },p.map { it.id })
        assertEquals(listOf(1550,1550),regular(p).takeLast(2).map { it.durationSeconds })
        assertTrue(PlanRestRisk.increased(s.phases,p))
    }

    @Test fun enteredEndingCannotBeRewrittenToThree() {
        val s=session()
        val first=s.phases.indexOfLast { it.kind==PhaseKind.POSE }-2
        val p=plan(s,1492,ReflowBoundary(protectedThroughIndex=first-1,nextIndex=first)).phases
        assertEquals(s.phases.take(first),p.take(first))
        assertEquals(s.phases[first].id,p[first].id)
        assertEquals(s.phases[first].startSeconds,p[first].startSeconds)
        // Existing last-only rules may add a regular cycle, but cannot rewrite
        // the newly entered first final Session into a three-way split.
        assertEquals(s.phases[first].durationSeconds,p[first].durationSeconds)
    }
}
