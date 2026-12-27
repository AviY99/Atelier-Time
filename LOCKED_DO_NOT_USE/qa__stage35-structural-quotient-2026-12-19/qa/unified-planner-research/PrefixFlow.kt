package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.consent.ScopedConsent as C

/** Two laminar chains: global work prefixes and per-rest-group prefixes.
 * Convex piecewise-linear costs on integral flow arcs, exact lexicographic costs. */
internal object PrefixFlow {
    private val Z=B.ZERO
    private fun b(x:Long)=B.valueOf(x)
    data class Term(val a:B,val k:B,val weight:B) // weight * |a*x+k|, a>0
    data class Edge(val to:Int,val rev:Int,var cap:Long,val cost:B)
    data class Ref(val edge:Edge,val initial:Long)
    data class Result(val durations:List<Long>,val cost:B)
    fun solve(p:List<UnifiedSearch.Phase>,lo:List<Long>,hi:List<Long>,work:Long,caps:Map<String,Long>,
              prefix:Map<Int,LongRange>,poseCosts:Map<Int,List<Term>>,prefixCosts:Map<Int,List<Term>>,
              // secondary numeric tie on one duration; primary scale is applied by caller
              tie:Int=-1,sign:Int=0,requiredExposure:Map<String,Long> = emptyMap()):Result? {
        val poses=p.indices.filter{p[it].kind==C.Kind.POSE};val n=poses.size
        if(n==0)return if(work==0L)Result(lo,Z)else null
        val before=IntArray(p.size+1);for(i in p.indices)before[i+1]=before[i]+if(p[i].kind==C.Kind.POSE)1 else 0
        val minimum=poses.fold(Z){a,i->a+b(lo[i])};if(minimum>b(work))return null
        // source -> global prefix n -> ... -> prefix 1; withdraw each pose
        // -> group prefix i -> ... -> end of its safety group -> sink.
        val source=0;val g=1;val q=g+n;val sink=q+n
        val graph=Array(sink+1){mutableListOf<Edge>()}
        fun add(u:Int,v:Int,cap:Long,cost:B):Ref{val e=Edge(v,graph[v].size,cap,cost);val r=Edge(u,graph[u].size,0,-cost);graph[u].add(e);graph[v].add(r);return Ref(e,cap)}
        // All lower bounds enforced by dominating reward, checked after solve.
        // Upper bound on variation of all actual costs over [0,work].
        val scale=if(tie<0)B.ONE else b(work)+B.ONE
        val slope=(poseCosts.values.flatten()+prefixCosts.values.flatten()).fold(Z){a,t->a+t.weight*t.a.abs()}*scale+B.ONE
        val reward=slope*b(work)+B.ONE
        val mandatory=mutableListOf<Ref>()
        fun arcs(u:Int,v:Int,lower:Long,upper:Long,terms:List<Term>,extra:Int=0):List<Ref>{
            require(lower>=0&&upper>=lower)
            // Integer marginal cost changes only around zero crossing, or lower-bound reward cutoff.
            val cuts=sortedSetOf(0L,lower,upper)
            for(t in terms){val root=(-t.k).divide(t.a);for(d in -1L..2L){val x=root+b(d);if(x>Z&&x<b(upper))cuts+=x.toLong()}}
            val out=mutableListOf<Ref>();for((l,h) in cuts.zipWithNext())if(h>l){
                val marginal=terms.fold(Z){a,t->a+t.weight*((t.a*b(l+1)+t.k).abs()-(t.a*b(l)+t.k).abs())}*scale+b(extra.toLong())
                val ref=add(u,v,h-l,marginal-if(h<=lower)reward else Z);out+=ref;if(h<=lower)mandatory+=ref
            };return out
        }
        val ranges=Array(n+1){0L..work};ranges[n]=work..work
        val pc=Array(n+1){mutableListOf<Term>()}
        for((i,r) in prefix){val j=before[i];val a=maxOf(ranges[j].first,r.first);val z=minOf(ranges[j].last,r.last);if(a>z)return null;ranges[j]=a..z}
        if(0L !in ranges[0])return null
        for((i,t) in prefixCosts)pc[before[i]].addAll(t)
        for(j in n downTo 1){val r=ranges[j];arcs(if(j==n)source else g+j,g+j-1,r.first,r.last,pc[j])}
        val refs=Array(n){emptyList<Ref>()}
        for(j in poses.indices){val i=poses[j];if(lo[i]>minOf(hi[i],work))return null;refs[j]=arcs(g+j,q+j,lo[i],minOf(hi[i],work),poseCosts[i]?:emptyList(),if(i==tie)sign else 0)
            val next=poses.getOrNull(j+1);val reset=next==null||(i+1 until next).any{p[it].kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&p[it].lo>=300}
            val upper=minOf(work,1500L+minOf(Long.MAX_VALUE-1500,caps[p[i].id]?:0L))
            val wanted=requiredExposure[p[i].id]
            if(wanted==null)add(q+j,if(reset)sink else q+j+1,upper,Z)
            else {
                if(wanted<=0||wanted>Long.MAX_VALUE-1500)return null
                val lower=1500L+wanted;if(lower>upper)return null
                arcs(q+j,if(reset)sink else q+j+1,lower,upper,emptyList())
            }
        }
        var left=work;var total=Z
        while(left>0){
            val dist=arrayOfNulls<B>(graph.size);val prev=IntArray(graph.size){-1};val ei=IntArray(graph.size);val queue=java.util.ArrayDeque<Int>();val queued=BooleanArray(graph.size)
            dist[source]=Z;queue.add(source);queued[source]=true
            while(queue.isNotEmpty()){val u=queue.removeFirst();queued[u]=false;val du=dist[u]!!
                for((j,e) in graph[u].withIndex())if(e.cap>0){val v=du+e.cost;val old=dist[e.to];if(old==null||v<old){dist[e.to]=v;prev[e.to]=u;ei[e.to]=j;if(!queued[e.to]){queue.add(e.to);queued[e.to]=true}}}}
            if(prev[sink]<0)return null
            var d=left;var v=sink;while(v!=source){val u=prev[v];d=minOf(d,graph[u][ei[v]].cap);v=u}
            v=sink;while(v!=source){val u=prev[v];val e=graph[u][ei[v]];e.cap-=d;graph[v][e.rev].cap+=d;v=u};left-=d;total+=dist[sink]!!*b(d)
        }
        if(mandatory.any{it.edge.cap!=0L})return null
        val d=lo.toMutableList();for(j in poses.indices)d[poses[j]]=refs[j].sumOf{it.initial-it.edge.cap}
        return Result(d,total)
    }
}
