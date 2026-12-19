package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.unified.OrderedPlacementBounds35 as D
import kotlin.random.Random
private fun b(i:Int)=B.valueOf(i.toLong())

/** Exhaustive small-domain oracle only; production calculation is four-state DP. */
fun main(){
    val random=Random(35053)
    var tested=0;var paths=0;var empty=0
    repeat(2500){
        val n=random.nextInt(1,9);val m=random.nextInt(1,n+1)
        val cost=List(m){List(n){D.Cost(b(random.nextInt(0,8)),b(random.nextInt(0,8)))}}
        val base=List(m){D.Cost(b(random.nextInt(0,8)),b(random.nextInt(0,8)))}
        val nd=b(random.nextInt(1,5));val gd=b(random.nextInt(1,5));val bn=b(random.nextInt(1,5));val bg=b(random.nextInt(1,5))
        val ss=random.nextBoolean();val sa=random.nextBoolean()
        val additional=if(it%4==0)null else List(m){List(n){random.nextBoolean()}}
        val valid=mutableListOf<Pair<D.Cost,List<Int>>>()
        fun visit(p:List<Int>,strict:Boolean,extra:Boolean,total:D.Cost){
            if(p.size==m){if(strict&&extra)valid+=total to p;return}
            val k=p.size
            for(j in (p.lastOrNull()?.plus(1)?:0) until n){
                val x=cost[k][j];val y=base[k]
                val a=(x.net*bn).compareTo(y.net*nd);val c=(x.gross*bg).compareTo(y.gross*gd)
                if(a<=0&&c<=0)visit(p+j,strict||a<0||c<0,extra||additional?.get(k)?.get(j)==true,total+x)
            }
        }
        visit(emptyList(),ss,sa||additional==null,D.Cost(B.ZERO,B.ZERO))
        val best=valid.minWithOrNull(compareBy<Pair<D.Cost,List<Int>>>({it.first.net},{it.first.gross}))?.first
        val expected=valid.filter{it.first==best}.map{it.second}
        val got=D.bestStrict(cost,base,nd,gd,bn,bg,ss,additional,sa)
        val fam=OrderedPlacementFamily35.solve(cost,base,nd,gd,bn,bg,ss,additional,sa)
        if(best==null){check(got==null&&fam==null);empty++}
        else{
            check(got!=null&&fam!=null&&got.cost==best&&fam.cost==best&&got.paths==b(expected.size)&&fam.paths==got.paths&&got.witness in expected)
            for((i,p) in expected.withIndex()){check(fam.at(b(i))==p&&fam.rank(p)==b(i))}
            paths+=expected.size
        }
        tested++
    }
    // A clean strict optimum MUST NOT be returned for the additional
    // receipt query when a different feasible extra-consent path exists.
    val cost=listOf(listOf(D.Cost(b(0),b(0)),D.Cost(b(1),b(1))))
    val base=listOf(D.Cost(b(2),b(2)));val extra=listOf(listOf(false,true))
    val a=D.bestStrict(cost,base,B.ONE,B.ONE,B.ONE,B.ONE,false,extra,false)
    val f=OrderedPlacementFamily35.solve(cost,base,B.ONE,B.ONE,B.ONE,B.ONE,false,extra,false)
    check(a?.witness==listOf(1)&&f?.at(B.ZERO)==listOf(1))
    println("RECEIPT_SCOPE_DP_EQUIVALENT cases=${tested+1} empty=$empty tied_paths=$paths")
}
