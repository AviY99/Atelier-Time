package atelier.research.unified

import java.math.BigInteger as B

/** Stage35 isolated combinatorial proof, not connected to the planner.
 * For one fixed duration profile, qualifying rests, and ordered genuine
 * replacements, A-relation identities of each Special are exactly the
 * ordered prefix of shortened regular identities preceding its slot.
 * A signature records that prefix length for EACH Special, not just its sum.
 * It never equates different exact exposures or changes a consent rule.
 * Caller must separately prove fixed C01/B and protected/native scope facts.
 */
internal object SlotExposurePartition35 {
    data class Cost(val net:B,val gross:B):Comparable<Cost>{
        override fun compareTo(other:Cost)=compareValuesBy(this,other,{it.net},{it.gross})
        operator fun plus(other:Cost)=Cost(net+other.net,gross+other.gross)
    }
    data class Group(val count:B,val cost:Cost,val ties:Set<List<Int>>)
    private val zero=Cost(B.ZERO,B.ZERO)
    private fun merge(a:Group?,b:Group):Group{
        if(a==null)return b
        val best=minOf(a.cost,b.cost)
        return Group(a.count+b.count,best,
            (if(a.cost==best)a.ties else emptySet())+(if(b.cost==best)b.ties else emptySet()))
    }

    data class Counts(val paths:B,val partitions:B)
    /** Count complete per-profile scope signatures without allocating witnesses.
     * All ordered genuine replacements movable over every slot.
     * Slots sharing the same short-prefix length form a contiguous bucket.
     * A signature chooses 0..capacity replacements from each bucket. */
    fun unrestrictedCounts(durations:List<Long>,nominal:Long,firstSlot:Int,specialCount:Int):Counts{
        require(nominal>=60&&durations.isNotEmpty()&&durations.all{it>=60}&&firstSlot in 0..1&&specialCount>=0)
        val slots=durations.size-firstSlot
        if(specialCount>slots)return Counts(B.ZERO,B.ZERO)
        var paths=B.ONE
        for(i in 1..specialCount)paths=paths*B.valueOf((slots-i+1).toLong())/B.valueOf(i.toLong())
        val prefix=IntArray(durations.size+1)
        durations.forEachIndexed{i,d->prefix[i+1]=prefix[i]+if(d<nominal)1 else 0}
        val capacities=(firstSlot until durations.size).groupingBy{prefix[it]}.eachCount().values
        var dp=Array(specialCount+1){if(it==0)B.ONE else B.ZERO}
        for(cap in capacities){
            val next=Array(specialCount+1){B.ZERO}
            for(i in 0..specialCount)for(k in 0..minOf(cap,specialCount-i))next[i+k]+=dp[i]
            dp=next
        }
        return Counts(paths,dp[specialCount])
    }
    /** Slot j is after j regulars. Slots are strictly increasing. Special i
     * has an independent allowed mask and additive exact placement cost.
     * Retain every tied minimum per full signature. Count ALL paths exactly.
     * This proof representation intentionally stores ties explicitly; no
     * operational resource/latency promise or product eligibility restriction.
     */
    fun solve(durations:List<Long>,nominal:Long,firstSlot:Int,
        allowed:List<Set<Int>>,cost:(Int,Int)->Cost):Map<List<Int>,Group>{
        require(nominal>=60&&durations.isNotEmpty()&&durations.all{it>=60})
        require(firstSlot in 0..1)
        require(allowed.all{mask->mask.all{it in firstSlot until durations.size}})
        if(allowed.isEmpty())return mapOf(emptyList<Int>() to Group(B.ONE,zero,setOf(emptyList())))
        val prefix=IntArray(durations.size+1)
        durations.forEachIndexed{i,d->prefix[i+1]=prefix[i]+if(d<nominal)1 else 0}
        val slots=firstSlot until durations.size
        var previous=Array(durations.size){linkedMapOf<List<Int>,Group>()}
        for(i in allowed.indices){
            val next=Array(durations.size){linkedMapOf<List<Int>,Group>()}
            val earlier=linkedMapOf<List<Int>,Group>()
            for(j in slots){
                if(i>0&&j>firstSlot)for((sig,v) in previous[j-1])earlier[sig]=merge(earlier[sig],v)
                if(j !in allowed[i])continue
                val c=cost(i,j)
                if(i==0)next[j][listOf(prefix[j])]=Group(B.ONE,c,setOf(listOf(j)))
                else for((sig,v) in earlier){
                    val key=sig+prefix[j]
                    val candidate=Group(v.count,v.cost+c,v.ties.map{it+j}.toSet())
                    next[j][key]=merge(next[j][key],candidate)
                }
            }
            previous=next
        }
        val out=linkedMapOf<List<Int>,Group>()
        for(j in slots)for((sig,v) in previous[j])out[sig]=merge(out[sig],v)
        return out
    }
}
