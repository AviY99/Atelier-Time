package atelier.research.unified

import java.math.BigInteger as B

/** Exact profile-local placement bounds. All replacements are genuine,
 * movable in fixed ordinal order; each ordinal/slot has independent
 * affine net/gross coordinate cost. Denominators are fixed per profile.
 * No risk waiver, scalar weighting, new threshold, or decision routing. */
internal object OrderedPlacementBounds35 {
    data class Cost(val net:B,val gross:B){
        init { require(net.signum()>=0&&gross.signum()>=0) }
        operator fun plus(v:Cost)=Cost(net+v.net,gross+v.gross)
    }
    enum class Objective { NET, GROSS, NET_THEN_GROSS }
    data class Optimum(val cost:Cost,val paths:B,val witness:List<Int>)
    data class Strict(val weak:B,val strict:B,val witness:List<Int>?)
    data class Result(val net:Optimum,val gross:Optimum,val joint:Optimum,
        val ordinalNet:List<Optimum>,val ordinalGross:List<Optimum>,val allPaths:B)
    private val z=B.ZERO
    private val zero=Cost(z,z)
    private fun validate(cost:List<List<Cost>>):Pair<Int,Int>{
        val m=cost.size;require(m>0)
        val n=cost.first().size;require(n>=m&&cost.all{it.size==n})
        return n to m
    }
    private fun compare(a:Cost,b:Cost,o:Objective)=when(o){
        Objective.NET->a.net.compareTo(b.net)
        Objective.GROSS->a.gross.compareTo(b.gross)
        Objective.NET_THEN_GROSS->compareValuesBy(a,b,{it.net},{it.gross})
    }
    private fun best(a:Optimum?,b:Optimum?,o:Objective):Optimum?{
        if(a==null)return b;if(b==null)return a
        val c=compare(a.cost,b.cost,o)
        return if(c<0)a else if(c>0)b else a.copy(paths=a.paths+b.paths)
    }
    fun minimum(cost:List<List<Cost>>,o:Objective):Optimum{
        val(n,m)=validate(cost)
        var prev=arrayOfNulls<Optimum>(n)
        for(i in 0 until m){
            var prefix:Optimum?=null
            val next=arrayOfNulls<Optimum>(n)
            for(j in 0 until n){
                if(i>0&&j>0)prefix=best(prefix,prev[j-1],o)
                if(i==0)next[j]=Optimum(cost[i][j],B.ONE,listOf(j))
                else if(prefix!=null)next[j]=Optimum(prefix.cost+cost[i][j],prefix.paths,prefix.witness+j)
            }
            prev=next
        }
        return prev.fold(null as Optimum?){a,b->best(a,b,o)}!!
    }
    fun bounds(cost:List<List<Cost>>):Result{
        val(n,m)=validate(cost)
        fun ord(i:Int,o:Objective):Optimum{
            // Every slot in this range extends to a complete ordered path.
            // Count ties of this ordinate alone with all legal extensions.
            var v:Optimum?=null
            for(j in i..n-m+i){
                val path=(0 until i).toList()+j+(j+1 until j+1+m-i-1).toList()
                val paths=SymbolicScopeCatalog35.choose(j,i)*SymbolicScopeCatalog35.choose(n-j-1,m-i-1)
                v=best(v,Optimum(cost[i][j],paths,path),o)
            }
            return v!!
        }
        return Result(minimum(cost,Objective.NET),minimum(cost,Objective.GROSS),minimum(cost,Objective.NET_THEN_GROSS),
            (0 until m).map{ord(it,Objective.NET)},(0 until m).map{ord(it,Objective.GROSS)},SymbolicScopeCatalog35.choose(n,m))
    }
    /** Exact counts of ordered paths on which every individual net/gross
     * error is no worse than the baseline. Aggregate net/gross/joint are
     * consequently no worse. A strict improvement on any local or fixed
     * axis makes the path strict. This ignores consent scope only as a
     * diagnostic relaxation; never promotes such a path to approval. */
    fun noWorse(cost:List<List<Cost>>,base:List<Cost>,netDen:B,grossDen:B,baseNetDen:B,baseGrossDen:B,
        staticStrict:Boolean):Strict{
        val(n,m)=validate(cost)
        require(base.size==m&&listOf(netDen,grossDen,baseNetDen,baseGrossDen).all{it.signum()>0})
        data class Count(val count:B,val witness:List<Int>)
        fun add(a:Count?,b:Count?):Count?=if(a==null)b else if(b==null)a else a.copy(count=a.count+b.count)
        var prev=Array(n){arrayOfNulls<Count>(2)}
        for(i in 0 until m){
            val prefix=arrayOfNulls<Count>(2);val next=Array(n){arrayOfNulls<Count>(2)}
            for(j in 0 until n){
                if(i>0&&j>0)for(k in 0..1)prefix[k]=add(prefix[k],prev[j-1][k])
                val x=cost[i][j];val y=base[i]
                val c=(x.net*baseNetDen).compareTo(y.net*netDen)
                val g=(x.gross*baseGrossDen).compareTo(y.gross*grossDen)
                if(c>0||g>0)continue
                val strict=if(c<0||g<0||staticStrict)1 else 0
                if(i==0)next[j][strict]=Count(B.ONE,listOf(j))
                else for(k in 0..1)prefix[k]?.let{a->
                    val d=maxOf(k,strict);next[j][d]=add(next[j][d],Count(a.count,a.witness+j))
                }
            }
            prev=next
        }
        val eq=prev.fold(null as Count?){a,b->add(a,b[0])}
        val strict=prev.fold(null as Count?){a,b->add(a,b[1])}
        return Strict((eq?.count?:z)+(strict?.count?:z),strict?.count?:z,strict?.witness)
    }
    /** Best existing placement objective among strict componentwise
     * improvement paths for this exact profile. No new product priority:
     * this is a query, not a selector between distinct consent scopes.
     * Preserve exact tie count with a representative for native projection.
     * Do not present a representative as a complete choice set. */
    fun bestStrict(cost:List<List<Cost>>,base:List<Cost>,netDen:B,grossDen:B,baseNetDen:B,baseGrossDen:B,
        staticStrict:Boolean,additional:List<List<Boolean>>?=null,staticAdditional:Boolean=false):Optimum?{
        val(n,m)=validate(cost)
        require(base.size==m&&listOf(netDen,grossDen,baseNetDen,baseGrossDen).all{it.signum()>0})
        require(additional==null||additional.size==m&&additional.all{it.size==n})
        // Bits are independent exact predicates: a strict improvement and
        // a new/changed relation (when the caller requests that scope).
        // No ranking between receipt scopes and no enumeration of paths.
        val initial=(if(staticStrict)1 else 0) or (if(additional==null||staticAdditional)2 else 0)
        val objective=Objective.NET_THEN_GROSS
        var prev=Array(n){arrayOfNulls<Optimum>(4)}
        for(i in 0 until m){
            val prefix=arrayOfNulls<Optimum>(4)
            val next=Array(n){arrayOfNulls<Optimum>(4)}
            for(j in 0 until n){
                if(i>0&&j>0)for(k in 0..3)prefix[k]=best(prefix[k],prev[j-1][k],objective)
                val x=cost[i][j];val y=base[i]
                val c=(x.net*baseNetDen).compareTo(y.net*netDen)
                val g=(x.gross*baseGrossDen).compareTo(y.gross*grossDen)
                if(c>0||g>0)continue
                val bits=(if(c<0||g<0)1 else 0) or (if(additional?.get(i)?.get(j)==true)2 else 0)
                if(i==0)next[j][initial or bits]=Optimum(x,B.ONE,listOf(j))
                else for(k in 0..3)prefix[k]?.let{a->
                    val d=k or bits
                    val v=Optimum(a.cost+x,a.paths,a.witness+j)
                    next[j][d]=best(next[j][d],v,objective)
                }
            }
            prev=next
        }
        return prev.fold(null as Optimum?){a,x->best(a,x[3],objective)}
    }
}
