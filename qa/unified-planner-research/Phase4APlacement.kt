package atelier.research.unified

import java.math.BigInteger as Big
import atelier.research.nativebridge.CrossCountEvidence33 as X

/**
 * Exact 8b coordinates and section-6 ordered placement for ONE fixed
 * optimal length profile. A threshold node means j_i<=j. Differences
 * c_i(j)-c_i(j+1) telescope into the existing additive placement costs.
 * A minimum closed set of the 8d implication graph minimizes this cost;
 * residual implications describe ALL optimal placements, including ties.
 * No combination of Special placements is constructed. This is not the
 * independent cross-profile placement reference or a D169 band decision.
 */
internal object Phase4APlacement {
    private val zero=Big.ZERO
    private val one=Big.ONE
    private fun b(v:Long)=Big.valueOf(v)
    private fun b(v:Int)=b(v.toLong())
    data class Coordinates(
        val native:X.Coordinates,
        val headWork:Long,val headGross:Long,val allWork:Long,
        val fixedNetNumerator:Big=Big.ZERO,val fixedGrossNumerator:Big=Big.ZERO
    )
    data class Cost(val net:Big,val gross:Big,val joint:Big)
    enum class Tie { KEEP_ALL, EDITOR_EARLIER, RUNTIME_FEWER_MOVES }
    data class Result(
        val balance:X.Balance,
        val slotRanges:List<IntRange>,
        // Every optimal placement is a closed truth assignment of these
        // residual arcs with source true and sink false.
        val residualImplications:List<Pair<Int,Int>>,
        val source:Int,val sink:Int,
        val uniqueSlots:List<Int>?,
        val sourceSideWitness:List<Int>
    )
    private class Network(n:Int) {
        data class Edge(val to:Int,val reverse:Int,var capacity:Big)
        val edges=Array(n){mutableListOf<Edge>()}
        fun add(u:Int,v:Int,c:Big) {
            if(u==v||c==zero)return
            require(c.signum()>=0)
            val a=Edge(v,edges[v].size,c);val r=Edge(u,edges[u].size,zero)
            edges[u].add(a);edges[v].add(r)
        }
        fun flow(source:Int,sink:Int) {
            // Augmenting paths in the constraint graph. Not plan traversal.
            while(true){
                val previous=IntArray(edges.size){-1};val arc=IntArray(edges.size){-1}
                val queue=java.util.ArrayDeque<Int>()
                previous[source]=source;queue.add(source)
                while(queue.isNotEmpty()&&previous[sink]<0){
                    val v=queue.removeFirst()
                    for((k,e) in edges[v].withIndex())if(e.capacity>zero&&previous[e.to]<0){
                        previous[e.to]=v;arc[e.to]=k;queue.add(e.to)
                    }
                }
                if(previous[sink]<0)return
                var v=sink;var amount:Big?=null
                while(v!=source){val u=previous[v];val edge=edges[u][arc[v]]
                    amount=amount?.min(edge.capacity)?:edge.capacity;v=u}
                val moved=checkNotNull(amount);v=sink
                while(v!=source){val u=previous[v];val e=edges[u][arc[v]]
                    e.capacity-=moved;edges[v][e.reverse].capacity+=moved;v=u}
            }
        }
        fun residual()=edges.flatMapIndexed{u,es->es.filter{it.capacity>zero}.map{u to it.to}}
    }
    fun solve(
        model:Phase4AClosedModel.Domain.Result,n:Int,t:Int,c:Coordinates,
        tie:Tie=Tie.KEEP_ALL,previousSlots:Map<String,Int> = emptyMap()
    ):Result {
        require(model.containsProfile(n,t))
        val i=model.domain.input
        val graph=model.domain.closedGraph(n,t)
        val lengths=model.durations(n,t)
        val prefix=mutableListOf(zero)
        for(d in lengths)prefix+=prefix.last()+b(d)
        val coords=c.native
        val scale=b(coords.scale);val factor=b(coords.ordinalCount.toLong()+1)
        val netTotal=b(coords.netOffset)+b(c.allWork)*scale
        val grossTwice=b(coords.grossLength)*Big.TWO
        require(netTotal>zero&&grossTwice>zero&&c.headWork>=0&&c.headGross>=0)
        require(tie!=Tie.EDITOR_EARLIER||!coords.runtime)
        require(tie!=Tie.RUNTIME_FEWER_MOVES||coords.runtime&&
            i.specials.filter{it.id in coords.scored}.all{it.id in previousSlots})
        val premium=mutableListOf(zero)
        for(s in i.specials)premium+=premium.last()+b(s.seconds)-b(i.ordinary)
        fun cost(idx:Int,j:Int):Cost {
            val s=i.specials[idx]
            val ordinal=coords.scored[s.id]?:return Cost(zero,zero,zero)
            val work=b(c.headWork)+prefix[j]
            val start=b(c.headGross)+prefix[j]+b(i.ordinary)*b(j-1+i.lead)+premium[idx]
            val net=((b(coords.netOffset)+work*scale)*factor-netTotal*b(ordinal)).abs()
            val gross=((Big.TWO*(b(coords.grossOffset)+start*scale)+b(s.seconds)*scale)*factor-
                grossTwice*b(ordinal)).abs()
            return Cost(net,gross,net*grossTwice+gross*netTotal)
        }
        val last=n-1
        val first=i.firstSlot
        val scoredIndices=i.specials.indices.filter{i.specials[it].id in coords.scored}
        // Only source-defined lexicographic axes. Mixed-radix integer
        // encoding preserves order and exact equality, not relative weights.
        val tieLength=when(tie){Tie.KEEP_ALL->0;Tie.EDITOR_EARLIER->scoredIndices.size;Tie.RUNTIME_FEWER_MOVES->1}
        fun vector(idx:Int,j:Int):List<Big>{
            val v=cost(idx,j)
            val objective=if(coords.runtime)listOf(v.net,v.joint)else listOf(v.gross)
            val additional=when(tie){
                Tie.KEEP_ALL->emptyList()
                Tie.EDITOR_EARLIER->scoredIndices.map{if(it==idx)b(j)else zero}
                Tie.RUNTIME_FEWER_MOVES->listOf(if(idx in scoredIndices&&previousSlots[i.specials[idx].id]!=j)one else zero)
            }
            return objective+additional
        }
        val axes=(if(coords.runtime)2 else 1)+tieLength
        val ranges=MutableList(axes){zero}
        // Each axis is bounded analytically by the nonnegative sum of
        // contributions. The direct coordinates are evaluated once per
        // graph node for the telescoping coefficient, not once per layout.
        for(idx in i.specials.indices){
            val upper=MutableList(axes){zero}
            val lower=MutableList<Big?>(axes){null}
            for(j in first..last){
                val v=vector(idx,j)
                for(k in 0 until axes){upper[k]=upper[k].max(v[k]);lower[k]=lower[k]?.min(v[k])?:v[k]}
            }
            for(k in 0 until axes)ranges[k]+=upper[k]-(lower[k]?:zero)
        }
        val radix=MutableList(axes){one}
        for(k in axes-2 downTo 0)radix[k]=radix[k+1]*(ranges[k+1]+one)
        fun encoded(v:List<Big>)=v.indices.fold(zero){sum,k->sum+v[k]*radix[k]}
        val weights=MutableList(graph.size){zero}
        for(idx in i.specials.indices)for(j in first until last){
            val node=graph.nodeAt(j,idx+1)
            weights[node]+=encoded(vector(idx,j))-encoded(vector(idx,j+1))
        }
        val infinity=weights.fold(one){sum,w->sum+w.abs()}
        val net=Network(graph.size)
        for((u,v) in graph.implications)net.add(u,v,infinity)
        for(k in weights.indices)if(k!=graph.top&&k!=graph.bottom){
            val w=weights[k]
            if(w>zero)net.add(k,graph.bottom,w)
            if(w<zero)net.add(graph.top,k,-w)
        }
        net.flow(graph.top,graph.bottom)
        val residual=net.residual()
        fun reachable(origin:Int,reverse:Boolean):BooleanArray {
            val adj=Array(graph.size){mutableListOf<Int>()}
            for((u,v) in residual)if(reverse)adj[v].add(u)else adj[u].add(v)
            val yes=BooleanArray(graph.size);val q=java.util.ArrayDeque<Int>();yes[origin]=true;q.add(origin)
            while(q.isNotEmpty())for(v in adj[q.removeFirst()])if(!yes[v]){yes[v]=true;q.add(v)}
            return yes
        }
        val must=reachable(graph.top,false)
        val never=reachable(graph.bottom,true)
        check(!must[graph.bottom])
        fun firstWhere(test:(Int)->Boolean):Int {
            var lo=first;var hi=last
            while(lo<hi){val j=lo+(hi-lo)/2;if(test(j))hi=j else lo=j+1}
            return lo
        }
        val slotRanges=i.specials.indices.map{idx->
            firstWhere{j->!never[graph.nodeAt(j,idx+1)]}..firstWhere{j->must[graph.nodeAt(j,idx+1)]}
        }
        val witness=slotRanges.map{it.last}
        val total=Cost(
            c.fixedNetNumerator+witness.withIndex().fold(zero){sum,(idx,j)->sum+cost(idx,j).net},
            c.fixedGrossNumerator+witness.withIndex().fold(zero){sum,(idx,j)->sum+cost(idx,j).gross},
            zero)
        val nn=X.Ratio.of(total.net,netTotal*factor);val gg=X.Ratio.of(total.gross,grossTwice*factor)
        return Result(X.Balance(nn,gg,nn+gg),slotRanges,residual,graph.top,graph.bottom,
            if(slotRanges.all{it.first==it.last})witness else null,witness)
    }
}
