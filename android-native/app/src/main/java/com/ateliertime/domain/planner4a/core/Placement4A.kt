package atelier.research.math4a

import java.math.BigInteger as Z
import atelier.research.math4a.ExactAlgebra4A.Integer as I
import atelier.research.math4a.MathematicalModel4A as M
import atelier.research.math4a.ClosedExtraction4A.Arc

/**
 * §§5,7,9. Placement is the weighted closure of the SAME threshold
 * implication graph. For cost c_i(j), c_i(last)+sum_j X(j,i)
 * [c_i(j)-c_i(j+1)] is exactly the direct coordinate cost.
 * The residual graph preserves all equal minimum cuts. It does not
 * generate placements. The independent reference uses both scalar
 * coordinates n,t; the utility extraction continues to use n alone.
 */
internal object Placement4A {
    enum class Context { EDITOR, RUNTIME }
    enum class Tie { ALL, EARLIER, FEWER_MOVES }
    data class Coordinates(val s:Long,val eta:Long,val gamma:Long,val grossLength:Long,val originalOrdinals:Int,
        val context:Context,val fixedRestCorrection:Map<Int,Long> = emptyMap(),
        val ordinals:Map<String,Int>){
        init{require(s>0&&grossLength>0&&originalOrdinals>=0&&ordinals.values.distinct().size==ordinals.size&&ordinals.values.all{it in 1..originalOrdinals})}
    }
    data class Cost(val net:I,val gross:I)
    private class Network(val a:ExactAlgebra4A,val size:Int){
        data class Edge(val from:Int,val to:Int,var capacity:I)
        private val edges=mutableListOf<Edge>()
        private val zero=a.number(0)
        fun add(u:Int,v:Int,c:I){
            if(u==v||c.equal(zero)==a.yes)return
            edges+=Edge(u,v,c);edges+=Edge(v,u,zero)
        }
        /** Exact shortest augmenting paths in the implication network,
         * with symbolic capacities; each path mask is a polynomial.
         * No evaluation of a series of n,t values. */
        fun minimize(source:Int,sink:Int,upper:I){
            while(true){
                val reached=MutableList(size){a.no};reached[source]=a.yes
                var layer=reached.toList()
                val parent=MutableList(edges.size){a.no}
                for(depth in 1 until size){
                    if(layer.all { it==a.no })break
                    val next=MutableList(size){a.no}
                    for((i,e) in edges.withIndex()){
                        if(layer[e.from]==a.no||reached[e.to]==a.yes||next[e.to]==a.yes)continue
                        val use=a.all(listOf(layer[e.from],a.not(reached[e.to]),a.not(next[e.to]),zero.less(e.capacity)))
                        parent[i]=a.or(parent[i],use);next[e.to]=a.or(next[e.to],use)
                    }
                    for(v in 0 until size)reached[v]=a.or(reached[v],next[v])
                    layer=next
                }
                if(reached[sink]==a.no)return
                var required=MutableList(size){a.no};required[sink]=reached[sink]
                val path=MutableList(edges.size){a.no}
                for(depth in 1 until size){
                    if(required.all { it==a.no })break
                    val next=MutableList(size){a.no}
                    for((i,e) in edges.withIndex()){
                        val use=a.and(required[e.to],parent[i])
                        path[i]=a.or(path[i],use);next[e.from]=a.or(next[e.from],use)
                    }
                    required=next
                }
                var flow=upper
                for(i in edges.indices) {
                    // Kotlin evaluates min eagerly even on a provably unused edge.
                    if(path[i]!=a.no)flow=a.choose(path[i],flow.min(edges[i].capacity),flow)
                }
                flow=a.choose(reached[sink],flow,zero)
                for(i in edges.indices step 2){
                    if(path[i]==a.no&&path[i+1]==a.no)continue
                    val f=a.choose(path[i],flow,zero);val r=a.choose(path[i+1],flow,zero)
                    edges[i].capacity=edges[i].capacity-f+r
                    edges[i+1].capacity=edges[i+1].capacity-r+f
                }
            }
        }
        fun residual()=edges.map{Arc(it.from,it.to,zero.less(it.capacity))}.filter{it.enabled!=a.no}
    }
    sealed class Outcome {
        data class Ready(val relation:Reference):Outcome()
        data class Fixed(val total:M.Balance,val perOrdinal:Map<Int,M.Balance>):Outcome()
        data class Empty(val reason:String):Outcome()
        data class OutsideExactExtraction(val reason:String):Outcome()
    }
    private fun sum(p:List<ReceiptDomain4A.Phase>,work:Boolean=false)=p.filter{!work||it.kind==M.PhaseKind.POSE}
        .fold(Z.ZERO){s,v->s+M.z(v.seconds)}
    /** Same coordinates for fixed boundary; fixed and flexible costs
     * use the same denominators, never an independent weight. */
    private fun fixed(p:List<ReceiptDomain4A.Phase>,c:Coordinates):Outcome.Fixed{
        val s=M.z(c.s);val f=M.z(c.originalOrdinals.toLong()+1)
        val DN=M.z(c.eta)+s*sum(p,true);val DG=M.z(2)*M.z(c.grossLength)
        require(DN>Z.ZERO)
        var w=Z.ZERO;var h=Z.ZERO
        val v=linkedMapOf<Int,M.Balance>()
        for(x in p){
            c.ordinals[x.id]?.let{o->
                require(x.kind==M.PhaseKind.SPECIAL)
                v[o]=M.Balance(M.Ratio(((M.z(c.eta)+s*w)*f-DN*M.z(o)).abs(),DN*f),
                    M.Ratio(((M.z(2)*(M.z(c.gamma)+s*h)+s*M.z(x.seconds))*f-DG*M.z(o)).abs(),DG*f))
            }
            h+=M.z(x.seconds);if(x.kind==M.PhaseKind.POSE)w+=M.z(x.seconds)
        }
        require(v.keys==c.ordinals.values.toSet())
        val zero=M.Ratio(Z.ZERO,Z.ONE)
        return Outcome.Fixed(M.Balance(v.values.fold(zero){a,b->a+b.net},v.values.fold(zero){a,b->a+b.gross}),v)
    }

