package com.ateliertime.domain.planner4a

import com.ateliertime.domain.*

/** Existing NativeOwnerLifecycle recovery semantics for the V4 run
 * state. Actual known fragments are preserved; a lost-process interval
 * is unknown (including a partial current phase), not inferred work/rest.
 * A suspended run remains suspended until the explicit Resume transaction. */
internal object NativeRunRecovery4A {
    private fun ms(s:Int)=s*1000L
    private fun cursor(s:ClassTimerSnapshot,now:Long)=
        (s.elapsedBeforeRunMs+(s.runningFromMs?.let{now-it}?:0L)).coerceIn(0L,s.activeTotalMs-1)
    private fun index(s:ClassTimerSnapshot,c:Long)=
        s.activePhases.indexOfFirst{c in ms(it.startSeconds) until ms(it.endSeconds)}

    fun valid(session:ApprovedSession,s:ClassTimerSnapshot,sampled:Long,state:NativeRunState4A):Boolean {
        if(!state.valid(session,s)||s.status !in listOf(TimerStatus.RUNNING,TimerStatus.PAUSED,TimerStatus.STOPPED)||
            sampled !in s.originalStartMs until s.physicalDeadlineMs||s.activeTotalMs<=0||s.activePhases.isEmpty()||
            s.activePhases.first().startSeconds!=0||ms(s.activePhases.last().endSeconds)!=s.activeTotalMs||
            s.activePhases.zipWithNext().any{(a,b)->a.endSeconds!=b.startSeconds}||
            s.activePhases.any{it.durationSeconds<=0}||s.observedFragments.any{it.durationSeconds<0}||
            s.pauseRemainderMs !in 0..999L||s.elapsedBeforeRunMs !in 0L until s.activeTotalMs||
            s.activePhases.filter{it.kind==PhaseKind.SUMMARY}.sumOf{it.durationSeconds}!=session.rules.summarySeconds)
            return false
        val running=s.status==TimerStatus.RUNNING
        if(running&&(s.runningFromMs==null||s.suspendedFromMs!=null||s.runningFromMs !in s.originalStartMs..sampled)||
            !running&&(s.suspendedFromMs==null||s.runningFromMs!=null||s.suspendedFromMs !in s.originalStartMs..sampled))
            return false
        val c=cursor(s,sampled)
        val i=index(s,c)
        return i>=0&&i==s.lastPhaseIndex&&s.fragmentStartMs in ms(s.activePhases[i].startSeconds)..c&&
            (running||s.fragmentStartMs==s.elapsedBeforeRunMs)
    }

    fun restore(session:ApprovedSession,s:ClassTimerSnapshot,sampled:Long,state:NativeRunState4A,
        now:Long,shift:Long):ClassTimerSnapshot? {
        if(!valid(session,s,sampled,state))return null
        val shiftedSample=Math.addExact(sampled,shift)
        val deadline=Math.addExact(s.physicalDeadlineMs,shift)
        if(now !in shiftedSample until deadline)return null
        val shifted=s.copy(originalStartMs=Math.addExact(s.originalStartMs,shift),
            physicalDeadlineMs=deadline,runningFromMs=s.runningFromMs?.let{Math.addExact(it,shift)},
            suspendedFromMs=s.suspendedFromMs?.let{Math.addExact(it,shift)})
        if(s.status!=TimerStatus.RUNNING)return shifted.takeIf{valid(session,it,now,state)}
        val from=cursor(s,sampled)
        val to=cursor(shifted,now)
        val first=index(s,from);val last=index(s,to)
        if(first<0||last<first)return null
        if(from==to)return shifted.takeIf{valid(session,it,now,state)}
        val history=s.observedFragments.toMutableList()
        fun append(p:SchedulePhase,start:Long,end:Long,observed:Boolean){
            val d=(end-start)/1000L
            if(d>0||!observed&&end>start)history+=RuntimeTimelineSegment(p.id,p.kind,Math.toIntExact(d),observed)
        }
        append(s.activePhases[first],s.fragmentStartMs,from,true)
        for(i in first..last){
            val p=s.activePhases[i]
            append(p,maxOf(from,ms(p.startSeconds)),minOf(to,ms(p.endSeconds)),false)
        }
        val out=shifted.copy(lastPhaseIndex=last,fragmentStartMs=to,
            repeatLockedPhaseId=s.repeatLockedPhaseId?.takeIf{it==s.activePhases[last].id},
            observedFragments=history.toList())
        return out.takeIf{valid(session,it,now,state)}
    }
}
