#!/usr/bin/env python3
"""Overlay only isolated, pinned source. Apply the same hard rule to every policy."""
import sys,subprocess
from pathlib import Path
root=Path(sys.argv[1]);family=sys.argv[2];mode=sys.argv[3]
harness=Path(sys.argv[4]);helpers=Path(sys.argv[5])
domain=root/"android-native/app/src/main/java/com/ateliertime/domain"
five=helpers/"prepare-five.py";control=helpers/"prepare-control.py";short=helpers/"prepare-short.py"
if family=="five":
    subprocess.run([sys.executable,str(five),str(root),mode,str(harness)],check=True)
elif family=="long":
    subprocess.run([sys.executable,str(control),str(root),mode,str(harness),str(five)],check=True)
elif family=="short":
    subprocess.run([sys.executable,str(short),str(root),mode,str(harness),str(five),str(control)],check=True)
else:raise ValueError(family)
def edit(path,old,new):
    s=path.read_text(encoding="utf8")
    if s.count(old)!=1:raise RuntimeError("Expected one anchor in "+path.name+": "+old[:180])
    path.write_text(s.replace(old,new,1),encoding="utf8")
# Editor: legal ordinals only, taking selected final split into account.
p=domain/"ScheduleEngine.kt"
s=p.read_text()
if "else -> chooseAutomatic(rules)" in s:
    edit(p,"else -> chooseAutomatic(rules)","else -> chooseAutomatic(rules, choice)")
    edit(p,"private fun chooseAutomatic(rules: SessionRules): Attempt {",
           "private fun chooseAutomatic(rules: SessionRules, choice: FinalPoseChoice?): Attempt {")
s=p.read_text()
slotSource="scoringPhases" if "val slots = scoringPhases.filter" in s else "virtual.phases"
edit(p,"""        val slots = """+slotSource+""".filter {
            it.kind == PhaseKind.SHORT_BREAK && it.openingGroupId == null
        }""","""        val tailLegalOrdinals = TailOnlyRule.editorOrdinals(virtual.phases, rules, choice)
        val slots = """+slotSource+""".filter {
            it.kind == PhaseKind.SHORT_BREAK && it.openingGroupId == null &&
                it.breakOrdinal in tailLegalOrdinals
        }""")
edit(p,"""        phases = phases.mapIndexed { index, phase ->""",
       """        if (!TailOnlyRule.legal(phases, rules)) {
            error("tail_only_special", "A shortened regular Session cannot precede a genuine Special Break.")
        }
        phases = phases.mapIndexed { index, phase ->""")
# Native DP: all original eligible slots still participate in kind/length
# normalization and retiming. Only rank/assign slots BEFORE first short Pose.
p=domain/"SpecialBreakRebalancer.kt"
edit(p,"""        specialBreakSeconds: Int,
        automatic: Boolean,""",
       """        specialBreakSeconds: Int,
        automatic: Boolean,
        nominalPoseSeconds: Int = 0,""")
edit(p,"""        if (eligible.size < remaining) return phases""",
       """        if (eligible.size < remaining) return phases
        val firstShortened = TailOnlyRule.cutoff(phases, nominalPoseSeconds)
        val legalSlots = eligible.filter { it < firstShortened }
        TailOnlyRule.nativeFiltered(eligible.size - legalSlots.size)
        if (legalSlots.size < remaining)
            TailOnlyRule.reject("not enough unentered legal Special slots before the shortened tail")""")
edit(p,"""        for (slot in eligible) {
            for (count in remaining downTo 1) {""",
       """        for (slot in legalSlots) {
            for (count in remaining downTo 1) {""")
# Native proposal guard: preserve existing action semantics; no new relocation
# on Resume/start. Refuse an illegal proposal atomically, not silently approve.
p=domain/"MonotonicSessionTimer.kt"
s=p.read_text()
# All prepared timer paths have a single call to rebalanceByWork and the same
# automatic named argument. Add nominal duration without altering other params.
old="automatic = session.rules.placement.automatic,"
edit(p,old,old+"\n        nominalPoseSeconds = session.rules.poseSeconds,")
if "return QaPlacementControl.choose(" in s:
    edit(p,"""        return QaPlacementControl.choose(""",
           """        TailOnlyRule.requireLegal(native, session.rules)
        return QaPlacementControl.choose(""")
    edit(p,"""            worked, session.rules,
        )""","""            worked, session.rules,
        ).also { TailOnlyRule.requireLegal(it, session.rules) }""")
else:
    # Original and gross/hybrid timer overlays share the closing line.
    s=p.read_text()
    begin=s.index("    private fun recenterFutureSpecials(")
    end=s.index("\n    private fun appendPause",begin)
    fn=s[begin:end]
    old=fn.rstrip()
    assert old.endswith(")"),old
    edit(p,fn,old+".also { TailOnlyRule.requireLegal(it, session.rules) }\n\n")
