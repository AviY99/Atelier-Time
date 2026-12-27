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
import atelier.research.unified.ExactScopedNomination35 as Q
import atelier.research.unified.ReceiptIndex35 as I
import atelier.research.unified.ReceiptGraphIndex35 as G
import atelier.research.unified.OrderedPlacementBounds35 as D
import atelier.research.unified.OrderedPlacementFamily35 as F
import atelier.research.unified.ReceiptCoverage35 as R
import atelier.research.unified.ExactExposure33
import atelier.research.consent.ScopedConsent as C
import com.ateliertime.domain.*
import java.math.BigInteger as B

/** Guarded exact replay query. No automatic approval or replacement of the
 * full exception frontier. The common replay obligation is preserved in
 * every choice. Additional improvements are witnesses under the same
 * explicitly defined diagnostic query, not a new cross-scope ranking. */
internal object ReplayDecision35 {
    data class Improvement(val baseline:N.Candidate,val family:ImprovementFamily?){
        val exactTies:B get()=family?.count?:B.ZERO
        val witness:N.Candidate? get()=if(exactTies==B.ONE)family!!.at(B.ZERO) else null
    }
    /** Compact tie set. Index is a stable mathematical address, NOT a
     * recommendation or automatic tie-break. Native projection on demand. */
    class ImprovementFamily(val count:B,private val materialize:(B)->N.Candidate){
        fun at(rank:B):N.Candidate{require(rank.signum()>=0&&rank<count);return materialize(rank)}
    }
    data class Proof(val baseline:List<N.Candidate>,val improvements:List<Improvement>,val scopes:ScopeQuery?=null)
    /** On-demand complete nomination of ONE exact receipt in the guarded
     * native family. Each returned candidate is projected by the original
     * native solver. No automatic use in the existing decision route. */
    data class ScopeSelection(val mode:Int?,val nominations:ImprovementFamily?,val references:ImprovementFamily?,
        val structuralTradeoff:Boolean,val referenceKeep:B,val referencePresent:B,val placementApplicable:Boolean=true)
    data class IndexedScope(val representative:T.Choice,val selection:ScopeSelection)
    class ScopeQuery internal constructor(private val query:(T.Choice,Boolean)->ScopeSelection,
        private val count:()->B,private val representative:(B)->T.Choice){
        val scopes:B get()=count()
        fun select(anchor:T.Choice,preserve:Boolean=false)=query(anchor,preserve)
        /** Address a distinct exact receipt without a pre-existing native
         * candidate or enumeration. The representative is not a nomination. */
        fun at(rank:B,preserve:Boolean=false):IndexedScope{
            val anchor=representative(rank)
            return IndexedScope(anchor,query(anchor,preserve))
        }
    }
    private data class Structure(val nominal:Int,val single:Int,val edits:Edits)
    fun proveScopes(frame:T.Frame,q:T.Request,review:T.Review):ScopeQuery?=
        prove(frame,q,review,scopeOnly=true)?.scopes?:NativeFixedReceiptQuery35.prove(frame,q,review)
    private fun b(x:Long)=B.valueOf(x)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun ordinary(p:SchedulePhase)=p.kind==PhaseKind.SHORT_BREAK&&p.openingGroupId==null
    private data class Fixed(val risk:Set<C.RiskChange>,val relations:Set<C.RelationChange>,val reentry:Long?=null)
    private sealed interface Atom
    private data class RiskAtom(val value:C.RiskChange):Atom
    private data class RelationAtom(val value:C.RelationChange):Atom
    private data class ReentryAtom(val value:Long):Atom
    private fun atoms(f:Fixed):Set<Atom> = buildSet{f.risk.forEach{add(RiskAtom(it))};f.relations.forEach{add(RelationAtom(it))};f.reentry?.let{add(ReentryAtom(it))}}
    private fun receipt(a:Set<Atom>)=Fixed(a.filterIsInstance<RiskAtom>().map{it.value}.toSet(),a.filterIsInstance<RelationAtom>().map{it.value}.toSet(),a.filterIsInstance<ReentryAtom>().singleOrNull()?.value)
    private data class Edits(val ar:Set<String>,val rr:Set<String>,val ao:Set<String>,val ro:Set<String>){
        fun noMore(other:Edits)=other.ar.containsAll(ar)&&other.rr.containsAll(rr)&&other.ao.containsAll(ao)&&other.ro.containsAll(ro)
    }
    private data class Data(val profile:S.Profile<Fixed>,val ds:List<Long>,val edits:Edits,val costs:List<List<D.Cost>>,
        val nd:B,val gd:B,val fixedCosts:List<D.Cost> = emptyList())

