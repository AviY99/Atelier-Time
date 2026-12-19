package atelier.research.unified
import atelier.research.unified.ExactScopedNomination35 as Q
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.OrderedPlacementBounds35 as D
import java.math.BigInteger as B
import kotlin.random.Random
private fun b(x:Int)=B.valueOf(x.toLong())
private data class W(val x:Q.Input<Int,Int,Int>,val slots:List<Int>){
    val net get()=slots.mapIndexed{i,j->x.costs[i][j].net}.fold(B.ZERO,B::add)
    val gross get()=slots.mapIndexed{i,j->x.costs[i][j].gross}.fold(B.ZERO,B::add)
    val moves get()=slots.mapIndexed{i,j->x.moved[i][j]}.sum()
    val scope get()=Q.Scope(x.profile.fixed,slots.map{x.profile.slots[it].toSet()})
}
private fun cmp(a:W,d:W,moves:Boolean):Int{
    val n=(a.net*d.x.nd).compareTo(d.net*a.x.nd)
    val g=(a.gross*d.x.gd).compareTo(d.gross*a.x.gd)
    return if(n!=0)n else if(g!=0)g else if(moves)a.moves.compareTo(d.moves)else 0
}
fun main(){
    val rng=Random(350457)
    var cases=0;var raw=0;var nominations=0
    repeat(360){
        val m=rng.nextInt(1,4)
        val input=List(rng.nextInt(1,6)){i->
            val n=rng.nextInt(m,7)
            val slots=List(n){j->List(j/2){S.Token("pose-$it",60L)}}
            Q.Input(S.Profile(i,rng.nextInt(0,2),slots,rng.nextInt(0,2),b(rng.nextInt(0,4))),
                List(m){List(n){rng.nextInt(0,5)!=0}},n,rng.nextInt(0,n+1),rng.nextInt(0,4),
                List(m){List(n){D.Cost(b(rng.nextInt(0,10)),b(rng.nextInt(0,10)))}},
                b(rng.nextInt(1,10)),b(rng.nextInt(1,10)),List(m){List(n){rng.nextInt(0,2)}})
        }
        val all=mutableListOf<W>()
        fun visit(x:Q.Input<Int,Int,Int>,p:List<Int>){
            if(p.size==m){all+=W(x,p);return}
            for(j in (p.lastOrNull()?.plus(1)?:0) until x.profile.slots.size)if(x.allowed[p.size][j])visit(x,p+j)
        }
        input.forEach{visit(it,emptyList())}
        if(all.isEmpty())return@repeat
        val anchor=all.random(rng);val scope=anchor.scope
        val cohort=all.filter{it.scope==scope};raw+=cohort.size
        val min=cohort.minOf{it.x.profile.single};val eligible=cohort.filter{it.x.profile.single==min}
        val max=eligible.maxOf{it.x.profile.utility};val opt=eligible.filter{it.x.profile.utility==max}
        fun winners(xs:List<W>,move:Boolean):List<W>{
            val v=xs.minWithOrNull(Comparator{a,d->cmp(a,d,move)})!!
            return xs.filter{cmp(it,v,move)==0}
        }
        fun material(xs:List<Q.Slice<Int,Int,Int>>)=xs.flatMap{s->(0 until s.count.intValueExact()).map{W(s.input,s.at(b(it)))}}
        for(preserve in listOf(false,true)){
            val pre=if(!preserve)opt else opt.map{it.x.layout to it.slots}.distinct().flatMap{key->
                val group=eligible.filter{it.x.layout to it.slots==key}
                val k=group.maxOf{it.x.prefix};val top=group.filter{it.x.prefix==k};val u=top.maxOf{it.x.profile.utility}
                top.filter{it.x.profile.utility==u}
            }
            // Partial structural order: even/odd independent classes.
            fun dominates(a:Int,d:Int)=a%2==d%2&&a>d
            val frontier=pre.filter{d->pre.none{dominates(it.x.structure,d.x.structure)}}
            val tradeoff=frontier.map{it.x.structure}.distinct().size>1
            val expected=if(tradeoff)frontier else winners(frontier,true)
            val ref=winners(cohort,false)
            val got=Q.select(input,scope,preserve,::dominates)
            check(got.mode==min&&tradeoff==got.structuralTradeoff&&material(got.nomination).toSet()==expected.toSet()&&material(got.reference).toSet()==ref.toSet()){"nomination at case $it preserve=$preserve"}
            fun above(a:B,ad:B,d:B,dd:B)=B.valueOf(100)*(a*dd-d*ad)>B.valueOf(8)*ad*dd
            val present=ref.count{r->above(anchor.net,anchor.x.nd,r.net,r.x.nd)||above(anchor.gross,anchor.x.gd,r.gross,r.x.gd)||anchor.slots.indices.any{i->
                val a=anchor.x.costs[i][anchor.slots[i]];val d=r.x.costs[i][r.slots[i]]
                above(a.net,anchor.x.nd,d.net,r.x.nd)||above(a.gross,anchor.x.gd,d.gross,r.x.gd)
            }}
            check(Q.materiality(anchor.x,anchor.slots,scope,got.reference)==(b(ref.size-present) to b(present)))
            nominations+=expected.size;cases++
        }
    }
    val n=80;val m=20
    val x=Q.Input(S.Profile(0,0,List(n){emptyList<S.Token>()},0,B.ONE),List(m){List(n){true}},n,0,0,
        List(m){List(n){D.Cost(B.ZERO,B.ZERO)}},B.ONE,B.ONE,List(m){List(n){0}})
    val result=Q.select(listOf(x),Q.Scope(0,List(m){emptySet<S.Token>()}),false){_,_->false}
    val total=S.choose(n,m)
    check(result.nomination.single().count==total&&result.reference.single().count==total)
    println("SCOPED_NOMINATION_MATH_OK cases=$cases raw_paths=$raw nominated=$nominations large_ties=$total states="+result.nomination.single().family.states)
}
