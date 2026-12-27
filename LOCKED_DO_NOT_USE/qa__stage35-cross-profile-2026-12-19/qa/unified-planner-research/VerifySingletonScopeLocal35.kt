package atelier.research.unified
import atelier.research.unified.SingletonScopeLocal35 as S
import java.math.BigInteger as B
import kotlin.random.Random

fun main(){
    val rng=Random(35191);var paths=0L;var checks=0;var cases=0
    repeat(5000){
        val n=rng.nextInt(1,10);val m=rng.nextInt(1,5)
        val slot=BooleanArray(n){rng.nextBoolean()};val last=BooleanArray(n){rng.nextBoolean()}
        val costs=List(m){List(n){S.Cost(B.valueOf(rng.nextInt(0,10).toLong()),B.valueOf(rng.nextInt(0,10).toLong()))}}
        val paths0=mutableListOf<List<Int>>()
        fun walk(j:Int,p:List<Int>){
            if(p.size==m){paths0+=p;return}
            for(k in j until n)if(slot[k]&&(p.size!=m-1||last[k]))walk(k+1,p+k)
        }
        walk(0,emptyList())
        fun dominates(a:List<Int>,d:List<Int>)=a!=d&&a.indices.all{i->
            val x=costs[i][a[i]];val y=costs[i][d[i]]
            a[i]<=d[i]&&x.net<=y.net&&x.gross<=y.gross
        }
        val remaining=paths0.count{d->paths0.none{a->dominates(a,d)}}
        val x=S.count(slot,last,costs)
        check(x.paths==B.valueOf(paths0.size.toLong()));checks++
        check(x.frontier==B.valueOf(remaining.toLong()));checks++
        check(x.dominated==B.valueOf((paths0.size-remaining).toLong()));checks++
        cases++;paths+=paths0.size
    }
    println("singleton_local35 cases=$cases paths=$paths checks=$checks mismatches=0")
}