    fun prove(frame:T.Frame,q:T.Request,review:T.Review,scopeOnly:Boolean=false):Proof?{
        if(review!==T.constantScopeReview35||q.action !in (if(scopeOnly)listOf(A.Action.RESTART,A.Action.NEXT,A.Action.RESUME,A.Action.REPEAT_LAST)else listOf(A.Action.RESTART))||q.policy!=U.Policy.MODE||
            q.stabilize||q.risk!=U.Risk.ANY||q.structure!=U.Structure.ANY||
            q.mode !in listOf(U.Mode.EVEN,U.Mode.REMAINDER,U.Mode.CUSTOM)||q.targetId !in frame.eligible)return null
        val cap=frame.capture;val rules=cap.rules;val mode=q.mode;val p=cap.phases
        val fixedPlacement=scopeOnly&&(!rules.placement.automatic||q.action==A.Action.RESUME)
        val graphScope=scopeOnly&&!fixedPlacement&&(rules.shortBreakSeconds<300||frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty())
        if(!fixedPlacement&&!graphScope&&(frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty()))return null
        val boundary=A.prepare(cap,q.action,q.targetId).boundary?:return null
        val current=p.indexOfFirst{cap.clock.cursorMs in it.startSeconds*1000L until it.endSeconds*1000L}
        val target=p.indexOfFirst{it.id==q.targetId}
        val last=p.indexOfLast(::regular)
        val freshReentry=q.action==A.Action.REPEAT_LAST&&current>=0&&regular(p[current])
        val lock=if(freshReentry)current-1 else current
        if(current<0||target<0||last<=current||
            (q.action==A.Action.RESTART&&(target!=current||(!scopeOnly&&(!regular(p[current])||boundary.replayExcess<=0))))||
            (q.action==A.Action.NEXT&&(target!=current+1||boundary.replayExcess!=0L))||(!scopeOnly&&NativeHistoryEvidence.assess(cap.history).unresolvedGap)||
            (!fixedPlacement&&!graphScope&&(!rules.placement.automatic||rules.shortBreakSeconds<300))||(rules.specialBreakCount>0&&rules.specialBreakSeconds<=rules.shortBreakSeconds)||
            cap.identityLedger?.collapses?.isNotEmpty()==true)return null
        fun ck(v:Boolean,m:String){check(v){"replay direct proof: "+m}}
            fun rest(v:SchedulePhase)=v.openingGroupId==null&&(v.kind==PhaseKind.SPECIAL_BREAK||ordinary(v)&&v.durationSeconds==rules.shortBreakSeconds)
            var first=last
            while(first-2>lock&&regular(p[first-2])&&rest(p[first-1]))first-=2
            val leading=rules.placement.automatic&&q.action!=A.Action.RESUME&&first>=2&&first-1>maxOf(current,target)&&p[first-2].kind==PhaseKind.POSE&&rest(p[first-1])
            if(leading)first--
            val head=p.take(first);val foot=p.drop(last+1);val tail=p.subList(first,last+1)
            val unresolved=NativeHistoryEvidence.assess(cap.history).unresolvedGap
            val historyReviewExpected=unresolved&&((q.action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST)&&p[target].kind==PhaseKind.POSE)||
                (freshReentry&&head.drop(target).none{it.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&it.durationSeconds>=300}))
            val sp=tail.filter{it.kind==PhaseKind.SPECIAL_BREAK}
            val fixedDomain=scopeOnly&&(fixedPlacement||sp.isEmpty())
            val graphDomain=graphScope&&!fixedDomain
            val old=A.consentPhases(rules,p);val oldRel=C.relations(old,rules.poseSeconds.toLong())
            val ch=A.consentPhases(rules,head);val cf=A.consentPhases(rules,foot)
            val special=A.consentPhases(rules,sp)
            if(!((if(freshReentry)first==current&&target<first&&!leading else first>maxOf(current,target)||scopeOnly&&q.action==A.Action.NEXT&&first==target&&regular(p[target])&&!leading)&&(scopeOnly||leading)&&(scopeOnly||sp.isNotEmpty())&&foot.all{it.kind==PhaseKind.SUMMARY}&&
                (fixedDomain||graphDomain||rules.shortBreakSeconds>=300)&&(sp.isEmpty()||rules.specialBreakSeconds>rules.shortBreakSeconds)&&sp.all{it.durationSeconds==rules.specialBreakSeconds}&&
                special.all{it.genuine}&&cap.identityLedger?.collapses?.isNotEmpty()!=true&&
                NativeTopology31.audit(rules,p,p.last().endSeconds).matches))return null
            if(!tail.withIndex().all{(i,v)->if(i%2==(if(leading)1 else 0))regular(v) else rest(v)})return null
            val oldReg=tail.filter(::regular);val oldOrd=tail.filter(::ordinary)
            val ns=NativeIdentityPlan31.namespace(p,cap.identityLedger,"unified-special")?:return null
            val remaining=boundary.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
            // Active-final and zero-terminal have their own independently
            // certified arithmetic; this query describes positive suffix counts.
            if(remaining<=0)return null
            val premium=sp.sumOf{it.durationSeconds.toLong()-rules.shortBreakSeconds}
            val lead=if(leading)1 else 0
            val max=(remaining+rules.shortBreakSeconds*(1L-lead)-premium)/(60L+rules.shortBreakSeconds)
            // Fixed sites are known arithmetically, including non-qualifying ordinary rests.
            // Their zero-based addresses are independent of the adjustable count.
            val fixedSlots=if(fixedDomain)tail.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}.map{it.index/2}else null
            val min=maxOf(1L,sp.size+1L-lead,if(fixedSlots.isNullOrEmpty())1L else fixedSlots.last()+2L-lead)
            val context=U.Context(boundary.totalSeconds,rules.poseSeconds.toLong(),mode,q.num,q.den)
            val headShort=ch.filter{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR&&it.seconds<rules.poseSeconds}.map{S.Token(it.id,it.seconds)}
            val fw=head.drop(target).filter(::regular).map{it.durationSeconds}
            val partialResume=q.action==A.Action.RESUME&&regular(p[target])&&boundary.targetCursorMs>p[target].startSeconds*1000L
            val fixedSp=ch.filter{it.genuine}.map{it.id}.toSet()
            val headIds=ch.map{it.id}.toSet()
            val oldRisk=C.exposure(old)
            var headCarry=0L
            for(v in ch)when(v.kind){C.Kind.POSE->headCarry+=v.seconds;C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK->if(v.seconds>=300)headCarry=0;else->Unit}
            val profiles=mutableListOf<S.Profile<Fixed>>()
            val durations=mutableListOf<List<Long>>()
            // Scope discovery does not require an existing clean witness.
            // Use the same exact frozen-clock coordinates as X.runtime and
            // validate against the original projector for each materialized path.
            val replay=if(scopeOnly)null else (T.compactReplayProof35(frame,q,review)?:return null)
            if(replay!=null&&(replay.choices.isEmpty()||replay.choices.none{it.point.score.single==0}))return null
            val coords=if(replay!=null)X.runtime(replay.choices.first()).coordinates else {
                val genuine=p.filter{it.kind==PhaseKind.SPECIAL_BREAK&&rules.specialBreakSeconds>rules.shortBreakSeconds}
                val scored=genuine.mapIndexedNotNull{i,v->if(p.indexOf(v)>maxOf(current,target))v.id to i+1 else null}.toMap()
                val virtual=p.filter{it.kind==PhaseKind.POSE}.sumOf{(minOf(it.endSeconds*1000L,boundary.targetCursorMs)-it.startSeconds*1000L).coerceAtLeast(0L)}
                val observed=NativeHistoryEvidence.assess(cap.history).observedWork*1000L
                val gross=cap.clock.physicalDeadlineMs-cap.clock.originalStartMs-rules.summarySeconds*1000L
                if(gross<=0)return null
                X.Coordinates(1000,observed-virtual,cap.clock.nowMs-cap.clock.originalStartMs-boundary.targetCursorMs,gross,genuine.size,scored,true)
            }
            val headScored=head.filter{it.id in coords.scored}.sortedBy{coords.scored.getValue(it.id)}
            if(coords.scored.keys!=(headScored+sp).map{it.id}.toSet()||!scopeOnly&&headScored.isNotEmpty())return null
            val placementApplicable=rules.placement.automatic&&coords.scored.isNotEmpty()
            val scale=b(coords.scale);val ordFactor=b(coords.ordinalCount+1L);val grossTotal=b(coords.grossLength)*B.TWO
            val headWork=ch.filter{it.kind==C.Kind.POSE}.sumOf{it.seconds}
            val headTime=ch.sumOf{it.seconds}
            // In a known-slot family the whole consent receipt is profile-local.
            // Approved retained evidence is not an exception scope; leave it in
            // the original report, but omit it from the exact exposure key.
            fun fixed(report:C.Report,reentry:Long?=null,full:Boolean=false)=if(fixedDomain||graphDomain&&full)Fixed(
                report.risk.filter{it.state!="RETAINED_APPROVED"}.toSet(),
                report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),reentry)
            else if(graphDomain)Fixed(report.risk.filter{it.id in headIds&&it.state!="RETAINED_APPROVED"}.toSet(),
                report.structure.filter{it.state!="UNCHANGED_APPROVED"&&(it.relation.key.type=='B'||it.relation.key.laterId in fixedSp)}.toSet(),reentry)
            else Fixed(report.risk.toSet(),report.structure.filter{it.relation.key.type=='B'||it.relation.key.laterId in fixedSp}.toSet(),reentry)
            for(nl in min..max){
                val n=nl.toInt();val slotCount=n-1+lead;val work=remaining-slotCount.toLong()*rules.shortBreakSeconds-premium
                for(prof in U.exactProfiles(context,n,work,exactMin=scopeOnly)){
                    if(prof.targets.any{it<b(60)||it>b(work)})continue
                    val ds=prof.targets.map{it.longValueExact()};ck(ds.sum()==work,"budget")
                    val tokens=ds.mapIndexed{i,d->S.Token(oldReg.getOrNull(i)?.id?:ns.id("pose",i+1),d)}
                    // All slot memberships are prefixes of the same immutable token
                    // vector. Share views instead of copying O(n^2) token lists.
                    val shortCounts=IntArray(n+1)
                    for(i in tokens.indices)shortCounts[i+1]=shortCounts[i]+if(tokens[i].seconds<rules.poseSeconds)1 else 0
                    val allShort=headShort+tokens.filter{it.seconds<rules.poseSeconds}
                    val slots=(0 until slotCount).map{j->if(fixedDomain)emptyList()else allShort.subList(0,headShort.size+shortCounts[j+1-lead])}
                    fun timeline(chosen:List<Int>):List<C.Phase>{
                        val map=chosen.withIndex().associate{it.value to special[it.index]}
                        var ordinary=0
                        return ch+buildList{
                            for(i in 0 until n){
                                if(leading||i>0)add(map[i-1+lead]?:C.Phase(oldOrd.getOrNull(ordinary)?.id?:ns.id("rest",ordinary+1),C.Kind.SHORT_BREAK,rules.shortBreakSeconds.toLong()).also{ordinary++})
                                add(C.Phase(tokens[i].id,C.Kind.POSE,ds[i],C.Source.REGULAR))
                            }
                        }+cf
                    }
                    val firstSlots=fixedSlots?:(0 until sp.size).toList()
                    val lastSlots=fixedSlots?:(slotCount-sp.size until slotCount).toList()
                    val a=C.compare(old,timeline(firstSlots),rules.poseSeconds.toLong(),frame.scope.risk,frame.scope.relations)
                    val d=if(fixedDomain)a else C.compare(old,timeline(lastSlots),rules.poseSeconds.toLong(),frame.scope.risk,frame.scope.relations)
                    // Repeat reentry is the first adjustable regular. Its actual
                    // input is immutable observed work plus the fixed replay prefix;
                    // no future Special location can change its excess.
                    val reentry=if(!freshReentry)null else {
                        var work=NativeHistoryEvidence.assess(cap.history).sinceDocumentedRest
                        for(v in head.drop(target))when(v.kind){
                            PhaseKind.POSE->work+=v.durationSeconds
                            PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK->if(v.durationSeconds>=300)work=0
                            else->Unit
                        }
                        maxOf(0L,work+ds.first()-1500L)
                    }
                    val f=fixed(a,reentry);ck(f==fixed(d,reentry),"fixed risk/B invariant")
                    if(!fixedDomain&&!graphDomain)for((report,chosen) in listOf(a to firstSlots,d to lastSlots)){
                        val expected=chosen.flatMapIndexed{i,j->slots[j].map{tok->
                            C.Relation(C.Key('A',tok.id,special[i].id),tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
                        }}.toSet()
                        ck(report.structure.filter{it.relation.key.type=='A'&&it.relation.key.laterId !in fixedSp}.map{it.relation}.toSet()==expected,"exact A tokens")
                    }
                    val u=W.utility(rules.poseSeconds,fw+ds.map{it.toInt()})
                    val util=u.num*b(rules.poseSeconds.toLong()).pow(4)/u.den
                    profiles+=S.Profile(profiles.size,f,slots,prof.single,util)
                    durations+=ds
                    }
            }
            fun badFixed(f:Fixed)=f.risk.any{it.state=="RETAINED_UNVERIFIED"}||f.relations.any{it.state=="UNCHANGED_UNVERIFIED"}
            fun badA(prefix:List<S.Token>,i:Int)=prefix.any{tok->
                val key=C.Key('A',tok.id,special[i].id)
                oldRel[key]==C.Relation(key,tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
            }
            val relevant=if(profiles.any{it.single==0})profiles.filter{it.single==0}else profiles
            if(!scopeOnly&&!R.allVerified(relevant,sp.size,::badFixed,::badA))return null
            // Complete normalized placement extrema over every raw
            // profile. No choice or rank between different consent scopes.
            val beforeReg=p.filter(::regular).map{it.id}.toSet();val beforeOrd=p.filter(::ordinary).map{it.id}.toSet()
            val headReg=head.filter(::regular).map{it.id};val headOrd=head.filter(::ordinary).map{it.id}
            val editCache=mutableMapOf<Int,Edits>()
            val data=(if(scopeOnly)profiles else relevant).map{profile->
                val ds=durations[profile.id];val n=ds.size;val slotCount=profile.slots.size
                val prefix=LongArray(n+1);ds.forEachIndexed{i,v->prefix[i+1]=prefix[i]+v}
                val premiumBefore=LongArray(sp.size+1);sp.forEachIndexed{i,v->premiumBefore[i+1]=premiumBefore[i]+v.durationSeconds-rules.shortBreakSeconds}
                val netTotal=b(coords.netOffset)+b(headWork+ds.sum())*scale
                fun cost(i:Int,j:Int):D.Cost{
                    val ordinal=b(coords.scored.getValue(sp[i].id).toLong())
                    val k=j+1-lead
                    val time=headTime+prefix[k]+j.toLong()*rules.shortBreakSeconds+premiumBefore[i]
                    val en=((b(coords.netOffset)+b(headWork+prefix[k])*scale)*ordFactor-netTotal*ordinal).abs()
                    val eg=((b(coords.grossOffset)*B.TWO+b(time)*scale*B.TWO+b(sp[i].durationSeconds.toLong())*scale)*ordFactor-grossTotal*ordinal).abs()
                    return D.Cost(en,eg)
                }
                val costs=sp.indices.map{i->
                    if(scopeOnly)object:AbstractList<D.Cost>(){
                        override val size=slotCount
                        override fun get(index:Int):D.Cost{require(index in indices);return cost(i,index)}
                    }else List(slotCount){j->cost(i,j)}
                }
                val edits=editCache.getOrPut(n){
                val nextReg=(headReg+List(n){i->oldReg.getOrNull(i)?.id?:ns.id("pose",i+1)}).toSet()
                val nextOrd=(headOrd+List(slotCount-sp.size){i->oldOrd.getOrNull(i)?.id?:ns.id("rest",i+1)}).toSet()
                Edits(nextReg-beforeReg,beforeReg-nextReg,nextOrd-beforeOrd,beforeOrd-nextOrd)
                }
                val fixedCosts=headScored.map{v->
                    val ordinal=b(coords.scored.getValue(v.id).toLong())
                    val completed=head.filter{it.kind==PhaseKind.POSE&&it.endSeconds<=v.startSeconds}.sumOf{it.durationSeconds.toLong()}
                    val en=((b(coords.netOffset)+b(completed)*scale)*ordFactor-netTotal*ordinal).abs()
                    val eg=((b(coords.grossOffset)*B.TWO+b(v.startSeconds.toLong())*scale*B.TWO+b(v.durationSeconds.toLong())*scale)*ordFactor-grossTotal*ordinal).abs()
                    D.Cost(en,eg)
                }
                Data(profile,ds,edits,costs,netTotal*ordFactor,grossTotal*ordFactor,fixedCosts)
            }
            fun axes(v:X.Vector)=listOf(v.balance.net,v.balance.gross)+sp.flatMap{s->
                val a=v.perOrdinal.getValue(coords.scored.getValue(s.id));listOf(a.net,a.gross)
            }
            fun cphases(d:Data,chosen:List<Int>):List<C.Phase>{
                val map=chosen.withIndex().associate{it.value to special[it.index]}
                var ordinary=0
                return ch+buildList{
                    for(i in d.ds.indices){
                        if(leading||i>0)add(map[i-1+lead]?:C.Phase(oldOrd.getOrNull(ordinary)?.id?:ns.id("rest",ordinary+1),C.Kind.SHORT_BREAK,rules.shortBreakSeconds.toLong()).also{ordinary++})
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
                val report=C.compare(old,raw,rules.poseSeconds.toLong(),frame.scope.risk,frame.scope.relations)
                val exact=ExactExposure33(report.risk.filter{it.state=="NEW_OR_INCREASED"}.toSet(),
                    report.risk.filter{it.state=="RETAINED_UNVERIFIED"}.toSet(),report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet(),false)
                val oldById=p.associateBy{it.id};var cursor=0
                val timeline=raw.map{v->
                    val end=cursor+v.seconds.toInt()
                    val ph=oldById[v.id]?:SchedulePhase(v.id,PhaseKind.valueOf(v.kind.name),0,0,poseSource=if(v.kind==C.Kind.POSE)PoseSource.REGULAR else null)
                    ph.copy(startSeconds=cursor,endSeconds=end).also{cursor=end}
                }
                val solved=NativeSpecialOptimization.solve(boundary,mode,U.Risk.ANY,U.Structure.ANY,U.Policy.MODE,
                    num=q.num,den=q.den,budget=q.budget,approvedRisk=frame.scope.risk,approvedRelations=frame.scope.relations,exactScope=exact,topologyWinners=true,profileWinners=true,materialTopology=timeline)
                ck(solved.status=="COMPLETE","targeted native projection "+solved.status)
                val point=solved.points.singleOrNull{A.consentPhases(rules,it.phases)==raw}?:error("exact projected profile absent")
                ck(point.report==report&&point.topologyEvidence?.complete==true&&point.replayExcess==boundary.replayExcess&&
                    point.reentryRisk?.excess==d.profile.fixed.reentry,"projected exact risk/identity/replay/reentry")
                val choice=T.Choice(q,frame,boundary,point,T.requirements(point,review))
                val v=X.runtime(choice)
                ck(choice.required.replay==(boundary.replayExcess>0L)&&choice.historyReviewRequired==historyReviewExpected&&v.score.single==d.profile.single&&v.coordinates==coords,"projected scope and frozen coordinates")
                val c=N.Candidate(v,point.phases,choice)
                val u=W.utility(rules,c)
                ck(u.num*b(rules.poseSeconds.toLong()).pow(4)/u.den==d.profile.utility,"projected utility")
                val ord=point.phases.filter(::ordinary).map{it.id}.toSet()
                ck(d.edits==Edits(v.introducedRegular,v.removedRegular,ord-beforeOrd,beforeOrd-ord),"projected edits")
                for((i,j) in slots.withIndex()){
                    val a=v.perOrdinal.getValue(coords.scored.getValue(sp[i].id));val y=d.costs[i][j]
                    ck(a.net==X.Ratio.of(y.net,d.nd)&&a.gross==X.Ratio.of(y.gross,d.gd),"projected normalized cost")
                }
                for((i,v0) in headScored.withIndex()){
                    val a=v.perOrdinal.getValue(coords.scored.getValue(v0.id));val y=d.fixedCosts[i]
                    ck(a.net==X.Ratio.of(y.net,d.nd)&&a.gross==X.Ratio.of(y.gross,d.gd),"projected protected normalized cost")
                }
                
                c
            }
            if(scopeOnly){
                val headSlots=head.count{it.openingGroupId==null&&it.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)}
                val headNominal=head.count{regular(it)&&it.durationSeconds==rules.poseSeconds}

                // For location-dependent 25/5 exposure, the reset graph labels
                // each ordered segment with the exact unapproved exposure at
                // its planned pose ends. Prefix differences replace layouts.
                val spIds=sp.map{it.id}.toSet()
                val idsByCount=mutableMapOf<Int,List<String>>()
                val idsSetByCount=mutableMapOf<Int,Set<String>>()
                class RiskGraph(val d:Data){
                    val slotCount=d.profile.slots.size
                    val ids=idsByCount.getOrPut(d.ds.size){d.ds.mapIndexed{i,_->oldReg.getOrNull(i)?.id?:ns.id("pose",i+1)}}
                    val idSet=idsSetByCount.getOrPut(d.ds.size){ids.toSet()}
                    val prefix=LongArray(d.ds.size+1).also{a->d.ds.forEachIndexed{i,v->a[i+1]=a[i]+v}}
                    val riskAtoms=mutableMapOf<Pair<Int,Int>,RiskAtom?>()
                    val specials=mutableMapOf<Pair<Int,Int>,Set<Atom>>()
                    fun range(last:Int,end:Int)= (if(last<0)0 else last+1-lead) until
                        (if(end==slotCount)d.ds.size else end+1-lead)
                    // Cache exposure per reset and pose, not one copied set for
                    // every possible end of a segment. Exact prefix subtraction.
                    fun riskAt(last:Int,k:Int):RiskAtom?{
                        val reset=if(rules.shortBreakSeconds>=300||rules.specialBreakSeconds<300)-1 else last
                        val key=reset to k
                        if(riskAtoms.containsKey(key))return riskAtoms[key]
                        val from=if(reset<0)0 else reset+1-lead
                        val work=when{
                            rules.shortBreakSeconds>=300->d.ds[k]+(if(k==0&&!leading)headCarry else 0L)
                            rules.specialBreakSeconds>=300->prefix[k+1]-prefix[from]+(if(reset<0)headCarry else 0L)
                            else->prefix[k+1]+headCarry
                        }
                        val v=(work-1500).coerceAtLeast(0L);val before=oldRisk[ids[k]]?:0L
                        val a=if(v==0L||v<=before&&(frame.scope.risk[ids[k]]?:0L)>=v)null
                            else RiskAtom(C.RiskChange(ids[k],before,v,if(v>before)"NEW_OR_INCREASED" else "RETAINED_UNVERIFIED"))
                        riskAtoms[key]=a
                        return a
                    }
                    fun segment(last:Int,end:Int):Set<Atom> = range(last,end).mapNotNull{k->riskAt(last,k)}.toSet()
                    fun a(i:Int,j:Int):Set<Atom> = specials.getOrPut(i to j){
                        d.profile.slots[j].mapNotNull{tok->
                            val key=C.Key('A',tok.id,special[i].id)
                            val relation=C.Relation(key,tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
                            val before=oldRel[key]
                            if(before==relation&&relation in frame.scope.relations)null
                            else RelationAtom(C.RelationChange(relation,if(before==null)"NEW" else if(before!=relation)"CHANGED" else "UNCHANGED_UNVERIFIED"))
                        }.toSet()
                    }
                    fun graph()=G.Graph(d.profile.id,slotCount,sp.size,atoms(d.profile.fixed),
                        {i,last,j->segment(last,j)+a(i,j)},{last->segment(last,slotCount)})
                    fun constraints(scope:Q.Scope<Fixed>):Q.Constraints{
                        val f=scope.fixed
                        val valid=(f.risk.all{it.id in headIds||it.id in idSet}&&
                            Fixed(f.risk.filter{it.id in headIds}.toSet(),
                                f.relations.filter{it.relation.key.type!='A'||it.relation.key.laterId !in spIds}.toSet(),f.reentry)==d.profile.fixed)
                        if(!valid)return Q.Constraints(List(sp.size){List(slotCount){false}},final={false},dynamic=true)
                        val risk=f.risk.associateBy{it.id}
                        val relation=f.relations.filter{it.relation.key.type=='A'&&it.relation.key.laterId in spIds}.groupBy{it.relation.key.laterId}
                        // A membership is a prefix test, NOT a stored set per
                        // (profile, ordinal, slot). Each included token occurs once.
                        val eligible=List(sp.size){i->
                            val wanted=relation[special[i].id].orEmpty().toSet()
                            var seen=0;var extra=0;var k=0
                            List(slotCount){j->
                                val tokens=d.profile.slots[j]
                                while(k<tokens.size){
                                    val tok=tokens[k++]
                                    val key=C.Key('A',tok.id,special[i].id)
                                    val r=C.Relation(key,tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
                                    val before=oldRel[key]
                                    if(before!=r||r !in frame.scope.relations){
                                        val c=C.RelationChange(r,if(before==null)"NEW" else if(before!=r)"CHANGED" else "UNCHANGED_UNVERIFIED")
                                        if(c in wanted)seen++ else extra++
                                    }
                                }
                                seen==wanted.size&&extra==0
                            }
                        }
                        // Exact risk membership along a reset segment is valid
                        // through its first mismatch with the requested receipt.
                        // Store a single integer per possible previous reset,
                        // never a collection of risk objects per candidate edge.
                        val bad=IntArray(slotCount+1){-2}
                        fun match(last:Int,end:Int):Boolean{
                            val idx=last+1
                            if(bad[idx]==-2){
                                val reset=if(rules.shortBreakSeconds>=300||rules.specialBreakSeconds<300)-1 else last
                                val from=if(reset<0)0 else reset+1-lead
                                var firstBad=d.ds.size
                                for(k in range(last,slotCount)){
                                    val work=when{
                                        rules.shortBreakSeconds>=300->d.ds[k]+(if(k==0&&!leading)headCarry else 0L)
                                        rules.specialBreakSeconds>=300->prefix[k+1]-prefix[from]+(if(reset<0)headCarry else 0L)
                                        else->prefix[k+1]+headCarry
                                    }
                                    val id=ids[k];val v=(work-1500).coerceAtLeast(0L);val before=oldRisk[id]?:0L
                                    val wanted=risk[id]
                                    val same=if(v==0L||v<=before&&(frame.scope.risk[id]?:0L)>=v)wanted==null
                                        else wanted!=null&&wanted.before==before&&wanted.after==v&&wanted.state==(if(v>before)"NEW_OR_INCREASED" else "RETAINED_UNVERIFIED")
                                    if(!same){firstBad=k;break}
                                }
                                bad[idx]=firstBad
                            }
                            return (if(end==slotCount)d.ds.size else end+1-lead)<=bad[idx]
                        }
                        return Q.Constraints(eligible,{_,last,j->match(last,j)},{last->match(last,slotCount)},true)
                    }
                }
                val graphs=mutableMapOf<Int,RiskGraph>()
                fun graph(d:Data)=graphs.getOrPut(d.profile.id){RiskGraph(d)}
                // A known-receipt nomination does not require constructing the
                // global receipt count/index. Rank access builds it lazily.
                val graphIndex by lazy {
                    if(!graphDomain)null else{
                        val ids=head.map{it.id}+List(data.maxOfOrNull{it.ds.size}?:0){i->oldReg.getOrNull(i)?.id?:ns.id("pose",i+1)}
                        val positions=ids.withIndex().associate{it.value to it.index}
                        val specialPositions=sp.withIndex().associate{it.value.id to it.index}
                        val order=compareBy<Atom>({a->when(a){
                            is RiskAtom->if(a.value.id in headIds)0 else 1
                            is RelationAtom->if(a.value.relation.key.type=='A'&&a.value.relation.key.laterId in spIds)2 else 0
                            is ReentryAtom->0
                        }},{a->when(a){
                            is RiskAtom->positions[a.value.id]?:Int.MAX_VALUE
                            is RelationAtom->specialPositions[a.value.relation.key.laterId]?:positions[a.value.relation.key.laterId]?:Int.MAX_VALUE
                            is ReentryAtom->0
                        }},{it.toString()})
                        G(data.map{graph(it).graph()},order)
                    }
                }
                val table=data.map{d->
                    val n=d.ds.size
                    val future=fw+d.ds.map{it.toInt()}
                    val prefix=(if(partialResume)future.drop(1)else future).takeWhile{it==rules.poseSeconds}.size
                    Q.Input(d.profile,List(sp.size){i->List(d.profile.slots.size){j->fixedSlots==null||fixedSlots[i]==j}},n,prefix,
                        Structure(headNominal+d.ds.count{it==rules.poseSeconds.toLong()},d.profile.single,d.edits),
                        d.costs,d.nd,d.gd,sp.map{v->List(d.profile.slots.size){j->if(v.breakOrdinal==headSlots+j+1)0 else 1}},
                        if(graphDomain){scope:Q.Scope<Fixed>->graph(d).constraints(scope)}else null,d.fixedCosts)
                }
                val byProfile=data.associateBy{it.profile.id}
                // Fixed placement: one path per feasible canonical duration profile.
                // Group only the exact receipt keys, retaining all same-receipt profiles
                // in `table`; there is no enumeration of unused placement slots.
                val index by lazy {if(fixedSlots==null&&!graphDomain)I(profiles,sp.size)else null}
                val fixedEntries=if(fixedSlots==null)emptyList()else profiles.map{profile->
                    I.Entry(Q.Scope(profile.fixed,fixedSlots.map{profile.slots[it].toSet()}),profile.id,fixedSlots)
                }.distinctBy{it.scope}
                val select:(T.Choice,Boolean)->ScopeSelection={anchor,preserve->
                    require(anchor.frame===frame&&anchor.request==q&&anchor.point.score.loss.signum()==0)
                    val scope=Q.Scope(fixed(anchor.point.report,anchor.point.reentryRisk?.excess,full=true),sp.map{v->
                        if(fixedDomain||graphDomain)emptySet()else anchor.point.report.structure.filter{it.relation.key.type=='A'&&it.relation.key.laterId==v.id}
                            .map{S.Token(it.relation.key.shortId,it.relation.shortSeconds)}.toSet()
                    })
                    val sel=Q.select(table,scope,preserve,placementApplicable){a,d->
                        a.nominal>=d.nominal&&a.single<=d.single&&a.edits.noMore(d.edits)&&a!=d
                    }
                    val anchorScope=X.runtime(anchor).exposure
                    fun material(slices:List<Q.Slice<Fixed,Int,Structure>>):ImprovementFamily?{
                        val count=slices.fold(B.ZERO){a,x->a+x.count}
                        if(count.signum()==0)return null
                        return ImprovementFamily(count){rank->
                            var i=rank
                            val slice=slices.first{if(i<it.count)true else {i-=it.count;false}}
                            val candidate=project(byProfile.getValue(slice.input.profile.id),slice.at(i))
                            ck(candidate.vector.exposure==anchorScope&&candidate.choice!!.required==anchor.required&&
                                candidate.choice.historyReviewRequired==anchor.historyReviewRequired,"exact queried native receipt")
                            ck(candidate.vector.nominalCount==slice.input.structure.nominal&&candidate.vector.score.single==slice.input.structure.single,"exact queried structure")
                            candidate
                        }
                    }
                    val anchorSlots=sp.map{v->anchor.point.phases.single{it.id==v.id}.breakOrdinal!!-headSlots-1}
                    val anchorDs=anchor.point.phases.drop(first).filter(::regular).map{it.durationSeconds.toLong()}
                    val found=table.singleOrNull{byProfile.getValue(it.profile.id).ds==anchorDs}
                        ?:error("queried native anchor profile absent")
                    if(graphDomain){
                        val rule=found.constraints!!.invoke(scope);var prev=-1
                        for((i,j) in anchorSlots.withIndex()){ck(rule.slots[i][j]&&rule.edge(i,prev,j),"graph anchor membership");prev=j}
                        ck(rule.final(prev),"graph anchor final segment")
                    }else ck(found.profile.fixed==scope.fixed&&anchorSlots.indices.all{scope.tokens[it]==found.profile.slots[anchorSlots[it]].toSet()},"anchor scope membership")
                    val (keep,present)=Q.materiality(found,anchorSlots,scope,sel.reference)
                    ScopeSelection(sel.mode,material(sel.nomination),material(sel.reference),sel.structuralTradeoff,keep,present,placementApplicable)
                }
                val query=ScopeQuery(select,{graphIndex?.receipts?:index?.count?:b(fixedEntries.size.toLong())}){rank->
                    val g=graphIndex?.at(rank)
                    val entry=if(g!=null)I.Entry(Q.Scope(receipt(g.receipt),List(sp.size){emptySet<S.Token>()}),g.id,g.slots)
                        else index?.at(rank)?:fixedEntries[rank.intValueExact()]
                    val anchor=project(byProfile.getValue(entry.representativeId),entry.slots).choice!!
                    ck(fixed(anchor.point.report,anchor.point.reentryRisk?.excess,full=true)==entry.scope.fixed&&sp.map{v->
                        if(fixedDomain||graphDomain)emptySet()else anchor.point.report.structure.filter{it.relation.key.type=='A'&&it.relation.key.laterId==v.id}
                            .map{S.Token(it.relation.key.shortId,it.relation.shortSeconds)}.toSet()
                    }==entry.scope.tokens,"indexed native scope equality")
                    anchor
                }
                return Proof(emptyList(),emptyList(),query)
            }
            val replayProof=replay!!
            val clean=replayProof.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}
            ck(clean.any{it.vector.score.single==0},"true selected mode")
            val pref=N.nominateConsentScope(W.best(rules,clean),p,true)
            val nominees=pref.chosen?.let{listOf(it)}?:if(pref.reason=="EXACT_STRUCTURAL_TIE_UNRESOLVED")pref.candidates else return null
            val out=mutableListOf<N.Candidate>()
            for(n in nominees){
                val ref=replayProof.reference(n.choice!!)
                if(!ref.tiesCertified||ref.decision.result !in listOf(SD.Result.KEEP_NOMINAL,SD.Result.PRESENT_ALTERNATIVES))return null
                out+=n
                if(ref.decision.result==SD.Result.PRESENT_ALTERNATIVES)for(t in ref.timelines)out+=clean.filter{it.phases==t&&it.vector.exposure==n.vector.exposure}
            }
            val emitted=out.distinctBy{it.phases}

        val improvements=mutableListOf<Improvement>()
        for(c in emitted){
                val v=c.vector;val cc=c.choice!!
                ck(cc.required.replay&&cc.required.relations.isEmpty()&&cc.required.risk.isEmpty()&&cc.point.replayExcess==boundary.replayExcess,"unchanged receipt")
                val ord=c.phases.filter(::ordinary).map{it.id}.toSet()
                val edits=Edits(v.introducedRegular,v.removedRegular,ord-beforeOrd,beforeOrd-ord)
                val u=W.utility(rules,c);val den=b(rules.poseSeconds.toLong()).pow(4);val utility=u.num*den/u.den
                val admissible=data.filter{it.profile.utility>=utility&&it.edits.noMore(edits)}
                ck(admissible.isNotEmpty(),"baseline represented")
                val base=axes(v)
                val bn=(b(coords.netOffset)+b(v.stratum.work)*scale)*ordFactor;val bg=grossTotal*ordFactor
                val baseCosts=sp.map{sp0->
                    val balance=v.perOrdinal.getValue(coords.scored.getValue(sp0.id))
                    val n=balance.net.num*bn;val g=balance.gross.num*bg
                    ck(n%balance.net.den==B.ZERO&&g%balance.gross.den==B.ZERO,"baseline exact denominator")
                    D.Cost(n/balance.net.den,g/balance.gross.den)
                }
                data class Better(val candidateData:Data,val optimum:D.Optimum){
                    val net get()=X.Ratio.of(optimum.cost.net,candidateData.nd)
                    val joint get()=net+X.Ratio.of(optimum.cost.gross,candidateData.gd)
                }
                // This family is explicitly the additional-consent query.
                // A strict same-scope improvement is not a consent witness.
                // Fixed B/head A changes are profile-local. Future A changes
                // are exact per ordinal/slot predicates; accumulate their
                // union with a second DP bit in the same ordered calculation.
                fun fixedAdditional(d:Data)=d.profile.fixed.relations.any{it.state=="NEW"||it.state=="CHANGED"}
                fun additional(d:Data)=sp.indices.map{i->d.profile.slots.map{tokens->tokens.any{tok->
                    val key=C.Key('A',tok.id,special[i].id)
                    oldRel[key]!=C.Relation(key,tok.seconds,special[i].seconds,rules.poseSeconds.toLong())
                }}}
                val improved=admissible.filter{it.profile.fixed.risk.isEmpty()}.mapNotNull{d->
                    D.bestStrict(d.costs,baseCosts,d.nd,d.gd,bn,bg,d.profile.utility>utility||d.edits!=edits,
                        additional(d),fixedAdditional(d))?.let{Better(d,it)}
                }

            if(improved.isEmpty()){improvements+=Improvement(c,null);continue}
            val maxUtility=improved.maxOf{it.candidateData.profile.utility}
            val top=improved.filter{it.candidateData.profile.utility==maxUtility}
            val best=top.minWithOrNull(compareBy<Better>({it.net},{it.joint}))!!
            val tied=top.filter{it.net==best.net&&it.joint==best.joint}
            val groups=tied.map{candidate->
                val d=candidate.candidateData
                val family=F.solve(d.costs,baseCosts,d.nd,d.gd,bn,bg,d.profile.utility>utility||d.edits!=edits,additional(d),fixedAdditional(d))!!
                ck(family.paths==candidate.optimum.paths&&family.cost==candidate.optimum.cost,"compact optimum family")
                d to family
            }
            val ties=groups.fold(B.ZERO){a,d->a+d.second.paths}
            val family=ImprovementFamily(ties){rank->
                var index=rank
                val item=groups.first{(_,f)->if(index<f.paths)true else {index-=f.paths;false}}
                val winner=project(item.first,item.second.at(index))
                val w=winner.choice!!;val wu=W.utility(rules,winner);val v1=winner.vector
                ck(wu==X.Ratio.of(maxUtility,den)&&wu>=u&&v1.balance.net==best.net&&v1.balance.joint==best.joint,"exact optimum")
                ck(w.required.risk.isEmpty()&&w.required.replay&&w.point.replayExcess==boundary.replayExcess&&
                    !w.required.reentry&&!w.historyReviewRequired&&w.required.relations.isNotEmpty(),"retained replay and additional consent")
                ck(axes(v1).indices.all{axes(v1)[it]<=base[it]},"placement not worse")
                winner
            }
            improvements+=Improvement(c,family)
        }
        return Proof(emitted,improvements)
    }
}

