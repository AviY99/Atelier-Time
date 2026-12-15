package atelier.research.exact

// Exact integer feasibility, not a preference optimizer. An indexed work/rest
// skeleton can contain protected future poses/rests and fixed Special ordinals.
// Caller must establish the editable time budget and history from real timer.
data class Request(val seconds:Int,val nominal:Int,val ordinary:Int,val special:Int,
    val specialCount:Int,val priorWork:Int=0,val priorShort:Boolean=false,
    val fixedWork:Map<Int,Int> = emptyMap(), // 1-based pose slots
    val fixedRest:Map<Int,Int> = emptyMap(), // 1-based rest slots, ordinary/non-special
    val fixedSpecial:Set<Int> = emptySet(), // mandatory Special slots (partial or complete)
    val maxPatterns:Int=200000)
data class Witness(val work:List<Int>,val rests:List<Int>,val specialSlots:List<Int>,val cut:Int)
data class Answer(val status:String,val witness:Witness?,val patterns:Int)
object ExactFeasibility {
    /** Algebraic envelope for the alternating research skeleton; not an app eligibility rule. */
    fun candidateCounts(r:Request):IntRange {
        val premium=r.specialCount.toLong()*(r.special-r.ordinary)+r.fixedRest.values.sumOf{it.toLong()-r.ordinary}
        val maxN=Math.floorDiv(r.seconds.toLong()+r.ordinary-premium,60L+r.ordinary).toInt()
        val minN=maxOf(1,r.specialCount+1,r.fixedWork.keys.maxOrNull()?:0,
            1+(r.fixedRest.keys.maxOrNull()?:0),1+(r.fixedSpecial.maxOrNull()?:0))
        return minN..maxN
    }
    // A specific count is a research query, not a product restriction. The
    // risk-allowed tier is feasibility only; it must never auto-approve risk.
    fun solve(r:Request, clean:Boolean, nominalCap:Boolean, requiredCount:Int?=null, absoluteSafe:Boolean=true):Answer {
        require(r.seconds in 0..43200 && r.nominal in 60..43200 && r.ordinary in 1..43200 && r.special in 1..43200)
        require(r.specialCount in 0..100 && r.priorWork>=0 && r.maxPatterns>0)
        require(r.fixedWork.all{it.key>0&&it.value>=60} && r.fixedRest.all{it.key>0&&it.value>0})
        require(r.fixedSpecial.all{it>0} && r.fixedSpecial.size<=r.specialCount && r.fixedSpecial.none{it in r.fixedRest})
        if((requiredCount==null||requiredCount==0)&&r.seconds==0 && r.specialCount==0 && r.fixedWork.isEmpty() && r.fixedRest.isEmpty())return Answer("FEASIBLE",Witness(emptyList(),emptyList(),emptyList(),0),0)
        if(clean && r.priorShort && r.specialCount>0 && r.special>r.ordinary)return Answer("INFEASIBLE",null,0)
        val counts=candidateCounts(r)
        val countRange=if(requiredCount==null)counts else if(requiredCount in counts)requiredCount..requiredCount else IntRange.EMPTY
        val maxWork=if(absoluteSafe)1500 else r.seconds
        var patterns=0; var limited=false; var found:Witness?=null
        for(n in countRange){
            val free=(1 until n).filter{it !in r.fixedRest && it !in r.fixedSpecial}
            val needed=r.specialCount-r.fixedSpecial.size
            if(needed>free.size)continue
            val totalRest=(n-1).toLong()*r.ordinary + r.specialCount.toLong()*(r.special-r.ordinary) + r.fixedRest.values.sumOf{it.toLong()-r.ordinary}
            val budget=r.seconds-totalRest
            if(budget<60L*n || budget>maxWork.toLong()*n || (nominalCap && budget>r.nominal.toLong()*n))continue
            fun evaluate(slots:List<Int>){
                val rests=List(n-1){i->if(i+1 in slots)r.special else r.fixedRest[i+1]?:r.ordinary}
                // All clean schedules consist of a prefix >= nominal followed by
                // a strict-short suffix. The last genuine Special must precede that suffix.
                val minCut=if(clean && r.special>r.ordinary)slots.maxOrNull()?:0 else 0
                val cuts=if(!clean) listOf(-1) else if(r.priorShort) listOf(0).filter{it>=minCut} else (minCut..n).toList()
                for(cut in cuts){
                    if(patterns>=r.maxPatterns){limited=true;return};patterns++
                    val lo=IntArray(n){i->if(clean && i<cut)r.nominal else 60}
                    val hi=IntArray(n){i->minOf(maxWork,if(nominalCap)r.nominal else maxWork,if(clean && i>=cut)r.nominal-1 else maxWork)}
                    for((index,d) in r.fixedWork){val i=index-1;lo[i]=maxOf(lo[i],d);hi[i]=minOf(hi[i],d)}
                    if(lo.indices.any{lo[it]>hi[it]})continue
                    // Each qualifying rest divides independent accumulated-work blocks.
                    // Every block is an integer interval [sum(lo), min(sum(hi),cap)].
                    // Minkowski sum of integer intervals is an integer interval:
                    // membership of budget is necessary and sufficient, not heuristic.
                    val groups=mutableListOf<IntRange>();var start=0
                    for(i in rests.indices)if(rests[i]>=300){groups+=start..i;start=i+1};groups+=start until n
                    val low=groups.map{g->g.sumOf{lo[it]}}
                    val high=groups.mapIndexed{j,g->minOf(g.sumOf{hi[it]},if(absoluteSafe)1500-if(j==0)r.priorWork else 0 else r.seconds)}
                    if(low.indices.any{low[it]>high[it]} || budget !in low.sum().toLong()..high.sum().toLong())continue
                    // Build a deterministic witness, distributing remaining time
                    // as evenly as feasible under independent block caps.
                    val durations=lo.copyOf();val sums=low.toIntArray();var remaining=budget.toInt()-low.sum()
                    val groupOf=IntArray(n);groups.forEachIndexed{j,g->g.forEach{groupOf[it]=j}}
                    val queue=java.util.PriorityQueue<Int>(compareBy<Int>({durations[it]},{-it}))
                    for(i in 0 until n)if(durations[i]<hi[i] && sums[groupOf[i]]<high[groupOf[i]])queue.add(i)
                    while(remaining>0){
                        val i=queue.poll()?:error("interval construction failed")
                        val g=groupOf[i];if(sums[g]>=high[g])continue
                        durations[i]++;sums[g]++;remaining--
                        if(durations[i]<hi[i]&&sums[g]<high[g])queue.add(i)
                    }
                    found=Witness(durations.toList(),rests,slots,cut);return
                }
            }
            fun choose(start:Int,left:Int,chosen:MutableList<Int>){
                if(found!=null||limited)return
                if(left==0){evaluate((chosen+r.fixedSpecial).sorted());return}
                for(i in start..free.size-left){chosen.add(free[i]);choose(i+1,left-1,chosen);chosen.removeAt(chosen.lastIndex);if(found!=null||limited)return}
            }
            choose(0,needed,mutableListOf())
            if(found!=null)return Answer("FEASIBLE",found,patterns)
            if(limited)return Answer("SEARCH_LIMIT",null,patterns)
        }
        return Answer("INFEASIBLE",null,patterns)
    }
}
private fun mapping(s:String):Map<Int,Int> = if(s=="-")emptyMap() else s.split(',').associate{val p=it.split(':');p[0].toInt() to p[1].toInt()}
fun main(){generateSequence(::readLine).filter{it.isNotBlank()}.forEach{line->
    val f=line.split('\t');val r=Request(f[1].toInt(),f[2].toInt(),f[3].toInt(),f[4].toInt(),f[5].toInt(),f[6].toInt(),f[7]=="1",mapping(f[8]),mapping(f[9]),if(f[10]=="-")emptySet() else f[10].split(',').map{it.toInt()}.toSet(),f[13].toInt())
    val a=ExactFeasibility.solve(r,f[11]=="1",f[12]=="1",f.getOrNull(14)?.toIntOrNull(),f.getOrNull(15)!="0");val w=a.witness
    println(listOf(f[0],a.status,a.patterns,w?.work?.joinToString(",")?:"-",w?.rests?.joinToString(",")?:"-",w?.specialSlots?.joinToString(",")?:"-",w?.cut?:-2).joinToString("\t"))
}}
