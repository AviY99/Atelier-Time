package atelier.research.nativebridge

import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.SpecialDistributionDecision33 as SD
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.SlotExposurePartition35 as P
import atelier.research.unified.SingletonScopeLocal35 as L
import atelier.research.unified.SlotCrossProfileBound35 as D
import atelier.research.consent.ScopedConsent as C
import com.ateliertime.domain.*
import java.math.BigInteger as B

/** Independent catalog from actual frozen native captures. Qualifying
 * alternating suffix, empty approvals, all genuine Specials movable.
 * Counts are mathematical scope identities, NOT legal proposals or
 * decisions. A completed original search is an exact native shadow. */
fun main(){
    var checks=0;var cases=0;var shadows=0;var futureCleanOptions=0
    fun ck(v:Boolean,m:String){checks++;check(v){m}}
    fun b(x:Long)=B.valueOf(x)
    fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    fun ordinary(p:SchedulePhase)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null
    data class Fixed(val risk:Set<C.RiskChange>,val relations:Set<C.RelationChange>)
    data class Edits(val ar:Set<String>,val rr:Set<String>,val ao:Set<String>,val ro:Set<String>){
        fun noMore(other:Edits)=other.ar.containsAll(ar)&&other.rr.containsAll(rr)&&other.ao.containsAll(ao)&&other.ro.containsAll(ro)
    }
    data class Data(val profile:S.Profile<Fixed>,val slots:D.Profile,val edits:Edits,val scope:E.Scope)
    fun fixedScope(f:Fixed)=E.Scope(
        X.Exposure(f.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),f.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),f.relations,11L,null,false),
        T.Requirements(f.risk.filter{it.state=="NEW_OR_INCREASED"}.associate{it.id to it.after},
            f.relations.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),true,false),false)
    val review=T.constantScopeReview35
    for(hours in listOf(3,6,9,10,12)){
        val engine=ScheduleEngine()
        val rules=SessionRules("workload-$hours","Workload $hours",hours*3600,900,
            openingGroups=if(hours%6==0)listOf(OpeningPoseGroup("opening",4,60,300))else emptyList(),
            poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=hours/3+1,
            cycleStart=if(hours%6==0)CycleStart.BREAK_FIRST else CycleStart.POSE_FIRST,preparationSeconds=10)
        val initial=engine.generate(rules)
        val generated=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.even())else initial
        ck(generated.canApprove,"fixture")
        val session=engine.approve(generated,true);val p=session.phases
        val current=p.indexOfFirst(::regular);val last=p.indexOfLast(::regular)
        var stored=PresetCollection();val store=object:PresetStore{override fun read()=stored;override fun write(value:PresetCollection){stored=value}}
        val record=PresetCatalog(store,newId={session.rules.id}).save(session,session.rules.name)
        val approval=NativeInitialApproval33.legacy(store,record.id)!!
        val start=1_000_000L;var now=start
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking()
        ck(timer.researchStartApproved(approval)!=null,"start");ck(timer.activePhasesSnapshot()==p,"saved")
        for(v in p.take(current)){now=start+v.endSeconds*1000L;timer.update()}
        now=start+p[current].startSeconds*1000L+11_345;timer.update()
        val snapshot=timer.recoverySnapshot()
        for(mode in listOf(U.Mode.EVEN,U.Mode.REMAINDER)){
            val q=T.Request(A.Action.RESTART,p[current].id,mode,U.Risk.ANY,budget=500000)
            val frame=timer.researchCapture(q).captured!!.frame;val cap=frame.capture
            val boundary=A.prepare(cap,q.action,q.targetId).boundary!!
            ck(q.targetId in frame.eligible&&frame.scope.risk.isEmpty()&&frame.scope.relations.isEmpty()&&boundary.replayExcess==11L,"actual replay")
            ck(!NativeHistoryEvidence.assess(cap.history).unresolvedGap,"fixed history review")
            fun rest(v:SchedulePhase)=v.openingGroupId==null&&(v.kind==PhaseKind.SPECIAL_BREAK||ordinary(v)&&v.durationSeconds==rules.shortBreakSeconds)
            var first=last
            while(first-2>current&&regular(p[first-2])&&rest(p[first-1]))first-=2
            val leading=rules.placement.automatic&&first>=2&&first-1>current&&p[first-2].kind==PhaseKind.POSE&&rest(p[first-1])
            if(leading)first--
            val head=p.take(first);val foot=p.drop(last+1);val tail=p.subList(first,last+1)
            val sp=tail.filter{it.kind==PhaseKind.SPECIAL_BREAK}
            val old=A.consentPhases(rules,p);val oldRel=C.relations(old,rules.poseSeconds.toLong())
            val ch=A.consentPhases(rules,head);val cf=A.consentPhases(rules,foot)
            val special=A.consentPhases(rules,sp)
            ck(first>current&&leading&&sp.isNotEmpty()&&foot.all{it.kind==PhaseKind.SUMMARY}&&
                rules.shortBreakSeconds>=300&&rules.specialBreakSeconds>rules.shortBreakSeconds&&sp.all{it.durationSeconds==rules.specialBreakSeconds}&&
                special.all{it.genuine}&&cap.identityLedger?.collapses?.isNotEmpty()!=true&&
                NativeTopology31.audit(rules,p,p.last().endSeconds).matches,"guard")
            ck(tail.withIndex().all{(i,v)->if(i%2==1)regular(v) else rest(v)},"alternating")
            val oldReg=tail.filter(::regular);val oldOrd=tail.filter(::ordinary)
            val ns=NativeIdentityPlan31.namespace(p,cap.identityLedger,"unified-special")!!
            val remaining=boundary.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
            val premium=sp.sumOf{it.durationSeconds.toLong()-rules.shortBreakSeconds}
            val max=(remaining-premium)/(60L+rules.shortBreakSeconds)
            val min=maxOf(1L,sp.size.toLong())
            val context=U.Context(boundary.totalSeconds,rules.poseSeconds.toLong(),mode)
            val headShort=ch.filter{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR&&it.seconds<rules.poseSeconds}.map{S.Token(it.id,it.seconds)}
            val fw=head.drop(current).filter(::regular).map{it.durationSeconds}
            val fixedSp=ch.filter{it.genuine}.map{it.id}.toSet()
            val profiles=mutableListOf<S.Profile<Fixed>>();var expectedRaw=B.ZERO;var expectedPer=B.ZERO
            val durations=mutableListOf<List<Long>>()
            val replay=T.compactReplayProof35(frame,q,review)!!
            val coords=X.runtime(replay.choices.first()).coordinates
            ck(coords.scored.keys==sp.map{it.id}.toSet(),"scored ordinals")
            val scale=b(coords.scale);val ordFactor=b(coords.ordinalCount+1L);val grossTotal=b(coords.grossLength)*B.TWO
            val headWork=ch.filter{it.kind==C.Kind.POSE}.sumOf{it.seconds}
            val headTime=ch.sumOf{it.seconds}
            fun fixed(report:C.Report)=Fixed(report.risk.toSet(),report.structure.filter{it.relation.key.type=='B'||it.relation.key.laterId in fixedSp}.toSet())
            for(nl in min..max){
                val n=nl.toInt();val work=remaining-nl*rules.shortBreakSeconds-premium
                for(prof in U.exactProfiles(context,n,work)){
                    if(prof.targets.any{it<b(60)||it>b(work)})continue
                    val ds=prof.targets.map{it.longValueExact()};ck(ds.sum()==work,"budget")
                    val tokens=ds.mapIndexed{i,d->S.Token(oldReg.getOrNull(i)?.id?:ns.id("pose",i+1),d)}
                    val slots=(0 until n).map{j->headShort+tokens.take(j).filter{it.seconds<rules.poseSeconds}}
                    fun timeline(chosen:List<Int>):List<C.Phase>{
                        val map=chosen.withIndex().associate{it.value to special[it.index]}
                        var ordinary=0
                        return ch+buildList{
                            for(i in 0 until n){
                                add(map[i]?:C.Phase(oldOrd.getOrNull(ordinary)?.id?:ns.id("rest",ordinary+1),C.Kind.SHORT_BREAK,rules.shortBreakSeconds.toLong()).also{ordinary++})
                                add(C.Phase(tokens[i].id,C.Kind.POSE,ds[i],C.Source.REGULAR))
                            }
                        }+cf
                    }
                    val firstSlots=(0 until sp.size).toList()
                    val lastSlots=(n-sp.size until n).toList()
                    val a=C.compare(old,timeline(firstSlots),rules.poseSeconds.toLong(),emptyMap(),emptySet())
                    val d=C.compare(old,timeline(lastSlots),rules.poseSeconds.toLong(),emptyMap(),emptySet())
                    val f=fixed(a);ck(f==fixed(d),"fixed risk/B invariant")
                    for((report,chosen) in listOf(a to firstSlots,d to lastSlots)){
                        val expected=chosen.flatMapIndexed{i,j->slots[j].map{tok->
                            C.Relation(C.Key('A',tok.id,special[i].id),tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
                        }}.toSet()
                        ck(report.structure.filter{it.relation.key.type=='A'&&it.relation.key.laterId !in fixedSp}.map{it.relation}.toSet()==expected,"exact A tokens")
                    }
                    val u=W.utility(rules.poseSeconds,fw+ds.map{it.toInt()})
                    val util=u.num*b(rules.poseSeconds.toLong()).pow(4)/u.den
                    profiles+=S.Profile(profiles.size,f,slots,prof.single,util)
                    durations+=ds
                    val c=P.unrestrictedCounts(ds,rules.poseSeconds.toLong(),0,sp.size)
                    expectedRaw+=c.paths;expectedPer+=c.partitions
                }
            }
            fun badFixed(f:Fixed)=f.risk.any{it.state=="RETAINED_UNVERIFIED"}||f.relations.any{it.state=="UNCHANGED_UNVERIFIED"}
            fun badA(prefix:List<S.Token>,i:Int)=prefix.any{tok->
                val key=C.Key('A',tok.id,special[i].id)
                oldRel[key]==C.Relation(key,tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
            }
            val all=S.count(profiles,sp.size,::badFixed,::badA)
            ck(all.rawPaths==expectedRaw&&all.profileScopes==expectedPer,"independent combinatorial counts")
            val relevant=if(profiles.any{it.single==0})profiles.filter{it.single==0}else profiles
            val x=S.count(relevant,sp.size,::badFixed,::badA)
            ck(x.receiptReview==B.ZERO,"receipt coverage")
            // Policy-neutral diagnostic: keep actual replay warning and
            // receipt fully intact; examine the EXISTING independently
            // certified empty-planned-exposure cohort. Do NOT route this
            // in place of the global exception comparison.
            val clean=replay.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
            ck(clean.any{it.vector.score.single==0},"true selected mode in replay-only cohort")
            val pref=N.nominateConsentScope(W.best(rules,clean),p,true)
            val nominees=pref.chosen?.let{listOf(it)}?:if(pref.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")pref.candidates else error("nomination")
            val out=mutableListOf<N.Candidate>();var placementChoices=0
            for(n in nominees){
                val c=n.choice!!;val ref=replay.reference(c)
                ck(ref.tiesCertified&&ref.decision.result in listOf(SD.Result.KEEP_NOMINAL,SD.Result.PRESENT_ALTERNATIVES),"placement reference")
                out+=n
                if(ref.decision.result==SD.Result.PRESENT_ALTERNATIVES){
                    placementChoices++
                    for(t in ref.timelines)out+=clean.filter{it.phases==t&&it.vector.exposure==n.vector.exposure}
                }
            }
            val emitted=out.distinctBy{it.phases}
            ck(emitted.isNotEmpty()&&emitted.all{v->
                val c=v.choice!!;val e=v.vector.exposure
                c.required.replay&&c.point.replayExcess==11L&&c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.reentry&&
                    e.increased.isEmpty()&&e.unverified.isEmpty()&&e.relations.isEmpty()&&e.reentryExcess==null&&!c.historyReviewRequired&&
                    c.point.topologyEvidence?.complete==true&&c.point.phases.single{it.id==q.targetId}==p[current]
            },"mandatory receipt preserved")
            val preferredUtility=nominees.maxOf{W.utility(rules,it)}
            val den=b(rules.poseSeconds.toLong()).pow(4)
            val maxNum=relevant.maxOf{it.utility};val maxUtility=X.Ratio.of(maxNum,den)
            val top=relevant.filter{it.utility==maxNum}
            val topCatalog=S.count(top,sp.size,::badFixed,::badA)
            ck(maxUtility>=preferredUtility,"raw max utility")
            fun ds(c:N.Candidate)=c.phases.dropWhile{it.id!=q.targetId}.filter(::regular).map{it.durationSeconds}
            fun line(name:String,vararg fields:Pair<String,Any?>)=println(name+" "+fields.joinToString(" "){it.first+"="+it.second})
            for((i,c) in emitted.withIndex()){
                line("separation_option35","hours" to hours,"mode" to mode,"index" to i,"utility" to W.utility(rules,c),
                    "regular" to ds(c).joinToString(","),"special_slots" to c.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.joinToString(","){it.breakOrdinal.toString()},
                    "net" to c.vector.balance.net,"gross" to c.vector.balance.gross,"required_replay" to true,"planned_risk" to 0,"planned_relations" to 0)
            }
            // Exact upper-bound on improvement in the already approved
            // utility from any raw profile. This does NOT choose a new
            // ordering across distinct consent scopes or authorize it.
            line("separation35","hours" to hours,"mode" to mode,"replay_excess" to boundary.replayExcess,
                "true_clean_profiles" to clean.filter{it.vector.score.single==0}.map{ds(it)}.distinct().size,
                "preferred" to nominees.size,"placement_alternative_sets" to placementChoices,"future_clean_options" to emitted.size,
                "utility_clean" to preferredUtility,"utility_raw_upper" to maxUtility,"utility_gap" to (maxUtility-preferredUtility),
                "utility_top_profiles" to top.size,"utility_top_scopes" to topCatalog.exactScopes,
                "utility_top_durations" to top.map{fw+durations[it.id].map{d->d.toInt()}}.joinToString(";"){it.joinToString(",")},"non_routed" to true)
            futureCleanOptions+=emitted.size
            if(hours==3){
                // Actual original native full decision remains untouched.
                val routed=NativeDecisionBridge33.runtime(frame,q,review)
                val decision=routed.decision?:error("missing original")
                val options=decision.options.map{it.payload}
                val onlyReplay=options.filter{v->
                    val c=v.choice!!;c.required.replay&&c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.reentry
                }
                val same=onlyReplay.filter{it.choice!!.request.mode==mode}
                ck(decision.outcome.name=="USER_CONSENT_OR_MODE_CHOICE"&&options.size==363,"original native 3h result")
                ck(same.map{it.phases}.toSet()==emitted.map{it.phases}.toSet(),"conditional cohort is exact subset of original, not new decision")
                val bestOriginal=options.filter{it.choice!!.request.mode==mode}.maxOf{W.utility(rules,it)}
                line("separation_native_shadow35","hours" to hours,"mode" to mode,"original_options" to options.size,
                    "all_modes_replay_only" to onlyReplay.size,"same_mode_replay_only" to same.size,"original_max_utility" to bestOriginal)
                shadows++
            }
            ck(timer.recoverySnapshot()==snapshot,"owner unchanged")
            cases++
        }
    }
    ck(cases==10&&shadows==2,"coverage")
    println("separation35 captures=$cases checks=$checks full_native_decisions=$shadows total_future_clean_options=$futureCleanOptions mutations=0 decision_integration=false")
}
