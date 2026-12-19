package atelier.research.unified
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.ExactScopedNomination35 as Q
import java.math.BigInteger as B
import kotlin.random.Random
fun main(){
    val rng=Random(350458);var cases=0;var receipts=0
    repeat(420){
        val m=rng.nextInt(1,4)
        val ps=List(rng.nextInt(1,6)){id->
            val n=rng.nextInt(m,8)
            val list=mutableListOf<S.Token>()
            val slots=List(n){j->
                if(j>0&&rng.nextBoolean())list+=S.Token("p-$j",rng.nextLong(60,63))
                list.toList()
            }
            S.Profile(id,rng.nextInt(0,3),slots,0,B.ZERO)
        }
        val scopes=mutableSetOf<Q.Scope<Int>>()
        for(p in ps){
            fun visit(a:List<Int>){
                if(a.size==m){scopes+=Q.Scope(p.fixed,a.map{p.slots[it].toSet()});return}
                for(j in (a.lastOrNull()?.plus(1)?:0) until p.slots.size)visit(a+j)
            }
            visit(emptyList())
        }
        val index=ReceiptIndex35(ps,m)
        check(index.count==B.valueOf(scopes.size.toLong()))
        val found=mutableSetOf<Q.Scope<Int>>()
        for(i in 0 until scopes.size){
            val e=index.at(B.valueOf(i.toLong()));val p=ps.single{it.id==e.representativeId}
            check(e.slots.zipWithNext().all{(a,d)->a<d}&&e.scope==Q.Scope(p.fixed,e.slots.map{p.slots[it].toSet()}))
            check(found.add(e.scope))
        }
        check(found==scopes);cases++;receipts+=scopes.size
    }
    // Every slot has a distinct nested receipt token set: unlike the
    // earlier equal-tie example, these are genuinely DISTINCT synthetic scopes.
    val n=80;val m=20
    val ps=listOf(S.Profile(0,0,List(n){j->List(j){S.Token("p-$it",60L)}},0,B.ZERO))
    val index=ReceiptIndex35(ps,m)
    val total=S.choose(n,m);check(index.count==total)
    check(index.at(B.ZERO).slots==(0 until m).toList())
    // The catalogue orders longest prefix first, then ascending bucket counts.
    // Rank is an address, not lexicographic placement or preference.
    check(index.at(total-B.ONE).slots==(0 until m-1).toList()+listOf(n-1))
    val middle=index.at(total/B.TWO)
    check(middle.slots.size==m&&middle.slots.zipWithNext().all{(a,d)->a<d})
    println("EXACT_RECEIPT_INDEX_OK cases=$cases distinct_receipts=$receipts synthetic_large_distinct=$total")
}
