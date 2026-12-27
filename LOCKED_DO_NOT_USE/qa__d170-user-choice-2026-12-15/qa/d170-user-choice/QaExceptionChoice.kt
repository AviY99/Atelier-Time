package com.ateliertime.domain

import kotlin.math.abs

/**
 * Research-only synchronous decision emulator. No Android or product changes.
 * A preview and commit for one action use the same simulated answer.
 */
internal object QaExceptionChoice {
    private var policy = "off"
    private var ordinal = 0
    private var priorDecision: Map<String, Any?>? = null
    fun beginRun(version:String) { policy=version; ordinal=0; priorDecision=null }
    fun beginAttempt() { priorDecision=null }
    fun decision()=priorDecision
    fun endAttempt() { if(priorDecision?.get("prompt")==true) ordinal++ }
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE && p.poseSource==PoseSource.REGULAR

    // Stable exception identity uses affected planned durations and phase IDs,
    // not physical timestamps or observed fragments. An unchanged approval
    // survives later operations; changing the affected relationship prompts again.
    fun violations(p:List<SchedulePhase>,r:SessionRules):Set<String> {
        val result=linkedSetOf<String>()
        for(i in p.indices) {
            val q=p[i]
            if(!regular(q) || q.durationSeconds>=r.poseSeconds) continue
            for(k in i+1 until p.size) {
                val later=p[k]
                if(later.kind==PhaseKind.SPECIAL_BREAK && r.specialBreakSeconds>r.shortBreakSeconds)
                    result.add("A:"+q.id+":"+q.durationSeconds+":"+later.id)
                if(regular(later) && later.durationSeconds>=r.poseSeconds)
                    result.add("B:"+q.id+":"+q.durationSeconds+":"+later.id+":"+later.durationSeconds)
            }
        }
        return result
    }
    private fun brief(p:List<SchedulePhase>)=p.map{linkedMapOf(
        "id" to it.id,"kind" to it.kind.name,"duration" to it.durationSeconds,
        "start" to it.startSeconds,"end" to it.endSeconds,"source" to it.poseSource?.name,
        "group" to it.openingGroupId)}
    private fun retime(p:List<SchedulePhase>,first:Int,lengths:Map<Int,Int>,
        specialFrom:Int=-1,specialTo:Int=-1,r:SessionRules):List<SchedulePhase> {
        if(first>=p.size)return p
        val out=p.toMutableList();var cursor=p[first].startSeconds
        for(i in first until p.size) {
            val q=p[i]
            val kind=when(i){specialFrom->PhaseKind.SHORT_BREAK;specialTo->PhaseKind.SPECIAL_BREAK;else->q.kind}
            val duration=when(i){specialFrom->r.shortBreakSeconds;specialTo->r.specialBreakSeconds;else->lengths[i]?:q.durationSeconds}
            out[i]=q.copy(kind=kind,startSeconds=cursor,endSeconds=cursor+duration)
            cursor+=duration
        }
        return out
    }

