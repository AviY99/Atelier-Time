package atelier.research.nativebridge
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.SlotExposurePartition35 as P
import java.math.BigInteger as B
import com.ateliertime.domain.*

/** Diagnostic: reproduce 10 unresolved actual native workload captures;
 * count represented alternating exact profiles and exact A-exposure
 * partitions. Does not select, authorize or commit any proposal. */
fun main(){
    var cases=0;var checks=0
    fun ck(v:Boolean){checks++;check(v)}
    fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    for(hours in listOf(6,9,10,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
            openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=hours/3+1,
            cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        ck(generated.canApprove);val session=engine.approve(generated,true);val p=session.phases
        val requests=buildList{
            add(A.Action.RESTART to U.Mode.EVEN);add(A.Action.RESTART to U.Mode.REMAINDER)
            if(hours==9||hours==10)add(A.Action.REPEAT_LAST to U.Mode.REMAINDER)
        }
        for((action,mode) in requests){
            val last=p.indexOfLast(::regular)
            val eligible=p.indices.filter{regular(p[it])&&it<last&&(action!=A.Action.REPEAT_LAST||it>0&&p[it-1].kind==PhaseKind.SHORT_BREAK)}
            val current=if(action==A.Action.RESTART)eligible.first()else eligible[eligible.size/2]
            val target=if(action==A.Action.RESTART)current else current-1
            var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
            val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
            val approval=NativeInitialApproval33.legacy(store,record.id)!!
            val start=1_000_000L;var now=start
            val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
            ck(timer.researchStartApproved(approval)!=null);ck(timer.activePhasesSnapshot()==p)
            for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
            now=start+p[current].startSeconds*1000L+11_345;timer.update()
            val request=T.Request(action,p[target].id,mode,U.Risk.ANY,budget=500000)
            val snapshot=timer.recoverySnapshot();val frame=timer.researchCapture(request).captured!!.frame
            ck(request.targetId in frame.eligible)
            val capture=frame.capture;ck(capture.phases==p&&capture.rules==session.rules)
            val b=A.prepare(capture,action,request.targetId).boundary!!
            ck(b.physicalRemainingMs==capture.clock.physicalDeadlineMs-capture.clock.nowMs)
            ck(b.replayExcess==NativeHistoryEvidence.replay(capture.history,A.consentPhases(rules,listOf(p[target])).single()))
            val lock=if(action==A.Action.REPEAT_LAST)current-1 else current
            fun rest(v:SchedulePhase)=v.openingGroupId==null&&(v.kind==PhaseKind.SPECIAL_BREAK||v.kind==PhaseKind.SHORT_BREAK&&v.durationSeconds==rules.shortBreakSeconds)
            var first=last
            while(first-2>lock&&regular(p[first-2])&&rest(p[first-1]))first-=2
            val leading=rules.placement.automatic&&first>=2&&first-1>maxOf(current,target)&&p[first-2].kind==PhaseKind.POSE&&rest(p[first-1])
            if(leading)first--
            val head=p.take(first);val foot=p.drop(last+1);val tail=p.subList(first,last+1)
            val specials=tail.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}
            ck(first>target&&foot.all{it.kind==PhaseKind.SUMMARY})
            ck(rules.placement.automatic&&rules.shortBreakSeconds>=300&&rules.specialBreakSeconds>rules.shortBreakSeconds)
            ck(specials.isNotEmpty()&&specials.all{first+it.index>maxOf(current,target)&&it.value.durationSeconds==rules.specialBreakSeconds})
            ck(leading||head.last().kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&head.last().durationSeconds>=300)
            ck(tail.withIndex().all{(i,v)->if(i%2==(if(leading)1 else 0))regular(v)else rest(v)})
            ck(capture.identityLedger?.collapses?.isNotEmpty()!=true)
            val priorReplayRisk=if(action==A.Action.REPEAT_LAST){
                ck(target+1==current&&p[target].kind==PhaseKind.SHORT_BREAK&&p[target].durationSeconds>=300)
                val reentry=NativeTailOptimization.reentryRisk(capture.history,p.drop(target),p[current].id)
                ck(reentry.beforeReentry==0L&&reentry.afterReentry==p[current].durationSeconds.toLong())
                reentry.toString()
            }else "NOT_APPLICABLE"
            val remaining=b.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
            val premium=specials.sumOf{it.value.durationSeconds.toLong()-rules.shortBreakSeconds}
            val lead=if(leading)1 else 0
            val maximum=(remaining+rules.shortBreakSeconds*(1L-lead)-premium)/(60L+rules.shortBreakSeconds)
            val minimum=maxOf(1L,specials.size+1L-lead)
            for(ending in listOf(mode,U.Mode.EVEN).distinct()){
                var paths=B.ZERO;var partitions=B.ZERO;var profiles=0;var counts=0
                val context=U.Context(b.totalSeconds,rules.poseSeconds.toLong(),ending)
                for(n in minimum..maximum){
                    val work=remaining-(n-1+lead)*rules.shortBreakSeconds-premium
                    if(work<60*n)continue
                    var used=false
                    for(profile in U.exactProfiles(context,n.toInt(),work)){
                        if(profile.targets.any{it<B.valueOf(60)||it>B.valueOf(work)})continue
                        val durations=profile.targets.map{it.longValueExact()}
                        ck(durations.sum()==work)
                        val c=P.unrestrictedCounts(durations,rules.poseSeconds.toLong(),1-lead,specials.size)
                        ck(c.paths>=c.partitions&&c.partitions.signum()>0)
                        paths+=c.paths;partitions+=c.partitions;profiles++;used=true
                    }
                    if(used)counts++
                }
                println("native_partition35 hours=$hours action=$action requested=$mode profile_mode=$ending replay=${b.replayExcess} history_gap=${capture.historicalGaps} reentry_original=$priorReplayRisk protected=${head.size} movable_specials=${specials.size} leading=$leading scope_risk=${frame.scope.risk.size} scope_relations=${frame.scope.relations.size} counts=$counts profiles=$profiles paths=$paths per_profile_partitions=$partitions")
            }
            ck(timer.recoverySnapshot()==snapshot);cases++
        }
    }
    ck(cases==10)
    println("native_partition35 captures=$cases checks=$checks mutations=0 decision_integration=false")
}
