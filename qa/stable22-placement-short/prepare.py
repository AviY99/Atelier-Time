#!/usr/bin/env python3
"""Adapt the previously validated native QA harness to 90-min C/D fixtures."""
import sys,subprocess
from pathlib import Path
root=Path(sys.argv[1]);mode=sys.argv[2];harness=Path(sys.argv[3])
five=Path(sys.argv[4]);control=Path(sys.argv[5])
subprocess.run([sys.executable,str(control),str(root),mode,str(harness),str(five)],check=True)
s=harness.read_text(encoding="utf8")
def replace(old,new):
    global s
    if s.count(old)!=1:raise RuntimeError("Expected one harness anchor: "+old[:150])
    s=s.replace(old,new,1)
replace("private const val END = 10_800_000L","private const val END = 5_400_000L")
replace('val editor = EditorInput(name=if(example=="A") "Drawing QA" else "Sculpture QA",\n        totalMinutes="180",summaryMinutes="15",poseMinutes="25",normalBreakMinutes="5",\n        specialBreakMinutes="15",specialCount=specials.toString(),\n        opening=if(example=="A") listOf(OpeningDraft(1,"4","1","0"),OpeningDraft(2,"4","4","5")) else emptyList(),\n        cycleStart=if(example=="A") CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,\n        automaticPlacement=!manual,manualOrdinals="3")',
'''val editor = EditorInput(name="Short Class "+example,
        totalMinutes="90",summaryMinutes="10",poseMinutes="14",normalBreakMinutes="5",
        specialBreakMinutes="10",specialCount=specials.toString(),
        opening=if(example=="D") listOf(OpeningDraft(1,"4","1","5")) else emptyList(),
        cycleStart=CycleStart.BREAK_FIRST,
        automaticPlacement=!manual,manualOrdinals="3")''')
# Same seeds and chronological opportunities even across C and D.
replace('val seed=MASTER + (if(ex=="A") 0L else 100000L) + i*1000003L',
        'val seed=MASTER + 200000L + i*1000003L')
replace('val first=when(policy) {0->(5+r.nextInt(1795))*1000L;1->1800000L;2->3600000L\n        3->5400000L;4->7200000L;5->(3600+r.nextInt(3600))*1000L\n        6->(7200+r.nextInt(3000))*1000L;else->(5+r.nextInt(10190))*1000L}',
'''val first=when(policy) {0->(5+r.nextInt(595))*1000L;1->900000L;2->1800000L
        3->2700000L;4->3600000L;5->(1800+r.nextInt(1800))*1000L
        6->(3600+r.nextInt(1500))*1000L;else->(5+r.nextInt(5090))*1000L}''')
replace('listOf("early","30m","60m","90m","120m","middle","late","unrestricted")',
        'listOf("early","15m","30m","45m","60m","middle","late","unrestricted")')
replace("q.kind==PhaseKind.SPECIAL_BREAK && q.durationSeconds==900","q.kind==PhaseKind.SPECIAL_BREAK && q.durationSeconds==600")
replace("p.lastOrNull()?.durationSeconds!=900","p.lastOrNull()?.durationSeconds!=600")
replace("it.kind==PhaseKind.SPECIAL_BREAK && it.durationSeconds!=900","it.kind==PhaseKind.SPECIAL_BREAK && it.durationSeconds!=600")
# Safety rule remains 25/5. D168 fallback max is 25, NOT configured 14.
replace("val grossBudget = END-900000L","val grossBudget = END-600000L")
replace("a.now + q.startSeconds*1000L-a.cursor+450000L","a.now + q.startSeconds*1000L-a.cursor+300000L")
replace("(if(q.startSeconds>actual.startSeconds) 600000L else 0L)",
        "(if(q.startSeconds>actual.startSeconds) 300000L else 0L)")
replace("(t.forecastMs+450000L)/9900000.0","(t.forecastMs+300000L)/4800000.0")
replace('require(version=="D168" || version.matches(Regex("S(5|10|15|20|25|R)-T[124]")))',
        'require(version in listOf("D168","S20-T4","P100-T4","P80-T4","P50-T4"))')
