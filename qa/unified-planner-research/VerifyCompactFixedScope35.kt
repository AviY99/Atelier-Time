package atelier.research.nativebridge

import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeDecisionBridge33 as B
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

/** Stage35 focused actual frozen native capture gate. Fixed observed
 * Restart replay warning remains explicitly consentable; its compact seed
 * is diagnostic only. Repeat Last compact proof is opt-in and shadowed
 * against the previous complete decision route on the very same capture.
 */
fun main(){
    var checks=0;var requests=0;var scopeShadows=0;var placementShadows=0;var routeShadows=0;var improved=0
    var seeds=0;var provedEmpty=0;var unsupported=0
    fun ck(v:Boolean,msg:String){checks++;check(v){msg}}
    val scope=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun candidate(c:T.Choice)=N.Candidate(X.runtime(c),c.point.phases,c)
    fun selected(n:N.Nomination)=n.chosen?.let{listOf(it)}?:if(n.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")n.candidates else emptyList()
    fun key(c:T.Choice)=listOf(c.request,c.point,c.required,c.historyReviewRequired)
    fun optionKey(o:D.Option<N.Candidate>)=listOf(o.scope,o.payload.phases,o.payload.choice?.let(::key))
    fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    fun known(s:String)=s=="READY"||s=="NO_WITNESS_IN_DOMAIN"
    for(hours in listOf(3,6,9,10,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
            openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=hours/3+1,
            cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        ck(generated.canApprove,"fixture");val session=engine.approve(generated,true);val p=session.phases
        for(action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST))for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val last=p.indexOfLast(::regular)
            val eligible=p.indices.filter{regular(p[it])&&it<last&&(action!=A.Action.REPEAT_LAST||it>0&&p[it-1].kind==PhaseKind.SHORT_BREAK)}
            val current=if(action==A.Action.RESTART)eligible.first()else eligible[eligible.size/2]
            val target=if(action==A.Action.RESTART)current else current-1
            var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
            val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
            val approval=NativeInitialApproval33.legacy(store,record.id)!!
            val start=1_000_000L;var now=start
            val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
            ck(timer.researchStartApproved(approval)!=null,"start");ck(timer.activePhasesSnapshot()==p,"saved class")
            for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
            now=start+p[current].startSeconds*1000L+11_345;timer.update()
            val q=T.Request(action,p[target].id,mode,U.Risk.ANY,budget=500000)
            val snapshot=timer.recoverySnapshot();val frame=timer.researchCapture(q).captured!!.frame
            ck(q.targetId in frame.eligible,"actual eligible target")
            val replay=action==A.Action.RESTART
            val label="hours=$hours action=$action mode=$mode"
            System.setProperty("atelier.research.compactRepeatLast35","true")
            val compact=if(replay)T.compactReplayProof35(frame,q,review)else T.compactCleanProof(frame,q,review)
            var originalStatus="NOT_RUN";var nominated=0;var certified=0;var referenceStatus="NONE"
            if(compact==null)unsupported++
            else if(compact.choices.isEmpty())provedEmpty++
            else{
                seeds+=if(replay)1 else 0
                val fast=compact.choices
                ck(fast.all{c->c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&c.required.replay==replay&&
                    !c.required.reentry&&c.point.topologyEvidence?.complete==true&&c.frame===frame},"native receipt or topology $label")
                ck(fast.all{c->c.point.replayExcess==(if(replay)11L else 0L)},"actual replay $label")
                ck(fast.all{c->c.point.phases.single{it.id==q.targetId}==p[target]},"full immutable target $label")
                if(!replay)ck(fast.all{c->c.point.reentryRisk?.let{it.beforeReentry==0L&&it.excess==0L&&it.afterReentry==c.point.phases.single{v->v.id==p[current].id}.durationSeconds.toLong()}==true&&!c.historyReviewRequired},"exact reentry $label")
                fun nominate(v:List<T.Choice>):N.Nomination{
                    val best=W.best(rules,v.map(::candidate))
                    return if(replay)N.nominateConsentScope(best,p,true)else N.nominate(best,p,true)
                }
                val ref=fast.first()
                val old=if(replay)T.scopedPreview(frame,q,review,scope,ref,profileWinners=true,cleanPrune=true)
                    else T.acceptedPreview(frame,q,review,scope,true,true,true)
                originalStatus=old.status
                val fn=nominate(fast);val chosen=selected(fn);nominated=chosen.size
                if(known(old.status)){
                    ck(old.status=="READY","compact nonempty vs old empty $label")
                    val on=nominate(old.choices)
                    ck(fn.reason==on.reason&&chosen.map{key(it.choice!!)}.toSet()==selected(on).map{key(it.choice!!)}.toSet(),"nomination mismatch $label fast=${fn.reason} old=${on.reason}")
                    scopeShadows++
                }
                for(v in chosen){
                    val c=v.choice!!;val fp=compact.reference(c)
                    if(fp.tiesCertified)certified++
                    referenceStatus=fp.decision.result.name
                    val op=P.certify(v.vector,rules.poseSeconds){match->
                        val oldRef=T.scopedPreview(frame,q.copy(policy=U.Policy.PLACEMENT),review,match,c,cleanPrune=true)
                        P.Search(oldRef.status,oldRef.choices.map(X::runtime).zip(oldRef.choices.map{it.point.phases}))
                    }
                    if(op.tiesCertified){
                        ck(fp.tiesCertified&&fp.decision.result==op.decision.result&&fp.timelines.toSet()==op.timelines.toSet(),"reference mismatch $label")
                        placementShadows++
                    }
                }
            }
            println("fixed_scope35 $label compact=${compact?.choices?.size?:-1} original=$originalStatus nominated=$nominated certified=$certified reference=$referenceStatus replay_seed=$replay")
            if(!replay){
                System.setProperty("atelier.research.compactRepeatLast35","false")
                val old=B.runtime(frame,q,review)
                System.setProperty("atelier.research.compactRepeatLast35","true")
                val fast=B.runtime(frame,q,review)
                val a=old.decision!!;val f=fast.decision!!
                if(a.outcome!=D.Outcome.ENGINEERING_PROOF_REQUIRED){
                    ck(a.outcome==f.outcome&&a.reason==f.reason&&a.options.map(::optionKey).toSet()==f.options.map(::optionKey).toSet(),"actual complete route mismatch $label")
                    routeShadows++
                }else if(f.outcome!=D.Outcome.ENGINEERING_PROOF_REQUIRED)improved++
                println("fixed_route35 $label old=${a.outcome} new=${f.outcome} options=${f.options.size} old_detail=${old.detail} new_detail=${fast.detail}")
            }
            ck(timer.recoverySnapshot()==snapshot,"preview mutated owner")
            Stage35SearchTiming.drain(label);requests++
        }
    }
    ck(requests==20,"coverage")
    println("fixed_scope35 requests=$requests checks=$checks replay_seed_requests=$seeds empty=$provedEmpty unsupported=$unsupported scope_shadows=$scopeShadows placement_shadows=$placementShadows route_shadows=$routeShadows newly_decided=$improved")
}
