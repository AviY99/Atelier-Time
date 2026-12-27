package atelier.research.frontier

/** Diagnostic minimum additional accumulated-work excess, not a consent or ranking policy.
 * Fixed sequence of bounded work, real rests and non-resetting nonwork phases. */
object RiskFrontier {
    data class Phase(val id:String,val kind:Char,val lo:Long,val hi:Long=lo)
    data class Allocation(val excess:Long,val durations:List<Long>)
    fun allocate(seconds:Long,prior:Long,phases:List<Phase>):Allocation? {
        require(seconds>=0 && prior>=0 && phases.map{it.id}.distinct().size==phases.size)
        require(phases.all{it.kind in "WRP" && it.lo>=0 && it.hi>=it.lo &&
            (if(it.kind=='W') it.lo>=60 else it.lo==it.hi)})
        // Saturate sums at the actual budget, avoiding oversized upper bounds.
        var remaining=seconds
        for(p in phases){if(p.lo>remaining)return null;remaining-=p.lo}
        val d=phases.map{it.lo}.toMutableList()
        val groups=mutableListOf<MutableList<Int>>(mutableListOf())
        for((i,p) in phases.withIndex()) when(p.kind){
            'W'->groups.last().add(i)
            'R'->if(p.lo>=300)groups.add(mutableListOf())
        }
        val caps=groups.indices.map{if(it==0)1500L-minOf(prior,1500L) else 1500L}
        fun excess():Long=groups.indices.sumOf{g->maxOf(0L,groups[g].sumOf{d[it]}-caps[g])}
        // Spend the free capacity before any additional excess. Work added after
        // that point costs exactly one second of additional excess per second.
        for((g,indices) in groups.withIndex()){
            var safe=maxOf(0L,caps[g]-indices.sumOf{d[it]})
            for(i in indices){val add=minOf(remaining,safe,phases[i].hi-d[i]);d[i]+=add;remaining-=add;safe-=add}
        }
        for(i in phases.indices)if(phases[i].kind=='W'){
            val add=minOf(remaining,phases[i].hi-d[i]);d[i]+=add;remaining-=add
        }
        return if(remaining==0L)Allocation(excess(),d) else null
    }