edit(p,"""        val adjustedTotalMs = (revised?.totalSeconds ?: session.rules.totalSeconds)""",
       """        TailOnlyRule.requireLegal(revised?.phases ?: session.phases, session.rules)
        val adjustedTotalMs = (revised?.totalSeconds ?: session.rules.totalSeconds)""")
edit(p,"""        // Seal the old attempt only AFTER successful feasibility validation.""",
       """        TailOnlyRule.requireLegal(adjusted.phases, session.rules)
        // Seal the old attempt only AFTER successful feasibility validation.""")
edit(p,"""            activePhases = revised.phases
            activeTotalMs = revised.totalSeconds.toLong() * 1_000L""",
       """            TailOnlyRule.requireLegal(revised.phases, session.rules)
            activePhases = revised.phases
            activeTotalMs = revised.totalSeconds.toLong() * 1_000L""")
edit(p,"""        val updatedFuture = proposal?.second ?: activePhases""",
       """        val updatedFuture = proposal?.second ?: activePhases
        TailOnlyRule.requireLegal(updatedFuture, session.rules)""")
# Conditional controller: illegal alternatives are excluded BEFORE scoring.
p=root/"QaPlacementControl.kt"
if p.exists():
    edit(p,"""            candidates.add(evaluate(plan,i))""",
           """            if (!TailOnlyRule.legal(plan, rules)) {
                TailOnlyRule.controlFiltered()
                continue
            }
            candidates.add(evaluate(plan,i))""")
# Keep the original independent oracle but exclude illegal slots from its
# independently reconstructed candidate set. The active/full approved phase
# duration matters, not the observed fraction skipped by the instructor.
nom=840 if family=="short" else 1500
edit(harness,"""    val slots=linkedMapOf<String,Long>()""",
    """    val slots=linkedMapOf<String,Long>()
    val firstShort=p.indexOfFirst{it.kind==PhaseKind.POSE &&
        it.poseSource==PoseSource.REGULAR && it.durationSeconds<"""+str(nom)+"""}
    val legalSlotIds=(if(firstShort<0) p else p.take(firstShort)).map{it.id}.toSet()""")
edit(harness,"""                slots[q.id]=work""","""                if(q.id in legalSlotIds) slots[q.id]=work""")
edit(harness,"""        val p=c.phases
        if(p.isEmpty()""",
    """        val p=c.phases
        val lastSpecial=p.indexOfLast{it.kind==PhaseKind.SPECIAL_BREAK}
        if(session.rules.specialBreakSeconds>session.rules.shortBreakSeconds &&
            lastSpecial>=0 && p.take(lastSpecial).any{it.kind==PhaseKind.POSE &&
                it.poseSource==PoseSource.REGULAR && it.durationSeconds<session.rules.poseSeconds})
            violation("tail_short_before_special",p.map{phase(it)})
        if(p.isEmpty()""")
edit(harness,"""        var error:Exception?=null;var cue:TimerCue?=null""",
    """        TailOnlyRule.reset()
        var error:Exception?=null;var cue:TimerCue?=null""")
# Distinguish refusal by the new guard (even when native Next wraps the error).
s=harness.read_text()
if '"control" to control))' in s:
    edit(harness,'"control" to control))','"control" to control,"tail_rule" to TailOnlyRule.data()))')
else:
    edit(harness,'"movement" to movement,"pause_episode" to pauseEpisode))',
         '"movement" to movement,"pause_episode" to pauseEpisode,"tail_rule" to TailOnlyRule.data()))')
if family=="short":
    edit(harness,'require(version in listOf("D168","S20-T4","P100-T4","P80-T4","P50-T4"))',
         'require(version=="D168" || version.matches(Regex("(S20|P100|P80|P50)-T[124]")))')
# Add identical high-stress targeted scripts in each family. Keep all old
# targeted sequences including the original B eight-Next reproduction.
edit(harness,"""    return cases
}
fun main""",
    """    for(step in listOf(1000L,6000L,10000L,30000L,60000L)) {
        add("tail-dense-next-"+step,(0 until 16).map{Opportunity(1000L+it*step,"NEXT")})
    }
    add("tail-mixed",listOf(
        Opportunity(1000L,"NEXT"),Opportunity(6000L,"NEXT"),
        Opportunity(11000L,"NEXT"),Opportunity(17000L,"RESTART"),
        Opportunity(23000L,"REPEAT"),Opportunity(29000L,"NEXT"),
        Opportunity(35000L,"PAUSE",60000L,"NEXT"),
        Opportunity(100000L,"REPEAT"),Opportunity(106000L,"NEXT")))
    return cases
}
fun main""")
