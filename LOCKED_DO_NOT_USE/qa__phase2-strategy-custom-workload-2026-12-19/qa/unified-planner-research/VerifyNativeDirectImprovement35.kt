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
import atelier.research.unified.OrderedPlacementBounds35 as D
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import com.ateliertime.domain.*
import java.math.BigInteger as B

/** Independent catalog from actual frozen native captures. Qualifying
 * alternating suffix, empty approvals, all genuine Specials movable.
 * Counts are mathematical scope identities, NOT legal proposals or
 * decisions. A completed original search is an exact native shadow. */
fun main(){
    var checks=0;var cases=0;var shadows=0;var projected=0;var boundsCount=0;var directQueries=0;var directFound=0;var directEmpty=0
    fun ck(v:Boolean,m:String){checks++;check(v){m}}
    fun b(x:Long)=B.valueOf(x)
    fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    fun ordinary(p:SchedulePhase)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null
    data class Fixed(val risk:Set<C.RiskChange>,val relations:Set<C.RelationChange>)
    data class Edits(val ar:Set<String>,val rr:Set<String>,val ao:Set<String>,val ro:Set<String>){
        fun noMore(other:Edits)=other.ar.containsAll(ar)&&other.rr.containsAll(rr)&&other.ao.containsAll(ao)&&other.ro.containsAll(ro)
    }
    data class Data(val profile:S.Profile<Fixed>,val ds:List<Long>,val edits:Edits,val costs:List<List<D.Cost>>,
        val nd:B,val gd:B,val bounds:D.Result)
    data class Axis(val value:X.Ratio,val data:Data,val slots:List<Int>)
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
            // Complete normalized placement extrema over every raw
            // profile. No choice or rank between different consent scopes.
            val beforeReg=p.filter(::regular).map{it.id}.toSet();val beforeOrd=p.filter(::ordinary).map{it.id}.toSet()
            val headReg=head.filter(::regular).map{it.id};val headOrd=head.filter(::ordinary).map{it.id}
            val data=relevant.map{profile->
                val ds=durations[profile.id];val n=ds.size
                val prefix=LongArray(n+1);ds.forEachIndexed{i,v->prefix[i+1]=prefix[i]+v}
                val premiumBefore=LongArray(sp.size+1);sp.forEachIndexed{i,v->premiumBefore[i+1]=premiumBefore[i]+v.durationSeconds-rules.shortBreakSeconds}
                val netTotal=b(coords.netOffset)+b(headWork+ds.sum())*scale
                val costs=sp.indices.map{i->(0 until n).map{j->
                    val ordinal=b(coords.scored.getValue(sp[i].id).toLong())
                    val time=headTime+prefix[j]+j.toLong()*rules.shortBreakSeconds+premiumBefore[i]
                    val en=((b(coords.netOffset)+b(headWork+prefix[j])*scale)*ordFactor-netTotal*ordinal).abs()
                    val eg=((b(coords.grossOffset)*B.TWO+b(time)*scale*B.TWO+b(sp[i].durationSeconds.toLong())*scale)*ordFactor-grossTotal*ordinal).abs()
                    D.Cost(en,eg)
                }}
                val nextReg=(headReg+List(n){i->oldReg.getOrNull(i)?.id?:ns.id("pose",i+1)}).toSet()
                val nextOrd=(headOrd+List(n-sp.size){i->oldOrd.getOrNull(i)?.id?:ns.id("rest",i+1)}).toSet()
                val edits=Edits(nextReg-beforeReg,beforeReg-nextReg,nextOrd-beforeOrd,beforeOrd-nextOrd)
                Data(profile,ds,edits,costs,netTotal*ordFactor,grossTotal*ordFactor,D.bounds(costs))
            }
            ck(data.fold(B.ZERO){a,d->a+d.bounds.allPaths}==x.rawPaths,"complete raw path counts")
            fun axisBounds(ds:List<Data>):List<Axis>{
                require(ds.isNotEmpty())
                val groups=2+2*sp.size
                return (0 until groups).map{axis->
                    ds.map{d->
                        val opt=when(axis){0->d.bounds.net;1->d.bounds.gross;else->if(axis%2==0)d.bounds.ordinalNet[(axis-2)/2] else d.bounds.ordinalGross[(axis-2)/2]}
                        val value=if(axis%2==0)X.Ratio.of(opt.cost.net,d.nd)else X.Ratio.of(opt.cost.gross,d.gd)
                        Axis(value,d,opt.witness)
                    }.minBy{it.value}
                }
            }
            fun axes(v:X.Vector)=listOf(v.balance.net,v.balance.gross)+sp.flatMap{s->
                val a=v.perOrdinal.getValue(coords.scored.getValue(s.id));listOf(a.net,a.gross)
            }
            fun cphases(d:Data,chosen:List<Int>):List<C.Phase>{
                val map=chosen.withIndex().associate{it.value to special[it.index]}
                var ordinary=0
                return ch+buildList{
                    for(i in d.ds.indices){
                        add(map[i]?:C.Phase(oldOrd.getOrNull(ordinary)?.id?:ns.id("rest",ordinary+1),C.Kind.SHORT_BREAK,rules.shortBreakSeconds.toLong()).also{ordinary++})
                        add(C.Phase(oldReg.getOrNull(i)?.id?:ns.id("pose",i+1),C.Kind.POSE,d.ds[i],C.Source.REGULAR))
                    }
                }+cf
            }
            // Targeted original native optimizer/projector, one exact
            // topology. This is actual native verification of a witness,
            // NOT a full unrestricted native search of all raw paths.
            val projectedCache=mutableMapOf<Pair<Int,List<Int>>,N.Candidate>()
            fun project(d:Data,slots:List<Int>):N.Candidate=projectedCache.getOrPut(d.profile.id to slots){
                val raw=cphases(d,slots)
                val report=C.compare(old,raw,rules.poseSeconds.toLong(),emptyMap(),emptySet())
                val exact=ExactExposure33(report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),
                    report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),report.structure.toSet(),false)
                val oldById=p.associateBy{it.id};var cursor=0
                val timeline=raw.map{v->
                    val end=cursor+v.seconds.toInt()
                    val ph=oldById[v.id]?:SchedulePhase(v.id,PhaseKind.valueOf(v.kind.name),0,0,poseSource=if(v.kind==C.Kind.POSE)PoseSource.REGULAR else null)
                    ph.copy(startSeconds=cursor,endSeconds=end).also{cursor=end}
                }
                val solved=NativeSpecialOptimization.solve(boundary,mode,U.Risk.ANY,U.Structure.ANY,U.Policy.MODE,
                    budget=q.budget,exactScope=exact,topologyWinners=true,profileWinners=true,materialTopology=timeline)
                ck(solved.status=="COMPLETE","targeted native projection "+solved.status)
                val point=solved.points.singleOrNull{A.consentPhases(rules,it.phases)==raw}?:error("exact projected profile absent")
                ck(point.report==report&&point.topologyEvidence?.complete==true&&point.replayExcess==11L,"projected exact risk/identity/replay")
                val choice=T.Choice(q,frame,boundary,point,T.requirements(point,review))
                val v=X.runtime(choice)
                ck(choice.required.replay&&!choice.historyReviewRequired&&v.score.single==d.profile.single,"projected scope")
                val c=N.Candidate(v,point.phases,choice)
                val u=W.utility(rules,c)
                ck(u.num*b(rules.poseSeconds.toLong()).pow(4)/u.den==d.profile.utility,"projected utility")
                val ord=point.phases.filter(::ordinary).map{it.id}.toSet()
                ck(d.edits==Edits(v.introducedRegular,v.removedRegular,ord-beforeOrd,beforeOrd-ord),"projected edits")
                for((i,j) in slots.withIndex()){
                    val a=v.perOrdinal.getValue(coords.scored.getValue(sp[i].id));val y=d.costs[i][j]
                    ck(a.net==X.Ratio.of(y.net,d.nd)&&a.gross==X.Ratio.of(y.gross,d.gd),"projected normalized cost")
                }
                projected++
                c
            }
            val clean=replay.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
            ck(clean.any{it.vector.score.single==0},"true selected mode")
            val pref=N.nominateConsentScope(W.best(rules,clean),p,true)
            val nominees=pref.chosen?.let{listOf(it)}?:if(pref.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")pref.candidates else error("nomination")
            val out=mutableListOf<N.Candidate>()
            for(n in nominees){
                val ref=replay.reference(n.choice!!)
                ck(ref.tiesCertified&&ref.decision.result in listOf(SD.Result.KEEP_NOMINAL,SD.Result.PRESENT_ALTERNATIVES),"existing clean reference")
                out+=n
                if(ref.decision.result==SD.Result.PRESENT_ALTERNATIVES)for(t in ref.timelines)out+=clean.filter{it.phases==t&&it.vector.exposure==n.vector.exposure}
            }
            val emitted=out.distinctBy{it.phases}
            fun line(name:String,vararg fields:Pair<String,Any?>)=println(name+" "+fields.joinToString(" "){it.first+"="+it.second})
            val anyBounds=axisBounds(data)
            // Also compare exact normalized global net/joint optimum
            // (old placement objective) with all raw profiles.
            val bestPlacement=data.minWithOrNull(compareBy<Data>({X.Ratio.of(it.bounds.joint.cost.net,it.nd)},
                {X.Ratio.of(it.bounds.joint.cost.net,it.nd)+X.Ratio.of(it.bounds.joint.cost.gross,it.gd)}))!!
            val rawPlacement=project(bestPlacement,bestPlacement.bounds.joint.witness)
            ck(rawPlacement.vector.balance.net==anyBounds[0].value,"global net optimum")
            line("raw_placement35","hours" to hours,"mode" to mode,"raw_count" to x.rawPaths,"profiles" to data.size,
                "net_best" to rawPlacement.vector.balance.net,"gross_at_net_best" to rawPlacement.vector.balance.gross,
                "gross_best" to anyBounds[1].value,"planned_risk" to rawPlacement.choice!!.required.risk.size,"planned_relations" to rawPlacement.choice!!.required.relations.size,
                "utility" to W.utility(rules,rawPlacement))
            val originals=if(hours==3){
                val o=T.exactProfiles(frame,q,review);ck(o.status=="READY","native original shadow")
                o.choices.filter{it.point.score.single==0||o.choices.none{it.point.score.single==0}}.map{N.Candidate(X.runtime(it),it.point.phases,it)}
            }else null
            if(originals!=null){
                val direct=(0 until 2+2*sp.size).map{i->originals.minOf{axes(it.vector)[i]}}
                ck(direct==anyBounds.map{it.value},"native unconditional exact placement minima")
                val directBest=originals.minWithOrNull(Comparator{a,d->atelier.research.nativebridge.NativePlacementReference33.comparePlacement(a.vector,d.vector)})!!
                ck(atelier.research.nativebridge.NativePlacementReference33.comparePlacement(directBest.vector,rawPlacement.vector)==0,"native joint optimum")
            }
            val names=listOf("net_total","gross_total")+sp.flatMapIndexed{i,_->listOf("net_"+(i+1),"gross_"+(i+1))}
            for((i,c) in emitted.withIndex()){
                val v=c.vector;val cc=c.choice!!
                ck(cc.required.replay&&cc.required.relations.isEmpty()&&cc.required.risk.isEmpty()&&cc.point.replayExcess==11L,"unchanged receipt")
                val ord=c.phases.filter(::ordinary).map{it.id}.toSet()
                val edits=Edits(v.introducedRegular,v.removedRegular,ord-beforeOrd,beforeOrd-ord)
                val u=W.utility(rules,c);val den=b(rules.poseSeconds.toLong()).pow(4);val utility=u.num*den/u.den
                val admissible=data.filter{it.profile.utility>=utility&&it.edits.noMore(edits)}
                ck(admissible.isNotEmpty(),"baseline represented")
                val cb=axisBounds(admissible)
                val base=axes(v)
                ck(cb.indices.all{cb[it].value<=base[it]},"baseline included in bounds")
                val bn=(b(coords.netOffset)+b(v.stratum.work)*scale)*ordFactor;val bg=grossTotal*ordFactor
                val baseCosts=sp.map{sp0->
                    val balance=v.perOrdinal.getValue(coords.scored.getValue(sp0.id))
                    val n=balance.net.num*bn;val g=balance.gross.num*bg
                    ck(n%balance.net.den==B.ZERO&&g%balance.gross.den==B.ZERO,"baseline exact denominator")
                    D.Cost(n/balance.net.den,g/balance.gross.den)
                }
                var weak=B.ZERO;var strict=B.ZERO;var witness:Pair<Data,List<Int>>?=null
                for(d in admissible){
                    val r=D.noWorse(d.costs,baseCosts,d.nd,d.gd,bn,bg,d.profile.utility>utility||d.edits!=edits)
                    weak+=r.weak;strict+=r.strict
                    if(r.witness!=null&&witness==null)witness=d to r.witness
                }
                val gains=base.indices.map{k->base[k]-cb[k].value}
                val highest=gains.indices.maxBy{gains[it]}
                val material=gains.indices.filter{gains[it]>SD.threshold}
                val materialWitness=if(material.isEmpty())null else project(cb[highest].data,cb[highest].slots)
                if(materialWitness!=null){
                    ck(axes(materialWitness.vector)[highest]==cb[highest].value,"native material axis improvement witness")
                    ck(W.utility(rules,materialWitness)>=u,"material witness utility")
                }
                val strictWitness=witness?.let{project(it.first,it.second)}
                if(strictWitness!=null){
                    val a=axes(strictWitness.vector)
                    ck(a.indices.all{a[it]<=base[it]}&&W.utility(rules,strictWitness)>=u,"native strict improvement witness")
                }
                if(originals!=null){
                    val actual=originals.filter{a->
                        val o=a.phases.filter(::ordinary).map{it.id}.toSet()
                        W.utility(rules,a)>=u&&Edits(a.vector.introducedRegular,a.vector.removedRegular,o-beforeOrd,beforeOrd-o).noMore(edits)
                    }
                    val exactBounds=base.indices.map{k->actual.minOf{axes(it.vector)[k]}}
                    ck(exactBounds==cb.map{it.value},"native conditional minima")
                    val aw=actual.filter{a->axes(a.vector).indices.all{k->axes(a.vector)[k]<=base[k]}}
                    val ast=aw.filter{a->
                        val o=a.phases.filter(::ordinary).map{it.id}.toSet()
                        W.utility(rules,a)>u||Edits(a.vector.introducedRegular,a.vector.removedRegular,o-beforeOrd,beforeOrd-o)!=edits||
                            axes(a.vector)!=base
                    }
                    ck(weak==b(aw.size.toLong())&&strict==b(ast.size.toLong()),"native exact strict improvement count")
                    shadows++
                }
                // Exact direct improvement query: restrict to no added
                // planned C01 (guard empty approvals, fixed per profile)
                // and unchanged-or-improved utility, edit containment,
                // each per-ordinal placement axis. Use max utility as the
                // QUESTION and old normalized placement objective within
                // its maximum family, not a newly authorized routing rule.
                data class Better(val candidateData:Data,val optimum:D.Optimum){
                    val net get()=X.Ratio.of(optimum.cost.net,candidateData.nd)
                    val joint get()=net+X.Ratio.of(optimum.cost.gross,candidateData.gd)
                }
                val improved=admissible.filter{it.profile.fixed.risk.isEmpty()}.mapNotNull{d->
                    D.bestStrict(d.costs,baseCosts,d.nd,d.gd,bn,bg,d.profile.utility>utility||d.edits!=edits)?.let{Better(d,it)}
                }
                directQueries++
                if(improved.isEmpty()){
                    directEmpty++
                    if(originals!=null){
                        val native=originals.filter{a->
                            val o=a.phases.filter(::ordinary).map{it.id}.toSet()
                            val e=Edits(a.vector.introducedRegular,a.vector.removedRegular,o-beforeOrd,beforeOrd-o)
                            val av=axes(a.vector);val au=W.utility(rules,a)
                            a.vector.exposure.increased.isEmpty()&&a.vector.exposure.unverified.isEmpty()&&au>=u&&e.noMore(edits)&&
                                av.indices.all{av[it]<=base[it]}&&(au>u||e!=edits||av!=base)
                        }
                        ck(native.isEmpty(),"native exact empty improved query")
                    }
                    line("direct_improvement35","hours" to hours,"mode" to mode,"option" to i,
                        "preferred" to (c in nominees),"status" to "NO_STRICT_IMPROVEMENT_WITH_NO_ADDED_C01")
                }else{
                    directFound++
                    val maxUtility=improved.maxOf{it.candidateData.profile.utility}
                    val utilityTop=improved.filter{it.candidateData.profile.utility==maxUtility}
                    val best=utilityTop.minWithOrNull(compareBy<Better>({it.net},{it.joint}))!!
                    val ties=utilityTop.filter{it.net==best.net&&it.joint==best.joint}
                    val tieCount=ties.fold(B.ZERO){a,d->a+d.optimum.paths}
                    val winner=project(best.candidateData,best.optimum.witness);val v1=winner.vector;val w=winner.choice!!
                    val wu=W.utility(rules,winner)
                    ck(wu==X.Ratio.of(maxUtility,den)&&wu>=u&&v1.balance.net==best.net&&v1.balance.joint==best.joint,"native exact optimum")
                    ck(w.required.risk.isEmpty()&&w.required.replay&&w.point.replayExcess==11L,"receipt retained; no added C01")
                    val av=axes(v1)
                    ck(av.indices.all{av[it]<=base[it]},"direct optimum no worse placement")
                    if(originals!=null){
                        val native=originals.filter{a->
                            val o=a.phases.filter(::ordinary).map{it.id}.toSet()
                            val e=Edits(a.vector.introducedRegular,a.vector.removedRegular,o-beforeOrd,beforeOrd-o)
                            val ax=axes(a.vector);val au=W.utility(rules,a)
                            a.vector.exposure.increased.isEmpty()&&a.vector.exposure.unverified.isEmpty()&&au>=u&&e.noMore(edits)&&
                                ax.indices.all{ax[it]<=base[it]}&&(au>u||e!=edits||ax!=base)
                        }
                        val maximum=native.maxOf{W.utility(rules,it)}
                        val top=native.filter{W.utility(rules,it)==maximum}
                        val min=top.minWithOrNull(Comparator{a,d->atelier.research.nativebridge.NativePlacementReference33.comparePlacement(a.vector,d.vector)})!!
                        val tied=top.filter{atelier.research.nativebridge.NativePlacementReference33.comparePlacement(it.vector,min.vector)==0}
                        ck(maximum==wu&&atelier.research.nativebridge.NativePlacementReference33.comparePlacement(min.vector,v1)==0&&tieCount==b(tied.size.toLong()),"native exact direct optimum/count")
                        ck(tied.any{it.phases==winner.phases&&it.choice!!.required==w.required},"native direct representative and receipt")
                    }
                    line("direct_improvement35","hours" to hours,"mode" to mode,"option" to i,"preferred" to (c in nominees),
                        "status" to "STRICT_IMPROVEMENT_FOUND","utility_before" to u,"utility_after" to wu,
                        "utility_raw_upper" to X.Ratio.of(relevant.maxOf{it.utility},den),
                        "eligible_improving_profiles" to improved.size,"utility_top_profiles" to utilityTop.size,
                        "exact_best_ties" to tieCount,"net_before" to v.balance.net,"net_after" to v1.balance.net,
                        "gross_before" to v.balance.gross,"gross_after" to v1.balance.gross,
                        "added_planned_relations" to w.required.relations.size,"added_planned_risk" to w.required.risk.size,
                        "replay_excess" to w.point.replayExcess,"regular" to winner.phases.dropWhile{it.id!=q.targetId}.filter(::regular).joinToString(","){it.durationSeconds.toString()},
                        "special_slots" to winner.phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.joinToString(","){it.breakOrdinal.toString()})
                }
                line("optimality35","hours" to hours,"mode" to mode,"option" to i,"preferred" to (c in nominees),
                    "baseline_utility" to u,"raw_utility_upper" to X.Ratio.of(relevant.maxOf{it.utility},den),
                    "eligible_profiles" to admissible.size,"eligible_paths" to admissible.fold(B.ZERO){a,d->a+d.bounds.allPaths},
                    "same_or_better_nonconsent_paths" to weak,"strictly_better_nonconsent_paths" to strict,
                    "max_possible_axis_gain" to gains[highest],"axis" to names[highest],"material_axis_count" to material.size,
                    "material_witness_relations" to materialWitness?.choice?.required?.relations?.size,
                    "material_witness_risk" to materialWitness?.choice?.required?.risk?.size,
                    "strict_witness_relations" to strictWitness?.choice?.required?.relations?.size,
                    "strict_witness_risk" to strictWitness?.choice?.required?.risk?.size,
                    "all_axis_gains" to gains.withIndex().joinToString(","){names[it.index]+":"+it.value})
                boundsCount++
            }
            ck(timer.recoverySnapshot()==snapshot,"owner unchanged")
            cases++
        }
    }
    ck(cases==10&&shadows==3&&boundsCount==15&&directQueries==15&&directFound+directEmpty==15,"coverage")
    println("direct_improvement35 captures=$cases checks=$checks direct_queries=$directQueries improved=$directFound no_improvement=$directEmpty full_native_baseline_shadows=$shadows projected_witnesses=$projected mutations=0 decision_integration=false")
}
