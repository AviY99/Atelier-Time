package atelier.research.unified

import java.math.BigInteger as B

/** Complete dominance within the sufficient singleton-scope slice.
 * Each allowed slot represents one distinct ordered A prefix, and the
 * last prefix proves that NO other relevant duration profile realizes
 * the same scope. Thus every allowed path represents a singleton scope.
 * We compare only paths in this slice, in the same profile. Earlier
 * slot => strictly smaller exact relation set; utility, edits and
 * ending quality fixed. Each ordinal's net AND gross must be no worse.
 * If any dominating path exists, its first differing slot can replace
 * the corresponding target slot alone (previous slot unchanged,
 * later slots still strictly ordered), giving the same strict dominance.
 * Count precisely this slice's frontier, NOT global final choices. */
internal object SingletonScopeLocal35 {
    data class Cost(val net:B,val gross:B)
    data class Result(val paths:B,val dominated:B,val frontier:B)
    private val z=B.ZERO
    fun count(uniqueSlot:BooleanArray,uniqueLast:BooleanArray,costs:List<List<Cost>>):Result{
        val n=uniqueSlot.size;val m=costs.size
        require(m>0&&uniqueLast.size==n&&costs.all{it.size==n})
        fun eligible(i:Int,j:Int)=uniqueSlot[j]&&(i!=m-1||uniqueLast[j])
        var all=Array(n){z};var frontier=Array(n){z}
        for(i in 0 until m){
            val earlier=IntArray(n){-1}
            for(j in 0 until n)if(eligible(i,j)){
                val x=costs[i][j]
                for(k in j-1 downTo 0)if(eligible(i,k)){
                    val y=costs[i][k]
                    if(y.net<=x.net&&y.gross<=x.gross){earlier[j]=k;break}
                }
            }
            val sumAll=Array(n+1){z};val sumFront=Array(n+1){z}
            for(j in 0 until n){sumAll[j+1]=sumAll[j]+all[j];sumFront[j+1]=sumFront[j]+frontier[j]}
            val next=Array(n){z};val nf=Array(n){z}
            for(j in 0 until n)if(eligible(i,j)){
                if(i==0){next[j]=B.ONE;if(earlier[j]<0)nf[j]=B.ONE}
                else{
                    next[j]=sumAll[j]
                    // predecessor >= earlier means even the latest
                    // weakly-better earlier slot is occupied or crossed.
                    nf[j]=sumFront[j]-sumFront[maxOf(0,earlier[j])]
                }
            }
            all=next;frontier=nf
        }
        val count=all.fold(z,B::add);val remain=frontier.fold(z,B::add)
        check(remain<=count)
        return Result(count,count-remain,remain)
    }
}