replace('for(ex in listOf("A","B"))','for(ex in listOf("C","D"))')
replace('check(s.rules.totalSeconds==10800 && s.rules.summarySeconds==900)',
        'check(s.rules.totalSeconds==5400 && s.rules.summarySeconds==600 && s.rules.poseSeconds==840)')
replace('check(pair==if(ex=="A") listOf(1020,1020) else listOf(900,900))',
        'check(pair==if(ex=="C") listOf(780,840) else listOf(660,690))')
replace('if(ex=="A") List(6){10} else emptyList<Int>())',
        'if(ex=="D") List(3){10} else emptyList<Int>())')
replace('check(s.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)',
'''check(s.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)
                    check(s.phases.single{it.kind==PhaseKind.SPECIAL_BREAK}.startSeconds==
                        if(ex=="C") 2280 else 2550){"Unexpected initial special placement"}
                    check(s.phases.filter{it.kind==PhaseKind.POSE && it.poseSource==PoseSource.OPENING}.map{it.durationSeconds}==
                        if(ex=="D") List(4){60} else emptyList<Int>()){"Opening fixture mismatch"}''')
# Short-course-specific targeted cases, all legal time coordinates.
start=s.index("    add(\"baseline\",emptyList())",s.index("private fun targeted("))
end=s.index("    return cases",start)
s=s[:start]+'''    add("baseline",emptyList())
    for(t in listOf(1,3,5,10,15,30,45,60,75)) add("delayed-"+t,listOf(Opportunity(t*60000L,"NEXT")))
    val special=s.phases.first{it.kind==PhaseKind.SPECIAL_BREAK}
    for(t in listOf(special.startSeconds*1000L-1,special.startSeconds*1000L+1000,special.endSeconds*1000L+1000))
        add("special-"+t,listOf(Opportunity(t,"NEXT"),Opportunity(t+2000,"RESTART")))
    for(d in pauses) add("pause-"+d,listOf(Opportunity(600000,"PAUSE",d*1000)))
    for(a in listOf("NEXT","RESTART","REPEAT")) add("paused-"+a,listOf(Opportunity(610000,"PAUSE",120000,a)))
    for(p in regular(s.phases).takeLast(2)+s.phases.last()) {
        add("late-"+p.id,listOf(Opportunity(p.startSeconds*1000L+1000,"NEXT"),
            Opportunity(p.startSeconds*1000L+3000,"PAUSE",120000)))
    }
    add("overshoot",listOf(Opportunity(5100000,"PAUSE",2400000)))
    add("late-resume-reject",listOf(Opportunity(5000000,"PAUSE",390000)))
    add("rapid-eight-next",(0..7).map{Opportunity(5544L+5500L*it,"NEXT")})
    val firstRegular=regular(s.phases).first()
    for(t in listOf(1000L,120000L,420000L,839000L)) {
        for(action in listOf("NEXT","RESTART","REPEAT")) {
            for(ack in listOf(false,true)) add("first-regular-"+action+"-"+t+"-"+ack,
                listOf(Opportunity(firstRegular.startSeconds*1000L+t,action,ack=ack)))
        }
    }
    if(ex=="D") {
        for(p in s.phases.filter{it.kind==PhaseKind.PREPARATION ||
            it.kind==PhaseKind.POSE && it.poseSource==PoseSource.OPENING}) {
            for(action in listOf("NEXT","RESTART","REPEAT"))
                add("opening-"+p.id+"-"+action,listOf(Opportunity(p.startSeconds*1000L+1000,action)))
        }
        add("opening-pause",listOf(Opportunity(30000,"PAUSE",120000,"RESUME"),
            Opportunity(160000,"NEXT"),Opportunity(210000,"REPEAT")))
    }
    add("manual",listOf(Opportunity(7788,"NEXT"),Opportunity(1800000,"NEXT")),1,true)
'''+s[end:]
harness.write_text(s,encoding="utf8")
