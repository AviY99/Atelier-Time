package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.AlternatingDomain as D
import java.math.BigInteger as B

/** Research-only proof for the empty-approval, zero-loss alternating slice.
 * Each exact profile fixes total work and all regular durations. Every rest
 * resets cumulative work, and a genuine replacement may occur only before
 * the first short regular. The cost of Special i at slot j depends on j,
 * the fixed work prefix and premiums of the i preceding Specials, NOT on
 * their actual slots. Ordered-slot DP retains ALL minimum net/gross paths
 * per fixed profile. Within a profile that is precisely the minimum
 * net/joint frontier. All other placements are strictly inferior for
 * nomination and cannot tie a globally optimal placement reference.
 * This is NOT a complete witness pool for arbitrary predicates or exceptions.
 */
internal object CleanSlotDP35 {
    val enabled=java.lang.Boolean.getBoolean("atelier.research.cleanSlotDP")
    val verify=java.lang.Boolean.getBoolean("atelier.research.cleanSlotDPVerify")
    data class Witness(val stratum:U.Stratum,val plan:U.Plan)
    data class Result(val status:String,val witnesses:List<Witness>,val allWitnesses:B,val nodes:Long,val profiles:Int)
    private data class Cost(val net:B,val gross:B):Comparable<Cost>{
        override fun compareTo(other:Cost)=compareValuesBy(this,other,{it.net},{it.gross})
        operator fun plus(other:Cost)=Cost(net+other.net,gross+other.gross)
    }
    private val z=B.ZERO
    private fun b(x:Long)=B.valueOf(x)
    private fun raw(p:U.Phase)=C.Phase(p.id,p.kind,p.lo,p.source,p.genuine)
    private fun pose(p:C.Phase)=p.kind==C.Kind.POSE
    fun solve(c:U.Context,r:D.Request,before:List<C.Phase>,constantExposure:Boolean=false):Result{
        var nodes=0L;var profiles=0;var all=z
        val out=mutableListOf<Witness>()
        fun result(status:String)=Result(status,if(status=="COMPLETE")out.toList() else emptyList(),all,nodes,profiles)
        fun charge(n:Long=1):Boolean{if(n>c.budget-nodes)return false;nodes+=n;return true}
        // The sufficient guard is explicit; unsupported routes keep their
        // existing solver. No silent narrowing of either exception domain.
        if(!c.runtime||c.stabilizeSingle||c.editorMinuteGrid||c.policy!=U.Policy.MODE||r.seconds!=c.seconds||
            r.ordinary<300||r.fixedWork.isNotEmpty()||r.fixedRest.isNotEmpty()||r.specials.isEmpty()||
            r.specials.any{!it.genuine||it.ordinal==null||it.seconds<300||constantExposure&&it.allowedSlots!=null}||
            (r.prefix+r.suffix).any{it.lo!=it.hi||it.modeAdjustable||it.ordinal!=null}||
            r.suffix.any{it.kind!=C.Kind.SUMMARY}||
            !r.leadingRest&&r.prefix.isNotEmpty()&&r.prefix.last().let{it.kind !in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)||it.lo<300})
            return result("UNSUPPORTED")
        require(r.specials.map{it.ordinal!!}.zipWithNext().all{(a,d)->a<d}&&r.specials.all{it.ordinal!! in 1..c.totalOrdinals})
        val head=r.prefix.map(::raw);val foot=r.suffix.map(::raw)
        // With empty approvals any positive planned risk or A/B relation is
        // outside this scope. A protected short regular followed by any
        // genuine replacement likewise has no clean witness.
        if(!constantExposure&&(C.exposure(head).values.any{it>0}||C.relations(head,c.nominal).isNotEmpty()||
            head.any{it.kind==C.Kind.POSE&&it.source==C.Source.REGULAR&&it.seconds<c.nominal}))return result("COMPLETE")
        val lead=if(r.leadingRest)1 else 0
        val firstSlot=1-lead
        val fixed=(r.prefix+r.suffix).fold(z){a,p->a+b(p.lo)}
        val remain=b(r.seconds)-fixed
        val premium=r.specials.fold(z){a,s->a+b(s.seconds)-b(r.ordinary)}
        val max=(remain+b(r.ordinary)*b(1L-lead)-premium)/(b(60)+b(r.ordinary))
        val min=maxOf(1L,r.specials.size+1L-lead)
        val prefixWork=head.filter(::pose).sumOf{it.seconds}
        val prefixTime=head.sumOf{it.seconds}
        val scale=b(c.scoreScale);val f=b(c.totalOrdinals.toLong()+1);val tg=b(c.grossTotal)*B.TWO
        val premiumBefore=LongArray(r.specials.size+1)
        for(i in r.specials.indices)premiumBefore[i+1]=Math.addExact(premiumBefore[i],r.specials[i].seconds-r.ordinary)
        var count=maxOf(min,r.exactCount?.toLong()?:min)
        while(b(count)<=max&&(r.exactCount==null||count==r.exactCount.toLong())){
            if(!charge()||count>Int.MAX_VALUE/2L)return result("SEARCH_LIMIT")
            val n=count.toInt()
            val work=remain-b(n-1L+lead)*b(r.ordinary)-premium
            if(work<b(60L*n)||work>b(c.seconds)){count++;continue}
            val w=work.toLong();val stratum=U.Stratum(n,Math.addExact(w,prefixWork))
            val tw=b(c.netBefore)+b(stratum.work)*scale
            if(tw.signum()<=0)return result("UNSUPPORTED")
            for(profile in U.exactProfiles(c,n,w)){
                if(!charge())return result("SEARCH_LIMIT")
                if(profile.targets.any{it<b(60)||it>b(if(constantExposure)w else 1500)})continue
                val d=profile.targets.map{it.toLong()}
                val short=d.indexOfFirst{it<c.nominal}
                if(!constantExposure&&short>=0&&d.drop(short+1).any{it>=c.nominal})continue
                // All qualifying rests, one fixed duration profile: C01/B
                // independent of Special slots. The exact ordered A-scope
                // signature cardinality must be ONE for every legal slot
                // assignment; otherwise refuse this complete compact proof.
                if(constantExposure){
                    val counts=SlotExposurePartition35.unrestrictedCounts(d,c.nominal,firstSlot,r.specials.size)
                    if(counts.paths.signum()==0)continue
                    if(counts.partitions!=B.ONE)return result("NONCONSTANT_EXPOSURE_UNSUPPORTED")
                }
                val lastSlot=if(constantExposure||short<0)n-1 else minOf(n-1,short)
                if(lastSlot-firstSlot+1<r.specials.size)continue
                val prefix=LongArray(n+1)
                for(i in d.indices)prefix[i+1]=Math.addExact(prefix[i],d[i])
                val m=r.specials.size
                val best=Array(m){arrayOfNulls<Cost>(n)}
                val ways=Array(m){Array(n){z}}
                fun cost(i:Int,j:Int):Cost{
                    val sp=r.specials[i];val ord=b(sp.ordinal!!.toLong())
                    val time=b(prefixTime)+b(prefix[j])+b(j-firstSlot.toLong())*b(r.ordinary)+b(premiumBefore[i])
                    val workAt=b(prefixWork)+b(prefix[j])
                    val en=((b(c.netBefore)+workAt*scale)*f-tw*ord).abs()
                    val eg=((b(c.grossBefore)*B.TWO+time*scale*B.TWO+b(sp.seconds)*scale)*f-tg*ord).abs()
                    return Cost(en,eg)
                }
                // Prefix minima and counts over strictly earlier slots.
                // No quadratic transition enumeration.
                for(i in 0 until m){
                    var previousBest:Cost?=null;var previousWays=z
                    for(j in firstSlot..lastSlot){
                        if(!charge())return result("SEARCH_LIMIT")
                        if(i>0&&j>firstSlot){
                            val x=best[i-1][j-1]
                            if(x!=null&&(previousBest==null||x<previousBest))previousBest=x
                            previousWays+=ways[i-1][j-1]
                        }
                        if(r.specials[i].allowedSlots?.contains(j)==false)continue
                        if(i==0){best[i][j]=cost(i,j);ways[i][j]=B.ONE}
                        else if(previousBest!=null){best[i][j]=previousBest+cost(i,j);ways[i][j]=previousWays}
                    }
                }
                val optimum=best.last().filterNotNull().minOrNull()?:continue
                all+=ways.last().fold(z,B::add);profiles++
                val slots=IntArray(m)
                var limited=false
                fun emit(){
                    if(!charge(2L*n-1+lead)){limited=true;return}
                    val phases=head.toMutableList();val bySlot=slots.indices.associate{slots[it] to r.specials[it]}
                    var ordinary=0
                    fun restAt(j:Int):C.Phase{val sp=bySlot[j]
                        return if(sp!=null)C.Phase(sp.id,C.Kind.SPECIAL_BREAK,sp.seconds,genuine=true)
                        else C.Phase(r.restId(++ordinary),C.Kind.SHORT_BREAK,r.ordinary)
                    }
                    if(r.leadingRest)phases+=restAt(0)
                    for(i in 1..n){phases+=C.Phase(r.workId(i),C.Kind.POSE,d[i-1],C.Source.REGULAR);if(i<n)phases+=restAt(i)}
                    phases+=foot
                    check(phases.sumOf{it.seconds}==r.seconds)
                    val report=C.compare(before,phases,c.nominal,emptyMap(),emptySet())
                    if(!constantExposure)check(report.risk.isEmpty()&&report.structure.isEmpty())
                    val shift=if(m==1&&c.forecast!=null){
                        val j=slots[0];val time=b(prefixTime)+b(prefix[j])+b(j-firstSlot.toLong())*b(r.ordinary)
                        (b(c.grossBefore)+time*scale-b(c.forecast)).abs()
                    }else z
                    val score=U.Score(z,profile.single,profile.tail,optimum.net,optimum.gross,optimum.net*tg+optimum.gross*tw,shift)
                    out+=Witness(stratum,U.Plan(n.toString()+":"+slots.joinToString(","),phases,score,report))
                }
                // Recover every tied optimum; charge visited predecessors and
                // emitted full vectors. Do not truncate an equal-choice set.
                fun trace(i:Int,j:Int){
                    if(limited)return
                    if(!charge()){limited=true;return}
                    slots[i]=j
                    if(i==0){emit();return}
                    val desired=best[i][j]!!
                    val local=cost(i,j)
                    for(k in firstSlot until j){
                        if(!charge()){limited=true;return}
                        val x=best[i-1][k]?:continue
                        if(x+local==desired)trace(i-1,k)
                        if(limited)return
                    }
                }
                for(j in firstSlot..lastSlot)if(best.last()[j]==optimum){trace(m-1,j);if(limited)return result("SEARCH_LIMIT")}
            }
            count++
        }
        // Preserve original canonical profile/topology ordering within pool.
        out.sortWith(compareBy({it.stratum.count},{it.stratum.work},{it.plan.topology},
            {it.plan.phases.filter{p->p.kind==C.Kind.POSE}.joinToString(","){p->p.seconds.toString()}}))
        return result("COMPLETE")
    }
}

