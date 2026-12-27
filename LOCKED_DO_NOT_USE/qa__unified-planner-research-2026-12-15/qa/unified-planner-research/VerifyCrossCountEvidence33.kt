package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import java.math.BigInteger as B

/** Small synthetic research scenarios, with native ScheduleEngine and actual
 * instrumented frozen timer capture where labeled; no historical replay. */
fun main(){
    var checks=0;var editorRequests=0;var initialRequests=0;var runtimeRequests=0;var points=0;var pairs=0
    var rawInversions=0;var mixed=0;var differingScope=0;var nonzeroWork=0;var limited=0
    fun ck(v:Boolean,msg:String=""){checks++;check(v){msg}}
    fun assess(v:List<X.Vector>){
        points+=v.size
        for(i in v.indices)for(j in i+1 until v.size){
            val a=v[i];val d=v[j];if(a.stratum.count==d.stratum.count)continue
            val p=X.compare(a,d);val back=X.compare(d,a);pairs++
            ck(p.workDeltaB==-back.workDeltaB&&p.restDeltaB==-back.restDeltaB)
            ck(p.identicalExposure==back.identicalExposure)
            ck(a.workSeconds+a.restSeconds==d.workSeconds+d.restSeconds)
            if(p.workDeltaB!=0L){nonzeroWork++;ck(p.workDeltaB+p.restDeltaB==0L)}
            if(p.axisResult=="TRADEOFF_ON_MEASURED_AXES")mixed++
            if(!p.identicalExposure)differingScope++
            // The sign of raw and normalized joint/net may differ; do not
            // substitute raw integer comparisons for rational comparisons.
            for((raw,ratio) in listOf(
                (a.score.net.compareTo(d.score.net)) to a.balance.net.compareTo(d.balance.net),
                (a.score.joint.compareTo(d.score.joint)) to a.balance.joint.compareTo(d.balance.joint)))
                if(raw.sign*ratio.sign<0)rawInversions++
            ck(a.balance.joint==a.balance.net+a.balance.gross)
        }
    }
    val first=X.Ratio.of(B.valueOf(3),B.valueOf(5))
    val second=X.Ratio.of(B.valueOf(4),B.valueOf(10))
    ck(first>second);ck(first+second==X.Ratio.of(B.ONE,B.ONE))
    ck(X.Ratio.of(B.TWO,B.valueOf(4))==X.Ratio.of(B.ONE,B.TWO))
    // Independent exact BigInteger cross products, including values beyond Long.
    for(a in 0L..12)for(d in 1L..9)for(n in 0L..12)for(m in 1L..9){
        val big=B.TEN.pow(30)
        val x=X.Ratio.of(B.valueOf(a)*big,B.valueOf(d)*big)
        val y=X.Ratio.of(B.valueOf(n)*big,B.valueOf(m)*big)
        ck(x.compareTo(y).sign==(a*m).compareTo(n*d).sign)
    }
    val engine=ScheduleEngine()
    val requests=listOf(U.Risk.SAFE to U.Structure.CLEAN,U.Risk.NO_INCREASE to U.Structure.RETAINED,U.Risk.ANY to U.Structure.ANY)
    val examples=mutableListOf<Pair<String,List<X.Vector>>>()
    for(total in listOf(18,28,43))for(start in CycleStart.entries)for(specials in 0..2){
        val r=SessionRules("e33-$total-$start-$specials","Stage33",total*60,60,
            poseSeconds=600,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=specials,cycleStart=start)
        val all=mutableListOf<X.Vector>()
        for(policy in listOf(U.Policy.MODE,U.Policy.PLACEMENT))for((risk,structure) in requests){
            val p=NativeEditor32.preview(r,NativeEditor32.Request(risk=risk,structure=structure,policy=policy))
            editorRequests++;if(p.status=="SEARCH_LIMIT")limited++
            val v=X.editor(p);ck(v.size==p.points.size)
            // Same input across risk/placement tiers, retain every distinct exact vector.
            all+=v
        }
        val distinct=all.distinct();assess(distinct)
        if(total==28&&start==CycleStart.POSE_FIRST&&specials==1)examples+="EDITOR" to distinct
    }
    fun approved(specials:Int):ApprovedSession{
        for(total in 1800..2760 step 60){
            val r=SessionRules("run33-$specials","Stage33",total,60,
                poseSeconds=480,shortBreakSeconds=120,specialBreakSeconds=300,specialBreakCount=specials)
            val initial=engine.generate(r)
            val c=if(initial.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.even())else initial
            if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3&&
                c.phases.zipWithNext().any{(a,d)->a.kind==PhaseKind.SHORT_BREAK&&d.poseSource==PoseSource.REGULAR})return engine.approve(c,true)
        };error("no fixture")
    }
    val now=100_000L
    for(specials in 0..2){
        val old=approved(specials);val sig=PresetCatalog.signature(old)
        for(delta in listOf(-177,241)){
            val all=mutableListOf<X.Vector>()
            for(policy in listOf(U.Policy.MODE,U.Policy.PLACEMENT))for((risk,structure) in requests){
                val p=NativeInitialFinish32.preview(old,NativeInitialFinish32.Request(now,now+(old.rules.totalSeconds+delta)*1000L+777,risk,structure,policy))
                initialRequests++;if(p.status=="SEARCH_LIMIT")limited++
                val v=X.initial(old,p);ck(v.size==p.points.size);all+=v
            }
            ck(PresetCatalog.signature(old)==sig);assess(all.distinct())
            if(specials==1&&delta==241)examples+="INITIAL" to all.distinct()
        }
        for(action in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.REPEAT_LAST,A.Action.RESUME)){
            var clock=now
            val timer=MonotonicSessionTimer(old){clock};timer.researchEnableIdentityTracking();timer.start()
            val phases=old.phases
            val current=if(action==A.Action.REPEAT_LAST)phases.indices.first{it>0&&phases[it].poseSource==PoseSource.REGULAR&&phases[it-1].kind==PhaseKind.SHORT_BREAK} else 0
            for(v in phases.take(current)){clock=now+v.endSeconds*1000L;timer.update()}
            clock=now+phases[current].startSeconds*1000L+11_321;timer.update()
            if(action==A.Action.RESUME){timer.pause();clock+=13_200}
            val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
            val req=T.Request(action,phases[target].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
            val cap=timer.researchCapture(req).captured?:error("capture $specials $action")
            val before=timer.recoverySnapshot();val all=mutableListOf<X.Vector>()
            val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
            for(policy in listOf(U.Policy.MODE,U.Policy.PLACEMENT,U.Policy.BAND))for((risk,structure) in requests){
                val q=req.copy(risk=risk,structure=structure,policy=policy,stabilize=policy==U.Policy.BAND&&specials==1)
                val p=T.preview(cap.frame,q,review);runtimeRequests++;if(p.status=="SEARCH_LIMIT")limited++
                val v=p.choices.map(X::runtime);ck(v.size==p.choices.size);all+=v
            }
            ck(timer.recoverySnapshot()==before);assess(all.distinct())
            if(specials==1&&action==A.Action.NEXT)examples+="RUNTIME_NEXT" to all.distinct()
        }
    }
    ck(points>0&&pairs>0&&nonzeroWork>0&&differingScope>0&&mixed>0)
    // Exact scope not equivalent merely because number of approvals is equal.
    val e=examples.first().second.first()
    val changed=e.copy(exposure=e.exposure.copy(relations=setOf(C.RelationChange(C.Relation(C.Key('B',"x","y"),60,600,600),"NEW"))))
    ck(!X.compare(e,changed).identicalExposure)
    ck(runCatching{X.compare(e,e.copy(input=X.Input.Diagnostic("different")))}.isFailure)
    for((label,all) in examples){
        // At most one representative per count for concise review; all
        // alternatives remain available in the exact native preview.
        for(v in all.distinctBy{it.stratum.count}.take(6)){
            println("example=$label count=${v.stratum.count} work=${v.workSeconds} rest=${v.restSeconds} regular=${v.regular} modeLoss=${v.score.loss} net=${v.balance.net} gross=${v.balance.gross} joint=${v.balance.joint} risk=${v.exposure.increased.size} unverified=${v.exposure.unverified.size} relations=${v.exposure.relations.size}")
        }
    }
    println("editor_requests=$editorRequests initial_finish_requests=$initialRequests native_runtime_preview_requests=$runtimeRequests vectors=$points cross_count_pairs=$pairs raw_score_inversions=$rawInversions axis_tradeoffs=$mixed differing_scope=$differingScope work_rest_changes=$nonzeroWork search_limits=$limited assertions=$checks")
}
private val Int.sign:Int get()=compareTo(0)
