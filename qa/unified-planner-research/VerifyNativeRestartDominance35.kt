package atelier.research.nativebridge

import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.SpecialDistributionDecision33 as S
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.SlotDominanceBound35 as D
import com.ateliertime.domain.*
import java.math.BigInteger as B

/** Actual frozen timer captures and complete same-planned-exposure replay
 * seed witnesses, then exact implicit ordered path counts. NOT a decision
 * route, not validated legal candidate totals, not a scope elimination.
 * A covered raw path, if later certified, would be strictly dominated
 * by an existing certified replay-scope option; the entire relevant scope
 * and any receipt/placement ambiguity still require complete proof.
 */
fun main(){
    var checks=0;var cases=0
    fun ck(v:Boolean,m:String){checks++;check(v){m}}
    fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    fun ordinary(p:SchedulePhase)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null
    fun bi(v:Long)=B.valueOf(v)
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    data class Seed(val c:T.Choice,val v:X.Vector,val utility:X.Ratio,val addedOrd:Set<String>,val removedOrd:Set<String>)
    for(hours in listOf(3,6,9,10,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
            openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=hours/3+1,
            cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        ck(generated.canApprove,"fixture");val session=engine.approve(generated,true);val p=session.phases
        for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val label="hours=$hours mode=$mode"
            val current=p.indexOfFirst(::regular);val last=p.indexOfLast(::regular)
            var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
            val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
            val approval=NativeInitialApproval33.legacy(store,record.id)!!
            val start=1_000_000L;var now=start
            val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
            ck(timer.researchStartApproved(approval)!=null,"start");ck(timer.activePhasesSnapshot()==p,"exact start")
            for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
            now=start+p[current].startSeconds*1000L+11_345;timer.update()
            val q=T.Request(A.Action.RESTART,p[current].id,mode,U.Risk.ANY,budget=500000)
            val snapshot=timer.recoverySnapshot();val frame=timer.researchCapture(q).captured!!.frame
            val cap=frame.capture;val b=A.prepare(cap,q.action,q.targetId).boundary!!
            ck(b.replayExcess==11L&&frame.scope.risk.isEmpty()&&frame.scope.relations.isEmpty(),"fixed actual scope")
            val compact=T.compactReplayProof35(frame,q,review)!!
            val all=compact.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
            val preferred=N.nominateConsentScope(W.best(rules,all),p,true)
            val nominees=preferred.chosen?.let{listOf(it)}?:if(preferred.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")preferred.candidates else error("seed nomination $label")
            val certified=mutableListOf<T.Choice>()
            for(n in nominees){
                val c=n.choice!!;val ref=compact.reference(c)
                ck(ref.tiesCertified&&ref.decision.result in listOf(S.Result.KEEP_NOMINAL,S.Result.PRESENT_ALTERNATIVES),"seed exact placement $label")
                certified+=c
                if(ref.decision.result==S.Result.PRESENT_ALTERNATIVES)for(t in ref.timelines)certified+=compact.choices.filter{it.point.phases==t&&X.runtime(it).exposure==n.vector.exposure}
            }
            val oldReg=p.filter(::regular).map{it.id}.toSet()
            val oldOrd=p.filter(::ordinary).map{it.id}.toSet()
            val seeds=certified.distinctBy{it.point.phases}.map{c->
                val v=X.runtime(c);val ord=c.point.phases.filter(::ordinary).map{it.id}.toSet()
                ck(v.exposure.increased.isEmpty()&&v.exposure.unverified.isEmpty()&&v.exposure.relations.isEmpty()&&
                    v.exposure.replayExcess==11L&&v.exposure.reentryExcess==null&&!v.exposure.modeDeviation&&
                    c.required.replay&&c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.reentry&&c.point.topologyEvidence?.complete==true,
                    "seed needs only exact replay scope $label")
                Seed(c,v,W.utility(rules,N.Candidate(v,c.point.phases,c)),ord-oldOrd,oldOrd-ord)
            }
            ck(seeds.isNotEmpty(),"seed empty")
            val coords=seeds.first().v.coordinates
            ck(seeds.all{it.v.coordinates==coords&&it.c.historyReviewRequired==seeds.first().c.historyReviewRequired},"same seed capture")
            fun rest(v:SchedulePhase)=v.openingGroupId==null&&(v.kind==PhaseKind.SPECIAL_BREAK||v.kind==PhaseKind.SHORT_BREAK&&v.durationSeconds==rules.shortBreakSeconds)
            var first=last
            while(first-2>current&&regular(p[first-2])&&rest(p[first-1]))first-=2
            val leading=rules.placement.automatic&&first>=2&&first-1>current&&p[first-2].kind==PhaseKind.POSE&&rest(p[first-1])
            if(leading)first--
            val head=p.take(first);val foot=p.drop(last+1);val tail=p.subList(first,last+1)
            val sp=tail.filter{it.kind==PhaseKind.SPECIAL_BREAK}
            ck(first>current&&leading&&sp.map{it.id}.toSet()==coords.scored.keys&&foot.all{it.kind==PhaseKind.SUMMARY}&&
                rules.shortBreakSeconds>=300&&sp.all{it.durationSeconds==rules.specialBreakSeconds}&&rules.specialBreakSeconds>rules.shortBreakSeconds&&
                cap.identityLedger?.collapses?.isNotEmpty()!=true,"qualifying exact profile family $label")
            val baseReg=tail.filter(::regular);val baseOrd=tail.filter(::ordinary)
            val ns=NativeIdentityPlan31.namespace(p,cap.identityLedger,"unified-special")!!
            val remaining=b.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
            val premium=sp.sumOf{it.durationSeconds.toLong()-rules.shortBreakSeconds}
            val lead=if(leading)1 else 0
            val maximum=(remaining+rules.shortBreakSeconds*(1L-lead)-premium)/(60L+rules.shortBreakSeconds)
            val minimum=maxOf(1L,sp.size+1L-lead)
            val context=U.Context(b.totalSeconds,rules.poseSeconds.toLong(),mode)
            val s=bi(coords.scale);val f=bi(coords.ordinalCount+1L);val tg=bi(coords.grossLength)*B.TWO
            val hw=head.filter{it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds.toLong()}
            val ht=head.sumOf{it.durationSeconds.toLong()}
            val fw=head.drop(current).filter(::regular).map{it.durationSeconds}
            var total=B.ZERO;var dominated=B.ZERO;var profiles=0;var entirely=0;var seedMatches=0;var eligibleProfiles=0
            for(nl in minimum..maximum){
                val n=nl.toInt();val work=remaining-(n-1L+lead)*rules.shortBreakSeconds-premium
                if(work<60L*n)continue
                val reg=(head.filter(::regular).map{it.id}+List(n){i->baseReg.getOrNull(i)?.id?:ns.id("pose",i+1)}).toSet()
                val ord=(head.filter(::ordinary).map{it.id}+List(n-1+lead-sp.size){i->baseOrd.getOrNull(i)?.id?:ns.id("rest",i+1)}).toSet()
                val ar=reg-oldReg;val rr=oldReg-reg;val ao=ord-oldOrd;val ro=oldOrd-ord
                for(profile in U.exactProfiles(context,n,work)){
                    if(profile.targets.any{it<bi(60)||it>bi(work)})continue
                    val d=profile.targets.map{it.intValueExact()};ck(d.sumOf{it.toLong()}==work,"canonical profile")
                    val utility=W.utility(rules.poseSeconds,fw+d)
                    val prefix=LongArray(n+1);d.forEachIndexed{i,v->prefix[i+1]=prefix[i]+v}
                    val beforePremium=LongArray(sp.size+1);sp.forEachIndexed{i,v->beforePremium[i+1]=beforePremium[i]+v.durationSeconds-rules.shortBreakSeconds}
                    val tw=bi(coords.netOffset)+bi(hw+work)*s
                    ck(tw.signum()>0,"net length")
                    fun balance(i:Int,j:Int):X.Balance{
                        val o=bi(coords.scored.getValue(sp[i].id).toLong())
                        val time=ht+prefix[j]+(j-(1-lead).toLong())*rules.shortBreakSeconds+beforePremium[i]
                        val en=((bi(coords.netOffset)+bi(hw+prefix[j])*s)*f-tw*o).abs()
                        val eg=((bi(coords.grossOffset)*B.TWO+bi(time)*s*B.TWO+bi(sp[i].durationSeconds.toLong())*s)*f-tg*o).abs()
                        val net=X.Ratio.of(en,tw*f);val gross=X.Ratio.of(eg,tg*f)
                        return X.Balance(net,gross,net+gross)
                    }
                    for(seed in seeds){
                        val st=seed.c.point.phases.drop(first).dropLast(foot.size)
                        if(st.filter(::regular).map{it.durationSeconds}==d){
                            ck(utility==seed.utility&&ar==seed.v.introducedRegular&&rr==seed.v.removedRegular&&ao==seed.addedOrd&&ro==seed.removedOrd,"seed utility/identity independent projection")
                            for((i,v) in st.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}){
                                val j=if(leading)i/2 else (i+1)/2
                                val ordinal=coords.scored.getValue(v.id);val si=sp.indexOfFirst{it.id==v.id}
                                ck(balance(si,j)==seed.v.perOrdinal.getValue(ordinal),"seed exact normalized balances")
                            }
                            seedMatches++
                        }
                    }
                    val masks=seeds.mapNotNull{seed->
                        val v=seed.v
                        if(v.score.single>profile.single||seed.utility<utility||
                            !ar.containsAll(v.introducedRegular)||!rr.containsAll(v.removedRegular)||
                            !ao.containsAll(seed.addedOrd)||!ro.containsAll(seed.removedOrd))null
                        else{
                            val strict=v.score.single<profile.single||seed.utility>utility||ar!=v.introducedRegular||rr!=v.removedRegular||ao!=seed.addedOrd||ro!=seed.removedOrd
                            D.Seed(strict,List(sp.size){i->List(n){j->
                                val x=v.perOrdinal.getValue(coords.scored.getValue(sp[i].id));val y=balance(i,j)
                                if(x.net>y.net||x.gross>y.gross)D.Local.WORSE
                                else if(x.net<y.net||x.gross<y.gross)D.Local.STRICT else D.Local.EQUAL
                            }})
                        }
                    }
                    if(masks.isNotEmpty())eligibleProfiles++
                    val c=D.count(n,1-lead,sp.size,masks)
                    profiles++;total+=c.total;dominated+=c.dominated
                    if(c.total==c.dominated)entirely++
                }
            }
            ck(seedMatches>=seeds.size,"all seeds independently matched exact profile $label")
            ck(timer.recoverySnapshot()==snapshot,"native owner changed")
            cases++
            println("native_dominance35 $label seeds=${seeds.size} seed_matches=$seedMatches profiles=$profiles eligible_profiles=$eligibleProfiles entirely_covered_profiles=$entirely paths=$total strictly_covered=$dominated uncovered=${total-dominated} history_review=${seeds.first().c.historyReviewRequired}")
        }
    }
    ck(cases==10,"coverage")
    println("native_dominance35 captures=$cases checks=$checks mutations=0 scope_elimination=false")
}
