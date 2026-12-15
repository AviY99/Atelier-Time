#!/usr/bin/env python3
import sys, subprocess
from pathlib import Path
root=Path(sys.argv[1]);mode=sys.argv[2];harness=Path(sys.argv[3])
previous=Path(sys.argv[4])
assert mode in ("baseline","control")
# Reuse the exact previous harness, including entry and actual-work measurements.
subprocess.run([sys.executable,str(previous),str(root),"D168",str(harness)],check=True)
def edit(path,old,new):
    s=path.read_text(encoding="utf8")
    if s.count(old)!=1:raise RuntimeError("Expected exactly one source anchor: "+old[:180])
    path.write_text(s.replace(old,new,1),encoding="utf8")
if mode=="control":
    timer=root/"android-native/app/src/main/java/com/ateliertime/domain/MonotonicSessionTimer.kt"
    edit(timer,"""    ): List<SchedulePhase> = SpecialBreakRebalancer.rebalanceByWork(
        phases = phases,
        activeIndex = enteredIndex,
        firstUnstartedIndex = enteredIndex + 1,
        workedSeconds = performedWorkSeconds(),
        ordinaryBreakSeconds = session.rules.shortBreakSeconds,
        specialBreakSeconds = session.rules.specialBreakSeconds,
        automatic = session.rules.placement.automatic,
    )""","""    ): List<SchedulePhase> {
        val worked = performedWorkSeconds()
        val native = SpecialBreakRebalancer.rebalanceByWork(
            phases = phases,
            activeIndex = enteredIndex,
            firstUnstartedIndex = enteredIndex + 1,
            workedSeconds = worked,
            ordinaryBreakSeconds = session.rules.shortBreakSeconds,
            specialBreakSeconds = session.rules.specialBreakSeconds,
            automatic = session.rules.placement.automatic,
        )
        return QaPlacementControl.choose(
            activePhases, native, enteredIndex, nowMillis(), elapsedMs(),
            originalStartMs ?: return native, physicalDeadlineMs ?: return native,
            worked, session.rules,
        )
    }""")
edit(harness,'require(version in listOf("D167","D168","D168-Net","D168-Gross","D168-Hybrid"))',
     'require(version=="D168" || version.matches(Regex("S(5|10|15|20|25|R)-T[124]")))')
edit(harness,'        val warning=when(op.action) {',
     '        QaPlacementControl.reset()\n        val warning=when(op.action) {')
edit(harness,'        val minError=if(t!=null) t.slots.values.minOfOrNull{abs(it-t.target)} else null',
     '''        val minError=if(t!=null) t.slots.values.minOfOrNull{abs(it-t.target)} else null
        val control=if(error==null && recenter && s!=null && t!=null) QaPlacementControl.lastDecision else null
        val intervention=control?.get("changed")==true
        if(control!=null && s!=null && t!=null) {
            val chosen=control["chosen"] as Map<*,*>
            val base=control["baseline"] as Map<*,*>
            fun num(m:Map<*,*>,k:String)=(m[k] as Number).toDouble()
            val old=(control["old_forecast_ms"] as Number).toLong()
            val tol=(control["tolerance_pp"] as Number).toDouble()
            val limit=(control["threshold_ms"] as Number).toLong()
            val baseShift=num(base,"delta_ms")
            val actualShift=abs(t.forecastMs-s.forecastMs).toDouble()
            if(old!=s.forecastMs || chosen["id"]!=t.id ||
                num(chosen,"forecast_ms")!=t.forecastMs.toDouble() ||
                num(chosen,"delta_ms")!=actualShift ||
                control["triggered"]!=(baseShift>=limit))
                violation("control_forecast_or_trigger",control)
            val baseCoord=t.slots[base["id"] as String]
            if(baseCoord==null || minError==null || abs(baseCoord-t.target)>minError+0.00001)
                violation("native_baseline_not_nearest",control)
            val actualNet=abs(t.coord.toDouble()/t.work-0.5)*100.0
            val actualGross=abs((t.forecastMs+450000L)/9900000.0-0.5)*100.0
            if(abs(actualNet-num(chosen,"net_error_pp"))>1e-7 ||
                abs(actualGross-num(chosen,"gross_error_pp"))>1e-7)
                violation("control_score_mismatch",control)
            if(intervention) {
                val best=(control["best_balance_pp"] as Number).toDouble()
                if(control["triggered"]!=true || actualShift>=baseShift ||
                    chosen["safe"]!=true ||
                    actualNet>num(base,"net_error_pp")+tol+1e-8 ||
                    actualGross>num(base,"gross_error_pp")+tol+1e-8 ||
                    (actualNet+actualGross)/2.0>best+tol+1e-8)
                    violation("control_bounds",control)
            } else if(chosen["id"]!=base["id"])
                violation("control_unreported_intervention",control)
            if(control["triggered"]==true) {
                val all=control["candidates"] as List<*>
                val maps=all.map{it as Map<*,*>}
                val best=maps.filter{it["safe"]==true}.minOf{num(it,"balance_error_pp")}
                val feasible=maps.filter{it["safe"]==true &&
                    num(it,"balance_error_pp")<=best+tol+1e-9 &&
                    num(it,"net_error_pp")<=num(base,"net_error_pp")+tol+1e-9 &&
                    num(it,"gross_error_pp")<=num(base,"gross_error_pp")+tol+1e-9 &&
                    num(it,"delta_ms")<baseShift}
                val expected=feasible.minOfOrNull{num(it,"delta_ms")}?:baseShift
                if(actualShift!=expected) violation("control_not_minimum_legal_delta",control)
            }
        }''')
edit(harness,'if(scores.getValue(t.id)>scores.values.minOrNull()!!+1e-8)',
     'if(!intervention && scores.getValue(t.id)>scores.values.minOrNull()!!+1e-8)')
edit(harness,'"movement" to movement,"pause_episode" to pauseEpisode))',
     '"movement" to movement,"pause_episode" to pauseEpisode,"control" to control))')
