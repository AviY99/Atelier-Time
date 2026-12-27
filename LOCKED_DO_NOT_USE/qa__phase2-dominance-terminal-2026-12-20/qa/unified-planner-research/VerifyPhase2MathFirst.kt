package atelier.research.nativebridge

import atelier.research.nativebridge.NativeDecisionBridge33 as B
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeExactProfileAuthorization33 as V
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*

/** Research-only load trial; no latency pass/fail threshold or product limit.
 * All action captures, previews and accepted automatic commits are executed
 * against the real instrumented frozen Kotlin owner. Controlled monotonic
 * clock is advanced by the measured computation time before revalidation.
 * This is not Android-device UI/audio/background responsiveness evidence. */
fun main(args:Array<String>){
    val hours=args.single().toInt();val strategy=System.getProperty("atelier.research.planning","optimized");require(strategy in listOf("optimized","preserve-prefix"));require(hours in listOf(3,6,9,10,12))
    val specialCount=hours/3+1 // test input only: not a product restriction
    val engine=ScheduleEngine();val seed=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
        openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
        poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=specialCount,
        cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
    var replayQueries=0;var replayCommits=0;var checks=0;var cases=0;var chosen=0;var proof=0;var choices=0;var engineering=0;var stale=0;var unavailable=0
    fun ck(v:Boolean,msg:String){checks++;check(v){msg}}
    fun approve(r:SessionRules):ApprovedSession{
        // Match the frozen Editor sequence: only choose an ending if one
        // is actually required. An invalid fixture must fail the gate.
        val generated=engine.generate(r)
        val c=if(generated.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.even())else generated
        ck(c.canApprove,"invalid workload fixture hours=$hours manual=${!r.placement.automatic} issues=${c.issues}")
        return engine.approve(c,true)
    }
    val auto=approve(seed)
    val manual=approve(seed.copy(id="workload-$hours-manual",placement=SpecialBreakPlacement.manual(auto.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.breakOrdinal!!})))
    val review=T.constantScopeReview35
    for(session in listOf(auto,manual))for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER,U.Mode.CUSTOM))for(action in A.Action.entries){
        val p=session.phases;val last=p.indexOfLast{it.poseSource==PoseSource.REGULAR}
        val regular=p.indices.filter{p[it].poseSource==PoseSource.REGULAR&&it<last&&(action!=A.Action.REPEAT_LAST||it>0&&p[it-1].kind==PhaseKind.SHORT_BREAK)}
        if(regular.isEmpty()){unavailable++;continue}
        // Probe large early editable domain, middle and later protected contexts.
        val current=when(action){A.Action.NEXT,A.Action.RESTART->regular.first();A.Action.REPEAT_LAST->regular[regular.size/2];A.Action.RESUME->regular.last()}
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
        val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
        val approval=NativeInitialApproval33.legacy(store,record.id)!!
        val start=1_000_000L;var now=start
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
        ck(timer.researchStartApproved(approval)!=null,"start")
        ck(timer.activePhasesSnapshot()==p,"exact approved start")
        for(phase in p.take(current)){now=start+phase.endSeconds*1000L;timer.update()}
        now=start+p[current].startSeconds*1000L+11_345;timer.update()
        if(action==A.Action.RESUME){timer.pause();now+=12_345;timer.update()}
        val q=T.Request(action,p[target].id,mode,U.Risk.ANY,num=if(mode==U.Mode.CUSTOM)2L else 1L,den=if(mode==U.Mode.CUSTOM)3L else 2L,budget=500000)
        val r=timer.researchCapture(q).captured
        if(r==null||p[target].id !in r.frame.eligible){unavailable++;println("not_native_eligible hours=$hours mode=$mode action=$action manual=${!session.rules.placement.automatic}");continue}
        val before=timer.recoverySnapshot();val t0=System.nanoTime();val result=B.runtime(r.frame,q,review);val micros=(System.nanoTime()-t0)/1000
        val traceCase="hours=$hours,manual=${!session.rules.placement.automatic},mode=$mode,action=$action"
        Stage35SearchTiming.drain("$traceCase,preview")
        cases++;ck(timer.recoverySnapshot()==before,"preview mutated owner")
        val d=result.decision?:error("missing decision")
        // Reproducible complete preview evidence, independent of measured
        // computation latency. Every offered phase ID/metadata, score,
        // scope/receipt, topology certificate and reason is hashed in order.
        val evidence=buildString{
            append(d.outcome);append('|');append(d.reason);append('|');append(result.searched);append('|');append(result.detail)
            for(o in d.options){
                append('|');append(o.id);append('|');append(o.scope)
                val v=o.payload
                append('|');append(v.phases)
                val c=v.choice
                if(c!=null){
                    append('|');append(c.request);append('|');append(c.point);append('|');append(c.required)
                    append('|');append(c.historyReviewRequired);append('|');append(c.boundary.targetCursorMs);append('|');append(c.boundary.correctedSeconds)
                }
            }
        }
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(evidence.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        println("preview35 $traceCase options=${d.options.size} sha256=$digest")
        val evidenceDir=System.getProperty("atelier.research.workloadEvidence")
        if(evidenceDir!=null){
            val f=java.io.File(evidenceDir,"preview-${hours}-${!session.rules.placement.automatic}-$mode-$action.txt")
            f.parentFile.mkdirs();f.writeText(evidence)
        }
        var confirmation="NOT_AUTOMATIC";var confirmUs=0L
        when(d.outcome){
            D.Outcome.AUTO_PROPOSAL->{
                val c=d.options.single().payload.choice!!;ck(c.frame===r.frame,"exact captured frame")
                ck(c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.replay&&!c.required.reentry&&!c.historyReviewRequired,"consent bypass")
                var captured:S.Captured?=null;var writes=0
                val port=object:T.Port{
                    override fun capture(request:T.Request):T.Frame=timer.researchCapture(request).captured!!.also{captured=it}.frame
                    override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                        ck(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected),"wrong commit capture")
                        return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
                    }
                }
                // Advance through actual elapsed computation without an artificial paused-clock freeze.
                now+=micros/1000
                // No fabricated confirmation if deadline or phase/eligibility changed.
                timer.update()
                val live=timer.researchCapture(q).captured
                if(live==null||q.targetId !in live.frame.eligible||!c.frame.sameState(live.frame)){
                    confirmation="NATIVE_CAPTURE_CHANGED";stale++
                }else{
                    val c0=System.nanoTime();confirmation=V.confirm(q,T.Receipt(c,true,c.required),null,null,port,review).status;confirmUs=(System.nanoTime()-c0)/1000
                    if(confirmation=="COMMITTED_BY_PORT"){
                        chosen++;ck(writes==1,"single write");val after=timer.recoverySnapshot()
                        ck(after.physicalDeadlineMs==before.physicalDeadlineMs,"deadline changed")
                        ck(after.observedFragments.take(before.observedFragments.size)==before.observedFragments,"history lost")
                    }else{stale++;ck(writes==0,"noncommitted write")}
                }
            }
            D.Outcome.USER_CONSENT_OR_MODE_CHOICE->{
                choices++;ck(d.options.any{it.scope==D.Scope.EXPLICIT_APPROVAL_REQUIRED},"consent choice")
                if(result.detail?.startsWith("FIXED_REPLAY_DIRECT_QUERY_ONLY")==true){
                    replayQueries++
                    ck(action==A.Action.RESTART&&session.rules.placement.automatic,"wrong query scope")
                    ck(d.options.all{it.scope==D.Scope.EXPLICIT_APPROVAL_REQUIRED&&it.payload.choice!!.required.replay},"common replay receipt")
                    val baseline=d.options.filter{it.payload.choice!!.required.relations.isEmpty()}
                    val improved=d.options.filter{it.payload.choice!!.required.relations.isNotEmpty()}
                    ck(baseline.size==(if(mode==U.Mode.EVEN)2 else 1),"baseline count mismatch")
                    ck(improved.size==(if(mode==U.Mode.EVEN)if(hours==6)2 else 1 else 0),"exact improvement count mismatch")
                    ck(d.options.all{it.payload.choice!!.required.risk.isEmpty()&&it.payload.choice!!.point.replayExcess==11L},"planned risk/replay")
                    // Test explicit approval on actual frozen owner. Keep the
                    // controlled clock at capture for this atomic receipt test,
                    // not a latency simulation. Separate no-write stale receipt.
                    val c=(improved.firstOrNull()?:baseline.first()).payload.choice!!
                    var captured:S.Captured?=null;var writes=0
                    val port=object:T.Port{
                        override fun capture(request:T.Request):T.Frame=timer.researchCapture(request).captured!!.also{captured=it}.frame
                        override fun compareAndCommit(expected:T.Frame,intent:T.Intent):Boolean{
                            ck(captured!!.frame.exact(expected)&&intent.choice.frame.exact(expected),"wrong receipt capture")
                            return (timer.researchCommit(captured!!,intent)!=null).also{if(it)writes++}
                        }
                    }
                    ck(V.confirm(q,T.Receipt(c,false,c.required),null,null,port,review).status=="CANCELLED","cancellation")
                    ck(V.confirm(q,T.Receipt(c,true,c.required.copy(replay=false)),null,null,port,review).status=="ACKNOWLEDGEMENT_MISMATCH","missing replay receipt")
                    if(c.required.relations.isNotEmpty())ck(V.confirm(q,T.Receipt(c,true,c.required.copy(relations=emptySet())),null,null,port,review).status=="ACKNOWLEDGEMENT_MISMATCH","missing planned receipt")
                    ck(writes==0&&timer.recoverySnapshot()==before,"rejected receipt wrote")
                    val c0=System.nanoTime()
                    confirmation=V.confirm(q,T.Receipt(c,true,c.required),null,null,port,review).status
                    confirmUs=(System.nanoTime()-c0)/1000
                    ck(confirmation=="COMMITTED_BY_PORT"&&writes==1,"explicit receipt commit "+confirmation)
                    replayCommits++
                    val after=timer.recoverySnapshot()
                    ck(after.physicalDeadlineMs==before.physicalDeadlineMs,"deadline changed")
                    ck(after.observedFragments.take(before.observedFragments.size)==before.observedFragments,"history lost")
                    val second=V.confirm(q,T.Receipt(c,true,c.required),null,null,port,review).status
                    ck(second!="COMMITTED_BY_PORT"&&writes==1&&timer.recoverySnapshot()==after,"stale receipt wrote")
                }
            }
            D.Outcome.USER_PLACEMENT_CHOICE,D.Outcome.USER_EQUIVALENT_CHOICE->{choices++;ck(d.options.size>=2,"choice count")}
            D.Outcome.USER_BLOCKED_CHANGE_INPUT_OR_CANCEL->{proof++;ck(NativeHardBlockage34.prove(r.frame,q)!=null,"missing independent hard proof")}
            else->{engineering++;ck(d.options.isEmpty(),"uncertified options")}
        }
        Stage35SearchTiming.drain("$traceCase,confirmation")
        ck(session.phases==p,"saved Class mutated")
        println("workload hours=$hours manual=${!session.rules.placement.automatic} specials=$specialCount mode=$mode action=$action phase_count=${p.size} search=${result.searched} outcome=${d.outcome} reason=${d.reason} preview_us=$micros confirm_us=$confirmUs confirmation=$confirmation diagnostic=${result.detail?:"NONE"}")
    }
    ck(cases==24&&unavailable==0&&engineering==0,"incomplete verified workload coverage: cases=$cases unavailable=$unavailable engineering=$engineering")
    ck(replayQueries==replayCommits,"every routed replay receipt must be confirmed"); ck(replayQueries==3,"expected one replay query per ending mode")
    println("phase2_replay_route hours=$hours queries=$replayQueries explicit_commits=$replayCommits full_consent_frontier=false")
    println("phase2_workload strategy=$strategy hours=$hours native_requests=$cases checks=$checks auto_commits=$chosen choices=$choices proven_blockage=$proof engineering=$engineering stale=$stale unavailable=$unavailable")
}

