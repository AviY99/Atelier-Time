package com.ateliertime.domain

import com.ateliertime.android.EditorInput
import com.ateliertime.android.OpeningDraft
import java.io.File
import java.io.PrintWriter
import java.util.PriorityQueue
import java.util.Random
import java.util.zip.GZIPOutputStream
import kotlin.math.abs

// QA ONLY. Both executables are compiled against an unchanged, pinned domain tree.
// No Android, no persisted Class, no device clock, no substituted scheduling model.
private const val END = 10_800_000L
private const val MASTER = 202612150168L
private val pauses = longArrayOf(5,15,30,60,120,300,600,1200,1800,2400)
private fun obj(vararg values: Pair<String,Any?>): Map<String,Any?> = linkedMapOf(*values)
private fun json(x: Any?): String = when (x) {
    null -> "null"
    is Boolean, is Number -> x.toString()
    is Map<*,*> -> x.entries.joinToString(",", "{", "}") { json(it.key.toString()) + ":" + json(it.value) }
    is Iterable<*> -> x.joinToString(",", "[", "]") { json(it) }
    else -> "\"" + x.toString().replace("\\","\\\\").replace("\"","\\\"")
        .replace("\n","\\n").replace("\r","\\r").replace("\t","\\t") + "\""
}
private fun PrintWriter.record(x: Any?) = println(json(x))
private fun phase(p: SchedulePhase?) = p?.let { obj(
    "id" to it.id,"kind" to it.kind.name,"start" to it.startSeconds,
    "end" to it.endSeconds,"duration" to it.durationSeconds,
    "source" to it.poseSource?.name,"group" to it.openingGroupId,
    "ordinal" to it.breakOrdinal,"pose_number" to it.poseNumber) }
private fun fragment(f: RuntimeTimelineSegment) = obj("id" to f.id,"kind" to f.kind?.name,
    "duration" to f.durationSeconds,"observed" to f.observed)
private fun regular(p: List<SchedulePhase>) = p.filter { it.kind==PhaseKind.POSE && it.poseSource==PoseSource.REGULAR }
private fun fixture(example: String, specials: Int=1, manual: Boolean=false): ApprovedSession {
    val editor = EditorInput(name=if(example=="A") "Drawing QA" else "Sculpture QA",
        totalMinutes="180",summaryMinutes="15",poseMinutes="25",normalBreakMinutes="5",
        specialBreakMinutes="15",specialCount=specials.toString(),
        opening=if(example=="A") listOf(OpeningDraft(1,"4","1","0"),OpeningDraft(2,"4","4","5")) else emptyList(),
        cycleStart=if(example=="A") CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,
        automaticPlacement=!manual,manualOrdinals="3")
    val engine=ScheduleEngine()
    val candidate=engine.generate(editor.toRules(),FinalPoseChoice.even())
    check(candidate.canApprove) { "Fixture invalid: " + candidate.issues }
    return engine.approve(candidate,acknowledgeWarnings=true)
}
private data class Opportunity(val at: Long,val action:String,val pause:Long=0,
    val follow:String="RESUME",val ack:Boolean=true,val selector:Int=0,
    val requiresPaused:Boolean=false,val origin:String="script") {
    fun data()=obj("at_ms" to at,"action" to action,"pause_ms" to pause,"follow" to follow,
        "approve_warning" to ack,"selector" to selector,"requires_paused" to requiresPaused,"origin" to origin)
}
private data class Script(val example:String,val id:String,val profile:String,val seed:Long,
    val firstPolicy:String,val opportunities:List<Opportunity>,val specials:Int=1,val manual:Boolean=false)
