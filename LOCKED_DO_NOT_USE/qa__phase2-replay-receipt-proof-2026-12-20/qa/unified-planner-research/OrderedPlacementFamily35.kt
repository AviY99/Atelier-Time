package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.unified.OrderedPlacementBounds35.Cost

/** A receipt defect occurs in some ordered path iff it is fixed for an
 * eligible profile or some ordinal has a defective slot that extends to a
 * complete ordered path. No need to count all distinct receipt scopes. */
internal object ReceiptCoverage35 {
    fun <K> allVerified(profiles:List<SymbolicScopeCatalog35.Profile<K>>,m:Int,
        badFixed:(K)->Boolean,badA:(List<SymbolicScopeCatalog35.Token>,Int)->Boolean):Boolean{
        require(m>0)
        for(p in profiles){
            val n=p.slots.size
            if(n<m)continue
            if(badFixed(p.fixed))return false
            for(i in 0 until m)for(j in i..n-m+i)if(badA(p.slots[j],i))return false
        }
        return true
    }
}

/** Exact compact family of all tied net-then-gross optima for the explicitly
 * constrained query. Indexing is only a mathematical address, not a
 * preference, product tie-break or consent decision. Each requested path
 * can be generated directly; no enumeration of other paths is needed. */
internal class OrderedPlacementFamily35 private constructor(
    val cost:Cost,val paths:B,
    private val costs:List<List<Cost>>,
    private val allowed:List<List<Boolean>>,
    private val bits:List<List<Int>>,
    private val initial:Int,
    private val dp:Array<Array<Array<Node?>>>){
    private data class Node(val cost:Cost,val count:B)
    private val m=costs.size
    private val n=costs.first().size
    private fun take(i:Int,j:Int,k:Int):Node?{
        if(i>=m||j>=n||!allowed[i][j])return null
        val next=dp[i+1][j+1][k or bits[i][j]]?:return null
        return Node(costs[i][j]+next.cost,next.count)
    }
    fun at(rank:B):List<Int>{
        require(rank.signum()>=0&&rank<paths)
        var r=rank;var i=0;var j=0;var k=initial
        val out=ArrayList<Int>(m)
        while(i<m){
            val node=dp[i][j][k]?:error("missing optimal state")
            val a=take(i,j,k)
            val count=if(a!=null&&a.cost==node.cost)a.count else B.ZERO
            if(r<count){out+=j;k=k or bits[i][j];i++;j++}
            else{r-=count;j++}
        }
        check(r==B.ZERO)
        return out
    }
    fun rank(path:List<Int>):B?{
        if(path.size!=m||path.zipWithNext().any{(a,b)->a>=b}||path.any{it !in 0 until n})return null
        var r=B.ZERO;var i=0;var j=0;var k=initial
        while(i<m){
            val node=dp[i][j][k]?:return null
            val a=take(i,j,k)
            val count=if(a!=null&&a.cost==node.cost)a.count else B.ZERO
            if(path[i]==j){
                if(count==B.ZERO)return null
                k=k or bits[i][j];i++;j++
            }else{
                r+=count
                if(j>=n||dp[i][j+1][k]?.cost!=node.cost)return null
                j++
            }
        }
        return if(k==3&&r<paths)r else null
    }
    companion object{
        fun solve(cost:List<List<Cost>>,base:List<Cost>,nd:B,gd:B,bn:B,bg:B,staticStrict:Boolean,additional:List<List<Boolean>>?=null,staticAdditional:Boolean=false):OrderedPlacementFamily35?{
            val m=cost.size;require(m>0&&base.size==m)
            val n=cost.first().size;require(n>=m&&cost.all{it.size==n}&&listOf(nd,gd,bn,bg).all{it.signum()>0})
            require(additional==null||additional.size==m&&additional.all{it.size==n})
            val initial=(if(staticStrict)1 else 0) or (if(additional==null||staticAdditional)2 else 0)
            val comp=cost.mapIndexed{i,row->row.map{v->
                (v.net*bn).compareTo(base[i].net*nd) to (v.gross*bg).compareTo(base[i].gross*gd)}}
            val allowed=comp.map{r->r.map{(a,b)->a<=0&&b<=0}}
            val bits=comp.mapIndexed{i,r->r.mapIndexed{j,(a,b)->(if(a<0||b<0)1 else 0) or (if(additional?.get(i)?.get(j)==true)2 else 0)}}
            val d=Array(m+1){Array(n+1){arrayOfNulls<Node>(4)}}
            for(j in 0..n)d[m][j][3]=Node(Cost(B.ZERO,B.ZERO),B.ONE)
            fun best(a:Node?,b:Node?):Node?{
                if(a==null)return b;if(b==null)return a
                val cmp=compareValuesBy(a.cost,b.cost,{it.net},{it.gross})
                return if(cmp<0)a else if(cmp>0)b else a.copy(count=a.count+b.count)
            }
            for(i in m-1 downTo 0)for(j in n-1 downTo 0)for(k in 0..3){
                val next=if(allowed[i][j])d[i+1][j+1][k or bits[i][j]] else null
                d[i][j][k]=best(d[i][j+1][k],next?.let{Node(cost[i][j]+it.cost,it.count)})
            }
            val root=d[0][0][initial]?:return null
            return OrderedPlacementFamily35(root.cost,root.count,cost,allowed,bits,initial,d)
        }
    }
}
