package atelier.research.unified

import java.math.BigInteger as B
import kotlin.random.Random
import atelier.research.unified.OrderedPlacementBounds35 as D
import atelier.research.unified.OrderedPlacementFamily35 as F
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.ReceiptCoverage35 as R

fun main(){
    val rng=Random(353535);var checks=0;var paths=0L;var tiedCases=0;var receiptCases=0
    fun ck(v:Boolean){checks++;check(v)}
    fun b(x:Long)=B.valueOf(x)
    fun combinations(n:Int,m:Int):List<List<Int>>{
        val all=mutableListOf<List<Int>>()
        fun go(i:Int,p:List<Int>){if(p.size==m){all+=p;return}; for(j in i until n)go(j+1,p+j)}
        go(0,emptyList());return all
    }
    repeat(6000){case->
        val m=rng.nextInt(1,5);val n=rng.nextInt(m,11)
        val c=List(m){List(n){D.Cost(b(rng.nextLong(0,if(case%2==0)3 else 15)),b(rng.nextLong(0,if(case%2==0)3 else 15)))}}
        val base=List(m){D.Cost(b(rng.nextLong(0,if(case%2==0)4 else 15)), b(rng.nextLong(0,if(case%2==0)4 else 15)))}
        val nd=b(rng.nextLong(1,7));val gd=b(rng.nextLong(1,7));val bn=b(rng.nextLong(1,7));val bg=b(rng.nextLong(1,7));val ss=rng.nextBoolean()
        val all=combinations(n,m);paths+=all.size
        fun cmp(i:Int,j:Int)=listOf((c[i][j].net*bn).compareTo(base[i].net*nd),(c[i][j].gross*bg).compareTo(base[i].gross*gd))
        fun sum(p:List<Int>)=p.withIndex().fold(D.Cost(B.ZERO,B.ZERO)){a,(i,j)->a+c[i][j]}
        val strict=all.filter{p->p.indices.all{i->cmp(i,p[i]).all{it<=0}}&&(ss||p.indices.any{i->cmp(i,p[i]).any{it<0}})}
        val f=F.solve(c,base,nd,gd,bn,bg,ss);val previous=D.bestStrict(c,base,nd,gd,bn,bg,ss)
        if(strict.isEmpty()){ck(f==null&&previous==null)}
        else{
            val best=strict.minWithOrNull(compareBy<List<Int>>({sum(it).net},{sum(it).gross}))!!
            val winners=strict.filter{sum(it)==sum(best)}
            ck(f!=null&&f.paths==b(winners.size.toLong())&&f.cost==sum(best))
            check(previous!=null&&f!=null)
            ck(previous.cost==f.cost&&previous.paths==f.paths)
            if(winners.size>1)tiedCases++
            for((i,p) in winners.withIndex()){ck(f.at(b(i.toLong()))==p);ck(f.rank(p)==b(i.toLong()))}
            for(p in all.filter{it !in winners})ck(f.rank(p)==null)
        }
        // Independent proof of the exact receipt-existence predicate,
        // including multiple profiles sharing the same facts and prefixes.
        val profiles=List(rng.nextInt(1,5)){id->
            val k=rng.nextInt(1,10);var p=emptyList<S.Token>()
            val slots=List(k){j->if(rng.nextBoolean())p=p+S.Token("id-$j",b((j+1).toLong()).toLong());p}
            S.Profile(id,rng.nextInt(0,3),slots,rng.nextInt(0,2),b(rng.nextLong(0,30)))
        }
        val badId=rng.nextInt(-1,4);val badOrd=rng.nextInt(-1,m);val badLen=rng.nextInt(0,10)
        fun badFixed(x:Int)=x==badId
        fun badA(p:List<S.Token>,i:Int)=i==badOrd&&p.size==badLen
        val brute=profiles.filter{it.slots.size>=m}.all{p->
            !badFixed(p.fixed)&&combinations(p.slots.size,m).all{q->q.indices.none{i->badA(p.slots[q[i]],i)}}}
        val original=S.count(profiles,m,::badFixed,::badA)
        ck(R.allVerified(profiles,m,::badFixed,::badA)==brute)
        ck((original.receiptReview==B.ZERO)==brute);receiptCases++
    }
    // More tied paths than fit in machine integers. Materialize the first,
    // last, and interior path without enumerating any preceding path.
    val n=150;val m=20;val z=D.Cost(B.ZERO,B.ZERO)
    val large=F.solve(List(m){List(n){z}},List(m){z},B.ONE,B.ONE,B.ONE,B.ONE,true)!!
    ck(large.paths==S.choose(n,m)&&large.paths>B.valueOf(Long.MAX_VALUE))
    ck(large.at(B.ZERO)==(0 until m).toList());ck(large.at(large.paths-B.ONE)==(n-m until n).toList())
    val ranks=listOf(B.ZERO,B.ONE,large.paths/B.TWO,large.paths-B.TWO,large.paths-B.ONE)
    for(r in ranks)ck(large.rank(large.at(r))==r)
    println("final_math35 cases=6000 enumerated_paths=$paths receipt_cases=$receiptCases tied_cases=$tiedCases checks=$checks large_family=${large.paths} mismatches=0")
}
