package atelier.research.unified

import java.math.BigInteger as B
import kotlin.random.Random
import atelier.research.unified.SymbolicScopeCatalog35 as C

/** Independent full slot-combination oracle; scopes are full ordered
 * per-Special token tuples, never inferred via the catalog's families. */
fun main(){
    val rng=Random(35019);var checks=0;var cases=0;var paths=0L
    fun ck(v:Boolean,m:String){checks++;check(v){m}}
    fun b(x:Long)=B.valueOf(x)
    repeat(6000){case->
        val m=rng.nextInt(1,5)
        val ps=List(rng.nextInt(1,8)){id->
            val n=rng.nextInt(1,10);val first=rng.nextInt(0,2)
            val short=List(n){rng.nextBoolean()};val d=List(n){i->if(short[i])rng.nextInt(60,66).toLong() else 90L}
            val slots=(first until n).map{j->(0 until j).filter{short[it]}.map{C.Token("p$it",d[it])}}
            C.Profile(id,rng.nextInt(0,3),slots,rng.nextInt(0,2),b(rng.nextInt(1,5).toLong()))
        }
        fun badFixed(k:Int)=k==2
        fun badA(p:List<C.Token>,i:Int)=p.any{it.seconds==61L&&it.id=="p$i"}
        data class Scope(val fixed:Int,val a:List<List<C.Token>>)
        val groups=linkedMapOf<Scope,MutableSet<C.Profile<Int>>>();var raw=0L
        for(p in ps){
            fun walk(j:Int,soFar:List<List<C.Token>>){
                if(soFar.size==m){raw++;groups.getOrPut(Scope(p.fixed,soFar)){linkedSetOf()}+=p;return}
                for(k in j until p.slots.size)walk(k+1,soFar+listOf(p.slots[k]))
            }
            walk(0,emptyList())
        }
        val x=C.count(ps,m,::badFixed,::badA)
        val per=groups.values.sumOf{it.size.toLong()}
        val unique=groups.values.count{it.size==1}
        val max=groups.values.count{g->val mode=g.minOf{it.single};val y=g.filter{it.single==mode};val u=y.maxOf{it.utility};y.count{it.utility==u}==1}
        val bad=groups.keys.count{g->badFixed(g.fixed)||g.a.withIndex().any{(i,a)->badA(a,i)}}
        ck(x.rawPaths==b(raw),"raw $case")
        ck(x.exactScopes==b(groups.size.toLong()),"scopes $case")
        ck(x.profileScopes==b(per),"profile scopes $case")
        ck(x.uniqueProfile==b(unique.toLong())&&x.multiProfile==b((groups.size-unique).toLong()),"cohort $case")
        ck(x.uniqueUtility==b(max.toLong())&&x.tiedUtility==b((groups.size-max).toLong()),"utility $case")
        ck(x.receiptReview==b(bad.toLong()),"receipt $case")
        paths+=raw;cases++
    }
    println("symbolic_catalog35 cases=$cases raw_paths=$paths checks=$checks failures=0")
}
