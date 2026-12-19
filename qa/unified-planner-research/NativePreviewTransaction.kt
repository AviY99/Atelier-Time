package atelier.research.nativebridge

import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativeSpecialOptimization as N
import atelier.research.unified.UnifiedSearch as U
import java.util.Collections

/** Research optimistic transaction; no Android timer or persistence is mutated here.
 * Port must implement atomic exact-snapshot comparison and application. */
object NativePreviewTransaction {
    private fun <T> list(x:List<T>):List<T> = Collections.unmodifiableList(ArrayList(x))
    private fun <T> set(x:Set<T>):Set<T> = Collections.unmodifiableSet(LinkedHashSet(x))
    private fun <K,V> map(x:Map<K,V>):Map<K,V> = Collections.unmodifiableMap(LinkedHashMap(x))
    data class Scope(val risk:Map<String,Long> = emptyMap(),val relations:Set<C.Relation> = emptySet()) {
        fun frozen()=Scope(map(risk),set(relations))
    }
    class Frame(val capture:A.Capture,scope:Scope,eligible:Set<String>) {
        val scope=scope.frozen();val eligible=set(eligible)
        fun sameState(other:Frame)=capture.rules==other.capture.rules&&capture.phases==other.capture.phases&&
            capture.historicalGaps==other.capture.historicalGaps&&capture.identityLedger==other.capture.identityLedger&&capture.state==other.capture.state&&capture.repeatLock==other.capture.repeatLock&&capture.revision==other.capture.revision&&
            capture.clock.originalStartMs==other.capture.clock.originalStartMs&&capture.clock.physicalDeadlineMs==other.capture.clock.physicalDeadlineMs&&
            capture.clock.initialCorrectionSeconds==other.capture.clock.initialCorrectionSeconds&&scope==other.scope&&eligible==other.eligible
        fun exact(other:Frame)=sameState(other)&&capture.same(other.capture)
    }
    data class Request(val action:A.Action,val targetId:String,val mode:U.Mode,val risk:U.Risk,
        val structure:U.Structure=U.Structure.ANY,val policy:U.Policy=U.Policy.MODE,val num:Long=1,val den:Long=2,
        val stabilize:Boolean=false,val budget:Long=100000)
    data class Additional(val relations:Set<C.Relation> = emptySet(),val reentry:Boolean=false)
    data class Requirements(val risk:Map<String,Long>,val relations:Set<C.Relation>,val replay:Boolean,val reentry:Boolean)
    fun interface Review { fun additional(point:N.Point):Additional }
    class Choice internal constructor(val request:Request,val frame:Frame,val boundary:A.Boundary,
        val point:N.Point,val required:Requirements) {
        val historyEvidence=NativeHistoryEvidence.assess(frame.capture.history)
        /** Unresolved actual replay/reentry evidence requires policy review.
         * Research diagnostic only, not a new product warning or prohibition. */
        val historyReviewRequired:Boolean get() {
            if(!historyEvidence.unresolvedGap)return false
            val target=point.phases.single{it.id==request.targetId}
            if(request.action in listOf(A.Action.RESTART,A.Action.REPEAT_LAST)&&target.kind==com.ateliertime.domain.PhaseKind.POSE)return true
            if(point.reentryRisk==null)return false
            val current=frame.capture.phases.single{frame.capture.clock.cursorMs in it.startSeconds*1000L until it.endSeconds*1000L}
            val through=point.phases.dropWhile{it.id!=request.targetId}.takeWhile{it.id!=current.id}
            return through.none{it.kind in listOf(com.ateliertime.domain.PhaseKind.SHORT_BREAK,com.ateliertime.domain.PhaseKind.SPECIAL_BREAK)&&it.durationSeconds>=300}
        }
    }
    data class Preview(val status:String,val choices:List<Choice>)
    data class Receipt(val choice:Choice,val accepted:Boolean,val acknowledged:Requirements)
    data class Intent(val choice:Choice,val nextScope:Scope,
        val historyPermit:NativeReviewAuthorization33.HistoryPermit?=null)
    interface Port {
        /** Action-specific eligibility and actual observations must be supplied by native owner. */
        fun capture(request:Request):Frame
        /** Must atomically compare exact state, sampled clock and eligibility, then apply once.
         * On false, absolutely no writes, history append or cues. */
        fun compareAndCommit(expected:Frame,intent:Intent):Boolean
    }
    data class Outcome(val status:String,val fresh:Preview?=null)
    internal fun requirements(p:N.Point,review:Review):Requirements {
        val extra=review.additional(p)
        require(extra.relations.all{r->p.report.structure.any{it.relation==r}})
        require(!extra.reentry||(p.reentryRisk?.excess?:0)>0)
        return Requirements(map(p.report.risk.filter{it.state=="NEW_OR_INCREASED"}.associate{it.id to it.after}),
            set(extra.relations),p.replayExcess>0,extra.reentry)
    }
    private fun frozen(p:N.Point)=p.copy(phases=list(p.phases),report=p.report.copy(
        risk=list(p.report.risk),structure=list(p.report.structure),removed=set(p.report.removed)))
    fun preview(frame:Frame,request:Request,review:Review):Preview = calculate(frame,request,review,null)
    /** Complete canonical zero-mode-loss duration profiles, all exposure
     * scopes. This is a research witness domain, not an approval or ranking. */
    internal fun exactProfiles(frame:Frame,request:Request,review:Review,batch:PlacementBatch35?=null):Preview =
        calculate(frame,request,review,null,topologyWinners=true,profileWinners=true,batch=batch)
    internal fun proofPreview(frame:Frame,request:Request,review:Review,audit:U.ClockAudit):Preview = calculate(frame,request,review,audit)
    internal fun scopedPreview(frame:Frame,request:Request,review:Review,scope:atelier.research.unified.ExactExposure33,
        preferred:Choice,profileWinners:Boolean=false,batch:PlacementBatch35?=null,cleanPrune:Boolean=false):Preview=calculate(frame,request,review,null,scope,preferred,
        topologyWinners=profileWinners,profileWinners=profileWinners,batch=batch,cleanPrune=cleanPrune)
    // Separate material refresh entry; the placement reference path still
    // requires the identical original capture, never a new clock sample.
    internal fun revalidateScopedProfile(frame:Frame,request:Request,review:Review,
        scope:atelier.research.unified.ExactExposure33,preferred:Choice):Preview {
        val old=preferred.frame
        if(preferred.request!=request||!old.sameState(frame)||old.capture.history!=frame.capture.history||
            frame.capture.clock.nowMs<old.capture.clock.nowMs||frame.capture.clock.cursorMs<old.capture.clock.cursorMs)
            return Preview("PROPOSAL_CHANGED",emptyList())
        if(java.lang.Boolean.getBoolean("atelier.research.materialTopologyRefresh")&&
            request.action in listOf(A.Action.NEXT,A.Action.RESTART)&&!scope.modeDeviation&&
            scope.key.increased.isEmpty()&&scope.key.unverified.isEmpty()&&
            (scope.key.relations.isEmpty()||
                java.lang.Boolean.getBoolean("atelier.research.replayDecisionResearch35")&&request.action==A.Action.RESTART&&
                review===constantScopeReview35&&preferred.required.replay&&preferred.required.risk.isEmpty()&&
                preferred.required.relations.isNotEmpty()&&!preferred.historyReviewRequired)&&
            frame.scope.risk.isEmpty()&&frame.scope.relations.isEmpty()){
            val start=Stage35SearchTiming.mark()
            val fast=calculate(frame,request,review,null,scope,preferred,topologyWinners=true,profileWinners=true,
                materialRefresh=true,materialTopology=preferred.point.phases)
            val material=fast.choices.filter{NativeReviewAuthorization33.sameMaterial(preferred,it)}.distinctBy{it.point to it.required}
            if(fast.status=="READY"&&material.size==1){
                if(java.lang.Boolean.getBoolean("atelier.research.materialTopologyRefreshVerify")){
                    val original=calculate(frame,request,review,null,scope,preferred,topologyWinners=true,profileWinners=true,materialRefresh=true)
                    if(original.status=="READY"||original.status=="NO_WITNESS_IN_DOMAIN"){
                        val matches=original.choices.filter{NativeReviewAuthorization33.sameMaterial(preferred,it)}.distinctBy{it.point to it.required}
                        check(matches.size==1&&matches.single().point==material.single().point&&matches.single().required==material.single().required)
                        Stage35SearchTiming.record("material_topology_shadow","action=${request.action},mode=${request.mode}","IDENTICAL",Stage35SearchTiming.mark(),1,1)
                    }else Stage35SearchTiming.record("material_topology_shadow","action=${request.action},mode=${request.mode}","LEGACY_"+original.status,Stage35SearchTiming.mark(),1,0)
                }
                Stage35SearchTiming.record("material_topology_refresh","action=${request.action},mode=${request.mode}","IDENTICAL_MATERIAL",start,1,1)
                return Preview("READY",list(material))
            }
            Stage35SearchTiming.record("material_topology_refresh","action=${request.action},mode=${request.mode}","FALLBACK_"+fast.status,start,0,0)
        }
        return calculate(frame,request,review,null,scope,preferred,topologyWinners=true,profileWinners=true,materialRefresh=true)
    }
    internal fun acceptedPreview(frame:Frame,request:Request,review:Review,scope:atelier.research.unified.ExactExposure33,
        topologyWinners:Boolean,profileWinners:Boolean=false,cleanPrune:Boolean=false,batch:PlacementBatch35?=null):Preview=calculate(frame,request,review,null,scope,acceptedOnly=true,topologyWinners=topologyWinners,profileWinners=profileWinners,cleanPrune=cleanPrune,batch=batch)
    internal fun compactCleanProof(frame:Frame,request:Request,review:Review):CompactCleanProof35?=
        compactFixedScope35(frame,request,review,false)
    /** Isolated research evidence ONLY. This returns a potentially consentable
     * fixed replay cohort, never an accepted/automatic route. */
    internal fun compactReplayProof35(frame:Frame,request:Request,review:Review):CompactCleanProof35?=
        compactFixedScope35(frame,request,review,true)
    private fun compactFixedScope35(frame:Frame,request:Request,review:Review,replayOnly:Boolean):CompactCleanProof35?{
        if(request.targetId !in frame.eligible||frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty()||
            request.policy!=U.Policy.MODE||request.stabilize)return null
        val b=A.prepare(frame.capture,request.action,request.targetId).boundary?:return null
        val scope=atelier.research.unified.ExactExposure33(emptySet(),emptySet(),emptySet(),false)
        if(replayOnly&&(request.action!=A.Action.RESTART||b.replayExcess<=0L))return null
        val current=frame.capture.phases.single{frame.capture.clock.cursorMs in it.startSeconds*1000L until it.endSeconds*1000L}
        val target=frame.capture.phases.single{it.id==request.targetId}
        if(replayOnly&&(current!=target||target.kind!=com.ateliertime.domain.PhaseKind.POSE))return null
        val expectedHistory=replayOnly&&NativeHistoryEvidence.assess(frame.capture.history).unresolvedGap
        fun choice(p:N.Point):Choice{val f=frozen(p);return Choice(request,frame,b,f,requirements(f,review))}
        fun accepted(p:N.Point):Boolean{val c=choice(p);val need=c.required
            if(need.risk.isNotEmpty()||need.relations.isNotEmpty()||need.reentry||need.replay!=replayOnly||
                p.replayExcess!=(if(replayOnly)b.replayExcess else 0L)||c.historyReviewRequired!=expectedHistory)return false
            if(request.action!=A.Action.REPEAT_LAST)return p.reentryRisk==null
            if(replayOnly||!java.lang.Boolean.getBoolean("atelier.research.compactRepeatLast35"))return false
            val reentry=p.phases.singleOrNull{it.id==current.id}?:return false
            val risk=p.reentryRisk?:return false
            return risk.beforeReentry==0L&&risk.afterReentry==reentry.durationSeconds.toLong()&&risk.excess==0L
        }
        var witnesses:List<Pair<U.Plan,N.Point>>?=null
        val r=N.solve(b,request.mode,request.risk,request.structure,request.policy,request.num,request.den,
            request.stabilize,request.budget,frame.scope.risk,frame.scope.relations,exactScope=scope,additionalScope=::accepted,
            topologyWinners=true,profileWinners=true,exactWitnesses={witnesses=it},cleanPrune=true,compactClean=true,compactReplayOnly=replayOnly)
        if(r.status!="COMPLETE"||witnesses==null)return null
        return CompactCleanProof35(request,frame,witnesses!!.map{(raw,p)->raw to choice(p)})
    }
    /** Fixed original workload report-only review. No arbitrary callback
     * can be substituted for this diagnostic: a review depending on actual
     * slot positions would invalidate the same-scope proof. NOT routed. */
    internal val constantScopeReview35=Review{p->Additional(
        p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),
        (p.reentryRisk?.excess?:0)>0)}
    internal fun compactConstantProof35(frame:Frame,request:Request):CompactConstantScope35?{
        if(request.targetId !in frame.eligible||request.action!=A.Action.RESTART||
            frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty()||request.policy!=U.Policy.MODE||
            request.stabilize||request.risk!=U.Risk.ANY||request.structure!=U.Structure.ANY)return null
        val b=A.prepare(frame.capture,request.action,request.targetId).boundary?:return null
        if(b.replayExcess<=0L)return null
        var witnesses:List<Pair<U.Plan,N.Point>>?=null
        val r=N.solve(b,request.mode,request.risk,request.structure,request.policy,request.num,request.den,
            request.stabilize,request.budget,frame.scope.risk,frame.scope.relations,
            topologyWinners=true,profileWinners=true,exactWitnesses={witnesses=it},compactClean=true,compactAllConstant=true)
        if(r.status!="COMPLETE"||witnesses==null)return null
        val values=witnesses!!.map{(raw,p)->
            val f=frozen(p);raw to Choice(request,frame,b,f,requirements(f,constantScopeReview35))
        }
        if(values.any{(_,c)->c.point.replayExcess!=b.replayExcess||!c.required.replay||
            c.required.reentry||c.point.reentryRisk!=null||c.point.topologyEvidence?.complete!=true||
            c.historyReviewRequired!=NativeHistoryEvidence.assess(frame.capture.history).unresolvedGap})return null
        return CompactConstantScope35(request,frame,values)
    }
    /** Complete exact-scope Remainder proof within the alternating qualifying-rest
     * slice. One profile per count, all Special slots precede its last regular.
     * No A scope can vary with slots; all C01/B, IDs and reentry risk are fixed
     * per profile. No relaxation of native receipt or history proof. */
    internal fun compactRemainderProof35(frame:Frame,request:Request,review:Review):CompactConstantScope35?{
        if(!java.lang.Boolean.getBoolean("atelier.research.compactRemainder35")||
            review!==constantScopeReview35||request.targetId !in frame.eligible||
            request.mode!=U.Mode.REMAINDER||request.action !in listOf(A.Action.NEXT,A.Action.REPEAT_LAST)||
            frame.scope.risk.isNotEmpty()||frame.scope.relations.isNotEmpty()||request.policy!=U.Policy.MODE||
            request.stabilize||request.risk!=U.Risk.ANY||request.structure!=U.Structure.ANY)return null
        val b=A.prepare(frame.capture,request.action,request.targetId).boundary?:return null
        if(b.replayExcess!=0L)return null
        val current=frame.capture.phases.single{frame.capture.clock.cursorMs in it.startSeconds*1000L until it.endSeconds*1000L}
        var witnesses:List<Pair<U.Plan,N.Point>>?=null
        val r=N.solve(b,request.mode,request.risk,request.structure,request.policy,request.num,request.den,
            request.stabilize,request.budget,frame.scope.risk,frame.scope.relations,
            topologyWinners=true,profileWinners=true,exactWitnesses={witnesses=it},compactClean=true,compactAllConstant=true)
        if(r.status!="COMPLETE"||witnesses==null)return null
        val values=witnesses!!.map{(raw,p)->
            val f=frozen(p);raw to Choice(request,frame,b,f,requirements(f,review))
        }
        for((_,c) in values){
            if(c.point.replayExcess!=0L||c.required.replay||c.historyReviewRequired||c.point.topologyEvidence?.complete!=true)return null
            if(request.action==A.Action.NEXT&&c.point.reentryRisk!=null)return null
            if(request.action==A.Action.REPEAT_LAST){
                val d=c.point.phases.singleOrNull{it.id==current.id}?.durationSeconds?.toLong()?:return null
                val rr=c.point.reentryRisk?:return null
                if(rr.beforeReentry!=0L||rr.afterReentry!=d||rr.excess!=maxOf(0L,d-1500L)||c.required.reentry!=(rr.excess>0L))return null
            }
        }
        return CompactConstantScope35(request,frame,values)
    }
    private fun calculate(frame:Frame,request:Request,review:Review,audit:U.ClockAudit?,
        scope:atelier.research.unified.ExactExposure33?=null,preferred:Choice?=null,acceptedOnly:Boolean=false,topologyWinners:Boolean=false,profileWinners:Boolean=false,materialRefresh:Boolean=false,batch:PlacementBatch35?=null,cleanPrune:Boolean=false,materialTopology:List<com.ateliertime.domain.SchedulePhase>?=null):Preview {
        if(request.targetId !in frame.eligible)return Preview("ELIGIBILITY_NOT_ESTABLISHED",emptyList())
        val prepared=A.prepare(frame.capture,request.action,request.targetId)
        val b=prepared.boundary?:return Preview(prepared.status.name,emptyList())
        require(preferred==null||(preferred.frame===frame||materialRefresh&&preferred.frame.sameState(frame))&&
            preferred.request.copy(policy=request.policy,stabilize=request.stabilize)==request)
        val extra:((N.Point)->Boolean)?=when{
            preferred!=null->{p->
                val need=requirements(p,review);val c=Choice(request,frame,b,p,need)
                need==preferred.required&&p.replayExcess==preferred.point.replayExcess&&
                    p.reentryRisk?.excess==preferred.point.reentryRisk?.excess&&c.historyReviewRequired==preferred.historyReviewRequired
            }
            acceptedOnly->{p->
                val need=requirements(p,review);val c=Choice(request,frame,b,p,need)
                need.risk.isEmpty()&&need.relations.isEmpty()&&!need.replay&&!need.reentry&&
                    p.replayExcess==0L&&(p.reentryRisk?.excess?:0L)==0L&&!c.historyReviewRequired
            }
            else->null
        }
        fun ready(points:List<N.Point>)=Preview(if(points.isEmpty())"NO_WITNESS_IN_DOMAIN" else "READY",list(points.map{p->
            val f=frozen(p);Choice(request,frame,b,f,requirements(f,review))}))
        // Request-local, exact zero-loss placement proof only. Refresh and
        // stabilization must always follow the original independent path.
        val reused=if(batch!=null&&scope!=null&&preferred!=null&&!materialRefresh&&!profileWinners&&!topologyWinners&&audit==null)
            batch.select(frame,request,review,scope,extra,preferred)else null
        if(reused!=null&&batch?.shadowRequired()==false)return ready(reused)
        val restricted=batch?.isAcceptedOnly()==true&&acceptedOnly&&cleanPrune&&scope!=null&&
            !scope.modeDeviation&&scope.key.increased.isEmpty()&&scope.key.unverified.isEmpty()&&scope.key.relations.isEmpty()
        val collect:((List<Pair<U.Plan,N.Point>>)->Unit)?=if(batch!=null&&(scope==null||restricted)&&profileWinners&&topologyWinners)
            { values->batch.install(frame,request,review,values.map{PlacementBatch35.Witness(it.first,it.second)},restricted) } else null
        val r=N.solve(b,request.mode,request.risk,request.structure,request.policy,request.num,request.den,
            request.stabilize,request.budget,frame.scope.risk,frame.scope.relations,audit,scope,extra,topologyWinners,profileWinners,collect,cleanPrune,materialTopology=materialTopology)
        // Do not present a truncated search as a complete choice set.
        val original=if(r.status!="COMPLETE")Preview(r.status,emptyList())else ready(r.points)
        if(reused!=null){
            val fast=ready(reused)
            // A legacy research SEARCH_LIMIT cannot be called equivalent
            // to a complete result. Fail the shadow gate instead of hiding it.
            check(original.status==fast.status&&original.choices.size==fast.choices.size&&
                original.choices.zip(fast.choices).all{(a,d)->a.request==d.request&&a.frame===d.frame&&
                    a.boundary==d.boundary&&a.point==d.point&&a.required==d.required&&a.historyReviewRequired==d.historyReviewRequired}){
                "placement batch mismatch request=$request legacy=${original.status}/${original.choices.size} batch=${fast.status}/${fast.choices.size}"
            }
            Stage35SearchTiming.record(if(batch?.isAcceptedOnly()==true)"clean_batch_shadow" else "batch_shadow","action=${request.action},mode=${request.mode}","IDENTICAL",Stage35SearchTiming.mark(),1,fast.choices.size)
            return fast
        }
        return original
    }
    internal fun nextScope(c:Choice):Scope {
        // Never inherit a removed exception or infer approval from a candidate.
        // Explicitly approved reduced exposure is scoped to its new value.
        val risk=c.point.report.risk.filter{it.state=="RETAINED_APPROVED"||c.required.risk[it.id]==it.after}
            .associate{it.id to it.after}
        val relations=c.point.report.structure.filter{it.state=="UNCHANGED_APPROVED"||it.relation in c.required.relations}
            .map{it.relation}.toSet()
        return Scope(risk,relations).frozen()
    }
    fun confirm(receipt:Receipt,port:Port,review:Review):Outcome {
        if(!receipt.accepted)return Outcome("CANCELLED")
        val old=receipt.choice
        if(old.historyReviewRequired)return Outcome("HISTORY_REVIEW_REQUIRED")
        if(receipt.acknowledged!=old.required)return Outcome("ACKNOWLEDGEMENT_MISMATCH")
        val live=port.capture(old.request)
        if(!old.frame.sameState(live))return Outcome("STATE_CHANGED",preview(live,old.request,review))
        if(live.capture.clock.nowMs<old.frame.capture.clock.nowMs||live.capture.clock.cursorMs<old.frame.capture.clock.cursorMs)
            return Outcome("CLOCK_CHANGED")
        val fresh=preview(live,old.request,review)
        if(fresh.status!="READY")return Outcome(fresh.status,fresh)
        val selected=fresh.choices.singleOrNull{it.point.stratum==old.point.stratum}
        // Exact research comparison, not a final UI materiality policy.
        // Clock alone may advance; if any displayed plan/risk/score evidence differs,
        // return the refreshed alternatives without making a choice for the user.
        if(selected==null||selected.point!=old.point||selected.required!=old.required||
            selected.boundary.targetCursorMs!=old.boundary.targetCursorMs||
            selected.boundary.correctedSeconds!=old.boundary.correctedSeconds)
            return Outcome("PROPOSAL_CHANGED",fresh)
        val intent=Intent(selected,nextScope(selected))
        return Outcome(if(port.compareAndCommit(live,intent))"COMMITTED_BY_PORT" else "CONCURRENT_CHANGE")
    }
}



