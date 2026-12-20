package atelier.research.nativebridge
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*
import java.math.BigInteger as B

fun main(){
    for(short in listOf(180,300))for(action in A.Action.values())verifyFixed(short,false,action,0,"first")
    verifyFixed(300,false,A.Action.RESUME,2,"beforeFirstSpecial")
    verifyFixed(180,false,A.Action.RESUME,2,"beforeLastSpecial")
    verifyFixed(300,false,A.Action.NEXT,2,"beforeLastSpecial")
    verifyFixed(300,false,A.Action.RESTART,2,"afterLastSpecial")
}
private fun verifyFixed(short:Int,manual:Boolean,action:A.Action,specials:Int,location:String){
    val preserve=W.preservePrefixResearch
    val engine=ScheduleEngine()
    val rules=SessionRules("scoped-native","Scoped native",3*3600,900,poseSeconds=1500,shortBreakSeconds=short,
        specialBreakSeconds=900,specialBreakCount=specials,cycleStart=CycleStart.POSE_FIRST,preparationSeconds=10,
        placement=if(manual)SpecialBreakPlacement.manual(listOf(2,4))else SpecialBreakPlacement())
    val initial=engine.generate(rules)
    val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
    check(generated.canApprove)
    val session=engine.approve(generated,true);val p=session.phases
    var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
    val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
    val approval=NativeInitialApproval33.legacy(store,record.id)!!
    val start=1_000_000L;var now=start
    val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
    check(timer.researchStartApproved(approval)!=null)
    val startRegular=p.indexOfFirst{it.kind==PhaseKind.POSE&&it.poseSource==PoseSource.REGULAR}
    val current=when(location){
        "beforeFirstSpecial"->p.indexOfFirst{it.kind==PhaseKind.SPECIAL_BREAK}-1
        "beforeLastSpecial"->p.indexOfLast{it.kind==PhaseKind.SPECIAL_BREAK}-1
        "afterLastSpecial"->p.indexOfLast{it.kind==PhaseKind.SPECIAL_BREAK}+1
        else->if(action==A.Action.REPEAT_LAST)startRegular+2 else startRegular
    }
    for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
    now=start+p[current].startSeconds*1000L+11_345;timer.update()
    if(action==A.Action.RESUME){timer.pause();now+=27_600}
    val snapshot=timer.recoverySnapshot()
    val review=T.constantScopeReview35
    var scopes=0;var projections=0;var raw=0;var indexed=0
    for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER,U.Mode.CUSTOM)){
        val target=when(action){A.Action.NEXT->current+1;A.Action.REPEAT_LAST->current-1;else->current}
        val q=T.Request(action,p[target].id,mode,U.Risk.ANY,num=2,den=3,budget=500000)
        val frame=timer.researchCapture(q).captured!!.frame
        val b=A.prepare(frame.capture,q.action,q.targetId)
        println("FIXED_CAPTURE action=$action short=$short manual=$manual state=${frame.capture.state} bound=${b.status} replay=${b.boundary?.replayExcess} history=${NativeHistoryEvidence.assess(frame.capture.history)} audit=${NativeTopology31.audit(frame.capture.rules,frame.capture.phases,frame.capture.phases.last().endSeconds)} scope=${frame.scope} phases=${frame.capture.phases.map{Triple(it.kind,it.durationSeconds,it.breakOrdinal)}}")
        val query=ReplayDecision35.proveScopes(frame,q,review)?:error("fixed native scope guard action=$action short=$short manual=$manual mode=$mode")
        val full=T.exactProfiles(frame,q,review)
        if(full.status in listOf("NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER")){check(query.scopes==B.ZERO);continue}
        check(full.status=="READY"){"original exact profiles ${full.status}"}
        val groups=full.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}.groupBy{
            Triple(it.vector.exposure,it.choice!!.required,it.choice.historyReviewRequired)
        }.values
        raw+=full.choices.size
        check(query.scopes==B.valueOf(groups.size.toLong())){"receipt count $mode expected=${groups.size} got=${query.scopes}"}
        val ranks=(0 until query.scopes.intValueExact()).map{B.valueOf(it.toLong())}
        val seen=mutableSetOf<Triple<X.Exposure,T.Requirements,Boolean>>()
        for(rank in ranks){
            val indexedScope=query.at(rank,preserve);val c=indexedScope.representative
            val anchor=N.Candidate(X.runtime(c),c.point.phases,c)
            val key=Triple(anchor.vector.exposure,c.required,c.historyReviewRequired)
            check(seen.add(key))
            val group=groups.single{val a=it.first();Triple(a.vector.exposure,a.choice!!.required,a.choice.historyReviewRequired)==key}
            check(group.any{it.phases==anchor.phases})
            val got=indexedScope.selection;indexed++
            val expected=N.nominateConsentScope(W.best(rules,group),p,true)
            val nom=expected.chosen?.let{listOf(it)}?:expected.candidates
            val best=group.minWithOrNull(Comparator{a,d->P.comparePlacement(a.vector,d.vector)})!!
            val refs=group.filter{P.comparePlacement(it.vector,best.vector)==0}.distinctBy{it.phases}
            val ng=got.nominations?:error("empty nomination")
            val rg=got.references
            check(ng.count==B.valueOf(nom.size.toLong())){"nomination count $action $mode expected=${nom.size} got=${ng.count}"}
            val applicable=anchor.vector.automatic&&anchor.vector.perOrdinal.isNotEmpty()
            check(got.placementApplicable==applicable)
            if(!applicable)check(rg==null&&got.referencePresent==B.ZERO&&got.referenceKeep==B.ZERO)
            else check(rg!=null&&rg.count==B.valueOf(refs.size.toLong())){"reference count $mode"}
            val a=(0 until ng.count.intValueExact()).map{ng.at(B.valueOf(it.toLong())).phases}.toSet()
            val d=rg?.let{r->(0 until r.count.intValueExact()).map{r.at(B.valueOf(it.toLong())).phases}.toSet()}?:emptySet()
            check(a==nom.map{it.phases}.toSet()&&(!applicable||d==refs.map{it.phases}.toSet())){"native exact witness mismatch $mode"}
            val present=refs.count{D.assess(anchor.vector,it.vector,true).result==D.Result.PRESENT_ALTERNATIVES}
            if(applicable)check(got.referencePresent==B.valueOf(present.toLong())&&got.referenceKeep==B.valueOf((refs.size-present).toLong()))
            projections+=a.size+d.size;scopes++
        }
        check(timer.recoverySnapshot()==snapshot)
        println("BOUNDARY_NATIVE_MODE action=$action mode=$mode preserve=$preserve raw=${full.choices.size} scope_groups=${groups.size} indexed=${ranks.size}")
    }
    println("BOUNDARY_NATIVE_NOMINATION_OK action=$action short=$short count=$specials location=$location preserve=$preserve raw=$raw indexed_scopes=$indexed queried_scopes=$scopes projections=$projections")
}
