package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Placement4A as P

/** §9 only. No dependency on an existing application/legacy version.
 * These are exact policy relations, not an added optimization stage. */
internal object Decisions4A {
    data class Slice(val key:String,val boundary:R.Boundary,val balance:P.Coordinates)
    data class Winner(val slice:Slice,val solution:ClosedExtraction4A.Solution?,val fixed:R.Domain.Fixed?)
    /** Rank results are created independently by the selected strategy. */
    sealed interface Ranked {
        val winners:List<Winner>
        val numerator:Z
        val denominator:Z
        val quality:Boolean
        val nominalPrefix:Int?
    }
    sealed class Optimize {
        data class Ready(override val winners:List<Winner>,override val numerator:Z,override val denominator:Z,override val quality:Boolean,
            val domainSlices:List<Slice>):Optimize(),Ranked {
            override val nominalPrefix:Int? get()=null
        }
        data class Empty(val reason:String):Optimize()
        data class OutsideExactExtraction(val reason:String):Optimize()
    }
    private fun sameReceipt(slices:List<Slice>){
        require(slices.map{it.key}.distinct().size==slices.size)
        val q=slices.firstOrNull()?.boundary?:return
        require(slices.all{it.boundary.receipt==q.receipt&&it.boundary.before==q.before&&
            it.boundary.approvedRisk==q.approvedRisk&&it.boundary.approvedRelations==q.approvedRelations&&
            it.boundary.budget.nominal==q.budget.nominal&&it.boundary.ending==q.ending})
    }
    /** The list is legal boundary shapes supplied by the caller, not
     * generated counts/tails/locations or individual lesson plans. */
    fun optimize(slices:List<Slice>):Optimize {
        sameReceipt(slices)
        var best:Z?=null;var denom=Z.ONE;var quality=false
        val winners=mutableListOf<Winner>()
        for(s in slices){
            val w=when(val d=R.compile(s.boundary)){
                is R.Domain.Alternating->Winner(s,d.model.optimize()?:continue,null)
                is R.Domain.Fixed->Winner(s,null,d)
                is R.Domain.Empty->continue
                is R.Domain.OutsideExactExtraction->return Optimize.OutsideExactExtraction(d.reason)
            }
            val v=w.solution?.utility?:requireNotNull(w.fixed).score
            val den=w.solution?.model?.denominator?:requireNotNull(w.fixed).denominator
            val q=w.solution?.quality?:true
            val old=best
            val cmp=if(old==null)1 else if(q!=quality){if(q)1 else -1}else (v*denom).compareTo(old*den)
            if(cmp>0){winners.clear();best=v;denom=den;quality=q}
            if(cmp>=0)winners+=w
        }
        return best?.let{Optimize.Ready(winners.toList(),it,denom,quality,slices.toList())}?:Optimize.Empty("No exact receipt witness")
    }
    sealed class Preserve {
        data class Ready(override val winners:List<Winner>,override val numerator:Z,override val denominator:Z,
            override val quality:Boolean,override val nominalPrefix:Int,val excludedIds:Set<String>):Preserve(),Ranked
        data class Empty(val reason:String):Preserve()
        data class OutsideExactExtraction(val reason:String):Preserve()
    }
    /** Same eligibility and ending quality, independent lexicographic
     * preference (ell,U) on the complete legal domain. No call to Optimize.
     * The prefix exclusions match the existing StructuralFrontier rule. */
    fun preserve(slices:List<Slice>,context:StructuralFrontier4A.Context):Preserve{
        sameReceipt(slices)
        var best:Z?=null;var denom=Z.ONE;var quality=false;var prefix=0
        val winners=mutableListOf<Winner>()
        val excluded=context.prefixExcludedIds+context.begunResumeIds
        fun included(id:String)=id !in excluded
        for(s in slices){
            val q=s.boundary
            fun fixedNominal(ps:List<R.Phase>)=ps.filter{it.regular&&it.utilityIncluded&&included(it.id)}
                .map{it.seconds==q.budget.nominal}
            val d=R.compile(q)
            val w:Winner;val ell:Int
            when(d){
                is R.Domain.Fixed->{w=Winner(s,null,d);ell=fixedNominal(d.phases).takeWhile{it}.size}
                is R.Domain.Alternating->{
                    val model=d.model
                    val result=if(q.workEndIds.isEmpty()){
                        val ids=q.workIds.take(model.N).mapIndexedNotNull{i,id->(i+1).takeIf{included(id)}}
                        model.preserve(fixedNominal(q.head),ids,fixedNominal(q.foot))
                    }else{
                        val roles=q.workRoles(model.N)
                        // If every active regular role is included, the original
                        // verified positional prefix threshold remains identical.
                        if(roles.all{included(it.id)})model.preserve(fixedNominal(q.head),(1..model.N).toList(),fixedNominal(q.foot))
                        else model.preserveRoles(fixedNominal(q.head),roles.filter{included(it.id)},fixedNominal(q.foot))
                    }?:continue
                    ell=result.prefix;w=Winner(s,result.solution,null)
                }
                is R.Domain.Empty->continue
                is R.Domain.OutsideExactExtraction->return Preserve.OutsideExactExtraction(d.reason)
            }
            val v=w.solution?.utility?:requireNotNull(w.fixed).score
            val den=w.solution?.model?.denominator?:requireNotNull(w.fixed).denominator
            val qual=w.solution?.quality?:true
            val old=best
            val cmp=when{
                old==null->1
                qual!=quality->if(qual)1 else -1
                ell!=prefix->ell.compareTo(prefix)
                else->(v*denom).compareTo(old*den)
            }
            if(cmp>0){winners.clear();best=v;denom=den;quality=qual;prefix=ell}
            if(cmp>=0)winners+=w
        }
        return best?.let{Preserve.Ready(winners.toList(),it,denom,quality,prefix,excluded.toSet())}?:Preserve.Empty("No exact receipt witness")
    }
    data class Edits(val addedRegular:Set<String>,val removedRegular:Set<String>,
        val addedOrdinary:Set<String>,val removedOrdinary:Set<String>){
        fun subsetOf(other:Edits)=other.addedRegular.containsAll(addedRegular)&&
            other.removedRegular.containsAll(removedRegular)&&other.addedOrdinary.containsAll(addedOrdinary)&&
            other.removedOrdinary.containsAll(removedOrdinary)
    }
    data class Structure(val nominalCount:Int,val single:Int,val ordinarySlots:Int,val edits:Edits?)
    fun sameStructure(a:Structure,b:Structure)=a.nominalCount==b.nominalCount&&a.single==b.single&&
        if(a.edits==null&&b.edits==null)a.ordinarySlots==b.ordinarySlots else a.edits!=null&&a.edits==b.edits
    /** Exact nondominance comparison of §9; no cross-structure weight. */
    fun dominates(a:Structure,b:Structure):Boolean{
        if(a.nominalCount<b.nominalCount||a.single>b.single)return false
        if(a.edits==null&&b.edits==null){
            if(a.nominalCount==b.nominalCount&&a.ordinarySlots>b.ordinarySlots)return false
        }else if(a.edits==null||b.edits==null||!a.edits.subsetOf(b.edits))return false
        return !sameStructure(a,b)
    }
    /** Complete §9 nomination directly from the closed optimal relation,
     * not a boolean certificate supplied by a caller. */
    fun nominate(ranked:Ranked,context:StructuralFrontier4A.Context):StructuralFrontier4A.Result{
        if(ranked is Preserve.Ready)require(ranked.excludedIds==context.prefixExcludedIds+context.begunResumeIds)
        return StructuralFrontier4A.resolve(ranked,context)
    }
    private fun compare(a:List<M.Ratio>,b:List<M.Ratio>):Int{
        require(a.size==b.size)
        for(k in a.indices){val v=a[k].compareTo(b[k]);if(v!=0)return v}
        return 0
    }
    data class References(val all:List<Pair<Slice,P.Outcome>>,val complete:Boolean,val reason:String)
    fun independentReference(slices:List<Slice>):References {
        sameReceipt(slices)
        require(slices.map{it.balance.context}.distinct().size<=1)
        var rank:List<M.Ratio>?=null;val winners=mutableListOf<Pair<Slice,P.Outcome>>()
        for(s in slices){
            val v=P.reference(s.boundary,s.balance)
            val score=when(v){
                is P.Outcome.Ready->v.relation.objective()
                is P.Outcome.Fixed->if(s.balance.context==P.Context.RUNTIME)listOf(v.total.net,v.total.joint)else listOf(v.total.gross)
                is P.Outcome.Empty->continue
                is P.Outcome.OutsideExactExtraction->return References(emptyList(),false,v.reason)
            }
            val cmp=rank?.let{compare(score,it)}?:-1
            if(cmp<0){winners.clear();rank=score}
            if(cmp<=0)winners+=s to v
        }
        return References(winners.toList(),winners.isNotEmpty(),if(winners.isEmpty())"No comparable reference" else "Exact optimal reference relation")
    }
    fun above8pp(a:M.Ratio,r:M.Ratio)=M.z(100)*(a.n*r.d-r.n*a.d)>M.z(8)*a.d*r.d
    private fun above(n:M.Balance,r:M.Balance,runtime:Boolean)=above8pp(n.gross,r.gross)||runtime&&above8pp(n.net,r.net)
    fun decision(nominal:P.Nominal,references:References):P.Decision {
        if(!nominal.automatic||nominal.perOrdinal.isEmpty())return P.Decision.NOT_APPLICABLE
        if(!nominal.comparable||!references.complete)return P.Decision.REVIEW
        val decisions=references.all.map{(s,v)->when(v){
            is P.Outcome.Ready->v.relation.decision(nominal)
            is P.Outcome.Fixed->{
                if(nominal.perOrdinal.keys!=v.perOrdinal.keys)P.Decision.REVIEW
                else {
                    val runtime=s.balance.context==P.Context.RUNTIME
                    if(above(nominal.total,v.total,runtime)||v.perOrdinal.any{(o,r)->above(nominal.perOrdinal.getValue(o),r,runtime)})
                        P.Decision.PRESENT_ALTERNATIVES else P.Decision.KEEP_NOMINAL
                }
            }
            else->P.Decision.REVIEW
        }}.distinct()
        return decisions.singleOrNull()?:P.Decision.REVIEW
    }
    /** Only the inclusive shift trigger and bounds explicitly present
     * in the approved mathematical model, §9. The original native
     * eligibility/scope is an input; no lookup or old-version recreation. */
    fun shiftTrigger(eligible:Boolean,shift:Z,nominal:Long,scale:Long)=
        eligible&&M.z(5)*shift>=M.z(6000).min(M.z(4)*M.z(nominal))*M.z(scale)
    fun withinBand(value:M.Ratio,reference:M.Ratio,pp:Int):Boolean=
        M.z(100)*(value.n*reference.d-reference.n*value.d)<=M.z(pp)*value.d*reference.d
    fun stabilizationAllowed(eligible:Boolean,unchangedQuality:Boolean,nonincreasedRisk:Boolean,
        raw:M.Balance,jointReference:M.Balance,candidate:M.Balance,rawShift:Z,newShift:Z)=
        eligible&&unchangedQuality&&nonincreasedRisk&&newShift<rawShift&&
            withinBand(candidate.net,raw.net,4)&&withinBand(candidate.gross,raw.gross,4)&&
            withinBand(candidate.joint,jointReference.joint,8)
}

