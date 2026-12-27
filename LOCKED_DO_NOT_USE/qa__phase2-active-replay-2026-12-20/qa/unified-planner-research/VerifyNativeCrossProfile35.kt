package atelier.research.nativebridge

import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeExactConsentProfiles33 as E
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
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
    var checks=0;var cases=0;var shadows=0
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
            val membership=mutableMapOf<Pair<Fixed,List<S.Token>>,Int>()
            for(profile in relevant)for(prefix in profile.slots.distinct()){
                val key=profile.fixed to prefix;membership[key]=(membership[key]?:0)+1
            }
            var singleton=B.ZERO;var dominated=B.ZERO;var frontier=B.ZERO
            val selected=mutableMapOf<List<Long>,Pair<BooleanArray,BooleanArray>>()
            val data=mutableListOf<Data>()
            val beforeReg=p.filter(::regular).map{it.id}.toSet();val beforeOrd=p.filter(::ordinary).map{it.id}.toSet()
            val headReg=head.filter(::regular).map{it.id};val headOrd=head.filter(::ordinary).map{it.id}
            for(profile in relevant){
                val ds=durations[profile.id]
                val n=ds.size
                val frequencies=profile.slots.groupingBy{it}.eachCount()
                val uniqueSlot=BooleanArray(n){frequencies[profile.slots[it]]==1}
                val uniqueLast=BooleanArray(n){membership[profile.fixed to profile.slots[it]]==1}
                selected[ds]=uniqueSlot to uniqueLast
                val prefix=LongArray(n+1);ds.forEachIndexed{i,v->prefix[i+1]=prefix[i]+v}
                val premiumBefore=LongArray(sp.size+1);sp.forEachIndexed{i,v->premiumBefore[i+1]=premiumBefore[i]+v.durationSeconds-rules.shortBreakSeconds}
                val netTotal=b(coords.netOffset)+b(headWork+ds.sum())*scale
                val signed=sp.indices.map{i->(0 until n).map{j->
                    val ordinal=b(coords.scored.getValue(sp[i].id).toLong())
                    val time=headTime+prefix[j]+j.toLong()*rules.shortBreakSeconds+premiumBefore[i]
                    val en=((b(coords.netOffset)+b(headWork+prefix[j])*scale)*ordFactor-netTotal*ordinal)
                    val eg=((b(coords.grossOffset)*B.TWO+b(time)*scale*B.TWO+b(sp[i].durationSeconds.toLong())*scale)*ordFactor-grossTotal*ordinal)
                    D.Signed(en.longValueExact(),eg.longValueExact())
                }}
                val costs=signed.map{a->a.map{L.Cost(b(it.net).abs(),b(it.gross).abs())}}
                val result=L.count(uniqueSlot,uniqueLast,costs)
                val nextReg=(headReg+List(n){i->oldReg.getOrNull(i)?.id?:ns.id("pose",i+1)}).toSet()
                val nextOrd=(headOrd+List(n-sp.size){i->oldOrd.getOrNull(i)?.id?:ns.id("rest",i+1)}).toSet()
                val edits=Edits(nextReg-beforeReg,beforeReg-nextReg,nextOrd-beforeOrd,beforeOrd-nextOrd)
                data+=Data(profile,D.Profile(profile.id,profile.slots,(netTotal*ordFactor).longValueExact(),(grossTotal*ordFactor).longValueExact(),
                    signed,uniqueSlot,uniqueLast),edits,fixedScope(profile.fixed))
                singleton+=result.paths;dominated+=result.dominated;frontier+=result.frontier
            }
            ck(singleton<=x.exactScopes&&dominated+frontier==singleton,"singleton subset")
            fun static(a:Data,d:Data)=a.profile.single<=d.profile.single&&a.profile.utility>=d.profile.utility&&
                a.edits.noMore(d.edits)&&E.noGreaterScope(a.scope,d.scope)
            var globalLower=B.ZERO;var selfFrontier=B.ZERO;var crossPossible=B.ZERO;var transitions=0L;var maxStates=0;var pairs=0L
            val perProfileLower=mutableMapOf<List<Long>,B>()
            for(d in data){
                val competitors=data.filter{a->a.profile.id!=d.profile.id&&static(a,d)}.map{it.slots}
                pairs+=competitors.size
                val result=D.count(d.slots,competitors)
                globalLower+=result.globalLower;selfFrontier+=result.rawSelfFrontier;crossPossible+=result.potentialCross
                transitions+=result.transitions;maxStates=maxOf(maxStates,result.maxStates)
                perProfileLower[durations[d.profile.id]]=result.globalLower
            }
            ck(selfFrontier<=frontier&&globalLower+crossPossible==selfFrontier,"lower bound")
            println("native_cross_raw35 hours=$hours mode=$mode singleton=$singleton local_slice_frontier=$frontier raw_self_frontier=$selfFrontier potential_cross=$crossPossible global_raw_undominated_lower=$globalLower comparable_profile_pairs=$pairs dp_transitions=$transitions max_states=$maxStates")
            println("native_singleton35 hours=$hours mode=$mode scopes=${x.exactScopes} singleton_slice=$singleton strictly_dominated_within_slice=$dominated slice_frontier=$frontier outside_slice=${x.exactScopes-singleton} not_eliminated_upper_bound=${x.exactScopes-dominated}")
            // Original exact native search on small completed captures.
            if(hours==3||hours==6&&mode==U.Mode.REMAINDER){
                val original=T.exactProfiles(frame,q,review)
                ck(original.status=="READY","native shadow incomplete")
                val v=original.choices.filter{it.point.score.single==0||original.choices.none{it.point.score.single==0}}
                fun scope(c:T.Choice)=E.Scope(X.runtime(c).exposure,c.required,c.historyReviewRequired)
                val groups=v.groupBy(::scope)
                val bad=groups.keys.count{g->g.exposure.unverified.isNotEmpty()||g.exposure.increased.any{g.required.risk[it.id]!=it.after}||
                    g.exposure.relations.any{it.relation !in g.required.relations}}
                val unique=groups.values.count{g->g.map{c->c.point.phases.filter(::regular).map{it.durationSeconds}}.distinct().size==1}
                val uniqUtility=groups.values.count{g->
                    W.best(rules,g.map{N.Candidate(X.runtime(it),it.point.phases,it)}).map{c->c.phases.filter(::regular).map{it.durationSeconds}}.distinct().size==1
                }
                ck(x.exactScopes==b(groups.size.toLong())&&x.receiptReview==b(bad.toLong()),"native exact scope/receipt count")
                ck(x.uniqueProfile==b(unique.toLong())&&x.uniqueUtility==b(uniqUtility.toLong()),"native exact profile/utility count")
                ck(x.rawPaths==b(v.size.toLong()),"native raw witnesses")
                // Independent actual native singleton groups and original
                // candidate-level strict dominance predicate on 3h.
                if(hours==3){
                    val objects=v.map{N.Candidate(X.runtime(it),it.point.phases,it)}
                    val candidates=objects.filter{c->
                        val t=c.phases.drop(first).dropLast(foot.size)
                        val ds=t.filter(::regular).map{it.durationSeconds.toLong()}
                        val (u,l)=selected.getValue(ds)
                        val js=t.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}.map{it.index/2}
                        js.all{u[it]}&&l[js.last()]
                    }
                    ck(candidates.all{groups.getValue(scope(it.choice!!)).size==1},"native singleton scope")
                    ck(singleton==b(candidates.size.toLong()),"native singleton count")
                    var removed=0L
                    for(g in candidates.groupBy{it.phases.filter(::regular).map{p->p.durationSeconds}}.values){
                        removed+=g.count{d->g.any{a->a!==d&&NativeDecisionBridge33.dominatesException(rules,a,d,p)}}
                    }
                    ck(dominated==b(removed),"native strict dominance shadow")
                    // Against ALL actual raw native witnesses, not only
                    // scopes selected by an artificial seed. Verify each
                    // duration-profile lower bound independently.
                    var rawActual=0L
                    val nativeData=data.associateBy{durations[it.profile.id]}
                    fun dur(c:N.Candidate)=c.phases.drop(first).dropLast(foot.size).filter(::regular).map{it.durationSeconds.toLong()}
                    for(c in objects){
                        val d=nativeData.getValue(dur(c));val v=c.vector
                        val ord=c.phases.filter(::ordinary).map{it.id}.toSet()
                        ck(d.edits==Edits(v.introducedRegular,v.removedRegular,ord-beforeOrd,beforeOrd-ord),"native static edits")
                        val u=W.utility(rules,c)
                        ck(d.profile.utility==u.num*b(rules.poseSeconds.toLong()).pow(4)/u.den,"native utility")
                        val tailc=c.phases.drop(first).dropLast(foot.size)
                        val js=tailc.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}.map{it.index/2}
                        for((i,j) in js.withIndex()){
                            val bal=v.perOrdinal.getValue(coords.scored.getValue(sp[i].id))
                            val raw=d.slots.cost[i][j]
                            ck(bal.net==X.Ratio.of(b(raw.net).abs(),b(d.slots.netDen))&&
                                bal.gross==X.Ratio.of(b(raw.gross).abs(),b(d.slots.grossDen)),"native normalized cost")
                        }
                    }
                    for((ds,g) in candidates.groupBy(::dur)){
                        val count=g.count{d->objects.none{a->a!==d&&NativeDecisionBridge33.dominatesException(rules,a,d,p)}}
                        ck(b(count.toLong())>=perProfileLower.getValue(ds),"native global lower bound")
                        rawActual+=count
                    }
                    println("native_cross_shadow35 hours=$hours mode=$mode globally_undominated_raw_singleton=$rawActual mathematical_lower=$globalLower")
                }
                shadows++
            }
            ck(timer.recoverySnapshot()==snapshot,"owner unchanged")
            println("native_symbolic35 hours=$hours mode=$mode profiles=${profiles.size} all_raw=${all.rawPaths} all_profile_scopes=${all.profileScopes} all_exact_scopes=${all.exactScopes} relevant_profiles=${relevant.size} relevant_raw=${x.rawPaths} exact_scopes=${x.exactScopes} single_profile=${x.uniqueProfile} multiple_profiles=${x.multiProfile} unique_utility_profile=${x.uniqueUtility} tied_utility_profile=${x.tiedUtility} receipt_review=${x.receiptReview} families=${x.families} dp_transitions=${x.transitions}")
            cases++
        }
    }
    ck(cases==10&&shadows==3,"coverage")
    println("native_cross_raw35 captures=$cases checks=$checks full_native_shadows=$shadows mutations=0 decision_integration=false")
}
