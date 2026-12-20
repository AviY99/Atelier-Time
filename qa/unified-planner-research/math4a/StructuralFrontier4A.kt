package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.ExactAlgebra4A.Integer as I
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.math4a.Placement4A as P
import atelier.research.math4a.Decisions4A as D

/**
 * Section 9 / accumulated derivation 8d(d), exactly:
 *
 * J(K) = exists y [O(y) and K(y)=K]
 * Pres(x) = E(x) and J(K(x)) and not exists y [E(y) and K(y)=K(x)
 *                  and (ell(y),U(y)) >lex (ell(x),U(x))]
 * F(x) = A(x) and not exists y [A(y) and dominates(y,x)].
 *
 * The second witness is bound in those predicates only. No candidates are
 * listed. Counts/utility are already solved by the n-only §8.5 extractor;
 * the only additional symbolic coordinates are the original structural
 * key (boundary, n, ordered Special slots) and its scalar tail. Durations,
 * edits, phase identities/order and all scores are derived expressions,
 * never separate search variables. No generic allocation projection.
 */
internal object StructuralFrontier4A {
    enum class Strategy { OPTIMIZE, PRESERVE }
    enum class Status { SELECTED, REVIEW, EMPTY }
    /** Immutable boundary facts in the approved comparison domain.
     * Metadata tokens are canonical source/opening-group/ordinal facts,
     * not rankings. A begun Resume is excluded from ell and its full
     * planned duration is included in K. Ordinary opening-group breaks
     * are excluded from ordinary topology edits. */
    data class Context(
        val freshEditor:Boolean,
        val automaticPlacement:Boolean,
        val prefixExcludedIds:Set<String> = emptySet(),
        val begunResumeIds:Set<String> = emptySet(),
        val ordinaryExcludedIds:Set<String> = emptySet(),
        val metadataBySlice:Map<String,Map<String,String>> = emptyMap(),
        val previousSlots:Map<String,Int> = emptyMap(),
        val fixedSlotsBySlice:Map<String,Map<String,Int>> = emptyMap()
    )
    data class Witness(val sliceKey:String,val count:Int,val tail:Int,val slots:List<Int>)
    data class Result(val status:Status,val reason:String,val relation:Relation,val selected:Witness?=null,val selectedPhases:List<R.Phase>?=null)

