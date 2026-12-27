#!/usr/bin/env python3
"""QA overlays on exact D168 / D169 production snapshots, harness only otherwise."""
import subprocess,sys
from pathlib import Path
root=Path(sys.argv[1]);family=sys.argv[2];mode=sys.argv[3];harness=Path(sys.argv[4]);helpers=Path(sys.argv[5])
five=helpers/"prepare-five.py";control=helpers/"prepare-control.py";short=helpers/"prepare-short.py"
if family=="long":
    subprocess.run([sys.executable,str(control),str(root),"baseline",str(harness),str(five)],check=True)
elif family=="short":
    subprocess.run([sys.executable,str(short),str(root),"baseline",str(harness),str(five),str(control)],check=True)
else:raise ValueError(family)
def edit(path,old,new):
    s=path.read_text(encoding="utf8")
    if s.count(old)!=1:raise RuntimeError("Expected one anchor in "+path.name+": "+old[:180])
    path.write_text(s.replace(old,new,1),encoding="utf8")
if mode=="choice":
    timer=root/"android-native/app/src/main/java/com/ateliertime/domain/MonotonicSessionTimer.kt"
    edit(timer,"""        return SpecialBreakPlacementControl.choose(
            activePhases, native, enteredIndex, nowMillis(), elapsedMs(),
            originalStartMs ?: return native, physicalDeadlineMs ?: return native,
            worked, session.rules,
        )""","""        val start=originalStartMs ?: return native
        val deadline=physicalDeadlineMs ?: return native
        val now=nowMillis()
        val preferred=SpecialBreakPlacementControl.choose(
            activePhases, native, enteredIndex, now, elapsedMs(),
            start, deadline, worked, session.rules,
        )
        return QaExceptionChoice.choose(activePhases,preferred,enteredIndex,
            now,preferred[enteredIndex].startSeconds*1000L,start,deadline,
            worked,session.rules,true)""")
    edit(timer,"""            activePhases = revised.phases
            activeTotalMs = revised.totalSeconds.toLong() * 1_000L""",
    """            val selected=QaExceptionChoice.choose(activePhases,revised.phases,activeIndex,
                now,elapsedBeforeRunMs,originalStartMs ?: now,physicalDeadlineMs ?: now,
                performedWorkSeconds(),session.rules,false)
            activePhases = selected
            activeTotalMs = revised.totalSeconds.toLong() * 1_000L""")
# The original nearest-net-only oracle applies only to unmodified D168.
# D169 trace equivalence and user-choice independent audit replace it for
# experimental policies; all other original timer invariants remain.
edit(harness,'val intervention=control?.get("changed")==true',
     'val intervention=version!="D168"')
s=harness.read_text(encoding="utf8")
if family=="long":
    edit(harness,'require(version=="D168" || version.matches(Regex("S(5|10|15|20|25|R)-T[124]")))',
         'require(version in listOf("D168","D169","D170-A","D170-B","D170-C"))')
else:
    edit(harness,'require(version in listOf("D168","S20-T4","P100-T4","P80-T4","P50-T4"))',
         'require(version in listOf("D168","D169","D170-A","D170-B","D170-C"))')
edit(harness,"""        var fault:String?=null
        try {""","""        QaExceptionChoice.beginRun(version)
        var fault:String?=null
        try {""")
edit(harness,"""        val warning=when(op.action) {""",
    """        QaExceptionChoice.beginAttempt()
        val warning=when(op.action) {""")
edit(harness,"""        var error:Exception?=null;var cue:TimerCue?=null""",
    """        // Ignore the preview's diagnostic copy; actual commit recomputes
        // the same answer without consuming the alternating-policy ordinal.
        QaExceptionChoice.beginAttempt()
        var error:Exception?=null;var cue:TimerCue?=null""")
edit(harness,'        emit("action",obj("input" to op.data(),"outcome" to result,"warning" to warning,',
    '''        val exceptionChoice=QaExceptionChoice.decision()
        emit("action",obj("input" to op.data(),"outcome" to result,"warning" to warning,''')
edit(harness,'"movement" to movement,"pause_episode" to pauseEpisode,"control" to control))',
    '"movement" to movement,"pause_episode" to pauseEpisode,"control" to control,"exception_choice" to exceptionChoice))\n        QaExceptionChoice.endAttempt()')
# Additional exact reproducible dense and mixed cases. Retain the original
# rapid-eight and long three-Special and manual fixtures, even invalid ones.
edit(harness,"""    return cases
}
fun main""",
    """    for(step in listOf(1000L,6000L,10000L,30000L,60000L))
        add("choice-dense-next-"+step,(0 until 16).map{Opportunity(1000L+it*step,"NEXT")})
    add("choice-mixed",listOf(
        Opportunity(1000L,"NEXT"),Opportunity(6000L,"NEXT"),
        Opportunity(11000L,"NEXT"),Opportunity(17000L,"RESTART"),
        Opportunity(23000L,"REPEAT"),Opportunity(29000L,"NEXT"),
        Opportunity(35000L,"PAUSE",60000L,"NEXT"),
        Opportunity(100000L,"REPEAT"),Opportunity(106000L,"NEXT")))
    return cases
}
fun main""")