    /** Reuse the existing exact balance computation for a concrete
     * nominated/native witness. This is not another planner invocation. */
    fun nominal(phases:List<ReceiptDomain4A.Phase>,c:Coordinates,automatic:Boolean,comparable:Boolean):Nominal{
        if(c.ordinals.isEmpty()||!automatic){
            val zero=M.Ratio(Z.ZERO,Z.ONE)
            return Nominal(M.Balance(zero,zero),emptyMap(),comparable,automatic)
        }
        val v=fixed(phases,c)
        return Nominal(v.total,v.perOrdinal,comparable,automatic)
    }

    /** Independent reference: same exact receipt, no utility filter. */
    fun reference(q:ReceiptDomain4A.Boundary,c:Coordinates):Outcome{
        return when(val v=ReceiptDomain4A.compile(q,true)){
            is ReceiptDomain4A.Domain.Empty->Outcome.Empty(v.reason)
            is ReceiptDomain4A.Domain.OutsideExactExtraction->Outcome.OutsideExactExtraction(v.reason)
            is ReceiptDomain4A.Domain.Fixed->fixed(v.phases,c)
            is ReceiptDomain4A.Domain.Alternating->solve(v.model,q,c,null,Tie.ALL,emptyMap())
        }
    }
    /** Placement on a named tied utility profile. The returned residual
     * relation keeps all tied positions within it. */
    fun onProfile(q:ReceiptDomain4A.Boundary,c:Coordinates,answer:ClosedExtraction4A.Solution,n:Int,t:Int,tie:Tie=Tie.ALL,previousSlots:Map<String,Int> = emptyMap()):Outcome{
        require(answer.model.budget==q.budget&&answer.model.ending==q.ending&&answer.contains(n,t))
        val d=ReceiptDomain4A.compile(q.copy(countRange=n..n),true) as? ReceiptDomain4A.Domain.Alternating
            ?:return Outcome.OutsideExactExtraction("Profile not represented in the same domain")
        return solve(d.model,q,c,n to t,tie,previousSlots)
    }
    private fun solve(d:ClosedExtraction4A,q:ReceiptDomain4A.Boundary,c:Coordinates,only:Pair<Int,Int>?,tie:Tie,previousSlots:Map<String,Int>):Outcome{
        val a=d.a;val n=d.n;val t=only?.let{a.number(it.second)}?:a.referenceTail;val b=q.budget
        val zero=a.number(0);val one=a.number(1);val two=a.number(2)
        val eligible=a.and(d.legal(t),only?.let{a.and(n.equal(a.number(it.first)),a.referenceTail.equal(a.number(it.second)))}?:a.yes)
        if(eligible==a.no)return Outcome.Empty("Empty exact reference relation")
        val s=a.number(c.s);val f=a.number(c.originalOrdinals.toLong()+1)
        val headW=a.number(sum(q.head,true));val headT=a.number(sum(q.head))
        val DN=a.number(c.eta)+s*(headW+d.W+a.number(sum(q.foot,true)))
        val DG=a.number(M.z(2)*M.z(c.grossLength))
        require(a.and(eligible,DN.atMost(zero))==a.no)
        val nd=DN*f;val gd=DG*f
        val fixed=linkedMapOf<Int,Cost>()
        fun fixedPart(phases:List<ReceiptDomain4A.Phase>,startW:I,startT:I){
            var w=startW;var h=startT
            for(p in phases){
                c.ordinals[p.id]?.let{o->
                    require(p.kind==M.PhaseKind.SPECIAL)
                    fixed[o]=Cost(((a.number(c.eta)+s*w)*f-DN*a.number(o)).abs(),
                        ((two*(a.number(c.gamma)+s*h)+s*a.number(p.seconds))*f-DG*a.number(o)).abs())
                }
                if(p.kind==M.PhaseKind.POSE)w+=a.number(p.seconds)
                h+=a.number(p.seconds)
            }
        }
        fixedPart(q.head,zero,zero)
        fixedPart(q.foot,headW+d.W,headT+a.number(b.T))
        val premiums=mutableListOf(zero)
        for(p in b.specials)premiums+=premiums.last()+a.number(p.seconds)-a.number(b.ordinary)
        val first=d.firstSlot;val last=d.N-1
        fun cost(i:Int,slot:I):Cost{
            val special=b.specials[i];val o=c.ordinals[special.id]?:return Cost(zero,zero)
            val k=slot.min((n-one).max(zero))
            val work=headW+d.Q(t,k)
            // F is a fixed correction of a slot coordinate. Constant
            // extension beyond n is implemented by the same clamp.
            var F=zero
            for((r,v) in c.fixedRestCorrection)F=a.choose(k.equal(a.number(r)),a.number(v),F)
            val time=headT+d.Q(t,k)+a.number(b.ordinary)*(k+a.number(b.lead-1))+premiums[i]+F
            return Cost(((a.number(c.eta)+s*work)*f-DN*a.number(o)).abs(),
                ((two*(a.number(c.gamma)+s*time)+s*a.number(special.seconds))*f-DG*a.number(o)).abs())
        }
        require(fixed.keys+b.specials.mapNotNull{c.ordinals[it.id]}==c.ordinals.values.toSet())
        // Within a fixed (n,t), equal net implies that the secondary
        // net+gross order equals gross order. The gross numerator bound
        // follows by the triangle inequality, including arbitrary supplied
        // rest corrections; no scan of all slot costs for the base.
        val correctionBound=c.fixedRestCorrection.values.fold(Z.ZERO){v,h->v.max(M.z(h).abs())}
        val prefixBound=M.z(b.remaining)*M.z(2)+M.z(b.ordinary)*M.z(d.N.toLong()+1L)+
            b.specials.fold(Z.ZERO){v,h->v+(M.z(h.seconds)-M.z(b.ordinary)).abs()}+correctionBound
        val specialBound=b.specials.fold(Z.ZERO){v,h->v.max(M.z(h.seconds))}
        val ordBound=M.z(c.originalOrdinals)
        val numeratorBound=(M.z(2)*(M.z(c.gamma).abs()+M.z(c.s)*prefixBound)+M.z(c.s)*specialBound)*
            (ordBound+Z.ONE)+M.z(2)*M.z(c.grossLength)*ordBound
        val base=if(c.context==Context.RUNTIME)a.number(Z.ONE+numeratorBound*M.z(b.specials.size))else one
        require(tie==Tie.ALL||only!=null)
        require(tie!=Tie.EARLIER||c.context==Context.EDITOR)
        val ordered=b.specials.indices.filter{b.specials[it].id in c.ordinals}.sortedBy{c.ordinals.getValue(b.specials[it].id)}
        require(tie!=Tie.FEWER_MOVES||c.context==Context.RUNTIME&&ordered.all{b.specials[it].id in previousSlots})
        val ordinalBase=Z.valueOf(d.N.toLong()+1)
        val tieBase=when(tie){
            Tie.ALL->Z.ONE
            Tie.EARLIER->ordinalBase.pow(ordered.size)
            Tie.FEWER_MOVES->Z.valueOf(ordered.size.toLong()+1)
        }
        fun score(v:Cost,i:Int,j:Int):I {
            val main=if(c.context==Context.RUNTIME)v.net*base+v.gross else v.gross
            val extra=when(tie){
                Tie.ALL->Z.ZERO
                Tie.EARLIER->{val r=ordered.indexOf(i);if(r<0)Z.ZERO else M.z(j)*ordinalBase.pow(ordered.size-r-1)}
                Tie.FEWER_MOVES->if(i in ordered&&previousSlots[b.specials[i].id]!=j)Z.ONE else Z.ZERO
            }
            return main*a.number(tieBase)+a.number(extra)
        }
        val weights=MutableList(d.size){zero}
        for(i in b.specials.indices){
            var prior=score(cost(i,a.number(first)),i,first)
            for(j in first until last){
                val next=score(cost(i,a.number(j+1)),i,j+1)
                weights[d.X(j,i+1)]+=prior-next
                prior=next
            }
        }
        val infinity=weights.fold(one){sum,w->sum+w.abs()}
        val net=Network(a,d.size)
        for(e in d.graph(t))net.add(e.u,e.v,a.choose(a.and(eligible,e.enabled),infinity,zero))
        for(k in weights.indices)if(k!=d.top&&k!=d.bottom){
            net.add(k,d.bottom,a.choose(eligible,weights[k].max(zero),zero))
            net.add(d.top,k,a.choose(eligible,(-weights[k]).max(zero),zero))
        }
        net.minimize(d.top,d.bottom,infinity)
        val residual=net.residual()
        val reach=d.reachable(residual)
        var netCost=fixed.values.fold(zero){x,v->x+v.net}
        var grossCost=fixed.values.fold(zero){x,v->x+v.gross}
        for(i in b.specials.indices){
            // A threshold suffix X(j,i)=1 has length last-slot.
            // Recover its coordinate directly from its mass, then evaluate
            // the closed cost formula ONCE at that coordinate.
            var slot=a.number(last)
            for(j in first until last)slot-=a.flag(reach[d.X(j,i+1)])
            val v=cost(i,slot);netCost+=v.net;grossCost+=v.gross
        }
        // Gross has a constant positive denominator across the whole
        // reference domain. After minimizing net, gross is exactly the
        // secondary ordering, so do not form the joint product.
        val maxDen=(M.z(c.eta).abs()+M.z(c.s)*M.z(b.remaining))*M.z(c.originalOrdinals.toLong()+1)
        val lambda=a.number(maxDen.pow(2)+Z.ONE)
        val grossBits=grossCost.msb().map(a::not)
        val axes=if(c.context==Context.RUNTIME){
            val netBits=if(nd.constantValue()!=null)netCost.msb().map(a::not)
                else (netCost*lambda).floorDiv(nd).msb().map(a::not)
            netBits+grossBits
        }else grossBits
        val optimal=a.maximum(eligible,axes)?:return Outcome.Empty("No reference optimum")
        return Outcome.Ready(Reference(d,c,optimal.predicate,residual,::cost,fixed,Cost(netCost,grossCost),nd,gd))
    }
    enum class Decision { KEEP_NOMINAL, PRESENT_ALTERNATIVES, REVIEW, NOT_APPLICABLE }
    data class Nominal(val total:M.Balance,val perOrdinal:Map<Int,M.Balance>,val comparable:Boolean,val automatic:Boolean)
    class Reference internal constructor(private val d:ClosedExtraction4A,private val c:Coordinates,
        val optimum:Int,val residual:List<Arc>,private val cost:(Int,I)->Cost,
        private val fixed:Map<Int,Cost>,private val total:Cost,private val nd:I,private val gd:I){
        private val a=d.a
        fun contains(n:Int,t:Int,slots:List<Int>):Boolean{
            if(n !in 1..d.N||t !in 1..n||!a.holds(optimum,n,t)||slots.size!=d.m||
                slots.any{it !in d.firstSlot until n}||!slots.zipWithNext().all{(x,y)->x<y})return false
            return d.graphWitness(residual,n,t,slots)
        }
        data class Witness(val n:Int,val t:Int,val slots:List<Int>)
        /** A supplied reference witness must belong to the exact optimal
         * relation. Materialize only that witness, never a cohort. */
        fun materialize(q:ReceiptDomain4A.Boundary,w:Witness):List<ReceiptDomain4A.Phase>?{
            if(q.budget!=d.budget||q.ending!=d.ending||!contains(w.n,w.t,w.slots))return null
            val p=M.profile(d.budget,d.ending,w.n,w.t)
            return ReceiptDomain4A.materializeCertified(q,w.n,w.slots,
                (1..w.n).map{p.duration(it).longValueExact()})
        }
        /** Export only the optimal relation, without ranking its ties. For each
         * winning scalar pair, propagate true forward and false backward through
         * the existing residual implications. A free physical bit admits both
         * closures. Auxiliary vertices are never branched on. */
        fun optimalWitnesses():Sequence<Witness> = sequence {
            var remaining=optimum
            while(remaining!=a.no){
                val point=checkNotNull(a.maximum(remaining,d.n.msb()+a.referenceTail.msb()))
                val n=a.moment(d.n,point.predicate).divide(point.multiplicity).intValueExact()
                val t=a.moment(a.referenceTail,point.predicate).divide(point.multiplicity).intValueExact()
                remaining=a.and(remaining,a.not(point.predicate))
                val forward=Array(d.size){mutableListOf<Int>()}
                val backward=Array(d.size){mutableListOf<Int>()}
                for(e in residual)if(a.holds(e.enabled,n,t)){
                    forward[e.u].add(e.v)
                    backward[e.v].add(e.u)
                }
                fun force(state:ByteArray,start:Int,truth:Byte) {
                    val queue=java.util.ArrayDeque<Int>()
                    fun mark(v:Int) {
                        if(state[v]==truth)return
                        check(state[v].toInt()==0) { "Inconsistent optimal break placement." }
                        state[v]=truth
                        queue.add(v)
                    }
                    mark(start)
                    val arcs=if(truth.toInt()==1)forward else backward
                    while(queue.isNotEmpty())for(v in arcs[queue.removeFirst()])mark(v)
                }
                val initial=ByteArray(d.size)
                force(initial,d.top,1)
                force(initial,d.bottom,-1)
                val pending=java.util.ArrayDeque<ByteArray>()
                pending.add(initial)
                while(pending.isNotEmpty()){
                    val state=pending.removeLast()
                    val free=(2 until d.physicalSize).firstOrNull{state[it].toInt()==0}
                    if(free!=null){
                        val other=state.copyOf()
                        force(state,free,1)
                        force(other,free,-1)
                        pending.add(other)
                        pending.add(state)
                    } else {
                        val slots=(1..d.m).map { i ->
                            (d.firstSlot until n).first { j -> state[d.X(j,i)].toInt()==1 }
                        }
                        yield(Witness(n,t,slots))
                    }
                }
            }
        }
        fun objective():List<M.Ratio>{
            // Read the invariant normalized axes, not a product-selected
            // reference. Every winning valuation has the same objective.
            val w=checkNotNull(a.maximum(optimum,d.n.msb()+a.referenceTail.msb()))
            val n=a.moment(d.n,w.predicate).divide(w.multiplicity).intValueExact()
            val t=a.moment(a.referenceTail,w.predicate).divide(w.multiplicity).intValueExact()
            val net=M.Ratio(a.value(total.net,n,t),a.value(nd,n,t))
            val gross=M.Ratio(a.value(total.gross,n,t),a.value(gd,n,t))
            return if(c.context==Context.RUNTIME)listOf(net,net+gross)else listOf(gross)
        }
        /** §9 exact strict 8pp, universal across *all* reference ties.
         * Each ordinal-violation predicate becomes a forbidden threshold
         * transition. Closure establishes existence of both decisions
         * without materializing a reference cohort. */
        fun decision(nominal:Nominal):Decision{
            if(!nominal.automatic||nominal.perOrdinal.isEmpty())return Decision.NOT_APPLICABLE
            if(!nominal.comparable||nominal.perOrdinal.keys!=c.ordinals.values.toSet())return Decision.REVIEW
            fun above(v:M.Ratio,r:I,den:I):Int{
                val nv=a.number(v.n);val dv=a.number(v.d)
                return (a.number(8)*dv*den).less(a.number(100)*(nv*den-r*dv))
            }
            fun violates(v:M.Balance,r:Cost)=a.or(above(v.gross,r.gross,gd),
                if(c.context==Context.RUNTIME)above(v.net,r.net,nd)else a.no)
            var fixedBad=violates(nominal.total,total)
            for((o,v) in fixed)fixedBad=a.or(fixedBad,violates(nominal.perOrdinal.getValue(o),v))
            // A total violation already applies to every placement in that
            // scalar slice. With one scored ordinal its cost IS the total.
            if(a.and(optimum,a.not(fixedBad))==a.no)return Decision.PRESENT_ALTERNATIVES
            if(c.ordinals.size==1 && nominal.perOrdinal.values.single().let {
                    it.gross.compareTo(nominal.total.gross)==0 && it.net.compareTo(nominal.total.net)==0
                }){
                return if(a.and(optimum,fixedBad)==a.no)Decision.KEEP_NOMINAL else Decision.REVIEW
            }
            val zero=a.number(0);val one=a.number(1)
            val exclusions=mutableListOf<Arc>()
            // An ordinal contributes 0/1. Maximize the number of violated
            // ordinals over the existing residual closure using one
            // telescoping weighted-closure calculation, not one
            // reachability evaluation for each possible ordinal/slot.
            val weights=MutableList(d.size){zero}
            val last=d.N-1
            var base=zero
            for(i in d.budget.specials.indices){
                val o=c.ordinals[d.budget.specials[i].id]?:continue
                var prior=zero
                for(j in d.firstSlot..last){
                    val on=a.and(a.number(j).less(d.n),violates(nominal.perOrdinal.getValue(o),cost(i,a.number(j))))
                    val v=a.flag(on)
                    val x=d.X(j,i+1);val prev=d.X(j-1,i+1)
                    exclusions+=Arc(x,prev,on)
                    if(j>d.firstSlot)weights[d.X(j-1,i+1)]+=v-prior
                    prior=v
                }
                base+=prior
            }
            val infinity=weights.fold(one){v,w->v+w.abs()}
            val net=Network(a,d.size)
            for(e in residual)net.add(e.u,e.v,a.choose(a.and(optimum,e.enabled),infinity,zero))
            for(j in weights.indices)if(j!=d.top&&j!=d.bottom){
                net.add(j,d.bottom,a.choose(optimum,weights[j].max(zero),zero))
                net.add(d.top,j,a.choose(optimum,(-weights[j]).max(zero),zero))
            }
            net.minimize(d.top,d.bottom,infinity)
            val reach=d.reachable(net.residual())
            var maxBad=base
            for(j in weights.indices)if(j!=d.top&&j!=d.bottom)maxBad-=a.choose(reach[j],weights[j],zero)
            val bad=a.and(optimum,a.or(fixedBad,zero.less(maxBad)))
            val good=a.all(listOf(optimum,a.not(fixedBad),a.not(d.reachable(residual+exclusions)[d.bottom])))
            return when{
                bad!=a.no&&good!=a.no->Decision.REVIEW
                bad!=a.no->Decision.PRESENT_ALTERNATIVES
                good!=a.no->Decision.KEEP_NOMINAL
                else->Decision.REVIEW
            }
        }
    }
}