    private data class Field(val offset:Int,val width:Int)
    private class Layout(val sliceWidth:Int,val scalarWidth:Int,val specialCount:Int){
        val size=sliceWidth+scalarWidth*(2+specialCount)
        fun slice(base:Int)=Field(base,sliceWidth)
        fun count(base:Int)=Field(base+sliceWidth,scalarWidth)
        fun tail(base:Int)=Field(base+sliceWidth+scalarWidth,scalarWidth)
        fun slot(base:Int,i:Int)=Field(base+sliceWidth+scalarWidth*(2+i),scalarWidth)
        fun bits()=(0 until size)
    }
    private data class PhaseExpr(val present:Int,val pos:I,val seconds:I,val signature:I,
        val regular:Int,val ordinary:Int,val pose:Int)
    private data class RatioExpr(val num:I,val den:I)
    private data class Side(val eligible:Int,val optimized:Int,val utility:I,val ell:I,
        val nominal:I,val single:I,val ordinary:I,val regularWork:I,
        val phases:Map<String,PhaseExpr>,val edits:Map<Pair<String,Int>,Int>)
    private data class PlacementScore(val net:RatioExpr,val gross:RatioExpr,val slots:Map<String,I>)
    private data class PendingPlacement(val chosen:Int,val compute:(Int)->PlacementScore)
    private class Builder(val optimum:D.Optimize.Ready,val context:Context){
        data class Branch(val slice:D.Slice,val domain:R.Domain)
        // Keep the entire original E(c,z), not only slices containing an
        // Optimize winner: Preserve can share K across boundary shapes.
        private fun fixedRegular(q:R.Boundary)=(q.head+q.foot).count{it.regular}
        // K preserves every phase identity/signature/presence. Therefore
        // the total regular count is invariant under equality of K, even
        // across boundary slices. If all Optimize winners have the same
        // proven total count, substitute that count in every compatible
        // slice. This is not a new eligibility criterion.
        private val winnerTotals=optimum.winners.map{w->
            w.fixed?.phases?.count{it.regular}?:w.solution?.uniqueCount?.let{it+fixedRegular(w.slice.boundary)}
        }
        private val commonTotal=winnerTotals.firstOrNull()?.takeIf{k->winnerTotals.all{it==k}}
        val branches=optimum.domainSlices.mapNotNull{s->
            val q=s.boundary
            val input=if(commonTotal==null)q else{
                val flexible=commonTotal-fixedRegular(q)
                if(flexible !in q.countRange)return@mapNotNull null
                q.copy(countRange=flexible..flexible)
            }
            when(val domain=R.compile(input,true)){
                is R.Domain.Empty->null
                is R.Domain.OutsideExactExtraction->error("Original exact domain not represented: "+domain.reason)
                else->Branch(s,domain)
            }
        }
        val bound=branches.maxOf{(it.domain as? R.Domain.Alternating)?.model?.N?:0}
        val width=maxOf(1,Z.valueOf(bound.toLong()).bitLength())
        val layout=Layout(maxOf(1,Z.valueOf((branches.size-1).toLong()).bitLength()),width,
            branches.maxOf{it.slice.boundary.budget.specials.size})
        val a=ExactAlgebra4A(0,structuralBits=Math.multiplyExact(2,layout.size))
        val zero=a.number(0);val one=a.number(1)
        // Isomorphic coordinate permutation: x_i=2i, y_i=2i+1.
        // Corresponding bits are adjacent for exact two-side equality.
        // A comparison is unchanged, but its ordered graph can be far smaller.
        private fun xIndex(i:Int)=2*i
        val yRange=1 until 2*layout.size step 2
        val xRange=0 until 2*layout.size step 2
        val ids=branches.flatMap{w->val q=w.slice.boundary
            val N=(w.domain as? R.Domain.Alternating)?.model?.N?:0
            val ordinaryMax=(N-1+q.budget.lead-q.budget.specials.size).coerceAtLeast(0)
            q.workIds.take(N)+q.ordinaryIdsByRank.take(ordinaryMax)+q.budget.specials.map{it.id}+
                (q.head+q.foot+q.before).map{it.id}
        }.distinct()
        private val signatureCodes=linkedMapOf<String,Int>()
        private val pendingPlacement=mutableListOf<PendingPlacement>()
        val first=branches.first().slice
        val runtime=first.balance.context==P.Context.RUNTIME
        val scoring=first.balance.ordinals
        val ordinals=scoring.entries.sortedBy{it.value}.map{it.key}
        init{
            require(branches.isNotEmpty())
            require(branches.all{it.slice.balance.context==first.balance.context&&it.slice.balance.ordinals==scoring&&
                it.slice.boundary.before==first.boundary.before&&it.slice.boundary.receipt==first.boundary.receipt})
            require(!context.freshEditor||!runtime)
        }
        private fun field(f:Field)=a.unsigned(xIndex(f.offset),f.width,stride=2)
        private fun eq(x:I,y:I)=x.equal(y)
        private fun implies(x:Int,y:Int)=a.or(a.not(x),y)
        private fun select(p:Int,x:I,y:I)=a.choose(p,x,y)
        private fun sum(xs:Iterable<I>)=xs.fold(zero){s,v->s+v}
        private fun code(slice:D.Slice,id:String,kind:M.PhaseKind,regular:Boolean,genuine:Boolean,ordinal:Int?):I{
            val meta=context.metadataBySlice[slice.key]?.get(id).orEmpty()
            val name=listOf(kind.name,regular.toString(),genuine.toString(),ordinal?.toString().orEmpty(),meta).joinToString("|")
            return a.number(signatureCodes.getOrPut(name){signatureCodes.size+1})
        }
        private fun emptyPhase()=PhaseExpr(a.no,zero,zero,zero,a.no,a.no,a.no)
        private fun choosePhase(g:Int,x:PhaseExpr,y:PhaseExpr)=PhaseExpr(a.ifThen(g,x.present,y.present),
            select(g,x.pos,y.pos),select(g,x.seconds,y.seconds),select(g,x.signature,y.signature),
            a.ifThen(g,x.regular,y.regular),a.ifThen(g,x.ordinary,y.ordinary),a.ifThen(g,x.pose,y.pose))
        private fun chooseRatio(g:Int,x:RatioExpr,y:RatioExpr)=RatioExpr(select(g,x.num,y.num),select(g,x.den,y.den))
        private fun ratioZero()=RatioExpr(zero,one)
        /** Build x from the already approved implication graph and its
         * original scalar formula. This loop is over supplied boundary
         * shapes/identity coordinates, never over feasible values. */
        fun xSide():Side{
            val selector=field(layout.slice(0));val n=field(layout.count(0));val tail=field(layout.tail(0))
            val slots=List(layout.specialCount){field(layout.slot(0,it))}
            var eligible=a.no;var optimized=a.no;var utility=zero;var ell=zero;var nominal=zero;var single=zero
            var ordinary=zero;var regularWork=zero
            val phases=ids.associateWith{emptyPhase()}.toMutableMap()
            check(pendingPlacement.isEmpty())
            for((index,winner) in branches.withIndex()){
                val slice=winner.slice;val q=slice.boundary;val b=q.budget;val c=slice.balance
                val chosen=selector.equal(a.number(index))
                val p=linkedMapOf<String,PhaseExpr>()
                val fixed=winner.domain as? R.Domain.Fixed
                val Pn=a.number(b.nominal)
                var valid=chosen
                val workDurations=mutableListOf<Pair<String,Pair<Int,I>>>()
                val branchUtility:I
                val branchQuality:Int
                val flexSize:I
                var flexWork=zero;var flexN=zero;var flexNominal=zero
                var prefixWork:(I,Int)->I={_,_->zero}
                fun phase(id:String,kind:M.PhaseKind,regular:Boolean,genuine:Boolean,ordinal:Int?,present:Int,pos:I,seconds:I){
                    require(id !in p)
                    p[id]=PhaseExpr(present,pos,seconds,code(slice,id,kind,regular,genuine,ordinal),
                        if(regular)present else a.no,
                        if(kind==M.PhaseKind.ORDINARY_REST&&id !in context.ordinaryExcludedIds)present else a.no,
                        if(kind==M.PhaseKind.POSE)present else a.no)
                }
                fun protected(x:R.Phase,pos:I){
                    phase(x.id,x.kind,x.regular,x.genuine,c.ordinals[x.id],a.yes,pos,a.number(x.seconds))
                    if(x.regular&&x.utilityIncluded)workDurations+=x.id to (a.yes to a.number(x.seconds))
                }
                q.head.forEachIndexed{i,v->protected(v,a.number(i))}
                if(fixed!=null){
                    valid=a.all(listOf(valid,n.equal(zero),tail.equal(zero))+slots.map{it.equal(zero)})
                    branchUtility=a.number(fixed.score);branchQuality=a.yes;flexSize=zero
                }else{
                    // Existing 8c/8d relation, lifted, not rederived.
                    val d=(winner.domain as? R.Domain.Alternating)?.model
                        ?:error("Winning boundary not represented in the exact receipt")
                    val local=d.a
                    val localWidth=Z.valueOf(d.N.toLong()).bitLength()
                    val mapping=IntArray(local.variableCount){i->
                        if(i<localWidth)a.variable(xIndex(layout.count(0).offset+i))
                        else a.variable(xIndex(layout.tail(0).offset+i-localWidth))
                    }
                    val lift=a.translate(local,mapping)
                    val t=local.referenceTail
                    val slotDomain=mutableListOf<Int>()
                    for(i in slots.indices){
                        if(i<d.m){
                            slotDomain+=a.number(d.firstSlot).atMost(slots[i])
                            slotDomain+=slots[i].less(n)
                            if(i>0)slotDomain+=slots[i-1].less(slots[i])
                        }else slotDomain+=slots[i].equal(zero)
                    }
                    valid=a.all(listOf(valid,n.atMost(a.number(d.N)),tail.atMost(n),lift.predicate(d.scalarLegal(t)))+slotDomain)
                    // X(j,i) has the direct truth expression j_i<=j.
                    val X=MutableList(d.size){a.no};X[d.top]=a.yes
                    for(j in d.firstSlot until d.N)for(i in 1..d.m)X[d.X(j,i)]=slots[i-1].atMost(a.number(j))
                    for(edge in d.baseGraph(t))valid=a.and(valid,implies(a.and(lift.predicate(edge.enabled),X[edge.u]),X[edge.v]))
                    valid=a.and(valid,d.compactPlacementLegal(t,a,lift,slots.take(d.m)))
                    branchUtility=lift.integer(d.S(t))
                    branchQuality=lift.predicate(d.quality(t))
                    flexN=lift.integer(d.n)
                    flexSize=a.number(2)*flexN-a.number(1-b.lead)
                    flexWork=lift.integer(d.W)
                    val pf=d.profile(t)
                    val k=lift.integer(pf.k);val tailSize=lift.integer(pf.t)
                    val base=lift.integer(pf.base);val rem=lift.integer(pf.remainder)
                    val residual=lift.integer(pf.R);val custom=lift.integer(pf.firstCustom)
                    flexNominal=when(q.ending.mode){
                        M.Ending.EVEN->k+select(base.equal(Pn),tailSize-rem,zero)+select((base+one).equal(Pn),rem,zero)
                        M.Ending.REMAINDER->k+a.flag(residual.equal(Pn))
                        M.Ending.CUSTOM->select(flexN.equal(one),a.flag(flexWork.equal(Pn)),
                            k+a.flag(custom.equal(Pn))+a.flag((residual-custom).equal(Pn)))
                    }
                    // Direct group-prefix formula, with j a slot variable.
                    // No per-phase comparison or prefix sum for each Special.
                    // Delay balance arithmetic until the exact structure
                    // frontier is known. Restrict operands on that cohort
                    // before any product; outside it values are irrelevant.
                    prefixWork={j,care->
                        val restrict=a.restrict(care)
                        val J=restrict.integer(j);val K=restrict.integer(k)
                        val N=restrict.integer(flexN);val W=restrict.integer(flexWork)
                        val h=(J-K).max(zero)
                        val R=restrict.integer(residual);val C=restrict.integer(custom)
                        when(q.ending.mode){
                            M.Ending.EVEN->{
                                // If W=nP every active Even session is P.
                                // This is the same closed prefix formula.
                                if((W-N*Pn).constantValue()==Z.ZERO)Pn*J
                                else Pn*J.min(K)+a.compactProduct(restrict.integer(base),h)+
                                    (h-(restrict.integer(tailSize)-restrict.integer(rem))).max(zero)
                            }
                            M.Ending.REMAINDER->Pn*J.min(K)+select(J.equal(N),R,zero)
                            M.Ending.CUSTOM->select(N.equal(one),select(J.equal(N),W,zero),
                                Pn*J.min(K)+select((N-one).atMost(J),C,zero)+select(J.equal(N),R-C,zero))
                        }
                    }
                    for(h in 1..d.N){
                        val id=q.workIds[h-1]
                        val present=a.number(h).atMost(flexN)
                        val len=lift.integer(d.Q(t,local.number(h))-d.Q(t,local.number(h-1)))
                        phase(id,M.PhaseKind.POSE,true,false,null,present,a.number(q.head.size+b.lead+2*(h-1)),len)
                        workDurations+=id to (present to len)
                    }
                    for((i,sp) in b.specials.withIndex()){
                        val j=slots[i]
                        phase(sp.id,M.PhaseKind.SPECIAL,false,sp.genuine,sp.ordinal,a.yes,
                            a.number(q.head.size-d.firstSlot)+a.number(2)*j,a.number(sp.seconds))
                    }
                    // Ordinary identities are in the approved ordinary-rank
                    // namespace. j(rank)=first+rank+#Special before rank.
                    // The rank formula has one term per Special, no
                    // physical-position or placement search.
                    val ordinaryCount=flexN-a.number(d.firstSlot+d.m)
                    for((rank,id) in q.ordinaryIdsByRank.take((d.N-d.firstSlot-d.m).coerceAtLeast(0)).withIndex()){
                        var j=a.number(d.firstSlot+rank)
                        for(i in 0 until d.m){
                            val ordinaryBefore=slots[i]-a.number(d.firstSlot+i)
                            j+=a.flag(ordinaryBefore.atMost(a.number(rank)))
                        }
                        phase(id,M.PhaseKind.ORDINARY_REST,false,false,null,a.number(rank).less(ordinaryCount),
                            a.number(q.head.size-d.firstSlot)+a.number(2)*j,a.number(b.ordinary))
                    }
                }
                q.foot.forEachIndexed{i,v->protected(v,a.number(q.head.size+i)+flexSize)}
                // E(c,z) with the SAME ending quality e*(c) as Optimize.
                valid=a.and(valid,if(optimum.quality)branchQuality else a.not(branchQuality))
                eligible=a.or(eligible,valid)
                val target=branchUtility*a.number(optimum.denominator)
                val expected=a.number(optimum.numerator)*a.number(M.z(b.nominal).pow(4))
                optimized=a.or(optimized,a.and(valid,target.equal(expected)))
                var prefix=zero;var open=a.yes
                for((id,item) in workDurations)if(id !in context.prefixExcludedIds&&id !in context.begunResumeIds){
                    val (present,len)=item;val nominalLength=len.equal(Pn)
                    prefix+=a.flag(a.all(listOf(open,present,nominalLength)))
                    open=a.and(open,a.or(a.not(present),nominalLength))
                }
                val fixedPhases=q.head+q.foot
                val branchNominal=a.number(fixedPhases.count{it.regular&&it.seconds==b.nominal})+flexNominal
                val branchOrdinary=sum(p.values.map{a.flag(it.ordinary)})
                val branchWork=a.number(fixedPhases.filter{it.regular}.sumOf{it.seconds})+flexWork
                utility=select(chosen,branchUtility,utility)
                ell=select(chosen,prefix,ell);nominal=select(chosen,branchNominal,nominal)
                single=select(chosen,a.flag(a.not(branchQuality)),single)
                ordinary=select(chosen,branchOrdinary,ordinary);regularWork=select(chosen,branchWork,regularWork)
                for((id,expr) in p)phases[id]=choosePhase(chosen,expr,phases.getValue(id))
                if(ordinals.isNotEmpty()&&context.automaticPlacement){
                    pendingPlacement+=PendingPlacement(chosen){care->
                    val restricted=a.restrict(care)
                    fun r(v:I)=restricted.integer(v)
                    val slotValues=ordinals.associateWith{zero}.toMutableMap()
                    val scale=a.number(c.s);val factor=a.number(c.originalOrdinals.toLong()+1)
                    fun work(ps:List<R.Phase>)=a.number(ps.filter{it.kind==M.PhaseKind.POSE}.sumOf{it.seconds})
                    fun time(ps:List<R.Phase>)=a.number(ps.sumOf{it.seconds})
                    fun regular(ps:List<R.Phase>)=a.number(ps.count{it.regular})
                    val headW=work(q.head);val headT=time(q.head);val headCount=regular(q.head)
                    val flexTime=if(fixed==null)a.number(b.T)else zero
                    val DN=a.number(c.eta)+scale*(headW+r(flexWork)+work(q.foot))
                    val DG=a.number(M.z(c.grossLength)*M.z(2))
                    require(a.and(care,DN.atMost(zero))==a.no)
                    var en=zero;var eg=zero
                    for(id in ordinals){
                        val special=p[id]?:error("Scored identity absent from legal boundary")
                        require(a.and(care,a.not(special.present))==a.no)
                        val specialIndex=b.specials.indexOfFirst{it.id==id}
                        val priorHead=q.head.indexOfFirst{it.id==id}
                        val priorFoot=q.foot.indexOfFirst{it.id==id}
                        val workBefore:I;var timeBefore:I;val regularCount:I
                        if(priorHead>=0){
                            val prior=q.head.take(priorHead)
                            workBefore=work(prior);timeBefore=time(prior);regularCount=regular(prior)
                        }else if(priorFoot>=0){
                            val prior=q.foot.take(priorFoot)
                            workBefore=headW+r(flexWork)+work(prior)
                            timeBefore=headT+flexTime+time(prior)
                            regularCount=headCount+r(flexN)+regular(prior)
                        }else{
                            check(fixed==null&&specialIndex>=0)
                            val j=r(slots[specialIndex]);val Qj=prefixWork(j,care)
                            val premium=b.specials.take(specialIndex).fold(Z.ZERO){v,h->v+M.z(h.seconds)-M.z(b.ordinary)}
                            workBefore=headW+Qj
                            timeBefore=headT+Qj+a.number(b.ordinary)*(j-a.number(1-b.lead))+a.number(premium)
                            regularCount=headCount+j
                            var correction=zero
                            for((slot,v) in c.fixedRestCorrection)correction=select(j.equal(a.number(slot)),a.number(v),correction)
                            timeBefore+=correction
                        }
                        val o=a.number(scoring.getValue(id))
                        en+=((a.number(c.eta)+scale*workBefore)*factor-DN*o).abs()
                        eg+=((a.number(2)*(a.number(c.gamma)+scale*timeBefore)+scale*r(special.seconds))*factor-DG*o).abs()
                        val slot=context.fixedSlotsBySlice[slice.key]?.get(id)?.let{a.number(it)}?:regularCount
                        slotValues[id]=r(slot)
                    }
                    PlacementScore(RatioExpr(en,DN*factor),RatioExpr(eg,DG*factor),slotValues)
                    }
                }
            }
            val old=first.boundary.before.associateBy{it.id}
            val edits=linkedMapOf<Pair<String,Int>,Int>()
            for(id in ids){
                val v=phases.getValue(id);val prior=old[id]
                val regular=prior?.regular==true
                val ordinaryBefore=prior?.kind==M.PhaseKind.ORDINARY_REST&&id !in context.ordinaryExcludedIds
                edits[id to 0]=if(regular)a.no else v.regular
                edits[id to 1]=if(regular)a.not(v.regular)else a.no
                edits[id to 2]=if(ordinaryBefore)a.no else v.ordinary
                edits[id to 3]=if(ordinaryBefore)a.not(v.ordinary)else a.no
            }
            return Side(eligible,optimized,utility,ell,nominal,single,ordinary,regularWork,phases,edits)
        }
        /** Rename x to y, preserving the same algebraic family. */
        val xyMapping by lazy {IntArray(a.variableCount){i->a.variable(if(i%2==0)i+1 else i)}}
        fun rename(x:Int)=a.translate(a,xyMapping).predicate(x)
        fun ySide(x:Side):Side{
            val tr=a.translate(a,xyMapping)
            fun p(v:Int)=tr.predicate(v)
            fun i(v:I)=tr.integer(v)
            // Placement is extracted solely on x; no y-side ratio
            // translation is needed by K, dominance or equality.
            return Side(p(x.eligible),p(x.optimized),i(x.utility),i(x.ell),i(x.nominal),i(x.single),i(x.ordinary),i(x.regularWork),
                x.phases.mapValues{(_,v)->PhaseExpr(p(v.present),i(v.pos),i(v.seconds),i(v.signature),p(v.regular),p(v.ordinary),p(v.pose))},
                x.edits.mapValues{p(it.value)})
        }
        /** Exact K (all fixed phase/identity/order metadata, regular
         * budget, nonregular lengths and begun Resume). Phase durations
         * of other regular sessions are not part of K. */
        fun sameK(x:Side,y:Side):Int=a.and(x.regularWork.equal(y.regularWork),phaseEquality(x,y,false))
        fun phaseEquality(x:Side,y:Side,allDurations:Boolean):Int=a.all(ids.map{id->
            val l=x.phases.getValue(id);val r=y.phases.getValue(id)
            val lengths=if(allDurations||id in context.begunResumeIds)l.seconds.equal(r.seconds)
                else implies(a.not(l.regular),l.seconds.equal(r.seconds))
            a.and(a.not(a.xor(l.present,r.present)),implies(l.present,a.all(listOf(l.pos.equal(r.pos),l.signature.equal(r.signature),lengths))))
        })
        fun sameStructure(x:Side,y:Side):Int=a.all(listOf(x.nominal.equal(y.nominal),x.single.equal(y.single),
            if(context.freshEditor)x.ordinary.equal(y.ordinary)else a.all(x.edits.keys.map{a.not(a.xor(x.edits.getValue(it),y.edits.getValue(it))) })))
        fun dominates(x:Side,y:Side):Int{
            val allowed=if(context.freshEditor)implies(x.nominal.equal(y.nominal),x.ordinary.atMost(y.ordinary))
                else a.all(x.edits.keys.map{implies(x.edits.getValue(it),y.edits.getValue(it))})
            return a.all(listOf(y.nominal.atMost(x.nominal),x.single.atMost(y.single),allowed,a.not(sameStructure(x,y))))
        }
        /** Per-K lexicographic maximum by exact bit projection:
         * retain bit=1 in a K iff some admissible member of that K has
         * bit=1. Equality retains all ties; no two-score comparison. */
        fun preserveMaximum(eligible:Int,k:Int,x:Side):Int{
            var g=eligible
            check(a.and(g,x.ell.sign)==a.no&&a.and(g,x.utility.sign)==a.no)
            for(bit in x.ell.msb()+x.utility.msb()){
                val prefer=a.exists(a.all(listOf(rename(g),k,rename(bit))),yRange)
                g=a.and(g,a.not(a.xor(bit,prefer)))
            }
            return g
        }
        private fun invariant(p:Int,v:Int):Boolean{
            val on=a.and(p,v);return on==a.no||on==p
        }
        private fun invariant(p:Int,v:I)=v.bits.all{invariant(p,it)}
        /** All members of a nonempty relation share the same structure
         * iff every component of its comparison key is invariant. */
        fun structureInvariant(p:Int,x:Side)=invariant(p,x.nominal)&&invariant(p,x.single)&&
            if(context.freshEditor)invariant(p,x.ordinary)else x.edits.values.all{invariant(p,it)}
        /** Exact physical uniqueness without a second full solution. */
        fun phaseInvariant(p:Int,x:Side)=x.phases.values.all{q->
            val present=a.and(p,q.present)
            present==a.no||present==p&&invariant(p,q.pos)&&invariant(p,q.signature)&&invariant(p,q.seconds)
        }
        /** Exact scalar minimum on the existing legal relation, retaining
         * every minimizer. Maximum of complemented unsigned bits is the
         * minimum of the original nonnegative integer. No schedule values
         * are enumerated, and the already certified frontier is unchanged. */
        private fun minimum(p:Int,value:I):Int {
            check(a.and(p,value.sign)==a.no)
            return checkNotNull(a.maximum(p,value.msb().map(a::not))).predicate
        }
        /** Denominators are positive on p. With D=max den on p, distinct
         * fractions differ by at least 1/D^2; consequently integer
         * floor(D^2*num/den) preserves strictly ordered and equal ratios
         * exactly. In the constant-denominator case minimize num directly.
         * This is a single-side integer extraction, not a two-side product. */
        private fun ratioMinimum(p:Int,r:RatioExpr):Int {
            check(a.and(p,r.den.atMost(zero))==a.no)
            check(a.and(p,r.num.sign)==a.no)
            val maxDen=checkNotNull(a.maximum(p,r.den.msb()))
            val D=maxDen.score.fold(Z.ZERO){v,bit->v.shiftLeft(1)+if(bit)Z.ONE else Z.ZERO}
            check(D.signum()>0)
            if(a.and(p,a.not(r.den.equal(a.number(D))))==a.no)
                return minimum(p,r.num)
            val restrict=a.restrict(p)
            val num=restrict.integer(r.num)
            val den=restrict.integer(r.den)
            return minimum(p,a.compactFloorDiv(a.compactProduct(num,a.number(D*D)),den))
        }
        /** Same lexicographic placement objective as the original relation.
         * For runtime, once the net ratio is minimized and held equal, the
         * second component net+gross has exactly the ordering of gross.
         * Preserve every tie through each original tie-break component. */
        fun placementMinimum(frontier:Int):Int {
            if(!context.automaticPlacement||ordinals.isEmpty())return frontier
            var net=ratioZero();var gross=ratioZero()
            val slots=ordinals.associateWith{zero}.toMutableMap()
            for(branch in pendingPlacement){
                val care=a.and(frontier,branch.chosen)
                if(care==a.no)continue
                val score=branch.compute(care)
                net=chooseRatio(branch.chosen,score.net,net)
                gross=chooseRatio(branch.chosen,score.gross,gross)
                for(id in ordinals)slots[id]=select(branch.chosen,score.slots.getValue(id),slots.getValue(id))
            }
            var g=frontier
            if(runtime)g=ratioMinimum(g,net)
            g=ratioMinimum(g,gross)
            if(!runtime){
                for(id in ordinals)g=minimum(g,slots.getValue(id))
            }else if(ordinals.all{it in context.previousSlots}){
                val moves=sum(ordinals.map{id->a.flag(a.not(slots.getValue(id).equal(a.number(context.previousSlots.getValue(id)))) )})
                g=minimum(g,moves)
            }
            return g
        }
        fun chooseWitness(p:Int):Witness{
            val opt=checkNotNull(a.maximum(p,xRange.reversed().map(a::variable)))
            // At this point all surviving representations have the same
            // physical phase sequence. Choose coordinates only for output.
            fun read(f:Field):Int=a.moment(field(f),opt.predicate).divide(opt.multiplicity).intValueExact()
            val index=read(layout.slice(0));val w=branches[index]
            return Witness(w.slice.key,read(layout.count(0)),read(layout.tail(0)),
                List(w.slice.boundary.budget.specials.size){read(layout.slot(0,it))})
        }
        fun evaluate(p:Int,w:Witness):Boolean{
            val index=branches.indexOfFirst{it.slice.key==w.sliceKey}
            if(index<0||w.count !in 0..bound||w.tail !in 0..bound||w.slots.size!=branches[index].slice.boundary.budget.specials.size||
                w.slots.any{it !in 0..bound})return false
            val bits=BooleanArray(a.variableCount)
            fun put(f:Field,v:Int){for(i in 0 until f.width)bits[xIndex(f.offset+i)]=((v ushr i) and 1)==1}
            put(layout.slice(0),index);put(layout.count(0),w.count);put(layout.tail(0),w.tail)
            for(i in w.slots.indices)put(layout.slot(0,i),w.slots[i])
            return a.read(p,bits)
        }
    }

