package atelier.research.nativebridge

import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.SpecialDistributionDecision33 as S
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*

/** Actual native frozen owner: complete constant planned exposure per
 * profile in Remainder, exact canonical receipt and placement tie proof.
 * Tests diagnostic only; no selected-ending or alternate route changed. */
fun main(){
    var checks=0;var cases=0;var groupShadows=0;var nominationShadows=0;var placementShadows=0
    fun ck(v:Boolean,m:String){checks++;check(v){m}}
    fun regular(v:SchedulePhase)=v.kind==PhaseKind.POSE&&v.poseSource==PoseSource.REGULAR
    fun candidate(c:T.Choice)=N.Candidate(X.runtime(c),c.point.phases,c)
    fun key(c:T.Choice)=listOf(c.point,c.required,c.historyReviewRequired,c.request)
    fun scope(c:T.Choice)=E.Scope(X.runtime(c).exposure,c.required,c.historyReviewRequired)
    fun chosen(n:N.Nomination)=n.chosen?.let{listOf(it)}?:if(n.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")n.candidates else emptyList()
    val review=T.constantScopeReview35
    for(hours in listOf(3,6,9,10,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
            openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=hours/3+1,
            cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        ck(generated.canApprove,"fixture");val session=engine.approve(generated,true);val p=session.phases
        val current=p.indexOfFirst(::regular)
        var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
        val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
        val approval=NativeInitialApproval33.legacy(store,record.id)!!
        val start=1_000_000L;var now=start
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
        ck(timer.researchStartApproved(approval)!=null,"start");ck(timer.activePhasesSnapshot()==p,"saved")
        for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
        now=start+p[current].startSeconds*1000L+11_345;timer.update()
        val q=T.Request(A.Action.RESTART,p[current].id,U.Mode.REMAINDER,U.Risk.ANY,budget=500000)
        val snapshot=timer.recoverySnapshot();val frame=timer.researchCapture(q).captured!!.frame
        ck(q.targetId in frame.eligible,"eligible")
        val compact=T.compactConstantProof35(frame,q)?:error("expected supported actual Remainder hours=$hours")
        ck(compact.choices.isNotEmpty(),"compact empty")
        ck(T.compactConstantProof35(frame,q.copy(mode=U.Mode.EVEN))==null,"Even must not promote variable scope family")
        val old=T.exactProfiles(frame,q,review);val og=old.choices.groupBy(::scope);val fg=compact.choices.groupBy(::scope)
        if(old.status=="READY"){ck(og.keys==fg.keys,"exact receipts/scope keys mismatch hours=$hours");groupShadows++}
        var complete=0;var unresolved=0;var receiptReview=0;var emitted=0
        for((s,cs) in fg){
            val e=s.exposure;val r=s.required
            ck(e.replayExcess==11L&&r.replay&&s.historyReview==false&&!r.reentry&&e.reentryExcess==null&&!e.modeDeviation,"fixed actual scope")
            ck(cs.all{it.point.topologyEvidence?.complete==true&&it.point.phases.single{v->v.id==q.targetId}==p[current]},"native exact identity/replay")
            if(e.unverified.isNotEmpty()||e.increased.any{r.risk[it.id]!=it.after}||e.relations.any{it.relation !in r.relations})receiptReview++
            fun nominate(v:List<T.Choice>)=N.nominateConsentScope(W.best(rules,v.map(::candidate)),p,true)
            val preferred=nominate(cs);val selected=chosen(preferred)
            if(old.status=="READY"){
                val x=nominate(og.getValue(s))
                ck(x.reason==preferred.reason&&chosen(x).map{key(it.choice!!)}.toSet()==selected.map{key(it.choice!!)}.toSet(),"nomination mismatch h=$hours")
                nominationShadows++
            }
            if(selected.isEmpty()){unresolved++;continue}
            var ok=true
            for(v in selected){
                val c=v.choice!!;val ref=compact.reference(c)
                if(!ref.tiesCertified||ref.decision.result !in listOf(S.Result.KEEP_NOMINAL,S.Result.PRESENT_ALTERNATIVES))ok=false
                else{
                    emitted++
                    if(ref.decision.result==S.Result.PRESENT_ALTERNATIVES){
                        for(t in ref.timelines)ck(cs.any{it.point.phases==t},"reference missing from cohort")
                        emitted+=ref.timelines.count{it!=c.point.phases}
                    }
                }
                val original=P.certify(v.vector,rules.poseSeconds){match->
                    val r0=T.scopedPreview(frame,q.copy(policy=U.Policy.PLACEMENT),review,match,c)
                    P.Search(r0.status,r0.choices.map(X::runtime).zip(r0.choices.map{it.point.phases}))
                }
                if(original.tiesCertified){
                    ck(ref.tiesCertified&&original.decision.result==ref.decision.result&&original.timelines.toSet()==ref.timelines.toSet(),"placement/reference mismatch h=$hours")
                    placementShadows++
                }
            }
            if(ok)complete++ else unresolved++
        }
        ck(timer.recoverySnapshot()==snapshot,"owner mutated")
        Stage35SearchTiming.drain("hours=$hours,action=RESTART,mode=REMAINDER")
        println("constant_scope35 hours=$hours old=${old.status} old_witnesses=${old.choices.size} compact_witnesses=${compact.choices.size} exact_groups=${fg.size} certified_groups=$complete unresolved_groups=$unresolved receipt_review_groups=$receiptReview emitted_before_dominance=$emitted")
        cases++
    }
    ck(cases==5,"coverage")
    println("constant_scope35 captures=$cases checks=$checks group_shadows=$groupShadows nomination_shadows=$nominationShadows placement_shadows=$placementShadows decision_integration=false")
}
