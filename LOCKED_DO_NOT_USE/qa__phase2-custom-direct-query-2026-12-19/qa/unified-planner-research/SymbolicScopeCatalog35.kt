package atelier.research.unified

import java.math.BigInteger as B

/** Exact scope-family catalog. A slot's ordered prefix of short regular
 * (persistent ID, duration) tokens determines every A relation for the
 * Special assigned there. Other planned risk/B facts are fixed per
 * profile, not aggregated or reweighted. A scope has one count per
 * prefix bucket; the last nonempty bucket and fixed facts identify its
 * family. Dynamic programming counts each scope ONCE across profiles,
 * recording the exact set of profiles able to realize it.
 * No candidate is authorized or removed by this catalog. */
internal object SymbolicScopeCatalog35 {
    data class Token(val id:String,val seconds:Long)
    data class Profile<K>(val id:Int,val fixed:K,val slots:List<List<Token>>,val single:Int,val utility:B)
    data class Result(val rawPaths:B,val profileScopes:B,val exactScopes:B,
        val uniqueProfile:B,val multiProfile:B,val uniqueUtility:B,val tiedUtility:B,
        val receiptReview:B,val families:Int,val terminalMasks:Int,val transitions:Long)
    private data class Family<K>(val fixed:K,val last:List<Token>)
    private data class State(val used:Int,val mask:B,val bad:Boolean)
    private val z=B.ZERO
    private val one=B.ONE
    fun choose(n:Int,k:Int):B{
        if(k<0||k>n)return z
        var x=one
        for(j in 1..minOf(k,n-k))x=x*B.valueOf((n-j+1).toLong())/B.valueOf(j.toLong())
        return x
    }
    /** badA matches the unchanged/unverified exact relation in the
     * caller's report-only receipt contract, not a new warning. */
    fun <K> count(input:List<Profile<K>>,specials:Int,badFixed:(K)->Boolean,
        badA:(List<Token>,Int)->Boolean):Result{
        require(specials>0&&input.map{it.id}.distinct().size==input.size)
        val profiles=input.filter{it.slots.size>=specials}
        val families=linkedMapOf<Family<K>,MutableMap<Int,IntArray>>()
        for((i,p) in profiles.withIndex()){
            require(p.slots.zipWithNext().all{(a,d)->d.size>=a.size&&d.take(a.size)==a})
            val capacities=p.slots.groupingBy{it.size}.eachCount()
            for(last in p.slots.distinct()){
                val cap=IntArray(last.size+1){capacities[it]?:0}
                if(cap.sum()<specials)continue
                families.getOrPut(Family(p.fixed,last)){linkedMapOf()}[i]=cap
            }
        }
        var raw=z;profiles.forEach{raw+=choose(it.slots.size,specials)}
        var all=z;var perProfile=z;var unique=z;var multi=z;var bestUnique=z;var bestTie=z;var review=z
        var transitions=0L;var terminalMasks=0
        for((f,items) in families){
            val ids=items.keys.toList()
            val full=one.shiftLeft(ids.size)-one
            val last=f.last.size
            var dp=mapOf(State(0,full,badFixed(f.fixed)) to one)
            for(k in 0..last){
                val masks=Array(specials+1){n->
                    ids.indices.fold(z){a,i->if(items.getValue(ids[i])[k]>=n)a.setBit(i) else a}
                }
                val prefix=f.last.take(k)
                // Relation state is a function of its exact two IDs and
                // durations, independent of the other slot assignments.
                val bad=BooleanArray(specials){badA(prefix,it)}
                val next=mutableMapOf<State,B>()
                for((state,ways) in dp)for(n in (if(k==last)1 else 0)..specials-state.used){
                    transitions++
                    val m=state.mask.and(masks[n]);if(m.signum()==0)continue
                    val s=State(state.used+n,m,state.bad||(state.used until state.used+n).any{bad[it]})
                    next[s]=(next[s]?:z)+ways
                }
                dp=next
            }
            for((state,ways) in dp)if(state.used==specials){
                terminalMasks++
                val cohort=ids.indices.filter{state.mask.testBit(it)}.map{profiles[ids[it]]}
                check(cohort.isNotEmpty())
                all+=ways
                perProfile+=ways*B.valueOf(cohort.size.toLong())
                if(cohort.size==1)unique+=ways else multi+=ways
                val mode=cohort.minOf{it.single}
                val eligible=cohort.filter{it.single==mode}
                val max=eligible.maxOf{it.utility}
                if(eligible.count{it.utility==max}==1)bestUnique+=ways else bestTie+=ways
                if(state.bad)review+=ways
            }
        }
        check(unique+multi==all&&bestUnique+bestTie==all&&perProfile<=raw)
        return Result(raw,perProfile,all,unique,multi,bestUnique,bestTie,review,families.size,terminalMasks,transitions)
    }
}
