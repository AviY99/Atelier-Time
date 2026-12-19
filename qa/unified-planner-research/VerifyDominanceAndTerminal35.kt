package atelier.research.unified

import java.math.BigInteger as B
import kotlin.random.Random
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.OrderedDominanceFamily35 as D

/** Exact small-domain oracle: bounded testing only, never a runtime search. */
fun main(){
    val r=Random(354535)
    fun vectors(n:Int,m:Int,allowed:(Int,Int)->Boolean):List<List<Int>>{
        val out=mutableListOf<List<Int>>()
        fun visit(p:List<Int>){
            if(p.size==m){out+=p;return}
            for(j in (p.lastOrNull()?.plus(1)?:0) until n)if(allowed(p.size,j))visit(p+j)
        }
        visit(emptyList());return out
    }
    var cases=0;var total=0;var maxStates=0
    repeat(1000){
        val n=r.nextInt(1,8);val m=r.nextInt(1,n+1)
        val target=List(m){List(n){r.nextInt(0,5)!=0}}
        val comps=List(r.nextInt(0,4)){
            val q=r.nextInt(1,8)
            D.Comparison(List(m){List(n){List(q){r.nextInt(0,3)}}},r.nextBoolean())
        }
        val paths=vectors(n,m){i,j->target[i][j]}
        val expected=paths.filter{a->comps.none{c->
            vectors(c.local.first().first().size,m){i,j->c.local[i][a[i]][j]!=0}.any{b->
                c.fixedStrict||b.indices.any{i->c.local[i][a[i]][b[i]]==2}
            }
        }}
        val f=D.solve(target,comps)
        check(f.paths==B.valueOf(expected.size.toLong())){"family count at $it"}
        for((i,p)in expected.withIndex()){val k=B.valueOf(i.toLong());check(f.at(k)==p&&f.rank(p)==k)}
        for(p in paths)if(p !in expected)check(f.rank(p)==null)
        cases++;total+=expected.size;maxStates=maxOf(maxStates,f.states)
    }
    val large=D.solve(List(20){List(80){true}},emptyList())
    val choose=(1..20).fold(B.ONE){a,i->a*B.valueOf((81-i).toLong())/B.valueOf(i.toLong())}
    check(large.paths==choose&&large.at(B.ZERO)==(0 until 20).toList()&&large.at(choose-B.ONE)==(60 until 80).toList())
    check(large.states<1600)
    check(D.local(setOf("a"),setOf("a","b"),B.ONE,B.ONE,B.TWO,B.TWO,B.ONE,B.ONE,B.ONE,B.ONE)==2)
    check(D.local(setOf("c"),setOf("a","b"),B.ONE,B.ONE,B.TWO,B.TWO,B.ONE,B.ONE,B.ONE,B.ONE)==0)
    var terminals=0
    repeat(2400){
        val n=r.nextInt(1,70);val p=r.nextLong(60,2501);val w=r.nextLong(0,n*p+1000)
        val mode=U.Mode.values()[it%3];val den=r.nextLong(2,15);val num=r.nextLong(1,den)
        val ref=U.zeroLossTargets(n,w,mode,p,num,den).any{v->v.all{it>=B.valueOf(60)&&it<=B.valueOf(w)}&&v.last()<=B.valueOf(p)}
        check(ref==CleanDomain35.exactTerminalCount(n,w,mode,p,num,den)){"terminal count n=$n w=$w P=$p mode=$mode"}
        terminals++
    }
    println("DOMINANCE_FAMILY_EQUIVALENT cases=$cases undominated_paths=$total max_small_states=$maxStates large_paths=${large.paths} large_states=${large.states} TERMINAL_COUNT_EQUIVALENT cases=$terminals")
}
