package atelier.research.unified

import atelier.research.consent.ScopedConsent as C

/**
 * Compile a captured, homogeneous editable segment into the mathematical
 * domain, using the existing ScopedConsent record definitions unchanged.
 * This is a stand-alone input adapter, not NativePreviewTransaction or a
 * replacement for NativeBoundaryAdapter. Guard unsupported boundary shapes
 * rather than report them infeasible, change an approval, or enter search.
 */
internal object Phase4AReceipt {
    data class ExactReceipt(
        val risk:Set<C.RiskChange>,val relations:Set<C.RelationChange>,
        // This engine is the exact selected-ending slice only. Other
        // deviation/replay/history receipt fields remain native-owned.
        val selectedEndingExact:Boolean,val requiringNativeBoundary:Boolean
    )
    data class Request(
        val input:Phase4AClosedModel.Input,
        val before:List<C.Phase>,val protectedHead:List<C.Phase>,val protectedFoot:List<C.Phase>,
        val allWorkIds:List<String>,val allRestIds:Map<Int,String>,
        val countRange:IntRange,val fixedWork:Map<String,Long> = emptyMap(),
        val fixedOrdinarySlots:Set<Int> = emptySet(),
        val approvedRisk:Map<String,Long>,val approvedRelations:Set<C.Relation>,
        val receipt:ExactReceipt
    )
    sealed class Compiled {
        data class Ready(val domain:Phase4AClosedModel.Domain,val request:Request):Compiled()
        data class NotRepresented(val reason:String):Compiled()
    }
    private fun bad(reason:String)=Compiled.NotRepresented(reason)
    fun compile(q:Request):Compiled {
        val i=q.input
        if(i.endingGridSeconds!=1)return bad("The selected legacy grid is outside the proven second-grid extraction")
        if(!q.receipt.selectedEndingExact||q.receipt.requiringNativeBoundary)
            return bad("Native ending deviation, replay or history boundary is not compiled in this adapter")
        if(q.protectedFoot.any{it.planned&&it.kind==C.Kind.POSE})
            return bad("The protected post-segment work requires its own prefix receipt equations")
        if(q.protectedHead.any{!it.planned}||q.protectedFoot.any{!it.planned})
            return bad("Actual-only history must remain separate from planned receipt")
        if(q.input.maxCount==0)return bad("Fixed-only or zero-adjustable native boundary")
        require(q.allWorkIds.size==i.maxCount)
        require(q.allRestIds.keys==(i.firstSlot until i.maxCount).toSet())
        val ids=q.allWorkIds+q.allRestIds.values+i.specials.map{it.id}+(q.protectedHead+q.protectedFoot).map{it.id}
        require(ids.distinct().size==ids.size)
        require(q.fixedWork.keys.all{it in q.allWorkIds}&&q.fixedWork.values.all{it>=60})
        require(q.fixedOrdinarySlots.all{it in q.allRestIds})
        val knownProtected=(q.protectedHead+q.protectedFoot).filter{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR}.map{it.seconds}
        require(i.protectedRegular==knownProtected)
        val old=C.exposure(q.before)
        val beforeRelations=C.relations(q.before,i.nominal)
        val wantedRisk=q.receipt.risk.associateBy{it.id}
        val wantedRelations=q.receipt.relations.associateBy{it.relation.key}
        require(wantedRisk.size==q.receipt.risk.size&&wantedRelations.size==q.receipt.relations.size)
        require(q.approvedRisk.values.all{it>=0})
        fun riskState(id:String,v:Long):String=when {
            v>(old[id]?:0L)->"NEW_OR_INCREASED"
            v<=(q.approvedRisk[id]?:0L)->"RETAINED_APPROVED"
            else->"RETAINED_UNVERIFIED"
        }
        fun relationState(r:C.Relation):String=when{
            r.key !in beforeRelations->"NEW"
            beforeRelations[r.key]!=r->"CHANGED"
            r in q.approvedRelations->"UNCHANGED_APPROVED"
            else->"UNCHANGED_UNVERIFIED"
        }
        val d=Phase4AClosedModel.Domain(i)
        val a=d.a
        if(q.countRange.isEmpty())d.requireCondition(d.constant(a.False))
        else d.requireCondition(d.constant(a.and(a.number(q.countRange.first).le(d.n),d.n.le(a.number(q.countRange.last)))))
        val usedRisk=hashSetOf<String>()
        val usedRelations=hashSetOf<C.Key>()
        fun riskRecord(id:String):Long? {
            val r=wantedRisk[id]?:return null
            usedRisk+=id
            if(r.after<=0||r.before!=(old[id]?:0L)||r.state!=riskState(id,r.after)||
                r.state=="RETAINED_APPROVED")d.requireCondition(d.constant(a.False))
            return r.after
        }
        fun record(key:C.Key):Pair<C.Relation?,Boolean>{
            val required=wantedRelations[key]
            if(required!=null){
                usedRelations+=key
                if(required.relation.nominal!=i.nominal||required.state!=relationState(required.relation)||
                    required.state=="UNCHANGED_APPROVED")d.requireCondition(d.constant(a.False))
                return required.relation to true
            }
            // A legacy approval is only retained when the exact old relation
            // (both IDs, both lengths, nominal) is actually unchanged.
            val r=beforeRelations[key]
            return (if(r!=null&&r in q.approvedRelations)r else null) to false
        }
        fun fixedRisk(id:String,value:Long) {
            val wanted=riskRecord(id)
            val valid=if(wanted!=null)value==wanted else value<=minOf(old[id]?:0L,q.approvedRisk[id]?:0L)
            d.requireCondition(d.constant(a.literal(valid)))
        }
        fun fixedRelation(r:C.Relation){
            val(rec,_)=record(r.key);d.requireCondition(d.constant(a.literal(rec==r)))
        }
        C.exposure(q.protectedHead).forEach(::fixedRisk)
        C.relations(q.protectedHead+q.protectedFoot,i.nominal).values.forEach(::fixedRelation)
        var head=0L
        for(phase in q.protectedHead)when(phase.kind){
            C.Kind.POSE->head=Math.addExact(head,phase.seconds)
            C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK->if(phase.seconds>=300)head=0
            else->Unit
        }
        val workPos=q.allWorkIds.withIndex().associate{it.value to it.index+1}
        for((id,len) in q.fixedWork) {
            val h=workPos.getValue(id)
            d.requireCondition(d.and(d.activePose(h),d.durationEq(h,len)))
        }
        for(r in q.fixedOrdinarySlots){
            d.requireCondition(d.activePose(r+1))
            for(s in i.specials.indices)d.forbidSlot(s+1,r)
        }
        // Exact receipt at each possible identity coordinate, not at each
        // possible lesson. IDs are supplied by the pre-existing namespace.
        for((index,id) in q.allWorkIds.withIndex()){
            val h=index+1
            val wanted=riskRecord(id)
            if(wanted!=null)d.requireCondition(d.activePose(h))
            d.capAtPose(h,head,wanted?:minOf(old[id]?:0L,q.approvedRisk[id]?:0L),wanted!=null)
            for(j in h+1..i.maxCount){
                val key=C.Key('B',id,q.allWorkIds[j-1]);val(r,required)=record(key)
                d.relationB(h,j,r,required)
            }
            for((s,special) in i.specials.withIndex()){
                val key=C.Key('A',id,special.id);val(r,required)=record(key)
                d.relationA(h,s+1,r,required)
            }
        }
        // Cross-boundary A/B facts are exact, not discarded when the
        // shortened portion lies in a protected prefix or a Special in the
        // protected suffix. The prefix remains an immutable sequence.
        val shortHead=q.protectedHead.filter{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR&&it.seconds<i.nominal}
        for(s in shortHead){
            for((index,id) in q.allWorkIds.withIndex()){
                val h=index+1;val key=C.Key('B',s.id,id);val(r,required)=record(key)
                val occurs=d.and(d.activePose(h),d.durationGe(h,i.nominal))
                val matches=if(r!=null&&r.shortSeconds==s.seconds)d.durationEq(h,r.laterSeconds)else d.constant(a.False)
                d.requireCondition(d.implies(occurs,matches))
                if(required)d.requireCondition(d.and(occurs,matches))
            }
            for(special in i.specials.filter{it.genuine})
                fixedRelation(C.Relation(C.Key('A',s.id,special.id),s.seconds,special.seconds,i.nominal))
        }
        for(special in q.protectedFoot.filter{it.kind==C.Kind.SPECIAL_BREAK&&it.genuine}){
            for((index,id) in q.allWorkIds.withIndex()){
                val h=index+1;val key=C.Key('A',id,special.id);val(r,required)=record(key)
                val occurs=d.and(d.activePose(h),d.not(d.durationGe(h,i.nominal)))
                val matches=if(r!=null&&r.laterSeconds==special.seconds)d.durationEq(h,r.shortSeconds)else d.constant(a.False)
                d.requireCondition(d.implies(occurs,matches))
                if(required)d.requireCondition(d.and(occurs,matches))
            }
        }
        // Never ignore a requested record belonging to an uncompiled ID.
        if(usedRisk!=wantedRisk.keys||usedRelations!=wantedRelations.keys)
            return bad("Receipt contains an identity/relation outside the compiled segment")
        return Compiled.Ready(d,q)
    }

