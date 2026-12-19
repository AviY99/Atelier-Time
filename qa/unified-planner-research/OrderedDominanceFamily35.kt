package atelier.research.unified

import java.math.BigInteger as B

/** Compact exact NONDOMINATED family in a factored ordered-slot domain.
 * Each comparison profile has already passed the independent fixed
 * consent/utility/identity/ending predicates. At each ordinal, 0 denotes
 * incompatible, 1 no worse/equal, 2 no worse/strictly better. The caller
 * must certify this factorization and input family membership; this is
 * NOT a new product choice rule or an unrestricted native frontier proof.
 *
 * For a target prefix and each comparison profile, only the earliest
 * reachable ending of any no-worse prefix and of a STRICT prefix matter.
 * An earlier ending can extend to every continuation of a later ending.
 * Memoized product states represent all target paths exactly without
 * enumerating the target or comparison Cartesian products. State count
 * can still grow with the number of inequivalent profiles.
 */
internal class OrderedDominanceFamily35 private constructor(
    private val target:List<List<Boolean>>,comparisons:List<Comparison>){
    data class Comparison(val local:List<List<List<Int>>>,val fixedStrict:Boolean)
    private val m=target.size
    private val n=target.first().size
    private class Profile(val size:Int,val nextWeak:Array<Array<IntArray>>,
        val nextStrict:Array<Array<IntArray>>,val initialStrict:Boolean)
    private data class Front(val weak:Int,val strict:Int)
    private data class State(val i:Int,val last:Int,val fronts:List<Front>)
    private val family=comparisons.map{c->
        require(c.local.size==m&&c.local.all{it.size==n})
        val k=c.local.first().first().size
        require(k>0&&c.local.all{row->row.all{it.size==k&&it.all{v->v in 0..2}}})
        fun next(strict:Boolean)=Array(m){i->Array(n){j->
            IntArray(k+2){k}.also{a->
                for(t in k-1 downTo 0){
                    val v=c.local[i][j][t]
                    a[t]=if(if(strict)v==2 else v!=0)t else a[t+1]
                }
            }
        }}
        Profile(k,next(false),next(true),c.fixedStrict)
    }
    private val root=State(0,-1,family.map{Front(-1,if(it.initialStrict)-1 else it.size)})
    private val memo=mutableMapOf<State,B>()
    private fun extend(s:State,j:Int):State{
        val f=s.fronts.mapIndexed{k,old->
            val a=family[k]
            val w=a.nextWeak[s.i][j][old.weak+1]
            val keep=a.nextWeak[s.i][j][old.strict+1]
            val gain=a.nextStrict[s.i][j][old.weak+1]
            Front(w,minOf(keep,gain))
        }
        return State(s.i+1,j,f)
    }
    private fun count(s:State):B{
        if(s.i==m)return if(s.fronts.indices.any{s.fronts[it].strict<family[it].size})B.ZERO else B.ONE
        return memo.getOrPut(s){
            var sum=B.ZERO
            for(j in s.last+1..n-(m-s.i))if(target[s.i][j])sum+=count(extend(s,j))
            sum
        }
    }
    val paths:B get()=count(root)
    val states:Int get()=memo.size
    fun at(rank:B):List<Int>{
        require(rank.signum()>=0&&rank<paths)
        var r=rank;var s=root
        val out=ArrayList<Int>(m)
        while(s.i<m){
            var chosen=false
            for(j in s.last+1..n-(m-s.i)){
                if(!target[s.i][j])continue
                val q=extend(s,j);val c=count(q)
                if(r<c){out+=j;s=q;chosen=true;break}
                r-=c
            }
            check(chosen)
        }
        check(r==B.ZERO&&count(s)==B.ONE)
        return out
    }
    fun rank(path:List<Int>):B?{
        if(path.size!=m)return null
        var s=root;var r=B.ZERO
        for(j in path){
            if(j !in s.last+1..n-(m-s.i)||!target[s.i][j])return null
            for(k in s.last+1 until j)if(target[s.i][k])r+=count(extend(s,k))
            s=extend(s,j)
        }
        return if(count(s)==B.ONE)r else null
    }
    companion object{
        fun solve(target:List<List<Boolean>>,comparisons:List<Comparison>):OrderedDominanceFamily35{
            require(target.isNotEmpty()&&target.first().isNotEmpty()&&target.all{it.size==target.first().size})
            return OrderedDominanceFamily35(target,comparisons)
        }
        /** Exact subset and normalized per-ordinal placement relation.
         * Global fixed facts, equality of comparison input/denominators'
         * meaning and candidate eligibility must be certified by caller. */
        fun <T> local(a:Set<T>,b:Set<T>,an:B,ag:B,bn:B,bg:B,
            and:B,agd:B,bnd:B,bgd:B):Int{
            require(listOf(and,agd,bnd,bgd).all{it.signum()>0}&&listOf(an,ag,bn,bg).all{it.signum()>=0})
            if(!b.containsAll(a))return 0
            val net=(an*bnd).compareTo(bn*and);val gross=(ag*bgd).compareTo(bg*agd)
            return if(net>0||gross>0)0 else if(net<0||gross<0||a!=b)2 else 1
        }
    }
}
