package atelier.research.unified

import atelier.research.unified.OrderedPlacementBounds35 as D
import java.math.BigInteger as B
import kotlin.random.Random

/** Independent brute-force full combinations, including equal optima and
 * different normalizers. The proof must exactly match all scalar minima
 * and all componentwise weak/strict ordered-path counts. */
fun main(){
    val rng=Random(351212);var cases=0;var paths=0L;var checks=0
    fun b(v:Long)=B.valueOf(v)
    fun ck(v:Boolean){checks++;check(v)}
    repeat(6000){
        val m=rng.nextInt(1,5);val n=rng.nextInt(m,10)
        fun cost()=D.Cost(b(rng.nextLong(0,15)),b(rng.nextLong(0,15)))
        val c=List(m){List(n){cost()}};val base=List(m){cost()}
        val nd=b(rng.nextLong(1,7));val gd=b(rng.nextLong(1,7));val bn=b(rng.nextLong(1,7));val bg=b(rng.nextLong(1,7))
        val ss=rng.nextBoolean()
        val all=mutableListOf<List<Int>>()
        fun go(j:Int,p:List<Int>){if(p.size==m){all+=p;return};for(k in j until n)go(k+1,p+k)}
        go(0,emptyList())
        fun sum(p:List<Int>)=p.withIndex().fold(D.Cost(B.ZERO,B.ZERO)){a,(i,j)->a+c[i][j]}
        val q=D.bounds(c)
        val minN=all.minOf{sum(it).net};val minG=all.minOf{sum(it).gross}
        val jointG=all.filter{sum(it).net==minN}.minOf{sum(it).gross}
        ck(q.net.cost.net==minN&&q.net.paths==b(all.count{sum(it).net==minN}.toLong())&&q.net.witness in all)
        ck(q.gross.cost.gross==minG&&q.gross.paths==b(all.count{sum(it).gross==minG}.toLong())&&q.gross.witness in all)
        ck(q.joint.cost==D.Cost(minN,jointG)&&q.joint.paths==b(all.count{sum(it)==q.joint.cost}.toLong())&&sum(q.joint.witness)==q.joint.cost)
        ck(q.allPaths==b(all.size.toLong()))
        for(i in 0 until m){
            val x=all.minOf{c[i][it[i]].net};val y=all.minOf{c[i][it[i]].gross}
            ck(q.ordinalNet[i].cost.net==x&&q.ordinalNet[i].paths==b(all.count{c[i][it[i]].net==x}.toLong())&&c[i][q.ordinalNet[i].witness[i]].net==x)
            ck(q.ordinalGross[i].cost.gross==y&&q.ordinalGross[i].paths==b(all.count{c[i][it[i]].gross==y}.toLong())&&c[i][q.ordinalGross[i].witness[i]].gross==y)
        }
        fun cmp(i:Int,j:Int)=listOf((c[i][j].net*bn).compareTo(base[i].net*nd),(c[i][j].gross*bg).compareTo(base[i].gross*gd))
        val weak=all.filter{p->p.indices.all{i->cmp(i,p[i]).all{it<=0}}}
        val strict=weak.filter{p->ss||p.indices.any{i->cmp(i,p[i]).any{it<0}}}
        val r=D.noWorse(c,base,nd,gd,bn,bg,ss)
        ck(r.weak==b(weak.size.toLong())&&r.strict==b(strict.size.toLong())&&(r.witness==null&&strict.isEmpty()||r.witness in strict))
        val opt=D.bestStrict(c,base,nd,gd,bn,bg,ss)
        if(strict.isEmpty())ck(opt==null)
        else{
            val bestN=strict.minOf{sum(it).net};val bestG=strict.filter{sum(it).net==bestN}.minOf{sum(it).gross}
            val winners=strict.filter{sum(it)==D.Cost(bestN,bestG)}
            ck(opt!=null&&opt.witness in winners&&opt.paths==b(winners.size.toLong())&&opt.cost==D.Cost(bestN,bestG))
        }
        paths+=all.size;cases++
    }
    println("direct_improvement_oracle35 cases=$cases paths=$paths checks=$checks mismatches=0")
}