    /** Materialize a caller-selected tied profile and placement exactly once.
     * This does not select between ties or approve a request; the old
     * receipt comparator is reused for the final exact representation. */
    fun materialize(q:Request,score:Phase4AClosedModel.Domain.Result,n:Int,t:Int,slots:List<Int>):List<C.Phase> {
        require(score.domain.input==q.input && score.containsProfile(n,t))
        val i=q.input
        require(slots.size==i.specials.size&&slots.zipWithNext().all{(a,b)->a<b}&&slots.all{it in i.firstSlot until n})
        val graph=score.domain.closedGraph(n,t)
        val truth=BooleanArray(graph.size);truth[graph.top]=true
        for((idx,slot) in slots.withIndex())for(j in i.firstSlot until i.maxCount){
            val node=graph.nodeAt(j,idx+1)
            if(node!=graph.bottom&&node!=graph.top)truth[node]=j>=slot
        }
        require(graph.implications.all{(u,v)->!truth[u]||truth[v]})
        val assigned=i.specials.zip(slots).associate{(s,j)->j to s}
        val durations=score.durations(n,t)
        fun rest(j:Int):C.Phase {
            val s=assigned[j]
            if(s!=null){
                require(s.allowedSlots?.contains(j)!=false&&j !in q.fixedOrdinarySlots)
                return C.Phase(s.id,C.Kind.SPECIAL_BREAK,s.seconds,genuine=s.genuine)
            }
            return C.Phase(q.allRestIds.getValue(j),C.Kind.SHORT_BREAK,i.ordinary)
        }
        val flexible=buildList {
            if(i.leadingRest)add(rest(0))
            for(h in 1..n){
                add(C.Phase(q.allWorkIds[h-1],C.Kind.POSE,durations[h-1],C.Source.REGULAR))
                if(h<n)add(rest(h))
            }
        }
        require(flexible.sumOf{it.seconds}==i.flexibleSeconds)
        require(q.fixedWork.all{(id,d)->flexible.any{it.id==id&&it.seconds==d}})
        require(q.fixedOrdinarySlots.all{q.allRestIds[it] in flexible.map{p->p.id}})
        val after=q.protectedHead+flexible+q.protectedFoot
        // This is a runtime consistency guard, not a test or a new gate.
        val report=C.compare(q.before,after,i.nominal,q.approvedRisk,q.approvedRelations)
        require(report.risk.filter{it.state!="RETAINED_APPROVED"}.toSet()==q.receipt.risk)
        require(report.structure.filter{it.state!="UNCHANGED_APPROVED"}.toSet()==q.receipt.relations)
        return after
    }
}