    fun choose(before:List<SchedulePhase>,preferred:List<SchedulePhase>,entered:Int,
        now:Long,entryCursor:Long,classStart:Long,classDeadline:Long,worked:Long,
        rules:SessionRules,allowMove:Boolean):List<SchedulePhase> {
        if(policy !in listOf("D170-A","D170-B","D170-C"))return preferred
        val old=violations(before,rules);val proposed=violations(preferred,rules)
        val introduced=proposed-old
        if(introduced.isEmpty()) return preferred
        val first=entered+1
        val candidates=linkedSetOf<List<SchedulePhase>>()
        val bases=linkedSetOf(preferred)
        val firstShort=preferred.indexOfFirst{regular(it)&&it.durationSeconds<rules.poseSeconds}
        // Fixed-topology alternatives. Reallocate ONLY editable ending regular
        // durations at/after first short; never touch the entered phase.
        val indices=preferred.indices.filter{it>=maxOf(first,firstShort)&&regular(preferred[it])}
        val p=rules.poseSeconds
        if(firstShort>=0 && indices.isNotEmpty()) {
            val durations=indices.map{preferred[it].durationSeconds}
            val total=durations.sum().toLong();val n=indices.size
            fun add(lengths:List<Int>) {
                if(lengths.size!=n || lengths.any{it<60} || lengths.sum().toLong()!=total)return
                bases.add(retime(preferred,first,indices.zip(lengths).toMap(),r=rules))
            }
            // Stable full/short partition, and balanced ending. Also try
            // retaining nominal leading sessions and splitting the residual.
            add(durations.filter{it>=p}+durations.filter{it<p})
            for(k in 0 until n) {
                val rest=total-k.toLong()*p
                val m=n-k
                if(rest<m*60L || rest>Int.MAX_VALUE)continue
                val quotient=(rest/m).toInt();val rem=(rest%m).toInt()
                add(List(k){p}+List(m){j->quotient+if(j>=m-rem)1 else 0})
            }
        }
        for(base in bases) {
            candidates.add(base)
            if(allowMove && rules.placement.automatic && rules.specialBreakSeconds>rules.shortBreakSeconds &&
                base.count{it.kind==PhaseKind.SPECIAL_BREAK}==1) {
                val i=base.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}
                if(i>=first && base[i].openingGroupId==null && base[i].durationSeconds==rules.specialBreakSeconds) {
                    for(j in first until base.size) {
                        val q=base[j]
                        if(q.kind==PhaseKind.SHORT_BREAK && q.openingGroupId==null &&
                            q.durationSeconds==rules.shortBreakSeconds)
                            candidates.add(retime(base,first,emptyMap(),i,j,rules))
                    }
                }
            }
        }
        // No safety regression relative to the native preferred proposal,
        // and no newly increased 25/5 risk vs the old plan for a decline.
        val legal=candidates.filter{c->
            c.take(first)==preferred.take(first) &&
            c.map{it.id}==preferred.map{it.id} &&
            c.last().endSeconds==preferred.last().endSeconds &&
            c.zipWithNext().all{(a,b)->a.endSeconds==b.startSeconds} &&
            c.all{it.durationSeconds>0 && (!regular(it)||it.durationSeconds>=60)} &&
            c.count{it.kind==PhaseKind.SPECIAL_BREAK}==preferred.count{it.kind==PhaseKind.SPECIAL_BREAK} &&
            (violations(c,rules)-old).isEmpty() &&
            !PlanRestRisk.increased(preferred,c) && !PlanRestRisk.increased(before,c)
        }
        fun forecast(c:List<SchedulePhase>):Long?=c.drop(first).firstOrNull{it.kind==PhaseKind.SPECIAL_BREAK}
            ?.let{now+it.startSeconds*1000L-entryCursor}
        fun balance(c:List<SchedulePhase>):Double {
            if(c.count{it.kind==PhaseKind.SPECIAL_BREAK}!=1)return 0.0
            val i=c.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}
            if(i<first)return 0.0
            // Recenter enters a full phase; Resume enters only its remaining
            // portion. Do not count observed work in the current pose twice.
            val remainingCurrent=if(c[entered].kind==PhaseKind.POSE)
                ((c[entered].endSeconds*1000L-entryCursor).coerceAtLeast(0L)/1000L) else 0L
            val total=worked+remainingCurrent+c.drop(first).filter{it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds.toLong()}
            val prior=worked+remainingCurrent+c.subList(first,i).filter{it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds.toLong()}
            val budget=classDeadline-classStart-rules.summarySeconds*1000L
            val center=forecast(c)!!-classStart+c[i].durationSeconds*500L
            return if(total>0 && budget>0) (abs(prior.toDouble()/total-0.5)+abs(center.toDouble()/budget-0.5))*50 else 0.0
        }
        val preferredForecast=forecast(preferred)
        val alternate=legal.minWithOrNull(compareBy<List<SchedulePhase>>{violations(it,rules).size}
            .thenBy{balance(it)}
            .thenBy{abs((forecast(it)?:0L)-(preferredForecast?:0L))}
            .thenBy{c->c.indices.sumOf{abs(c[it].durationSeconds-preferred[it].durationSeconds).toLong()}})
        val approve=policy=="D170-A" || policy=="D170-C" && ordinal%2==0
        priorDecision=linkedMapOf("prompt" to true,"ordinal" to ordinal,"response" to if(approve)"approve" else "decline",
            "introduced" to introduced.toList(),"prior_exceptions" to old.toList(),
            "preferred_exceptions" to proposed.toList(),"alternative_exceptions" to alternate?.let{violations(it,rules).toList()},
            "preferred" to brief(preferred),"alternative" to alternate?.let{brief(it)},
            "preferred_forecast_ms" to preferredForecast,"alternative_forecast_ms" to alternate?.let{forecast(it)},
            "preferred_balance_pp" to balance(preferred),"alternative_balance_pp" to alternate?.let{balance(it)},
            "candidate_count" to candidates.size,"legal_count" to legal.size,
            "entered" to entered,"allow_move" to allowMove)
        if(approve)return preferred
        return alternate?:throw IllegalArgumentException("Declined scheduling exception: no legal fixed-topology alternative")
    }
}
