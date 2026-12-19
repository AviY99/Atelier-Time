package atelier.research.unified
import atelier.research.unified.SlotDominanceBound35 as D
import java.math.BigInteger as B
import kotlin.random.Random

/** Independent full path enumeration, including equality and overlapping
 * seed coverage. Pure proof diagnostic, not a timer or Android test. */
fun main(){
    val random=Random(351219)
    var cases=0;var paths=0L;var dominated=0L;var assertions=0L
    for(n in 1..10)for(first in 0..1)for(m in 0..minOf(4,n-first))for(seedCount in 0..4)repeat(20){r->
        val seeds=List(seedCount){s->D.Seed(r%4==0&&s%2==0,List(m){List(n){
            when(r%5){0->D.Local.EQUAL;1->D.Local.STRICT;2->D.Local.WORSE;else->D.Local.entries[random.nextInt(3)]}
        }})}
        var all=0L;var strict=0L
        fun enumerate(p:List<Int>){
            if(p.size==m){
                all++;if(seeds.any{s->p.withIndex().all{s.local[it.index][it.value]!=D.Local.WORSE}&&
                    (s.globallyStrict||p.withIndex().any{s.local[it.index][it.value]==D.Local.STRICT})})strict++
                return
            }
            for(j in (p.lastOrNull()?:first-1)+1 until n)enumerate(p+j)
        }
        enumerate(emptyList())
        val a=D.count(n,first,m,seeds)
        check(a.total==B.valueOf(all));assertions++
        check(a.dominated==B.valueOf(strict));assertions++
        paths+=all;dominated+=strict;cases++
    }
    println("slot_dominance_bound35 cases=$cases paths=$paths dominated=$dominated assertions=$assertions mismatches=0")
}