private fun randomScript(ex:String,i:Int): Script {
    val seed=MASTER + (if(ex=="A") 0L else 100000L) + i*1000003L
    val r=Random(seed)
    val profile=when {i<600 -> "natural";i<900 -> "mixed";else -> "intensive"}
    val count=when(profile) {"natural" -> r.nextInt(4);"mixed" -> 4+r.nextInt(5);else -> 9+r.nextInt(8)}
    val policy=i%8
    val first=when(policy) {0->(5+r.nextInt(1795))*1000L;1->1800000L;2->3600000L
        3->5400000L;4->7200000L;5->(3600+r.nextInt(3600))*1000L
        6->(7200+r.nextInt(3000))*1000L;else->(5+r.nextInt(10190))*1000L}
    val firstLabel=listOf("early","30m","60m","90m","120m","middle","late","unrestricted")[policy]
    val times=if(count==0) emptyList() else (listOf(first)+(1 until count).map {
        first + 1 + (r.nextDouble()*(END-1000-first-1)).toLong()
    }).sorted()
    val ops=times.map { t ->
        val x=r.nextInt(100)
        val action=when {x<42->"NEXT";x<60->"RESTART";x<75->"REPEAT";else->"PAUSE"}
        val available=pauses.filter { t+it*1000 < END }
        val pause=if(available.isEmpty()) 0L else available[r.nextInt(available.size)]*1000
        val y=r.nextInt(100)
        val follow=when {y<70->"RESUME";y<85->"NEXT";y<93->"RESTART";else->"REPEAT"}
        Opportunity(t,if(action=="PAUSE" && pause==0L) "NEXT" else action,pause,follow,
            r.nextInt(100)<80,r.nextInt(2))
    }
    return Script(ex,ex+"-"+i.toString().padStart(4,'0'),profile,seed,firstLabel,ops)
}
private data class Special(val id:String,val coord:Long,val target:Double,val forecastMs:Long,
    val slots:Map<String,Long>,val work:Long,val observedWork:Long) {
    fun data()=obj("id" to id,"coordinate_s" to coord,"target_s" to target,
        "forecast_ms" to forecastMs,"eligible_slots" to slots,"total_work_s" to work,
        "observed_work_s" to observedWork,"error_s" to abs(coord-target))
}
private data class Capture(val now:Long,val view:TimerView,val phases:List<SchedulePhase>,
    val timeline:RuntimeTimeline,val snap:ClassTimerSnapshot?,val special:Special?) {
    val cursor:Long get()=view.phase?.let { it.endSeconds*1000L-(view.phaseRemainingMillis?:0L) } ?: view.elapsedSeconds*1000L
    fun data()=obj("physical_ms" to now,"deadline_ms" to (snap?.physicalDeadlineMs?:END),
        "status" to view.status.name,"cursor_ms" to cursor,"phase" to phase(view.phase),
        "next" to phase(view.nextPhase),"remaining_ms" to view.phaseRemainingMillis,
        "remaining_total_s" to view.totalRemainingSeconds,"lost_ms" to snap?.lostMillis,
        "phases" to phases.map { phase(it) },"fragments" to timeline.segments.map { fragment(it) },
        "observed_work_s" to timeline.segments.filter { it.observed && it.kind==PhaseKind.POSE }.sumOf { it.durationSeconds },
        "future_work_s" to timeline.segments.filter { !it.observed && it.kind==PhaseKind.POSE }.sumOf { it.durationSeconds },
        "special" to special?.data(),"ending_s" to regular(phases).takeLast(3).map { it.durationSeconds })
}
private fun capture(timer:MonotonicSessionTimer,now:Long): Capture {
    val v=timer.view();val p=timer.activePhasesSnapshot();val timeline=timer.runtimeTimeline()
    val snap=if(v.status in listOf(TimerStatus.RUNNING,TimerStatus.PAUSED,TimerStatus.STOPPED)) timer.recoverySnapshot() else null
    val idx=p.indexOfFirst { it.id==v.phase?.id }
    val observed=timeline.segments.filter { it.observed && it.kind==PhaseKind.POSE }.sumOf { it.durationSeconds.toLong() }
    var work=observed
    val slots=linkedMapOf<String,Long>()
    val futureSpecial=if(idx>=0) p.drop(idx+1).filter { it.kind==PhaseKind.SPECIAL_BREAK } else emptyList()
    if(idx>=0) {
        if(p[idx].kind==PhaseKind.POSE) work+=(v.phaseRemainingMillis?:0)/1000L
        for(q in p.drop(idx+1)) {
            if(q.kind==PhaseKind.POSE) work+=q.durationSeconds
            if(q.kind==PhaseKind.SPECIAL_BREAK && q.durationSeconds==900 ||
                q.kind==PhaseKind.SHORT_BREAK && q.openingGroupId==null && q.durationSeconds==300)
                slots[q.id]=work
        }
    }
    val s=futureSpecial.singleOrNull()
    val cursor=v.phase?.let { it.endSeconds*1000L-(v.phaseRemainingMillis?:0L) }?:0L
    val special=if(s!=null && p.count { it.kind==PhaseKind.SPECIAL_BREAK }==1 && slots.containsKey(s.id))
        Special(s.id,slots.getValue(s.id),work/2.0,now+s.startSeconds*1000L-cursor,slots,work,observed) else null
    return Capture(now,v,p,timeline,snap,special)
}
private fun fallback(before:Capture,after:Capture,action:String):Boolean {
    if(action!="NEXT") return false
    val old=regular(before.phases).takeLast(2);val tail=regular(after.phases).takeLast(3)
    if(old.size!=2 || tail.size!=3 || old.map{it.id}!=tail.drop(1).map{it.id}) return false
    val added=after.phases.filter { q->before.phases.none { it.id==q.id } }
    val n=tail.map{it.durationSeconds}
    return added.size==2 && added.any{it.id==tail.first().id && it.id.startsWith("runtime-added-pose-")} &&
        added.any{it.id.startsWith("runtime-added-break-")} && n.all { it in 60..1500 } &&
        n.maxOrNull()!!-n.minOrNull()!!<=1 && n.first()<1500
}
private fun actualWarning(c:Capture,target:SchedulePhase?):Boolean {
    if(target?.kind!=PhaseKind.POSE) return false
    var work=0
    for(f in c.timeline.segments.takeWhile{it.observed}) when(f.kind) {
        PhaseKind.POSE->work+=f.durationSeconds
        PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK->if(f.durationSeconds>=300) work=0
        else->Unit
    }
    return work+target.durationSeconds>1500
}
private class Runner(val version:String,val script:Script,val session:ApprovedSession,
    val events:PrintWriter,val runs:PrintWriter) {
    private var now=0L
    private val timer=MonotonicSessionTimer(session){now}
    private val signature=PresetCatalog.signature(session)
    private val initial=session.phases.toList()
    private var serial=0
    private var seq=0
    private var violations=0
    private var lastEntered:String?=null
    private val seenSpecial=mutableSetOf<String>()
    private var recovered=0
    private var stranded=false
    private var pauseStartSpecial:Special?=null
    private var outcome="unfinished"
    private var finishedMs:Long?=null
    private data class Queued(val serial:Int,val op:Opportunity)
    private val queue=PriorityQueue<Queued>(compareBy<Queued>{it.op.at}.thenBy{it.serial})
    private fun emit(type:String,fields:Map<String,Any?>) {
        events.record(obj("version" to version,"example" to script.example,"run" to script.id,
            "profile" to script.profile,"seed" to script.seed,"first_policy" to script.firstPolicy,
            "sequence" to seq++,"type" to type,"physical_ms" to now)+fields)
    }
    private fun violation(code:String,detail:Any?=null) {
        violations++;emit("violation",obj("code" to code,"detail" to detail))
    }
    private fun entered() {
        val p=timer.view().phase
        if(p!=null && p.id!=lastEntered && p.kind==PhaseKind.SPECIAL_BREAK)
            if(!seenSpecial.add(p.id)) violation("special_reentered",p.id)
        lastEntered=p?.id
        if(seenSpecial.size>script.specials) violation("too_many_special_entries",seenSpecial.toList())
    }
    private fun invariants(c:Capture) {
        val p=c.phases
        if(p.isEmpty() || p.first().startSeconds!=0 || p.zipWithNext().any{(a,b)->a.endSeconds!=b.startSeconds}
            || p.map{it.id}.distinct().size!=p.size) violation("topology",p.map{phase(it)})
        if(p.any { it.durationSeconds<=0 || it.kind==PhaseKind.POSE && it.durationSeconds<60 }) violation("minimum_duration")
        if(p.count{it.kind==PhaseKind.SUMMARY}!=1 || p.lastOrNull()?.kind!=PhaseKind.SUMMARY ||
            p.lastOrNull()?.durationSeconds!=900) violation("summary")
        if(p.count{it.kind==PhaseKind.SPECIAL_BREAK}!=script.specials ||
            p.any{it.kind==PhaseKind.SPECIAL_BREAK && it.durationSeconds!=900}) violation("special_count_length")
        if(p.any{it.kind==PhaseKind.SHORT_BREAK && it.openingGroupId==null && it.durationSeconds!=300})
            violation("ordinary_break_length")
        if(c.snap!=null && c.snap.physicalDeadlineMs!=END) violation("physical_deadline",c.snap.physicalDeadlineMs)
        if(c.view.status==TimerStatus.RUNNING && abs((p.last().endSeconds*1000L-c.cursor)-(END-now))>=1000)
            violation("physical_budget",obj("cursor" to c.cursor,"plan_end" to p.last().endSeconds))
        if(PresetCatalog.signature(session)!=signature || session.phases!=initial) violation("saved_session_mutated")
        if(script.manual && p.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}!=
            initial.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}) violation("manual_special_moved")
        val idx=p.indexOfFirst{it.id==c.view.phase?.id}
        if(idx>=0 && p.drop(idx+1).any { it.kind==PhaseKind.SPECIAL_BREAK && it.id in seenSpecial })
            violation("consumed_special_returned")
    }
    private fun finishPaused() {
        val b=capture(timer,now);val tick=timer.finishAtDeadline()
        outcome="paused_deadline";finishedMs=now
        emit("deadline",obj("before" to b.data(),"after" to capture(timer,now).data(),"cue" to tick.cue?.name))
    }
    private fun advance(target:Long) {
        val end=minOf(target,END)
        var loops=0
        while(now<end && timer.view().status!=TimerStatus.FINISHED) {
            check(loops++<2000){"advance failed to progress"}
            val v=timer.view()
            if(v.status==TimerStatus.PAUSED) {
                now=end
                if(now==END) finishPaused()
                continue
            }
            check(v.status==TimerStatus.RUNNING){"unexpected status "+v.status}
            val remain=v.phaseRemainingMillis ?: error("running without a phase")
            check(remain>0){"non-positive phase remainder"}
            val next=minOf(end,now+remain)
            val oldPlan=timer.activePhasesSnapshot()
            val oldPhase=v.phase
            now=next
            val tick=timer.update()
            if(timer.activePhasesSnapshot()!=oldPlan) violation("tick_relocation")
            if(tick.view.phase?.id!=oldPhase?.id || tick.view.status==TimerStatus.FINISHED) {
                entered()
                emit("boundary",obj("from" to phase(oldPhase),"to" to phase(tick.view.phase),
                    "cue" to tick.cue?.name,"suppressed" to timer.lastSuppressedCueReason,
                    "status" to tick.view.status.name,"fragments" to timer.runtimeTimeline().segments.filter{it.observed}.map{fragment(it)}))
            }
            if(tick.view.status==TimerStatus.FINISHED) {
                outcome="normal";finishedMs=now
                if(abs(END-now)>=1000) violation("early_finish",now)
            } else if(now==END) {
                val last=timer.finishAtDeadline()
                outcome="running_deadline";finishedMs=now
                emit("deadline",obj("status" to last.view.status.name,"cue" to last.cue?.name))
            }
        }
    }
    private fun attempt(op:Opportunity):String {
        val b=capture(timer,now)
        if(b.view.status !in listOf(TimerStatus.RUNNING,TimerStatus.PAUSED) ||
            op.requiresPaused && b.view.status!=TimerStatus.PAUSED ||
            op.action=="PAUSE" && b.view.status!=TimerStatus.RUNNING ||
            op.action=="RESUME" && b.view.status!=TimerStatus.PAUSED) {
            emit("action",obj("input" to op.data(),"outcome" to "not_applicable","before" to b.data()))
            return "not_applicable"
        }
        val repeat=if(op.action=="REPEAT") timer.repeatLastTargets() else emptyList()
        val target=when(op.action) {
            "NEXT"->b.view.nextPhase
            "RESTART"->b.view.phase
            "REPEAT"->repeat.getOrNull(if(repeat.isEmpty()) 0 else op.selector%repeat.size)
            else->null
        }
        if(op.action=="REPEAT" && target==null) {
            emit("action",obj("input" to op.data(),"outcome" to "unavailable","before" to b.data()))
            return "unavailable"
        }
        val warning=when(op.action) {
            "NEXT"->timer.nextRequiresRestWarning()
            "RESTART"->timer.restartCurrentRequiresRestWarning()
            "REPEAT"->timer.repeatLastRequiresRestWarning(target?.id)
            else->false
        }
        if(op.action in listOf("RESTART","REPEAT") && warning!=actualWarning(b,target)) violation("actual_gate_preview")
        if(timer.recoverySnapshot()!=b.snap) violation("preview_mutation")
        var error:Exception?=null;var cue:TimerCue?=null
        try {
            when(op.action) {
                "NEXT"->cue=timer.nextPhase(op.ack).cue
                "RESTART"->timer.restartCurrentSegmentKeepingEndTime(op.ack)
                "REPEAT"->timer.repeatLastFullKeepingEndTime(op.ack,target?.id)
                "PAUSE"->timer.pause()
                "RESUME"->timer.resume()
                else->error("unknown action")
            }
        } catch(e:IllegalArgumentException) {error=e}
          catch(e:IllegalStateException) {error=e}
        val a=capture(timer,now)
        val result=if(error==null) "accepted" else if(warning && !op.ack) "declined" else "rejected"
        val fb=error==null && version=="D168" && fallback(b,a,op.action)
        if(error!=null) {
            if(b.snap!=a.snap || b.view!=a.view || b.timeline!=a.timeline) violation("rejection_not_atomic")
        } else {
            if(warning && !op.ack) violation("warning_bypassed")
            if(op.action=="NEXT" && PlanRestRisk.increased(b.phases,a.phases) && !op.ack)
                violation("planned_gate_bypassed")
            if(op.action in listOf("RESTART","REPEAT") && actualWarning(b,target) && !op.ack)
                violation("actual_gate_bypassed")
            if(op.action in listOf("NEXT","RESTART","REPEAT") && target!=null) {
                val j=b.phases.indexOfFirst{it.id==target.id}
                if(j<0 || a.phases.take(j)!=b.phases.take(j) || a.view.phase?.id!=target.id ||
                    a.view.phase?.kind!=target.kind || a.view.phase?.startSeconds!=target.startSeconds)
                    violation("protected_prefix_or_target",phase(target))
                if(op.action!="NEXT" && a.view.phase?.durationSeconds!=target.durationSeconds)
                    violation("full_attempt_changed",phase(target))
            }
            if(op.action=="RESUME") {
                val done=b.phases.takeWhile { it.endSeconds*1000L<=b.cursor }
                if(a.phases.take(done.size)!=done) violation("resume_completed_prefix")
            }
            if(b.snap!=null && a.snap!=null && a.snap.observedFragments.take(b.snap.observedFragments.size)!=b.snap.observedFragments)
                violation("observed_history_mutated")
            entered()
            invariants(a)
        }
        val s=b.special;val t=a.special
        val comparable=error==null && s!=null && t!=null
        val recenter=op.action in listOf("NEXT","RESTART","REPEAT")
        val minError=if(t!=null) t.slots.values.minOfOrNull{abs(it-t.target)} else null
        if(error==null && recenter && !script.manual && t!=null && minError!=null &&
            abs(t.coord-t.target)>minError+0.00001) violation("nearest_slot_oracle",
                obj("chosen" to t.data(),"min_error" to minError))
        if(error==null && !recenter && comparable && s!!.id!=t!!.id) violation("non_recenter_slot_move")
        val movement=if(error==null && s!=null && t!=null) obj(
            "slot_changed" to (s.id!=t.id),"coordinate_delta_s" to (t.coord-s.coord),
            "target_delta_s" to (t.target-s.target),"forecast_delta_ms" to (t.forecastMs-s.forecastMs),
            "error_after_s" to abs(t.coord-t.target),
            "improvement_vs_prior_legal_s" to t.slots[s.id]?.let{abs(it-t.target)-abs(t.coord-t.target)},
            "nearest_error_s" to minError) else null
        val pauseEpisode=if(error==null && b.view.status==TimerStatus.PAUSED && a.view.status==TimerStatus.RUNNING)
            pauseStartSpecial?.let { old->t?.let{cur->obj("start_id" to old.id,"end_id" to cur.id,
                "forecast_delta_ms" to (cur.forecastMs-old.forecastMs))} } else null
        if(error==null && op.action=="PAUSE") pauseStartSpecial=s
        if(error==null && b.view.status==TimerStatus.PAUSED && a.view.status==TimerStatus.RUNNING) pauseStartSpecial=null
        emit("action",obj("input" to op.data(),"outcome" to result,"warning" to warning,
            "consent" to if(warning) if(op.ack) "approved" else "declined" else "not_required",
            "error" to error?.message,"error_class" to error?.javaClass?.simpleName,
            "target" to phase(target),"repeat_choices" to repeat.map{phase(it)},
            "cue" to cue?.name,"fallback" to fb,"before" to b.data(),"after" to a.data(),
            "movement" to movement,"pause_episode" to pauseEpisode))
        return result
    }
    private fun recovery(op:Opportunity) {
        if(timer.view().status!=TimerStatus.PAUSED) return
        stranded=true
        val choices=if(op.action=="RESUME") listOf("NEXT","RESTART","REPEAT") else listOf("RESUME","NEXT","RESTART","REPEAT").filter{it!=op.action}
        for(choice in choices) {
            val r=attempt(op.copy(at=now,action=choice,requiresPaused=true,origin="recovery"))
            if(r=="accepted" && timer.view().status==TimerStatus.RUNNING) {
                recovered++;stranded=false;return
            }
        }
        emit("recovery_wait",obj("policy" to "remain paused; future input or approved deadline"))
    }
    fun run() {
        var fault:String?=null
        try {
            timer.start();entered();invariants(capture(timer,now))
            emit("initial",obj("fixture" to capture(timer,now).data(),"approved" to initial.map{phase(it)},
                "script" to script.opportunities.map{it.data()},"specials" to script.specials,"manual" to script.manual))
            script.opportunities.forEach{queue.add(Queued(serial++,it))}
            while(queue.isNotEmpty()) {
                val op=queue.remove().op
                advance(op.at)
                if(timer.view().status==TimerStatus.FINISHED) {
                    emit("unreached",obj("input" to op.data(),"outcome" to outcome))
                    continue
                }
                val r=attempt(op)
                if(op.action=="PAUSE" && r=="accepted") {
                    queue.add(Queued(serial++,Opportunity(now+op.pause,op.follow,ack=op.ack,
                        selector=op.selector,requiresPaused=true,origin="pause_followup")))
                } else if(op.action!="PAUSE" && timer.view().status==TimerStatus.PAUSED &&
                    r in listOf("rejected","declined","unavailable")) recovery(op)
                if(stranded && timer.view().status==TimerStatus.RUNNING) {recovered++;stranded=false}
            }
            advance(END)
            if(timer.view().status!=TimerStatus.FINISHED) violation("unrecovered_not_finished")
            if(finishedMs==null) outcome="unrecovered"
        } catch(e:Exception) {
            outcome="harness_fault";fault=e.stackTraceToString()
            emit("fault",obj("error" to fault))
        }
        runs.record(obj("version" to version,"example" to script.example,"run" to script.id,
            "profile" to script.profile,"seed" to script.seed,"first_policy" to script.firstPolicy,
            "first_planned_ms" to script.opportunities.firstOrNull()?.at,"opportunities" to script.opportunities.map{it.data()},
            "outcome" to outcome,"finished_ms" to finishedMs,"recoveries" to recovered,"stranded" to stranded,
            "violations" to violations,"fault" to fault,"specials" to script.specials,"manual" to script.manual))
    }
}
private fun targeted(ex:String,s:ApprovedSession):List<Script> {
    val cases=mutableListOf<Script>()
    fun add(id:String,ops:List<Opportunity>,specials:Int=1,manual:Boolean=false) {
        cases+=Script(ex,ex+"-target-"+id,"targeted",MASTER,"targeted",ops,specials,manual)
    }
    add("baseline",emptyList())
    for(t in listOf(30,60,90,120)) add("delayed-"+t,listOf(Opportunity(t*60000L,"NEXT")))
    val special=s.phases.first{it.kind==PhaseKind.SPECIAL_BREAK}
    for(t in listOf(special.startSeconds*1000L-1,special.startSeconds*1000L+1000,special.endSeconds*1000L+1000))
        add("special-"+t,listOf(Opportunity(t,"NEXT"),Opportunity(t+2000,"RESTART")))
    for(d in pauses) add("pause-"+d,listOf(Opportunity(1800000,"PAUSE",d*1000)))
    for(a in listOf("NEXT","RESTART","REPEAT")) add("paused-"+a,listOf(Opportunity(1810000,"PAUSE",120000,a)))
    for(p in regular(s.phases).takeLast(2)+s.phases.last()) {
        add("late-"+p.id,listOf(Opportunity(p.startSeconds*1000L+1000,"NEXT"),
            Opportunity(p.startSeconds*1000L+3000,"PAUSE",120000)))
    }
    add("overshoot",listOf(Opportunity(10500000,"PAUSE",2400000)))
    add("late-resume-reject",listOf(Opportunity(10400000,"PAUSE",390000)))
    for(ack in listOf(false,true)) add("credit-1492-"+ack,listOf(Opportunity(7788,"NEXT",ack=ack)))
    // Only the first timestamp and approximate total span are documented.
    // Explicitly NOT a byte-exact replay of the unavailable private eight-Next log.
    add("eight-next-approx",(0..7).map{Opportunity(5544L+5500L*it,"NEXT")})
    if(ex=="A") {
        val prep=s.phases.first{it.kind==PhaseKind.PREPARATION}
        add("prep-next",listOf(Opportunity(prep.startSeconds*1000L+1000,"NEXT")))
        for(i in 0..1) add("prep-repeat-"+i,listOf(Opportunity(prep.endSeconds*1000L+1000,"REPEAT",selector=i)))
    }
    for(n in listOf(0,2,3)) add("special-count-"+n,listOf(Opportunity(7788,"NEXT"),
        Opportunity(3600000,"RESTART"),Opportunity(5400000,"NEXT")),n)
    add("manual",listOf(Opportunity(7788,"NEXT"),Opportunity(3600000,"NEXT")),1,true)
    return cases
}
fun main(args:Array<String>) {
    require(args.size==2){"version and output directory required"}
    val version=args[0];require(version=="D167" || version=="D168")
    val dir=File(args[1]);dir.mkdirs()
    fun writer(name:String)=PrintWriter(GZIPOutputStream(File(dir,name).outputStream()).bufferedWriter(Charsets.UTF_8))
    writer(version+"-events.jsonl.gz").use { events ->
        writer(version+"-runs.jsonl.gz").use { runs ->
            PrintWriter(File(dir,version+"-fixtures.jsonl")).use { fixtures ->
                for(ex in listOf("A","B")) {
                    val s=fixture(ex)
                    fixtures.record(obj("version" to version,"example" to ex,"rules" to s.rules.toString(),
                        "phases" to s.phases.map{phase(it)},"warnings" to s.acknowledgedWarnings.map{it.toString()},
                        "signature" to PresetCatalog.signature(s)))
                    fixtures.flush()
                    check(s.rules.totalSeconds==10800 && s.rules.summarySeconds==900)
                    check(s.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)
                    val pair=regular(s.phases).takeLast(2).map{it.durationSeconds}
                    check(pair==if(ex=="A") listOf(1020,1020) else listOf(900,900)){"Fixture Even mismatch "+ex+": "+pair}
                    check(s.phases.filter{it.kind==PhaseKind.PREPARATION}.map{it.durationSeconds}==
                        if(ex=="A") List(6){10} else emptyList<Int>()){"Fixture preparation mismatch"}
                    for(i in 0 until 1000) {
                        Runner(version,randomScript(ex,i),s,events,runs).run()
                        if((i+1)%100==0) {events.flush();runs.flush();println(version+" "+ex+" "+(i+1)+"/1000")}
                    }
                    for(script in targeted(ex,s)) {
                        val fs=try { fixture(ex,script.specials,script.manual) } catch(e:Exception) {
                            runs.record(obj("version" to version,"example" to ex,"run" to script.id,
                                "profile" to "targeted","outcome" to "fixture_error","fault" to e.message,
                                "specials" to script.specials,"manual" to script.manual));continue
                        }
                        Runner(version,script,fs,events,runs).run()
                    }
                }
            }
            check(!events.checkError() && !runs.checkError()){"QA record write error"}
        }
    }
    println(version+" native JVM campaign completed; inspect records for outcomes, violations and faults.")
}
