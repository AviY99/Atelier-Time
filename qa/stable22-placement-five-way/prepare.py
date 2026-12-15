#!/usr/bin/env python3
"""QA-only source overlays for exact D168 scratch copies; no product changes."""
import sys
from pathlib import Path

root=Path(sys.argv[1]); mode=sys.argv[2]
assert mode in ("D167","D168","D168-Net","D168-Gross","D168-Hybrid")
domain=root/"android-native/app/src/main/java/com/ateliertime/domain"
harness=Path(sys.argv[3])
def replace(text,old,new):
    if text.count(old)!=1:
        raise RuntimeError("Expected exactly one source anchor: "+old[:180])
    return text.replace(old,new,1)
def edit(path,pairs):
    s=path.read_text(encoding="utf-8")
    for old,new in pairs:s=replace(s,old,new)
    path.write_text(s,encoding="utf-8")
if mode in ("D168-Net","D168-Hybrid"):
    # Initial Editor DP: count only posing, including opening groups.
    # Score actual post-Even split final-pair slots, if the split is legal.
    # All other placement constraints remain in the original implementation.
    net_weight="1.0" if mode=="D168-Net" else "0.5"
    edit(domain/"ScheduleEngine.kt",[
        ("else -> chooseAutomatic(rules)","else -> chooseAutomatic(rules, choice)"),
        ("private data class Scored(val score: Long,","private data class Scored(val score: Double,"),
        ("private fun chooseAutomatic(rules: SessionRules): Attempt {",
         "private fun chooseAutomatic(rules: SessionRules, choice: FinalPoseChoice?): Attempt {"),
        ("""        val slots = virtual.phases.filter {
            it.kind == PhaseKind.SHORT_BREAK && it.openingGroupId == null
        }""","""        // QA overlay: evaluate slots after the same legal Even/Custom ending split.
        val scoringPhases = virtual.phases.toMutableList()
        val last = scoringPhases.indexOfLast {
            it.kind == PhaseKind.POSE && it.poseSource == PoseSource.REGULAR
        }
        if (last >= 2 && scoringPhases[last].durationSeconds < rules.poseSeconds &&
            scoringPhases[last-2].kind == PhaseKind.POSE &&
            scoringPhases[last-2].poseSource == PoseSource.REGULAR &&
            scoringPhases[last-1].kind in setOf(PhaseKind.SHORT_BREAK, PhaseKind.SPECIAL_BREAK)) {
            val a = scoringPhases[last-2]
            val b = scoringPhases[last-1]
            val c = scoringPhases[last]
            val available = a.durationSeconds + c.durationSeconds
            val split = when(choice?.mode) {
                FinalPoseMode.EVEN_SPLIT -> (available / (2 * SECONDS_PER_MINUTE)) * SECONDS_PER_MINUTE
                FinalPoseMode.CUSTOM_SPLIT -> choice.firstPoseSeconds ?: 0
                else -> a.durationSeconds
            }
            if (split >= SECONDS_PER_MINUTE && split <= available-SECONDS_PER_MINUTE &&
                split % SECONDS_PER_MINUTE == 0) {
                val endA = a.startSeconds + split
                val endB = endA + b.durationSeconds
                scoringPhases[last-2] = a.shifted(a.startSeconds,endA)
                scoringPhases[last-1] = b.shifted(endA,endB)
                scoringPhases[last] = c.shifted(endB,c.endSeconds)
            }
        }
        val slots = scoringPhases.filter {
            it.kind == PhaseKind.SHORT_BREAK && it.openingGroupId == null
        }
        val netTotal = scoringPhases.filter { it.kind == PhaseKind.POSE }.sumOf { it.durationSeconds.toLong() }
        val netBefore = slots.map { slot ->
            scoringPhases.filter { it.kind == PhaseKind.POSE && it.endSeconds <= slot.startSeconds }
                .sumOf { it.durationSeconds.toLong() }
        }
        val netWeight = """+net_weight),
        ("previous[0] = Scored(0L, emptyList())","previous[0] = Scored(0.0, emptyList())"),
        ("""                val targetError = abs(
                    twiceCenter * (count + 1).toLong() -
                        2L * rules.workSeconds * selectedIndex
                )""","""                val target = selectedIndex.toDouble() / (count + 1)
                val grossError = abs(twiceCenter / (2.0 * rules.workSeconds) - target)
                val netError = if (netTotal > 0) abs(netBefore[slotIndex-1].toDouble()/netTotal-target) else 0.0
                val targetError = netWeight * netError + (1.0-netWeight) * grossError"""),
        ("if (a.score != b.score) return a.score < b.score",
         "if (abs(a.score-b.score)>1e-12) return a.score < b.score"),
    ])
