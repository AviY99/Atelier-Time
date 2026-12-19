package atelier.research.unified
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.ExactScopePreference35 as E
import java.math.BigInteger as B
import kotlin.random.Random

fun main(){
    val rng=Random(350456)
    data class Witness(val id:Int,val slots:List<Int>,val single:Int,val utility:B,val fixed:Int,val receipts:List<Set<S.Token>>)
    var cases=0;var raw=0;var kept=0
    repeat(850){
        val m=rng.nextInt(1,4)
        val input=List(rng.nextInt(1,6)){i->
            val n=rng.nextInt(m,7)
            val prefix=mutableListOf<S.Token>()
            val slots=(0 until n).map{j->
                if(j>0&&rng.nextBoolean())prefix+=S.Token("pose-$j",rng.nextLong(60,63))
                prefix.toList()
            }
            E.Input(S.Profile(i,rng.nextInt(0,3),slots,rng.nextInt(0,2),B.valueOf(rng.nextLong(0,5))),
                List(m){List(n){rng.nextInt(0,5)!=0}})
        }
        val witnesses=mutableListOf<Witness>()
        fun visit(x:E.Input<Int>,p:List<Int>){
            if(p.size==m){val a=x.profile;witnesses+=Witness(a.id,p,a.single,a.utility,a.fixed,p.map{a.slots[it].toSet()});return}
            for(j in (p.lastOrNull()?.plus(1)?:0) until x.profile.slots.size)if(x.allowed[p.size][j])visit(x,p+j)
        }
        for(x in input)visit(x,emptyList())
        val expected=witnesses.groupBy{it.fixed to it.receipts}.values.flatMap{group->
            val s=group.minOf{it.single};val best=group.filter{it.single==s}.maxOf{it.utility}
            group.filter{it.single==s&&it.utility==best}
        }.groupBy{it.id}
        val got=E.solve(input,m)
        for(c in got){
            // Restore the independent DFS lexicographic order after grouping by consent.
            val members=expected[c.input.profile.id].orEmpty().map{it.slots}.toSet()
            val ps=witnesses.filter{it.id==c.input.profile.id&&it.slots in members}.map{it.slots}
            check(c.paths==B.valueOf(ps.size.toLong())){"count at case $it profile ${c.input.profile.id}"}
            for((i,p)in ps.withIndex()){
                val k=B.valueOf(i.toLong());check(c.family.at(k)==p&&c.family.rank(p)==k){"rank at case $it profile ${c.input.profile.id}: expected $p got ${c.family.at(k)}"}
            }
        }
        cases++;raw+=witnesses.size;kept+=expected.values.sumOf{it.size}
    }
    val m=12;val n=40
    val all=List(n){emptyList<S.Token>()};val allowed=List(m){List(n){true}}
    val p= listOf(E.Input(S.Profile(0,0,all,0,B.ONE),allowed),
        E.Input(S.Profile(1,0,all,0,B.TWO),allowed),
        E.Input(S.Profile(2,1,all,0,B.ONE),allowed))
    val result=E.solve(p,m)
    val size=S.choose(n,m)
    check(result[0].paths==B.ZERO&&result[1].paths==size&&result[2].paths==size)
    println("SAME_SCOPE_PREFERENCE_EQUIVALENT cases=$cases raw_paths=$raw retained_paths=$kept large_scope_paths=$size")
}
