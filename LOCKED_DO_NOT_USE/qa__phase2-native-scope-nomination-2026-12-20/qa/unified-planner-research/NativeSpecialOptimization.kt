package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.AlternatingDomain as D
import atelier.research.nativebridge.NativeBoundaryAdapter as A

/** Research bridge for the alternating regular suffix including ordered Specials.
 * Nonalternating/protected leading blocks are fixed, not proof of all legal layouts. */
object NativeSpecialOptimization {
    data class Point(val stratum:U.Stratum,val phases:List<SchedulePhase>,val score:U.Score,val report:C.Report,
        val observedWorkMs:Long,val futureWorkMs:Long,val replayExcess:Long,val reentryRisk:NativeTailOptimization.ReentryRisk?,
        val topologyEvidence:NativeTopologyPreview31.Evidence?=null)
    data class Result(val status:String,val points:List<Point>,val layouts:Int,val nodes:Long)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun rest(p:SchedulePhase,r:SessionRules)=p.openingGroupId==null&&
        (p.kind==PhaseKind.SPECIAL_BREAK||p.kind==PhaseKind.SHORT_BREAK&&p.durationSeconds==r.shortBreakSeconds)
    fun solve(b:A.Boundary,mode:U.Mode,risk:U.Risk,structure:U.Structure=U.Structure.ANY,
              policy:U.Policy=U.Policy.MODE,num:Long=1,den:Long=2,stabilize:Boolean=false,budget:Long=100000,
              approvedRisk:Map<String,Long> = emptyMap(),approvedRelations:Set<C.Relation> = emptySet(),clockAudit:U.ClockAudit?=null,
              exactScope:atelier.research.unified.ExactExposure33?=null,additionalScope:((Point)->Boolean)?=null,topologyWinners:Boolean=false,profileWinners:Boolean=false,
              exactWitnesses:((List<Pair<U.Plan,Point>>)->Unit)?=null,cleanPrune:Boolean=false,compactClean:Boolean=false,materialTopology:List<SchedulePhase>?=null,compactReplayOnly:Boolean=false,compactAllConstant:Boolean=false,directFixedScope:Boolean=false):Result {
        require(budget>0)
        val traceKind="action=${b.action},mode=$mode,policy=$policy,exact=${exactScope!=null},additional=${additionalScope!=null},profiles=$profileWinners"
        val traceTotal=Stage35SearchTiming.mark()
        try {
        val s=b.capture;val p=s.phases;val r=s.rules
        val current=p.indexOfFirst{s.clock.cursorMs>=it.startSeconds*1000L&&s.clock.cursorMs<it.endSeconds*1000L}
        val target=p.indexOfFirst{it.id==b.targetId}
        require(current>=0&&target>=0&&r.shortBreakSeconds>0)
        val lock=if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))current-1 else current
        val last=p.indexOfLast(::regular)
        val activeFinal=b.action==A.Action.RESUME&&current==last
        if(last<0||(!activeFinal&&last<=lock)||p.drop(last+1).any{it.kind!=PhaseKind.SUMMARY})return Result("OUTSIDE_ALTERNATING_DOMAIN",emptyList(),0,0)
        var first=last
        while(first-2>lock&&regular(p[first-2])&&rest(p[first-1],r))first-=2
        // With an already protected regular phase ending exactly at the
        // pre-Summary deadline, Q2 allows deleting the entirely unobserved
        // ordinary suffix (zero additional rest/work cycles). No phase is
        // resized and no Special, opening, or preparation can be deleted.
        val terminalZero=!activeFinal&&target==current&&regular(p[current])&&
            b.action in listOf(A.Action.RESUME,A.Action.RESTART)&&
            b.totalSeconds==p[current].endSeconds.toLong()+r.summarySeconds&&
            p.drop(current+1).all{regular(it)||it.kind==PhaseKind.SUMMARY||
                it.kind==PhaseKind.SHORT_BREAK&&rest(it,r)}&&first==current+2
        val leading=terminalZero||!activeFinal&&r.placement.automatic&&b.action!=A.Action.RESUME&&first>=2&&
            first-1>maxOf(current,target)&&p[first-2].kind==PhaseKind.POSE&&rest(p[first-1],r)
        if(leading)first--
        val head=p.take(first);val foot=p.drop(last+1);val template=p.subList(first,last+1)
        val old=A.consentPhases(r,p);val genuine=old.filter{it.genuine}.map{it.id}
        val scoring=p.indices.filter{it>maxOf(current,target)&&p[it].id in genuine}.map{p[it].id}.toSet()
        fun ordinal(id:String)=if(id in scoring)genuine.indexOf(id)+1 else null
        fun fixed(v:SchedulePhase):U.Phase{
            val c=A.consentPhases(r,listOf(v)).single();return U.Phase(v.id,c.kind,c.seconds,source=c.source,genuine=c.genuine,ordinal=ordinal(v.id),modeAdjustable=false)
        }
        val movable=r.placement.automatic&&b.action!=A.Action.RESUME
        val replacements=template.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}.map{(i,v)->
            val slot=if(leading)i/2 else (i+1)/2;val isGenuine=v.id in genuine
            val move=movable&&isGenuine&&v.id in scoring&&v.durationSeconds==r.specialBreakSeconds
            D.Special(v.id,v.durationSeconds.toLong(),isGenuine,ordinal(v.id),if(move)null else setOf(slot))
        }
        // Explicit research-only exact fixed profile route. No movable
        // replacement path is ever generated by this query. Terminal zero,
        // final Resume and the lawful nongenuine terminal collapse use the
        // existing native identity/clock rules.
        if(directFixedScope&&(!profileWinners||!topologyWinners||policy!=U.Policy.MODE||
            stabilize||clockAudit!=null||exactScope!=null||additionalScope!=null||materialTopology!=null||
            compactClean||risk!=U.Risk.ANY||structure!=U.Structure.ANY||
            (!terminalZero&&!activeFinal&&replacements.any{it.allowedSlots?.size!=1})))
            return Result("DIRECT_FIXED_UNSUPPORTED",emptyList(),0,0)
        val originalWork=template.filter(::regular);val originalOrdinary=template.filter{it.kind==PhaseKind.SHORT_BREAK}
        val namespace=NativeIdentityPlan31.namespace(p,s.identityLedger,"unified-special")
            ?:return Result("IDENTITY_LEDGER_MISMATCH",emptyList(),0,0)
        fun id(k:String,i:Int)=namespace.id(k,i)
        val traceDomain=Stage35SearchTiming.mark()
        // Empty prior approvals + exact zero-loss empty exposure: proven
        // necessary conditions only. Every non-clean/merge/active-final
        // domain keeps its existing independent generation.
        val cleanLimit:((Int,Long)->Int?)?=if(cleanPrune&&exactScope!=null&&!exactScope.modeDeviation&&
            exactScope.key.increased.isEmpty()&&exactScope.key.unverified.isEmpty()&&exactScope.key.relations.isEmpty()&&
            approvedRisk.isEmpty()&&approvedRelations.isEmpty()&&!stabilize&&clockAudit==null&&policy!=U.Policy.BAND)
            { n,w->atelier.research.unified.CleanDomain35.slotLimit(n,w,mode,r.poseSeconds.toLong(),num,den) }else null
        // Exact zero-loss profile routes need only counts with at least
        // one canonical duration vector in the existing phase bounds.
        // This also applies to the all-exposure path: no exception type
        // is excluded, only counts with zero exact profile witnesses.
        val countFeasible:((Int,Long)->Boolean)?=if((directFixedScope||atelier.research.unified.CleanDomain35.exactCountEnabled)&&
            (profileWinners||exactScope?.modeDeviation==false)&&!stabilize&&clockAudit==null&&policy!=U.Policy.BAND)
            {n,w->atelier.research.unified.CleanDomain35.exactCount(n,w,mode,r.poseSeconds.toLong(),num,den,forceArithmetic=directFixedScope)}else null
        // Narrow new Repeat Last slice: the actual selected target is the
        // full qualifying ordinary rest immediately before the reentry
        // regular, and all mutable regulars start at that reentry. Future
        // slot choices cannot change the reset before this reentry. Exact
        // candidate duration/exposure and native projected identity still
        // checked by the caller and projector. No change to replay semantics.
        val compactRepeat=java.lang.Boolean.getBoolean("atelier.research.compactRepeatLast35")&&
            b.action==A.Action.REPEAT_LAST&&target+1==current&&first==current&&!leading&&regular(p[current])&&
            p[target].kind==PhaseKind.SHORT_BREAK&&rest(p[target],r)&&p[target].durationSeconds>=300
        // Explicit diagnostic-only request: a fixed observed replay warning
        // is invariant across future slots. Never use it as an accepted
        // proof or suppress its required replay/history acknowledgement.
        val compactReplay=(compactReplayOnly||compactAllConstant)&&b.action==A.Action.RESTART&&target==current&&regular(p[target])&&b.replayExcess>0L
        if(compactReplayOnly&&(!compactClean||!compactReplay||compactAllConstant))
            return Result("COMPACT_REPLAY_UNSUPPORTED",emptyList(),0,0)
        // New guarded Remainder proof: one canonical duration vector per
        // feasible count, all qualified rests. NEXT has no replay risk;
        // Repeat Last of a qualifying ordinary rest has slot-independent
        // reentry exposure. Existing fixed-replay proof remains unchanged.
        val compactRemainder=compactAllConstant&&mode==U.Mode.REMAINDER&&b.replayExcess==0L&&
            (b.action==A.Action.NEXT||compactRepeat)&&java.lang.Boolean.getBoolean("atelier.research.compactRemainder35")
        if(compactAllConstant&&(!compactClean||(!compactReplay&&!compactRemainder)||risk!=U.Risk.ANY||structure!=U.Structure.ANY||
            exactScope!=null||additionalScope!=null||approvedRisk.isNotEmpty()||approvedRelations.isNotEmpty()||
            stabilize||clockAudit!=null||replacements.any{it.allowedSlots!=null}))
            return Result("COMPACT_CONSTANT_UNSUPPORTED",emptyList(),0,0)
        // Strong sufficient native guard: every legal compact candidate
        // has the same protected/target metadata and ordered identities.
        // NEXT/RESTART have no reentry; target is wholly fixed, no historical
        // collapse, canonical old metadata, only genuine replacements,
        // and a native audit establishes the alternating family. A failed
        // guard is not a product rejection and never narrows the old route.
        if(compactClean&&((!compactAllConstant&&(!cleanPrune||cleanLimit==null))||!profileWinners||!topologyWinners||
            policy!=U.Policy.MODE||(b.action !in listOf(A.Action.NEXT,A.Action.RESTART)&&!compactRepeat)||
            !r.placement.automatic||terminalZero||activeFinal||target>=first||(b.replayExcess!=0L&&!compactReplay)||
            s.identityLedger?.collapses?.isNotEmpty()==true||
            !NativeTopology31.audit(r,p,p.last().endSeconds).matches||
            replacements.isEmpty()||replacements.any{!it.genuine||it.ordinal==null||it.seconds!=r.specialBreakSeconds.toLong()}||
            head.any{ordinal(it.id)!=null}||foot.any{ordinal(it.id)!=null}))
            return Result("COMPACT_UNSUPPORTED",emptyList(),0,0)
        // A selected-material refresh need not enumerate unrelated
        // topologies: exact material equality fixes every phase, including
        // adjustable count and ordered replacement slots. Still run the
        // original exact profile solver and native projector in that
        // topology at the LIVE capture. A miss is never a complete general
        // preview; caller falls back to the independent full refresh.
        var targetCount:Int?=null
        var targetReplacements=replacements
        if(materialTopology!=null){
            val m=materialTopology
            if(compactClean||!profileWinners||!topologyWinners||exactScope==null||exactScope.modeDeviation||
                policy!=U.Policy.MODE||stabilize||clockAudit!=null||terminalZero||activeFinal||
                b.action !in listOf(A.Action.NEXT,A.Action.RESTART,A.Action.RESUME,A.Action.REPEAT_LAST)||target>first||
                target==first&&(b.action!=A.Action.NEXT||leading||!regular(p[target]))||
                (r.specialBreakCount>0&&r.specialBreakSeconds<=r.shortBreakSeconds)||s.identityLedger?.collapses?.isNotEmpty()==true||
                m.size<=head.size+foot.size||m.take(first)!=head||m.last().endSeconds.toLong()!=b.totalSeconds)
                return Result("MATERIAL_TOPOLOGY_UNSUPPORTED",emptyList(),0,0)
            val tail=m.subList(first,m.size-foot.size)
            targetCount=tail.count(::regular)
            if(targetCount<=0||tail.size!=2*targetCount-1+(if(leading)1 else 0)||
                tail.withIndex().any{(i,v)->if(i%2==(if(leading)1 else 0))!regular(v) else !rest(v,r)})
                return Result("MATERIAL_TOPOLOGY_UNSUPPORTED",emptyList(),0,0)
            val specials=tail.withIndex().filter{it.value.kind==PhaseKind.SPECIAL_BREAK}
            if(specials.map{it.value.id}!=replacements.map{it.id})return Result("MATERIAL_TOPOLOGY_UNSUPPORTED",emptyList(),0,0)
            targetReplacements=replacements.zip(specials).map{(sp,v)->
                val slot=if(leading)v.index/2 else (v.index+1)/2
                if(sp.allowedSlots?.contains(slot)==false)return Result("MATERIAL_TOPOLOGY_UNSUPPORTED",emptyList(),0,0)
                sp.copy(allowedSlots=setOf(slot))
            }
        }
        val baseDomain=if(compactClean) D.Domain("COMPLETE",emptyList(),0)
        else if(terminalZero){
            D.Domain("COMPLETE",listOf(U.Topology("protected-terminal-zero",head.map(::fixed)+foot.map(::fixed))),1)
        }else if(activeFinal){
            val d=b.totalSeconds-(head+foot).sumOf{it.durationSeconds.toLong()}
            val bound=b.bounds.single{it.id==p[current].id}
            val layouts=if(d in bound.lo..bound.hi)listOf(U.Topology("active-final",head.map(::fixed)+fixed(p[current]).copy(lo=d,hi=d)+foot.map(::fixed)))else emptyList()
            D.Domain("COMPLETE",layouts,1)
        }else D.generate(D.Request(b.totalSeconds,r.shortBreakSeconds.toLong(),head.map(::fixed),foot.map(::fixed),targetReplacements,
            emptyMap(),emptyMap(),{i->originalWork.getOrNull(i-1)?.id?:id("pose",i)},{i->id("slot",i)},budget,leading,exactCount=targetCount,cleanSlotLimit=cleanLimit,exactCountFeasible=countFeasible,directSingleton=directFixedScope))
        Stage35SearchTiming.record(if(materialTopology!=null)"material_topology_domain" else if(cleanLimit!=null)"clean_base_domain" else "base_domain",traceKind,baseDomain.status,traceDomain,baseDomain.steps,baseDomain.topologies.size)
        if(baseDomain.status!="COMPLETE")return Result(baseDomain.status,emptyList(),baseDomain.topologies.size,baseDomain.steps)
        // The standard family already contains every ordinary shrink count.
        // A nongenuine terminal replacement needs its own joint topology;
        // removing it changes the fixed rest budget, not just metadata.
        // Legacy comparator remains available without the tracked owner.
        val merge=if(!activeFinal&&s.identityLedger!=null)
            NativeFinalMerge31.eligible(r,p,lock,b.targetId,if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))p[current].id else null)
            else null
        var domain=baseDomain
        if(merge!=null&&merge.restKind==PhaseKind.SPECIAL_BREAK&&replacements.any{it.id==merge.restId}&&originalWork.size>=2){
            if(materialTopology!=null)return Result("MATERIAL_TOPOLOGY_UNSUPPORTED",emptyList(),0,baseDomain.steps)
            if(baseDomain.steps>=budget)return Result("SEARCH_LIMIT",emptyList(),baseDomain.topologies.size,baseDomain.steps)
            val requiredFirst=when{
                b.action==A.Action.REPEAT_LAST&&regular(p[current])->p[current].id
                originalWork.any{it.id==b.targetId}->b.targetId
                else->null
            }
            val traceMerge=Stage35SearchTiming.mark()
            // This bound is exact only for the existing canonical exact
            // profile query. The terminal survivor already has hi=P in
            // NativeFinalMerge31; avoid materializing a count that cannot
            // satisfy that original bound. All nonzero-loss paths unchanged.
            val terminalCount:((Int,Long)->Boolean)?=if(countFeasible!=null&&
                (directFixedScope||java.lang.Boolean.getBoolean("atelier.research.terminalArithmetic35"))){
                {n,w->atelier.research.unified.CleanDomain35.exactTerminalCount(n,w,mode,r.poseSeconds.toLong(),num,den)}
            }else null
            val more=NativeFinalMerge31.alternatives(D.Request(b.totalSeconds,r.shortBreakSeconds.toLong(),head.map(::fixed),foot.map(::fixed),
                replacements,emptyMap(),emptyMap(),{i->id("pose",i)},{i->id("slot",i)},
                budget-baseDomain.steps,leading,exactCountFeasible=terminalCount,directSingleton=directFixedScope),merge,originalWork,r.poseSeconds,requiredFirst)
            Stage35SearchTiming.record("merge_domain",traceKind,more.status,traceMerge,more.steps,more.topologies.size)
            if(more.status!="COMPLETE")return Result(more.status,emptyList(),baseDomain.topologies.size+more.topologies.size,baseDomain.steps+more.steps)
            domain=D.Domain("COMPLETE",baseDomain.topologies+more.topologies,baseDomain.steps+more.steps)
        }
        // At least one regular remains in this suffix; preserve reentry/Next target.
        val traceLayout=Stage35SearchTiming.mark()
        val layouts=domain.topologies.filter{t->terminalZero||activeFinal||t.phases.any{it.modeAdjustable&&it.source==C.Source.REGULAR}}.map{t->
            var ordinary=0
            t.copy(phases=t.phases.mapIndexed{i,v->if(i>=head.size&&i<t.phases.size-foot.size&&v.kind==C.Kind.SHORT_BREAK){
                ordinary++;v.copy(id=originalOrdinary.getOrNull(ordinary-1)?.id?:id("rest",ordinary))
            }else v})
        }
        Stage35SearchTiming.record("layouts",traceKind,if(domain.steps>=budget)"BUDGET_EXHAUSTED" else "READY",traceLayout,domain.steps,layouts.size)
        if(layouts.isEmpty()&&!compactClean)return Result("COMPLETE",emptyList(),0,domain.steps)
        if(domain.steps>=budget)return Result("SEARCH_LIMIT",emptyList(),layouts.size,domain.steps)
        val observed=NativeHistoryEvidence.assess(s.history).observedWork*1000L
        // For the full-plan prefix x: actual+future net = observed + 1000*x - virtual work already before cursor.
        val virtualWork=p.filter{it.kind==PhaseKind.POSE}.sumOf{(minOf(it.endSeconds*1000L,b.targetCursorMs)-it.startSeconds*1000L).coerceAtLeast(0L)}
        val grossOffset=s.clock.nowMs-s.clock.originalStartMs-b.targetCursorMs
        val grossTotal=s.clock.physicalDeadlineMs-s.clock.originalStartMs-r.summarySeconds*1000L
        if(grossTotal<=0)return Result("OUTSIDE_ALTERNATING_DOMAIN",emptyList(),layouts.size,domain.steps)
        val prior=p.singleOrNull{it.id in scoring}
        val forecast=prior?.let{s.clock.nowMs-s.clock.originalStartMs+it.startSeconds*1000L-s.clock.cursorMs}
        val eligible=stabilize&&movable&&genuine.size==1&&prior!=null&&prior.startSeconds*1000L>s.clock.cursorMs&&
            replacements.any{it.id==prior.id&&it.allowedSlots==null}
        val context=U.Context(b.totalSeconds,r.poseSeconds.toLong(),mode,num,den,observed-virtualWork,grossOffset,grossTotal,genuine.size,
            forecast,true,policy,budget=budget-domain.steps,stabilizeSingle=eligible,scoreScale=1000)
        val oldById=p.associateBy{it.id}
        fun materialize(stratum:U.Stratum,plan:U.Plan):Point {
            var start=0;var restSlot=0
            val phases=plan.phases.mapIndexed{i,v->
                val end=Math.addExact(start,v.seconds.toInt());val orig=oldById[v.id]
                val base=orig?:SchedulePhase(v.id,PhaseKind.valueOf(v.kind.name),0,0,poseSource=if(v.kind==C.Kind.POSE)PoseSource.REGULAR else null)
                // Native slot ordinal is distinct from persistent Special identity. Keep the slot's metadata where known;
                // Stage31b projects missing future numbering before publishing the Point.
                val inTail=i in head.size until plan.phases.size-foot.size
                val slotMeta=if(inTail&&v.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK))template.getOrNull(2*(restSlot++)+if(leading)0 else 1)?.breakOrdinal else base.breakOrdinal
                base.copy(startSeconds=start,endSeconds=end,breakOrdinal=slotMeta).also{start=end}
            }
            check(phases.take(first)==head&&start.toLong()==b.totalSeconds)
            val chosen=phases.single{it.id==b.targetId};check(chosen.startSeconds==p[target].startSeconds&&chosen.kind==p[target].kind)
            if(b.action==A.Action.RESTART||b.action==A.Action.REPEAT_LAST)check(chosen==p[target])
            if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))check(phases.any{it.id==p[current].id&&regular(it)})
            if(b.action==A.Action.RESUME)check(b.targetCursorMs<chosen.endSeconds*1000L)
            val missing=p.filter{it.kind==PhaseKind.SPECIAL_BREAK&&phases.none{v->v.id==it.id}}
            check(if(missing.isEmpty())phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}==p.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}
                else merge!=null&&missing.map{it.id}==listOf(merge.restId)&&NativeFinalMerge31.legal(r,merge,phases)&&
                    phases.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}==p.filter{it.kind==PhaseKind.SPECIAL_BREAK&&it.id!=merge.restId}.map{it.id})
            check(PlanRestRisk.increased(p,phases)==plan.report.risk.any{it.state=="NEW_OR_INCREASED"})
            val future=phases.filter{it.kind==PhaseKind.POSE}.sumOf{(it.endSeconds*1000L-maxOf(it.startSeconds*1000L,b.targetCursorMs)).coerceAtLeast(0L)}
            val reentry=if(b.action==A.Action.REPEAT_LAST&&regular(p[current]))
                NativeTailOptimization.reentryRisk(s.history,phases.dropWhile{it.id!=b.targetId},p[current].id) else null
            // Metadata-only projection before preview, clock certificate and snapshot commit.
            // Unsupported topology is a research diagnostic, not a new rejection or ranking.
            val projected=NativeTopologyPreview31.prepare(r,p,phases,NativeTopology31.Action.valueOf(b.action.name),
                p[current].id,b.targetId,s.clock.cursorMs,b.totalSeconds.toInt(),s.identityLedger)
            return Point(stratum,projected.phases,plan.score,plan.report,observed,future,b.replayExcess,reentry,projected.evidence)
        }
        if(compactClean){
            val start=Stage35SearchTiming.mark()
            val proof=atelier.research.unified.CleanSlotDP35.solve(context,D.Request(b.totalSeconds,r.shortBreakSeconds.toLong(),head.map(::fixed),foot.map(::fixed),replacements,
                emptyMap(),emptyMap(),{i->originalWork.getOrNull(i-1)?.id?:id("pose",i)},{i->originalOrdinary.getOrNull(i-1)?.id?:id("rest",i)},budget,leading),old,constantExposure=compactAllConstant,
                preserveHead=if(!compactAllConstant&&ApprovedEffectiveWork33.preservePrefixResearch&&
                    java.lang.Boolean.getBoolean("atelier.research.preserveCompact35"))
                    head.drop(target).filter(::regular).map{it.durationSeconds.toLong()} else null)
            Stage35SearchTiming.record(if(compactAllConstant)"compact_constant_slots" else "compact_clean_slots","action=${b.action},mode=$mode,all=${proof.allWitnesses},profiles=${proof.profiles}",proof.status,start,proof.nodes,proof.witnesses.size)
            if(proof.status!="COMPLETE")return Result(proof.status,emptyList(),0,proof.nodes)
            val raw=proof.witnesses.map{v->v.plan to materialize(v.stratum,v.plan)}
            // No reduced-pool promotion when the real native projector or
            // acceptance callback disagrees with the sufficient proof guard.
            if(raw.any{(plan,point)->point.topologyEvidence?.complete!=true||
                    !compactAllConstant&&(exactScope?.matches(plan)!=true||additionalScope?.invoke(point)!=true)})
                return Result("COMPACT_NATIVE_GUARD",emptyList(),0,proof.nodes)
            exactWitnesses?.invoke(raw)
            return Result("COMPLETE",raw.map{it.second},raw.size,proof.nodes)
        }
        require(additionalScope==null||exactScope!=null)
        val byKey=layouts.associateBy{it.key}
        // Request-local materialization reuse for singleton exact clean
        // profiles. The review predicate is still invoked every time.
        // Materialization depends on raw plan and this immutable capture.
        val memo=if(cleanPrune&&profileWinners&&exactScope!=null&&exactScope.modeDeviation==false&&
            java.lang.Boolean.getBoolean("atelier.research.cleanMaterialMemo"))mutableMapOf<U.Plan,Point>()else null
        var lastPlan:U.Plan?=null;var lastPoint:Point?=null
        fun checkedMaterialize(stratum:U.Stratum,plan:U.Plan):Point{
            if(memo==null)return materialize(stratum,plan)
            return memo[plan]?:if(lastPlan==plan)lastPoint!! else materialize(stratum,plan).also{lastPlan=plan;lastPoint=it}
        }
        val match=if(additionalScope==null)exactScope else exactScope!!.andAlso { plan ->
            val layout=byKey.getValue(plan.topology)
            val stratum=U.Stratum(layout.phases.count{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR&&it.modeAdjustable},
                plan.phases.filter{it.kind==C.Kind.POSE}.sumOf{it.seconds})
            val traceCallback=Stage35SearchTiming.mark()
            try {
                val point=checkedMaterialize(stratum,plan)
                additionalScope(point).also{if(it)memo?.put(plan,point)}
            } finally {
                Stage35SearchTiming.record("scope_callback",traceKind,"RETURNED",traceCallback,0,0)
            }
        }
        val traceSolve=Stage35SearchTiming.mark()
        val solved=U.solve(context,layouts,old,risk,structure,approvedRisk,approvedRelations,clockAudit,match,topologyWinners,profileWinners,
            directProfiles=directFixedScope||java.lang.Boolean.getBoolean("atelier.research.directProfiles"),fixedArithmeticProof=directFixedScope)
        Stage35SearchTiming.record("inner_solver",traceKind,solved.status,traceSolve,solved.nodes,layouts.size)
        val traceMaterial=Stage35SearchTiming.mark()
        val raw=if(exactWitnesses!=null&&solved.status=="COMPLETE")mutableListOf<Pair<U.Plan,Point>>()else null
        val points=solved.points.mapNotNull{pt->pt.plan?.let{plan->
            checkedMaterialize(pt.stratum,plan).also{raw?.add(plan to it)}
        }}
        if(raw!=null){
            check(profileWinners&&topologyWinners&&(exactScope==null||cleanPrune&&!exactScope.modeDeviation&&
                exactScope.key.increased.isEmpty()&&exactScope.key.unverified.isEmpty()&&exactScope.key.relations.isEmpty())&&
                policy==U.Policy.MODE&&!stabilize&&clockAudit==null)
            exactWitnesses!!(raw)
        }
        Stage35SearchTiming.record("returned_materialization",traceKind,solved.status,traceMaterial,points.size.toLong(),layouts.size)
        return Result(solved.status,points,layouts.size,domain.steps+solved.nodes)
        } finally {
            Stage35SearchTiming.record("full_solve",traceKind,"RETURNED",traceTotal,0,0)
        }
    }
}