    /** Exact membership, including all unresolved ties; no collection of
     * matching plans is returned. The selected witness exists only after
     * the physical phase-equality decision has been proved. */
    class Relation internal constructor(
        private val frontierMember:(Witness)->Boolean,
        private val finalMember:(Witness)->Boolean
    ){
        fun containsFrontier(w:Witness)=frontierMember(w)
        fun containsFinal(w:Witness)=finalMember(w)
    }
    fun resolve(optimum:D.Optimize.Ready,strategy:Strategy,context:Context):Result{
        val b=Builder(optimum,context);val a=b.a
        val x=b.xSide();val y=b.ySide(x)
        val Ax=when(strategy){
            Strategy.OPTIMIZE->x.optimized
            Strategy.PRESERVE->{
                val K=b.sameK(x,y)
                val J=a.exists(a.and(y.optimized,K),b.yRange)
                b.preserveMaximum(a.and(x.eligible,J),K,x)
            }
        }
        val Ay=b.rename(Ax)
        val dominated=a.exists(a.and(Ay,b.dominates(y,x)),b.yRange)
        val F=a.and(Ax,a.not(dominated))
        fun relation(final:Int)=Relation({w->b.evaluate(F,w)},{w->b.evaluate(final,w)})
        if(F==a.no)return Result(Status.EMPTY,"NO_ELIGIBLE_STRUCTURE",relation(F))
        if(!b.structureInvariant(F,x))return Result(Status.REVIEW,"NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED",relation(F))
        val G=b.placementMinimum(F)
        if(G==a.no)return Result(Status.EMPTY,"NO_ELIGIBLE_PLACEMENT",relation(G))
        if(!b.phaseInvariant(G,x))
            return Result(Status.REVIEW,"EXACT_STRUCTURAL_TIE_UNRESOLVED",relation(G))
        val witness=b.chooseWitness(G)
        val branch=b.branches.single{it.slice.key==witness.sliceKey}
        val phases=when(val domain=branch.domain){
            is R.Domain.Fixed->domain.phases
            is R.Domain.Alternating->{
                val q=branch.slice.boundary
                val p=M.profile(q.budget,q.ending,witness.count,witness.tail)
                R.materializeCertified(q,witness.count,witness.slots,(1..witness.count).map{p.duration(it).longValueExact()})
            }
            else->error("Selected relation has no exact mathematical boundary")
        }
        return Result(Status.SELECTED,"NOMINAL_STRUCTURE_NOMINATED",relation(G),witness,phases)
    }
}

