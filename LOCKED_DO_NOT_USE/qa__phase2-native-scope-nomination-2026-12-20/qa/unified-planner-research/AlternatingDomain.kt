package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import java.math.BigInteger as B

/** Generates every represented alternating tail count/slot layout, between explicit fixed blocks.
 * Caller supplies legal slot sets and protected identities; not a native topology adapter. */
object AlternatingDomain {
    data class Special(val id:String,val seconds:Long,val genuine:Boolean,val ordinal:Int?=null,val allowedSlots:Set<Int>?=null)
    data class Request(val seconds:Long,val ordinary:Long,val prefix:List<U.Phase>,val suffix:List<U.Phase>,
        val specials:List<Special>,val fixedWork:Map<Int,U.Phase>,val fixedRest:Map<Int,U.Phase>,
        val workId:(Int)->String,val restId:(Int)->String,val budget:Long,val leadingRest:Boolean=false,val exactCount:Int?=null,
        // Optional mathematical necessary condition, only for a separately
        // proven exact clean scope. Null result rules out this count.
        val cleanSlotLimit:((Int,Long)->Int?)?=null,
        val exactCountFeasible:((Int,Long)->Boolean)?=null,val directSingleton:Boolean=false)
    data class Domain(val status:String,val topologies:List<U.Topology>,val steps:Long)
    private fun b(v:Long)=B.valueOf(v)
    fun generate(r:Request):Domain{
        require(r.seconds>=0&&r.ordinary>0&&r.budget>0&& (r.exactCount==null||r.exactCount>0))
        require((r.prefix+r.suffix).all{it.lo==it.hi&&it.lo>=0})
        val lead=if(r.leadingRest)1 else 0
        val firstSlot=1-lead
        require(r.specials.map{it.id}.distinct().size==r.specials.size&&r.specials.all{it.seconds>0&&(it.genuine||it.allowedSlots!=null)&&it.allowedSlots?.all{v->v>=firstSlot}!=false})
        require(r.fixedWork.all{it.key>0&&it.value.kind==C.Kind.POSE&&it.value.source==C.Source.REGULAR&&it.value.lo==it.value.hi&&it.value.lo>=60})
        require(r.fixedRest.all{it.key>=firstSlot&&it.value.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&it.value.lo==it.value.hi&&it.value.lo>0})
        val fixed=(r.prefix+r.suffix).fold(B.ZERO){a,p->a+b(p.lo)}
        val remain=b(r.seconds)-fixed
        val premium=r.specials.fold(B.ZERO){a,s->a+b(s.seconds)-b(r.ordinary)}+r.fixedRest.values.fold(B.ZERO){a,p->a+b(p.lo)-b(r.ordinary)}
        val max=(remain+b(r.ordinary)*b(1L-lead)-premium)/(b(60)+b(r.ordinary))
        val singletonSlots=if((r.directSingleton||java.lang.Boolean.getBoolean("atelier.research.fixedSlots35"))&&r.specials.all{it.allowedSlots?.size==1})
            r.specials.map{it.allowedSlots!!.single()} else null
        // Every fixed special has one legal location. There is either
        // precisely one ordered vector or none, irrespective of work count.
        // This is arithmetic validation, not a search over unused slots.
        val min=maxOf(1L,r.specials.size+1L-lead,(r.fixedWork.keys.maxOrNull()?:0).toLong(),1L+(r.fixedRest.keys.maxOrNull()?:0),
            if(singletonSlots==null||singletonSlots.isEmpty())1L else singletonSlots.maxOrNull()!!.toLong()+1L)
        var steps=0L;val out=mutableListOf<U.Topology>()
        fun step(n:Long=1):Boolean{if(n>r.budget-steps)return false;steps+=n;return true}
        fun limited()=Domain("SEARCH_LIMIT",out.toList(),steps)
        if(remain.signum()<0)return Domain("COMPLETE",emptyList(),steps)
        if(singletonSlots!=null&&(singletonSlots.zipWithNext().any{(a,b)->a>=b}||singletonSlots.any{it in r.fixedRest}))
            return Domain("COMPLETE",emptyList(),steps)
        if(r.exactCount==null&&!r.leadingRest&&remain.signum()==0&&r.specials.isEmpty()&&r.fixedWork.isEmpty()&&r.fixedRest.isEmpty())return Domain("COMPLETE",listOf(U.Topology("0:",r.prefix+r.suffix)),steps)
        var count=maxOf(min,r.exactCount?.toLong()?:min)
        while(b(count)<=max&&(r.exactCount==null||count==r.exactCount.toLong())){
            if(!step()||count>Int.MAX_VALUE/2L)return limited()
            val n=count.toInt();val work=remain-b(n-1L+lead)*b(r.ordinary)-premium
            val minima=r.fixedWork.values.fold(b(60L*n)){a,p->a+b(p.lo-60)}
            if(work<minima||work>b(r.seconds)){count++;continue}
            if(r.exactCountFeasible!=null){
                check(r.fixedWork.isEmpty()&&r.fixedRest.isEmpty())
                if(!r.exactCountFeasible.invoke(n,work.toLong())){count++;continue}
            }
            val cleanLimit=if(r.cleanSlotLimit!=null){
                check(r.fixedWork.isEmpty()&&r.fixedRest.isEmpty())
                val v=r.cleanSlotLimit(n,work.toLong())
                if(v==null){count++;continue}
                v
            }else n-1
            fun emit(slots:List<Int>):Boolean{
                    if(!step(2L*n-1+lead))return false
                    val bySlot=slots.indices.associate{slots[it] to r.specials[it]};val phases=r.prefix.toMutableList()
                    fun restAt(i:Int):U.Phase {val s=bySlot[i];return if(s!=null)U.Phase(s.id,C.Kind.SPECIAL_BREAK,s.seconds,source=C.Source.NONE,genuine=s.genuine,ordinal=s.ordinal)
                        else r.fixedRest[i]?:U.Phase(r.restId(i),C.Kind.SHORT_BREAK,r.ordinary)}
                    if(r.leadingRest)phases+=restAt(0)
                    for(i in 1..n){
                        phases+=r.fixedWork[i]?:U.Phase(r.workId(i),C.Kind.POSE,60,work.toLong(),C.Source.REGULAR)
                        if(i<n)phases+=restAt(i)
                    }
                    phases+=r.suffix;require(phases.map{it.id}.distinct().size==phases.size)
                    out+=U.Topology(n.toString()+":"+slots.joinToString(","),phases)
                    return true
            }
            if(singletonSlots!=null){
                if(singletonSlots.withIndex().all{(i,j)->j in firstSlot until n&&(!r.specials[i].genuine||j<=cleanLimit)}){
                    if(!emit(singletonSlots))return limited()
                }
                count++;continue
            }
            val slots=IntArray(r.specials.size);val next=IntArray(slots.size+1){firstSlot};var depth=0
            while(depth>=0){
                if(!step())return limited()
                if(depth==slots.size){
                    if(!emit(slots.toList()))return limited()
                    depth--;continue
                }
                val allowed=r.specials[depth].allowedSlots
                val last=minOf(n-(slots.size-depth),if(r.specials[depth].genuine)cleanLimit else n-1);var s=next[depth]
                while(s<=last&&(s in r.fixedRest||allowed!=null&&s !in allowed)){if(!step())return limited();s++}
                if(s>last){depth--;continue}
                slots[depth]=s;next[depth]=s+1;depth++;next[depth]=s+1
            }
            count++
        }
        return Domain("COMPLETE",out,steps)
    }
    /** A limited generator never supplies a falsely complete domain to the optimizer. */
    fun solve(c:U.Context,r:Request,before:List<C.Phase>,risk:U.Risk,structure:U.Structure,
        approvedRisk:Map<String,Long> = emptyMap(),approvedRelations:Set<C.Relation> = emptySet()):U.Result{
        require(c.seconds==r.seconds)
        val d=generate(r.copy(budget=minOf(r.budget,c.budget)))
        if(d.status!="COMPLETE")return U.Result("SEARCH_LIMIT",emptyList(),d.steps)
        if(d.topologies.isEmpty())return U.Result("COMPLETE",emptyList(),d.steps)
        if(d.steps>=c.budget)return U.Result("SEARCH_LIMIT",emptyList(),d.steps)
        val result=U.solve(c.copy(budget=c.budget-d.steps),d.topologies,before,risk,structure,approvedRisk,approvedRelations)
        return result.copy(nodes=result.nodes+d.steps)
    }
}

