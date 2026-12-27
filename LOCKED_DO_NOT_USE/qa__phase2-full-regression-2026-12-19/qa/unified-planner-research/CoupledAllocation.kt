package atelier.research.compact

/** Exact integer L1 minimization when a placement boundary does not reset 25/5.
 * Segment totals are fixed, safety groups may cross segments. A capacitated
 * min-cost flow uses two marginal-cost arcs per pose. No duration sampling. */
internal class CoupledAllocation(
    private val lo:List<Int>,private val hi:List<Int>,private val target:List<Int>,
    boundaries:List<Int>,rests:List<Int>,prior:Int
){
    private val n=lo.size
    private val segment=IntArray(n)
    private val group=IntArray(n)
    private val caps:List<Int>
    private val count=boundaries.size-1
    init{
        for(j in 0 until count)for(i in boundaries[j] until boundaries[j+1])segment[i]=j
        var g=0;for(i in 0 until n){group[i]=g;if(i<rests.size&&rests[i]>=300)g++}
        caps=List(g+1){1500-if(it==0)prior else 0}
    }
    private data class Edge(val to:Int,val rev:Int,var cap:Int,val cost:Long)
    private data class Result(val loss:Long,val work:List<Int>)
    private fun run(sums:List<Int>,low:List<Int>,high:List<Int>,tie:Int=-1,sign:Int=0,upperSums:List<Int> = sums,totalWork:Int = sums.sum()):Result?{
        // The total possible tie change is <= 1500; primary integral L1 wins.
        val scale=if(tie<0)1L else 1501L
        val source=0;val first=1;val second=first+count;val sink=second+caps.size
        val graph=Array(sink+1){mutableListOf<Edge>()}
        fun add(a:Int,b:Int,cap:Int,cost:Long):Edge{
            require(cap>=0);val e=Edge(b,graph[b].size,cap,cost);val rev=Edge(a,graph[a].size,0,-cost)
            graph[a].add(e);graph[b].add(rev);return e
        }
        val need=sums.toIntArray();val upper=upperSums.toIntArray();val room=caps.toIntArray()
        for(i in 0 until n){if(low[i]>high[i])return null;need[segment[i]]-=low[i];upper[segment[i]]-=low[i];room[group[i]]-=low[i]}
        if(upper.any{it<0}||room.any{it<0})return null
        for(j in need.indices)need[j]=maxOf(0,need[j])
        if(need.indices.any{need[it]>upper[it]})return null
        val total=totalWork-low.sum()
        if(total<need.sum()||total>upper.sum())return null
        val relaxed=sums!=upperSums
        check(!relaxed||tie<0)
        // Lower-bound arcs must saturate. A missed integer unit costs
        // more than the maximum difference in L1 across all feasible flows.
        val mandatory=need.indices.map{j->
            val edge=add(source,first+j,need[j],if(relaxed) -(2L*totalWork+1) else 0)
            if(upper[j]>need[j])add(source,first+j,upper[j]-need[j],0)
            edge
        }
        for(j in room.indices)add(second+j,sink,room[j],0)
        val arcs=Array(n){mutableListOf<Pair<Edge,Int>>()}
        for(i in 0 until n){
            val middle=target[i].coerceIn(low[i],high[i]);val a=middle-low[i];val b=high[i]-middle
            val extra=if(i==tie)sign.toLong() else 0L
            if(a>0)arcs[i].add(add(first+segment[i],second+group[i],a,-scale+extra) to a)
            if(b>0)arcs[i].add(add(first+segment[i],second+group[i],b,scale+extra) to b)
        }
        var left=total
        while(left>0){
            val dist=LongArray(graph.size){Long.MAX_VALUE/4};val prev=IntArray(graph.size){-1};val edge=IntArray(graph.size)
            val queue=java.util.ArrayDeque<Int>();val inQueue=BooleanArray(graph.size)
            dist[source]=0;queue.add(source);inQueue[source]=true
            while(queue.isNotEmpty()){
                val u=queue.removeFirst();inQueue[u]=false
                for((j,e) in graph[u].withIndex())if(e.cap>0&&dist[u]+e.cost<dist[e.to]){
                    dist[e.to]=dist[u]+e.cost;prev[e.to]=u;edge[e.to]=j
                    if(!inQueue[e.to]){queue.add(e.to);inQueue[e.to]=true}
                }
            }
            if(prev[sink]<0)return null
            var d=left;var v=sink
            while(v!=source){val u=prev[v];d=minOf(d,graph[u][edge[v]].cap);v=u}
            v=sink;while(v!=source){val u=prev[v];val e=graph[u][edge[v]];e.cap-=d;graph[v][e.rev].cap+=d;v=u};left-=d
        }
        if(mandatory.any{it.cap!=0})return null
        val w=low.indices.map{i->low[i]+arcs[i].sumOf{(e,original)->original-e.cap}}
        return Result(w.indices.sumOf{kotlin.math.abs(w[it].toLong()-target[it])},w)
    }
    fun loss(sums:List<Int>):Long?=run(sums,lo,hi)?.loss
    fun relaxedLoss(lower:List<Int>,upper:List<Int>,total:Int):Long?=run(lower,lo,hi,upperSums=upper,totalWork=total)?.loss
    fun witness(sums:List<Int>,expected:Long):List<Int>{
        val low=lo.toMutableList();val high=hi.toMutableList()
        // The projection of integral optimal flows on a single pose is an
        // integer interval. Fix the lex-first duration then repeat for suffix.
        // For safety, confirm the chosen interior duration retains optimum;
        // fall back to checking every duration in lexical order if necessary.
        for(i in 0 until n){
            if(low[i]==high[i])continue
            val min=run(sums,low,high,i,1)?:error("no optimum");val max=run(sums,low,high,i,-1)?:error("no optimum")
            check(min.loss==expected&&max.loss==expected)
            val a=min.work[i];val b=max.work[i];val ordered=(a..b).sortedBy{it.toString()}
            var found=false
            for(d in ordered){low[i]=d;high[i]=d;if(run(sums,low,high)?.loss==expected){found=true;break}}
            check(found)
        }
        return low
    }
}