    data class Special(val id:String,val seconds:Long,val slot:Int?=null)
    data class Request(val seconds:Long,val nominal:Long,val ordinary:Long,val prior:Long,
        val specials:List<Special>,val fixedWork:Map<Int,Long>,val fixedRest:Map<Int,Long>,
        val priorShort:Boolean,val clean:Boolean,val budget:Long)
    data class Point(val count:Int,val work:Long,val excess:Long,val slots:List<Int>,val durations:List<Long>)
    data class Result(val status:String,val points:List<Point>,val steps:Long)
    /** All counts, ordered heterogeneous Specials, fixed indexed slots. No minimum-count gate.
     * For every count, minimizes additional excess across all represented topologies.
     * A point from an unfinished count is never emitted as an optimum. */
    fun search(r:Request):Result {
        require(r.seconds>=0 && r.nominal>=60 && r.ordinary>0 && r.prior>=0 && r.budget>0)
        require(r.specials.map{it.id}.distinct().size==r.specials.size && r.specials.all{it.seconds>0 && (it.slot?:1)>0})
        require(r.fixedWork.all{it.key>0&&it.value>=60} && r.fixedRest.all{it.key>0&&it.value>0})
        val fixedSpecial=r.specials.mapNotNull{it.slot}
        require(fixedSpecial.zipWithNext().all{(a,b)->a<b} && fixedSpecial.none{it in r.fixedRest})
        // BigInteger for the count envelope: a computational representation is
        // not a product duration/count restriction.
        fun bi(x:Long)=java.math.BigInteger.valueOf(x)
        val premium=r.specials.fold(bi(0)){a,s->a+bi(s.seconds)-bi(r.ordinary)}+
            r.fixedRest.values.fold(bi(0)){a,s->a+bi(s)-bi(r.ordinary)}
        val max=(bi(r.seconds)+bi(r.ordinary)-premium)/(bi(60)+bi(r.ordinary))
        val min=maxOf(1L,r.specials.size+1L,(r.fixedWork.keys.maxOrNull()?:0).toLong(),
            1L+(r.fixedRest.keys.maxOrNull()?:0),1L+(fixedSpecial.maxOrNull()?:0))
        if(r.seconds==0L&&r.specials.isEmpty()&&r.fixedWork.isEmpty()&&r.fixedRest.isEmpty())return Result("COMPLETE",listOf(Point(0,0,0,emptyList(),emptyList())),0)
        if(max<bi(min))return Result("COMPLETE",emptyList(),0)
        val points=mutableListOf<Point>();var steps=0L
        fun step():Boolean{if(steps>=r.budget)return false;steps++;return true}
        fun limited()=Result("SEARCH_LIMIT",points.toList(),steps)
        var count=min
        while(bi(count)<=max){
            if(!step() || count>Int.MAX_VALUE/2L || count>r.budget-steps)return limited()
            val n=count.toInt();steps+=count
            val workBig=bi(r.seconds)-bi(n-1L)*bi(r.ordinary)-premium
            if(workBig<bi(60L*n)||workBig>bi(r.seconds)){count++;continue}
            val work=workBig.toLong();var best:Point?=null
            // Iterative ordered slot enumeration; no recursion depth gate.
            val slots=IntArray(r.specials.size);val next=IntArray(slots.size+1){1};var depth=0
            while(depth>=0){
                if(!step())return limited()
                if(depth==slots.size){
                    val bySlot=slots.indices.associate{slots[it] to r.specials[it]}
                    val lastGenuine=slots.indices.filter{r.specials[it].seconds>r.ordinary}.maxOfOrNull{slots[it]}?:0
                    val cuts=if(!r.clean)-1..-1 else if(r.priorShort)0..0 else lastGenuine..n
                    for(cut in cuts){
                        if(!step())return limited()
                        if(r.clean&&cut<lastGenuine)continue
                        val phases=mutableListOf<Phase>();var valid=true
                        for(i in 1..n){
                            var lo=if(r.clean&&i<=cut)r.nominal else 60L
                            var hi=if(r.clean&&i>cut)minOf(work,r.nominal-1) else work
                            r.fixedWork[i]?.let{lo=maxOf(lo,it);hi=minOf(hi,it)}
                            if(lo>hi){valid=false;break};phases+=Phase("w$i",'W',lo,hi)
                            if(i<n){val s=bySlot[i];phases+=Phase(s?.let{"s:${it.id}"}?:"r$i",'R',s?.seconds?:r.fixedRest[i]?:r.ordinary)}
                        }
                        if(!valid)continue
                        val a=allocate(r.seconds,r.prior,phases)?:continue
                        if(best==null||a.excess<best.excess)best=Point(n,work,a.excess,slots.toList(),a.durations)
                        if(best.excess==0L)break
                    }
                    if(best?.excess==0L)break // proven minimum of nonnegative diagnostic
                    depth--;continue
                }
                val fixed=r.specials[depth].slot
                val last=n-(slots.size-depth)
                var s=next[depth]
                if(fixed!=null)s=maxOf(s,fixed)
                while(s<=last&&s in r.fixedRest)s++
                if(s>last||(fixed!=null&&s!=fixed)){depth--;continue}
                slots[depth]=s;next[depth]=s+1;depth++;next[depth]=s+1
            }
            best?.let{points+=it};count++
        }
        return Result("COMPLETE",points,steps)
    }
}
private fun mapping(s:String)=if(s=="-")emptyMap() else s.split(',').associate{val p=it.split(':');p[0].toInt() to p[1].toLong()}
fun main(){generateSequence(::readLine).filter{it.isNotBlank()}.forEach{line->
    val f=line.split('\t')
    if(f[1]=="FIXED"){
        val p=if(f[4]=="-")emptyList() else f[4].split(',').mapIndexed{i,s->val x=s.split(':');RiskFrontier.Phase("p$i",x[0][0],x[1].toLong(),x[2].toLong())}
        val a=RiskFrontier.allocate(f[2].toLong(),f[3].toLong(),p)
        println(listOf(f[0],if(a==null)"INFEASIBLE" else "COMPLETE",a?.excess?:-1,a?.durations?.joinToString(",")?:"-").joinToString("\t"))
    }else{
        val specials=if(f[6]=="-")emptyList() else f[6].split(',').mapIndexed{i,s->val x=s.split(':');RiskFrontier.Special("s$i",x[0].toLong(),x[1].toIntOrNull())}
        val a=RiskFrontier.search(RiskFrontier.Request(f[2].toLong(),f[3].toLong(),f[4].toLong(),f[5].toLong(),specials,mapping(f[7]),mapping(f[8]),f[9]=="1",f[10]=="1",f[11].toLong()))
        println(listOf(f[0],a.status,a.steps,a.points.joinToString(";"){p->listOf(p.count,p.work,p.excess,p.slots.joinToString(","),p.durations.joinToString(",")).joinToString(":")}).joinToString("\t"))
    }
}}
