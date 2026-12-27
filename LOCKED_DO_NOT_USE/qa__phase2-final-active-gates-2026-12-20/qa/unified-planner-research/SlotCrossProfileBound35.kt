package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.unified.SymbolicScopeCatalog35.Token

/** A sufficient, mathematically rigorous GLOBAL undominated lower bound.
 * Target paths are exact single-placement/single-profile scopes. First
 * exclude any same-profile raw strict dominator (even outside that slice).
 * For a different profile, ignore ordering between its possible slots:
 * if even that relaxation cannot dominate, no actual ordered path can.
 * No product ranking, pruning, acceptance, or legal coverage claim.
 */
internal object SlotCrossProfileBound35 {
    data class Signed(val net:Long,val gross:Long)
    data class Profile(val id:Int,val slots:List<List<Token>>,val netDen:Long,val grossDen:Long,
        val cost:List<List<Signed>>,val uniqueSlot:BooleanArray,val uniqueLast:BooleanArray)
    data class Result(val singleton:B,val rawSelfFrontier:B,val globalLower:B,
        val potentialCross:B,val transitions:Long,val maxStates:Int)
    private val z=B.ZERO
    private fun compare(a:Long,b:Long,c:Long,d:Long):Int = try{
        Math.multiplyExact(a,b).compareTo(Math.multiplyExact(c,d))
    }catch(_:ArithmeticException){(B.valueOf(a)*B.valueOf(b)).compareTo(B.valueOf(c)*B.valueOf(d))}
    private fun abs(a:Long):Long{require(a!=Long.MIN_VALUE);return kotlin.math.abs(a)}
    private fun validate(p:Profile,m:Int){
        require(p.netDen>0&&p.grossDen>0&&p.slots.size==p.uniqueSlot.size&&p.slots.size==p.uniqueLast.size&&
            p.cost.size==m&&p.cost.all{it.size==p.slots.size&&it.zipWithNext().all{(a,d)->a.net<=d.net&&a.gross<=d.gross}})
        require(p.slots.zipWithNext().all{(a,d)->d.size>=a.size&&d.take(a.size)==a})
    }
    /** Exact interval lower bound from increasing signed error, compared
     * across profiles in normalized (not raw numerator) units. */
    private fun firstAtLeast(n:Int,test:(Int)->Boolean):Int{
        var lo=0;var hi=n
        while(lo<hi){val mid=(lo+hi) ushr 1;if(test(mid))hi=mid else lo=mid+1}
        return lo
    }
    fun count(target:Profile,competitors:List<Profile>):Result{
        val n=target.slots.size;val m=target.cost.size
        require(m>0&&competitors.none{it.id==target.id}&&competitors.map{it.id}.distinct().size==competitors.size)
        validate(target,m);competitors.forEach{validate(it,m)}
        fun eligible(i:Int,j:Int)=target.uniqueSlot[j]&&(i!=m-1||target.uniqueLast[j])
        // Earlier raw slot is strictly less A scope because target's bucket
        // is unique. Finding an earlier no-worse raw move is necessary and
        // sufficient for a strict same-profile raw dominator.
        val earlier=Array(m){i->IntArray(n){j->
            if(!eligible(i,j))-1 else (j-1 downTo 0).firstOrNull{k->
                abs(target.cost[i][k].net)<=abs(target.cost[i][j].net)&&
                    abs(target.cost[i][k].gross)<=abs(target.cost[i][j].gross)
            }?:-1
        }}
        var a=Array(n){z};var f=Array(n){z}
        for(i in 0 until m){
            val sa=Array(n+1){z};val sf=Array(n+1){z}
            for(j in 0 until n){sa[j+1]=sa[j]+a[j];sf[j+1]=sf[j]+f[j]}
            a=Array(n){j->if(!eligible(i,j))z else if(i==0)B.ONE else sa[j]}
            f=Array(n){j->if(!eligible(i,j))z else if(i==0){if(earlier[i][j]<0)B.ONE else z}
                else sf[j]-sf[maxOf(0,earlier[i][j])]}
        }
        val singleton=a.fold(z,B::add);val self=f.fold(z,B::add)
        if(self.signum()==0||competitors.isEmpty())return Result(singleton,self,self,z,0,0)
        // Each bit represents a *different* profile. Exact local interval
        // feasibility is a necessary condition for ordered weak dominance.
        val masks=Array(m){Array(n){z}}
        val tokenFirst=mutableMapOf<Token,Int>()
        for(j in target.slots.indices)for(t in target.slots[j])tokenFirst.putIfAbsent(t,j)
        for((bit,c) in competitors.withIndex()){
            val nc=c.slots.size
            val need=IntArray(nc){k->c.slots[k].maxOfOrNull{tokenFirst[it]?:n}?:0}
            check((1 until need.size).all{need[it-1]<=need[it]})
            val caps=IntArray(n){j->firstAtLeast(nc){need[it]>j}-1}
            // If any ordinal cannot match any possible target position,
            // this entire competitor cannot dominate. Do not include it.
            val locals=Array(m){BooleanArray(n)}
            var possible=true
            for(i in 0 until m){
                val cs=c.cost[i]
                // Raw ordered paths cannot use positions leaving too
                // few slots before/after this ordinal. These bounds
                // are necessary only; local masks intentionally relax
                // dependencies across different ordinals.
                for(j in i until n-(m-i-1))if(eligible(i,j)){
                    val v=target.cost[i][j];val en=abs(v.net);val eg=abs(v.gross)
                    val lo=maxOf(i,firstAtLeast(nc){k->compare(cs[k].net,target.netDen,-en,c.netDen)>=0},
                        firstAtLeast(nc){k->compare(cs[k].gross,target.grossDen,-eg,c.grossDen)>=0})
                    val hi=minOf(caps[j],nc-(m-i))
                    if(lo<=hi&&compare(cs[lo].net,target.netDen,en,c.netDen)<=0&&compare(cs[lo].gross,target.grossDen,eg,c.grossDen)<=0)
                        locals[i][j]=true
                }
                if(locals[i].none{it}){possible=false;break}
            }
            if(possible)for(i in 0 until m)for(j in 0 until n)if(locals[i][j])masks[i][j]=masks[i][j].setBit(bit)
        }
        // Target strict ordering and exclusion of same-profile raw
        // dominators are exact. Count target paths with no single rival
        // profile matching ALL ordinates, even independently.
        var dp=Array(n){mutableMapOf<B,B>()}
        var transitions=0L;var maxStates=0
        for(i in 0 until m){
            val next=Array(n){mutableMapOf<B,B>()}
            for(j in i until n-(m-i-1))if(eligible(i,j)){
                if(i==0){if(earlier[i][j]<0)next[j][masks[i][j]]=B.ONE}
                else for(k in maxOf(0,earlier[i][j]) until j)
                    for((mask,ways) in dp[k]){
                        transitions++
                        val r=mask.and(masks[i][j]);next[j][r]=(next[j][r]?:z)+ways
                    }
            }
            dp=next;maxStates=maxOf(maxStates,dp.sumOf{it.size})
        }
        var total=z;var lower=z
        for(map in dp)for((mask,ways) in map){total+=ways;if(mask.signum()==0)lower+=ways}
        check(total==self)
        return Result(singleton,self,lower,self-lower,transitions,maxStates)
    }
}
