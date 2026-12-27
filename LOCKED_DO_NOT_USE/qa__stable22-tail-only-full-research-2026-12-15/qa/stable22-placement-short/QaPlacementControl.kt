package com.ateliertime.domain

import kotlin.math.abs

/**
 * QA-only candidate controller. Compiled into scratch JVM executables only.
 * D168 supplies its usual candidate first. No change to Editor, physical clock,
 * pause/resume, reflow or warning gate. Single genuine automatic Special only.
 */
object QaPlacementControl {
    private val threshold = System.getProperty("atelier.qa.threshold", "off")
    private val tolerance = System.getProperty("atelier.qa.tolerance", "0").toDouble()
    var lastDecision: Map<String, Any?>? = null
        private set
    fun reset() { lastDecision = null }

    private data class Candidate(
        val id: String, val phases: List<SchedulePhase>, val forecast: Long,
        val net: Double, val gross: Double, val shift: Long, val safe: Boolean,
    ) {
        val balance get() = (net+gross)/2.0
        fun data(): Map<String,Any?> = linkedMapOf("id" to id, "forecast_ms" to forecast,
            "delta_ms" to shift, "net_error_pp" to net, "gross_error_pp" to gross,
            "balance_error_pp" to balance, "safe" to safe)
    }

    fun choose(
        before: List<SchedulePhase>,
        baseline: List<SchedulePhase>,
        entered: Int,
        now: Long,
        oldCursor: Long,
        classStart: Long,
        classDeadline: Long,
        worked: Long,
        rules: SessionRules,
    ): List<SchedulePhase> {
        if (threshold=="off" || !rules.placement.automatic ||
            rules.specialBreakSeconds<=rules.shortBreakSeconds ||
            baseline.count{it.kind==PhaseKind.SPECIAL_BREAK}!=1 ||
            entered !in baseline.indices) return baseline
        val prior=before.singleOrNull{it.kind==PhaseKind.SPECIAL_BREAK} ?: return baseline
        // Comparison only when the same unique break was future before the
        // action and remains strictly after the protected entered phase.
        if (prior.startSeconds*1000L<=oldCursor) return baseline
        val first=entered+1
        val oldIndex=baseline.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}
        if (oldIndex<first || baseline[oldIndex].openingGroupId!=null) return baseline
        val oldForecast=now+prior.startSeconds*1000L-oldCursor
        val entryCursor=baseline[entered].startSeconds*1000L
        val grossBudget=classDeadline-classStart-rules.summarySeconds*1000L
        val totalWork=worked+baseline.drop(entered).filter{it.kind==PhaseKind.POSE}
            .sumOf{it.durationSeconds.toLong()}
        if(grossBudget<=0 || totalWork<=0) return baseline
        val triggerMs=when(threshold) {
            "pct100" -> rules.poseSeconds*1000L
            "pct80" -> rules.poseSeconds*800L
            "relative" -> rules.poseSeconds*500L
            else -> threshold.toLong()*60000L
        }
        fun evaluate(plan:List<SchedulePhase>, index:Int): Candidate {
            val special=plan[index]
            val forecast=now+special.startSeconds*1000L-entryCursor
            val netBefore=worked+plan.subList(entered,index).filter{it.kind==PhaseKind.POSE}
                .sumOf{it.durationSeconds.toLong()}
            val net=abs(netBefore.toDouble()/totalWork-0.5)*100.0
            val gross=abs((forecast-classStart+special.durationSeconds*500L).toDouble()/grossBudget-0.5)*100.0
            return Candidate(special.id,plan,forecast,net,gross,abs(forecast-oldForecast),
                !PlanRestRisk.increased(baseline,plan))
        }
        val original=evaluate(baseline,oldIndex)
        val triggered=original.shift>=triggerMs
        if(!triggered) {
            lastDecision=linkedMapOf("triggered" to false,"changed" to false,
                "threshold_ms" to triggerMs,"tolerance_pp" to tolerance,
                "old_forecast_ms" to oldForecast,"baseline" to original.data(),
                "chosen" to original.data())
            return baseline
        }
        val candidates=mutableListOf(original)
        for(i in first until baseline.size) {
            val p=baseline[i]
            if(p.kind!=PhaseKind.SHORT_BREAK || p.openingGroupId!=null ||
                p.durationSeconds!=rules.shortBreakSeconds) continue
            val plan=baseline.toMutableList()
            val old=plan[oldIndex]
            plan[oldIndex]=old.copy(kind=PhaseKind.SHORT_BREAK,
                endSeconds=old.startSeconds+rules.shortBreakSeconds)
            plan[i]=p.copy(kind=PhaseKind.SPECIAL_BREAK,
                endSeconds=p.startSeconds+rules.specialBreakSeconds)
            var cursor=baseline[first].startSeconds
            for(j in first until plan.size) {
                val phase=plan[j]
                val end=cursor+phase.durationSeconds
                plan[j]=phase.shifted(cursor,end)
                cursor=end
            }
            check(plan.take(first)==baseline.take(first))
            check(plan.last().endSeconds==baseline.last().endSeconds)
            check(plan.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)
            check(plan.zipWithNext().all{(a,b)->a.endSeconds==b.startSeconds})
            candidates.add(evaluate(plan,i))
        }
        val bestBalance=candidates.filter{it.safe}.minOf{it.balance}
        // Two bounds: near the best joint balance, and neither constituency
        // may lose more than tolerance relative to the native D168 decision.
        val feasible=candidates.filter{it.safe &&
            it.balance<=bestBalance+tolerance+1e-9 &&
            it.net<=original.net+tolerance+1e-9 &&
            it.gross<=original.gross+tolerance+1e-9 &&
            it.shift<original.shift}
        val selected=feasible.minWithOrNull(compareBy<Candidate>{it.shift}
            .thenBy{it.balance}.thenBy{if(it.id==prior.id)0 else 1}.thenBy{it.forecast})
            ?:original
        lastDecision=linkedMapOf("triggered" to true,"changed" to (selected.id!=original.id),
            "threshold_ms" to triggerMs,"tolerance_pp" to tolerance,"old_forecast_ms" to oldForecast,
            "baseline" to original.data(),"chosen" to selected.data(),"best_balance_pp" to bestBalance,
            "candidate_count" to candidates.size,"eligible_count" to feasible.size,
            "candidates" to candidates.map{it.data()})
        return selected.phases
    }
}
