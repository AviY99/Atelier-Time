package atelier.research.unified

import java.math.BigInteger as B

/** Exact union of finite receipt sets from ordered, labeled reset graphs.
 * Labels along a single native path are disjoint by phase/ordinal identity.
 * Canonical zero-suppressed set diagrams merge duplicate receipts without
 * listing placements or receipts. Rank is an address, never a preference. */
internal class ReceiptGraphIndex35<A>(private val graphs:List<Graph<A>>,order:Comparator<A>?=null){
    data class Graph<A>(val id:Int,val slots:Int,val specials:Int,val base:Set<A>,
        val edge:(Int,Int,Int)->Set<A>,val tail:(Int)->Set<A>)
    data class Entry<A>(val id:Int,val slots:List<Int>,val receipt:Set<A>)
    private data class Node(val variable:Int,val low:Int,val high:Int)
    private val nodes=mutableListOf(Node(Int.MAX_VALUE,0,0),Node(Int.MAX_VALUE,1,1))
    private val unique=mutableMapOf<Node,Int>()
    private val atoms=linkedMapOf<A,Int>()
    private val byId=mutableListOf<A>()
    private val unions=mutableMapOf<Pair<Int,Int>,Int>()
    private val insertions=mutableMapOf<Pair<Int,Int>,Int>()
    private val counts=mutableMapOf(0 to B.ZERO,1 to B.ONE)
    private fun atom(a:A)=atoms.getOrPut(a){byId.add(a);byId.lastIndex}
    private fun node(v:Int,l:Int,h:Int):Int{
        if(h==0)return l
        check(v<nodes[l].variable&&v<nodes[h].variable)
        val key=Node(v,l,h)
        return unique.getOrPut(key){nodes.add(key);nodes.lastIndex}
    }
    private fun union(a:Int,b:Int):Int{
        if(a==0||a==b)return b
        if(b==0)return a
        return unions.getOrPut(minOf(a,b) to maxOf(a,b)){
            val x=nodes[a];val y=nodes[b]
            when{
                x.variable==y.variable->node(x.variable,union(x.low,y.low),union(x.high,y.high))
                x.variable<y.variable->node(x.variable,union(x.low,b),x.high)
                else->node(y.variable,union(a,y.low),y.high)
            }
        }
    }
    private fun insert(root:Int,v:Int):Int{
        if(root==0)return 0
        return insertions.getOrPut(root to v){
            val x=nodes[root]
            when{
                v<x.variable->node(v,0,root)
                v==x.variable->node(v,0,union(x.low,x.high))
                else->node(x.variable,insert(x.low,v),insert(x.high,v))
            }
        }
    }
    // Insert largest variable first, so earlier labels prepend rather
    // than repeatedly reconstructing the same prefix nodes.
    private fun add(root:Int,label:Set<A>):Int=label.map(::atom).sortedDescending().fold(root){a,v->insert(a,v)}
    private fun count(root:Int):B=counts.getOrPut(root){val n=nodes[root];count(n.low)+count(n.high)}
    private fun contains(root:Int,receipt:Set<A>):Boolean{
        val ids=receipt.map{atoms[it]?:return false}.sorted()
        var i=0;var r=root
        while(r>1){
            val n=nodes[r];val x=ids.getOrNull(i)?:Int.MAX_VALUE
            if(x<n.variable)return false
            r=if(x==n.variable){i++;n.high}else n.low
        }
        return r==1&&i==ids.size
    }
    private inner class Family(val graph:Graph<A>){
        private val memo=mutableMapOf<Pair<Int,Int>,Int>()
        fun suffix(i:Int,last:Int):Int=memo.getOrPut(i to last){
            if(i==graph.specials)add(1,graph.tail(last))
            else{
                var r=0
                for(j in graph.slots-(graph.specials-i) downTo last+1){
                    r=union(r,add(suffix(i+1,j),graph.edge(i,last,j)))
                }
                r
            }
        }
        val root=add(suffix(0,-1),graph.base)
        fun witness(receipt:Set<A>):Entry<A>{
            check(receipt.containsAll(graph.base))
            var remaining=receipt-graph.base;var last=-1
            val out=mutableListOf<Int>()
            for(i in 0 until graph.specials){
                val j=(last+1..graph.slots-(graph.specials-i)).first{j->
                    val label=graph.edge(i,last,j)
                    remaining.containsAll(label)&&contains(suffix(i+1,j),remaining-label)
                }
                remaining=remaining-graph.edge(i,last,j);last=j;out+=j
            }
            check(remaining==graph.tail(last))
            return Entry(graph.id,out,receipt)
        }
    }
    init{
        require(graphs.all{it.specials>0&&it.slots>=it.specials})
        if(order!=null){
            // Collect only labels of reachable graph transitions, not paths.
            // A deterministic absolute atom order permits structural sharing.
            val universe=mutableSetOf<A>()
            for(g in graphs){
                universe+=g.base
                for(i in 0 until g.specials){
                    val lasts=if(i==0)-1..-1 else i-1..g.slots-(g.specials-i)-1
                    for(last in lasts)for(j in last+1..g.slots-(g.specials-i))universe+=g.edge(i,last,j)
                }
                for(last in g.specials-1 until g.slots)universe+=g.tail(last)
            }
            universe.sortedWith(order).forEach{atom(it)}
        }
    }
    private val families=graphs.map{Family(it)}
    private fun join(from:Int,to:Int):Int{
        if(from==to)return 0
        if(to==from+1)return families[from].root
        val mid=(from+to)/2
        return union(join(from,mid),join(mid,to))
    }
    private val root=join(0,families.size)
    init{
        // All reachable suffix roots have been built. Rank/witness queries
        // only read the diagram and memoized suffix roots.
        unique.clear();unions.clear();insertions.clear()
    }
    val receipts:B get()=count(root)
    val states:Int get()=nodes.size
    fun at(rank:B):Entry<A>{
        require(rank.signum()>=0&&rank<receipts)
        var r=rank;var n=root;val out=linkedSetOf<A>()
        while(n>1){
            val x=nodes[n];val c=count(x.low)
            if(r<c)n=x.low else{r-=c;out+=byId[x.variable];n=x.high}
        }
        check(n==1&&r==B.ZERO)
        return families.first{contains(it.root,out)}.witness(out)
    }
}
