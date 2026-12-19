package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.SlotExposurePartition35 as P
import java.math.BigInteger as B

/** Independent exhaustive oracle: actual ScopedConsent report, exact ordered
 * slot paths and exact integer cost. This is pure Kotlin mathematical
 * verification, not a timer replay, Android test, or new policy.
 */
fun main(){
    var cases=0;var paths=0L;var groups=0L;var ties=0L;var checks=0L
    fun ck(v:Boolean){checks++;check(v)}
    data class Report(val risk:Set<C.RiskChange>,val relations:Set<C.RelationChange>,val removed:Set<C.Key>)
    for(n in 2..8)for(mask in 0 until (1 shl n))for(lead in 0..1)for(m in 1..minOf(3,n-1+lead))for(restrict in 0..1){
        val nominal=600L
        val d=List(n){i->if(mask and (1 shl i)!=0) 60L+30*i else if(i%3==0)1560L else 600L}
        val allowed=List(m){i->(lead.let{1-it} until n).filter{j->restrict==0||(i+j)%3!=1}.toSet()}
        val first=1-lead
        fun timeline(slots:List<Int>,durations:List<Long>):List<C.Phase>{
            val out=mutableListOf<C.Phase>()
            val specialBySlot=slots.withIndex().associate{it.value to it.index}
            fun rest(j:Int){val i=specialBySlot[j];out+=if(i==null)C.Phase("r$j",C.Kind.SHORT_BREAK,300)
                else C.Phase("s$i",C.Kind.SPECIAL_BREAK,900L+60*i,genuine=true)}
            // Protected prefix includes a real shortened regular, then a
            // qualifying rest. It is common to every candidate in the slice.
            out+=C.Phase("protected",C.Kind.POSE,300,C.Source.REGULAR)
            out+=C.Phase("protected-rest",C.Kind.SHORT_BREAK,300)
            if(lead==1)rest(0)
            for(i in durations.indices){out+=C.Phase("p$i",C.Kind.POSE,durations[i],C.Source.REGULAR);if(i<n-1)rest(i+1)}
            return out
        }
        val beforeSlots=(first until first+m).toList()
        val before=timeline(beforeSlots,List(n){if(it%2==0)nominal else 300L})
        // Include retained/changed/new relationships with exact receipts.
        val approvedRelations=C.relations(before,nominal).values.filter{it.key.shortId=="protected"}.toSet()
        val approvedRisk=C.exposure(before).filterValues{it>0}
        fun report(s:List<Int>):Report{
            val r=C.compare(before,timeline(s,d),nominal,approvedRisk,approvedRelations)
            return Report(r.risk.toSet(),r.structure.toSet(),r.removed)
        }
        fun cost(i:Int,j:Int):P.Cost{
            val w=d.take(j).sum()
            val gross=w+300L*(j-first)+(0 until i).sumOf{600L+60*it}
            return if(restrict==1) P.Cost(B.ZERO,B.ZERO) // deliberate all-placement ties
            else P.Cost(B.valueOf(kotlin.math.abs(w*(m+1)-(i+1)*d.sum())),
                 B.valueOf(kotlin.math.abs(gross*(m+1)-(i+1)*(d.sum()+300L*(n-1+lead)+600L*m))))
        }
        val exact=linkedMapOf<List<Int>,MutableList<Pair<List<Int>,P.Cost>>>()
        val reports=linkedMapOf<List<Int>,Report>()
        fun enumerate(s:List<Int>){
            if(s.size==m){
                paths++;val signature=s.map{j->d.take(j).count{it<nominal}}
                val r=report(s);val old=reports.putIfAbsent(signature,r)
                ck(old==null||old==r)
                val c=s.withIndex().map{cost(it.index,it.value)}.fold(P.Cost(B.ZERO,B.ZERO),P.Cost::plus)
                exact.getOrPut(signature){mutableListOf()}+=s to c
                return
            }
            for(j in allowed[s.size].sorted())if(s.isEmpty()||j>s.last())enumerate(s+j)
        }
        enumerate(emptyList())
        val actual=P.solve(d,nominal,first,allowed,::cost)
        ck(actual.keys==exact.keys)
        if(restrict==0){
            val counted=P.unrestrictedCounts(d,nominal,first,m)
            ck(counted.paths==B.valueOf(exact.values.sumOf{it.size.toLong()}))
            ck(counted.partitions==B.valueOf(exact.size.toLong()))
        }
        for((sig,all) in exact){
            groups++;val v=actual.getValue(sig);val best=all.minOf{it.second}
            val expected=all.filter{it.second==best}.map{it.first}.toSet()
            if(expected.size>1)ties++
            ck(v.count==B.valueOf(all.size.toLong()))
            ck(v.cost==best);ck(v.ties==expected)
            ck(v.ties.all{report(it)==reports.getValue(sig)})
        }
        // Different full signatures must never merge distinct A identities.
        ck(reports.values.toSet().size==reports.size)
        cases++
    }
    println("slot_exposure_partition cases=$cases exhaustive_paths=$paths groups=$groups tied_groups=$ties assertions=$checks mismatches=0")
}