if mode in ("D168-Gross","D168-Hybrid"):
    net_weight="0.0" if mode=="D168-Gross" else "0.5"
    # Pass real physical clock at the proposed entry; virtual cursor is not wall time.
    edit(domain/"MonotonicSessionTimer.kt",[
        ("""        workedSeconds = performedWorkSeconds(),
        ordinaryBreakSeconds = session.rules.shortBreakSeconds,
        specialBreakSeconds = session.rules.specialBreakSeconds,
        automatic = session.rules.placement.automatic,
    )""","""        workedSeconds = performedWorkSeconds(),
        ordinaryBreakSeconds = session.rules.shortBreakSeconds,
        specialBreakSeconds = session.rules.specialBreakSeconds,
        automatic = session.rules.placement.automatic,
        qaPhysicalElapsedMs = nowMillis() - (originalStartMs ?: nowMillis()),
        qaPhysicalGrossMs = (physicalDeadlineMs ?: nowMillis()) -
            (originalStartMs ?: nowMillis()) - session.rules.summarySeconds * 1000L,
    )""")])
    # The DP retains the original eligible slots, ordinal targets, protection,
    # original-slot tie preference, and retiming/validation. Only its score changes.
    edit(domain/"SpecialBreakRebalancer.kt",[
        ("""        specialBreakSeconds: Int,
        automatic: Boolean,
    ): List<SchedulePhase> {""","""        specialBreakSeconds: Int,
        automatic: Boolean,
        qaPhysicalElapsedMs: Long = 0L,
        qaPhysicalGrossMs: Long = 0L,
    ): List<SchedulePhase> {"""),
        ("""        data class Solution(val distance: Long, val changed: Int, val indices: List<Int>)
        fun better(a: Solution, b: Solution?): Boolean =
            b == null || a.distance < b.distance ||
                (a.distance == b.distance && a.changed < b.changed) ||
                (a.distance == b.distance && a.changed == b.changed &&
                    a.indices.toString() < b.indices.toString())""","""        data class Solution(val distance: Double, val changed: Int, val indices: List<Int>)
        fun better(a: Solution, b: Solution?): Boolean =
            b == null || a.distance < b.distance-1e-12 ||
                (abs(a.distance-b.distance)<=1e-12 && a.changed < b.changed) ||
                (abs(a.distance-b.distance)<=1e-12 && a.changed == b.changed &&
                    a.indices.toString() < b.indices.toString())
        // Future gross positions assuming every eligible slot is ordinary.
        // Earlier selected special slots then add their actual duration delta.
        val grossPositions = mutableMapOf<Int,Long>()
        var grossCursor = qaPhysicalElapsedMs
        val delta = specialBreakSeconds - ordinaryBreakSeconds
        for (i in activeIndex until phases.size) {
            val p = phases[i]
            if (i in eligible) grossPositions[i] = grossCursor
            grossCursor += (if (i in eligible) ordinaryBreakSeconds else p.durationSeconds)*1000L
        }
        val netWeight = """+net_weight+"""
        require(qaPhysicalGrossMs > 0L) { "Missing QA physical class budget" }"""),
        ("dp[0] = Solution(0L, 0, emptyList())","dp[0] = Solution(0.0, 0, emptyList())"),
        ("""                val distance = abs((positions.getValue(slot) * (totalSpecials + 1L)) -
                    totalWork * ordinal)""","""                val target = ordinal.toDouble()/(totalSpecials+1)
                val netError = abs(positions.getValue(slot).toDouble()/totalWork-target)
                val centerMs = grossPositions.getValue(slot)+(count-1L)*delta*1000L+specialBreakSeconds*500L
                val grossError = abs(centerMs.toDouble()/qaPhysicalGrossMs-target)
                val distance = netWeight*netError+(1.0-netWeight)*grossError"""),
    ])
# Same original harness, seeds, opportunities and recovery policy for all five.
# Add per-run achieved balance and a policy-specific independent one-special oracle.
edit(harness,[
    ('version=="D168" && fallback(b,a,op.action)','version!="D167" && fallback(b,a,op.action)'),
    ('require(version=="D167" || version=="D168")',
     'require(version in listOf("D167","D168","D168-Net","D168-Gross","D168-Hybrid"))'),
    ("""        if(error==null && recenter && !script.manual && t!=null && minError!=null &&
            abs(t.coord-t.target)>minError+0.00001) violation("nearest_slot_oracle",
                obj("chosen" to t.data(),"min_error" to minError))""","""        if(error==null && recenter && !script.manual && t!=null && minError!=null) {
            val netWeight = when(version) {"D168-Gross"->0.0;"D168-Hybrid"->0.5;else->1.0}
            val actual = a.phases.first { it.id==t.id }
            val grossBudget = END-900000L
            val scores = t.slots.mapValues { (id,coord) ->
                val q=a.phases.first { it.id==id }
                val center = a.now + q.startSeconds*1000L-a.cursor+450000L -
                    (if(q.startSeconds>actual.startSeconds) 600000L else 0L)
                val grossError = abs(center.toDouble()/grossBudget-0.5)
                val netError = if(t.work>0) abs(coord.toDouble()/t.work-0.5) else 0.0
                netWeight*netError+(1.0-netWeight)*grossError
            }
            if(scores.getValue(t.id)>scores.values.minOrNull()!!+1e-8)
                violation("placement_policy_oracle",obj("chosen" to t.data(),"scores" to scores,"net_weight" to netWeight))
        }"""),
    ("""        if(p!=null && p.id!=lastEntered && p.kind==PhaseKind.SPECIAL_BREAK)
            if(!seenSpecial.add(p.id)) violation("special_reentered",p.id)""","""        if(p!=null && p.id!=lastEntered && p.kind==PhaseKind.SPECIAL_BREAK) {
            if(!seenSpecial.add(p.id)) violation("special_reentered",p.id)
            val timeline=timer.runtimeTimeline().segments
            val done=timeline.filter{it.observed && it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds}
            val future=timeline.filter{!it.observed && it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds}
            emit("special_entry",obj("id" to p.id,"start_ms" to now,"planned_duration_s" to p.durationSeconds,
                "observed_work_s" to done,"planned_total_work_s" to done+future))
        }"""),
    ('"violations" to violations,"fault" to fault,"specials" to script.specials,"manual" to script.manual))',
     '"violations" to violations,"fault" to fault,"specials" to script.specials,"manual" to script.manual,\n            "actual_work_s" to timer.runtimeTimeline().segments.filter{it.observed && it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds},\n            "actual_special_s" to timer.runtimeTimeline().segments.filter{it.observed && it.kind==PhaseKind.SPECIAL_BREAK}.sumOf{it.durationSeconds}))'),
])
