// Research kernel only: homogeneous, editable regular-work suffix.
// No Android dependencies. No timer or persisted Class mutation.
package atelier.research

import kotlin.math.abs
import kotlin.math.min

data class Input(val budget: Int, val p: Int, val b: Int, val l: Int, val specials: Int,
    val lockedSlots: List<Int>?, val mode: String, val customNum: Int, val customDen: Int,
    val priorWork: Int, val priorShort: Boolean, val netBefore: Int, val grossBefore: Int,
    val grossTotal: Int, val consumed: Int, val forecast: Int, val limit: Int = 200000)
data class Candidate(val poses: List<Int>, val slots: List<Int>, val excess: Long,
    val a: Boolean, val b: Boolean, val nominalExcess: Long, val net: Double,
    val gross: Double, val shift: Int, val centers: List<Int>)
data class Result(val candidates: List<Candidate>, val complete: Boolean,
    val preferred: Candidate?, val clean: Candidate?, val decision: String)

object UnifiedTail {
    private fun allocations(n: Int, work: Int, x: Input): Set<List<Int>> {
        val out = linkedSetOf<List<Int>>()
        // A nominal prefix followed by one mode-specific ending. Also include
        // a nominal suffix for Even to expose the early-shortening tradeoff.
        for (prefix in 0 until n) {
            val trailing = if (x.mode == "EVEN") 0 until n-prefix else 0..0
            for (suffix in trailing) {
                val k = n-prefix-suffix
                val left = work.toLong()-(prefix+suffix)*x.p.toLong()
                if (left < 60L*k) continue
                val v = when (x.mode) {
                    "EVEN" -> List(k) { j -> (left/k + if(j>=k-left%k) 1 else 0).toInt() }
                    "REMAINDER" -> {
                        if (k != 1) continue
                        listOf(left.toInt())
                    }
                    "CUSTOM" -> {
                        if (k == 1 && n == 1) listOf(left.toInt())
                        else {
                            if (k != 2) continue
                            val first = ((left*x.customNum+x.customDen/2)/x.customDen).toInt()
                            listOf(first, left.toInt()-first)
                        }
                    }
                    else -> error("mode")
                }
                if (v.any { it<60 }) continue
                out += List(prefix){x.p}+v+List(suffix){x.p}
            }
        }
        return out
    }
    private fun score(x: Input, poses: List<Int>, slots: List<Int>): Candidate {
        var work=x.netBefore.toLong(); var acc=x.priorWork.toLong(); var elapsed=x.grossBefore
        var excess=0L; var short=x.priorShort; var a=false; var b=false
        val centers=mutableListOf<Int>(); var net=0.0; var gross=0.0
        val totalWork=work+poses.sum().toLong(); val totalSpecial=x.consumed+x.specials
        for (i in poses.indices) {
            val d=poses[i]; if(short && d>=x.p) b=true; if(d<x.p) short=true
            acc+=d; excess=maxOf(excess,(acc-1500L).coerceAtLeast(0L)); work+=d; elapsed+=d
            if (i==poses.lastIndex) continue
            val isSpecial=i+1 in slots; val rest=if(isSpecial)x.l else x.b
            if(isSpecial){
                val target=(x.consumed+centers.size+1).toDouble()/(totalSpecial+1)
                if(x.l>x.b && short) a=true
                centers+=elapsed
                net+=abs(work.toDouble()/totalWork-target)*100
                gross+=abs((elapsed+rest/2.0)/x.grossTotal-target)*100
            }
            if(rest>=300)acc=0
            elapsed+=rest
        }
        val shift=if(centers.size==1&&x.forecast>=0)abs(centers.single()-x.forecast) else 0
        return Candidate(poses,slots,excess,a,b,poses.sumOf{(it-x.p).coerceAtLeast(0).toLong()},net,gross,shift,centers)
    }
    fun solve(x: Input): Result {
        require(x.budget in 0..43200 && x.p in 60..43200 && x.b in 1..43200 && x.l in 1..43200)
        require(x.specials in 0..100 && x.consumed in 0..100 && x.grossTotal>0 && x.priorWork>=0 && x.netBefore>=0 && x.grossBefore>=0)
        require(x.mode in setOf("EVEN","REMAINDER","CUSTOM") && x.customDen>0 && x.customNum in 1 until x.customDen && x.limit>0)
        require(x.lockedSlots==null || (x.lockedSlots.size==x.specials && x.lockedSlots==x.lockedSlots.distinct().sorted() && x.lockedSlots.all{it>0}))
        val out=mutableListOf<Candidate>(); var complete=true; var cells=0L
        val premium=x.specials*(x.l-x.b).toLong()
        val maxN=((x.budget+x.b-premium)/(60L+x.b)).coerceAtLeast(0).toInt()
        fun add(poses:List<Int>,slots:List<Int>){
            if(out.size>=x.limit || cells+poses.size>2_000_000){complete=false;return}
            cells+=poses.size
            out+=score(x,poses,slots)
        }
        if(x.budget==0 && x.specials==0) add(emptyList(),emptyList())
        for(n in 1..maxN){
            if(!complete)break
            if(n>100){complete=false;break}
            if(n-1<x.specials)continue
            val work=x.budget-(n-1)*x.b-premium
            if(work<60L*n || work>Int.MAX_VALUE)continue
            val patterns=allocations(n,work.toInt(),x)
            fun slots(start:Int,left:Int,chosen:List<Int>){
                if(!complete)return
                if(left==0){for(poses in patterns){add(poses,chosen);if(!complete)break};return}
                for(i in start..n-left){slots(i+1,left-1,chosen+i);if(!complete)break}
            }
            if(patterns.isEmpty())continue
            if(x.lockedSlots!=null){if(x.lockedSlots.all{it<n})for(poses in patterns){add(poses,x.lockedSlots);if(!complete)break}}
            else slots(1,x.specials,emptyList())
        }
        // Research ranking: safety, nominal overshoot, minimum cycles, balance.
        // Absolute risk here, not yet incremental per-ID consent of the timer.
        fun endingPenalty(c:Candidate):Int {
            if(x.mode!="EVEN" || c.poses.size<2)return 0
            val leading=c.poses.takeWhile{it==x.p}.size
            if(leading==c.poses.size)return 0
            val tail=c.poses.drop(leading)
            return if(tail.size>=2 && tail.maxOrNull()!!-tail.minOrNull()!!<=1)
                c.poses.size-leading else c.poses.size+1
        }
        val cmp=compareBy<Candidate>({it.excess>0},{it.excess},{it.nominalExcess>0},{it.nominalExcess},{it.poses.size},
            {if(x.forecast<0)it.gross else it.net},{it.net+it.gross},{endingPenalty(it)},{it.shift},
            {it.poses.joinToString(",")},{it.slots.joinToString(",")})
        val preferred0=out.minWithOrNull(cmp)
        fun stabilize(pool:List<Candidate>, ref:Candidate?):Candidate?{
            if(ref==null || x.specials!=1 || x.l<=x.b || x.lockedSlots!=null || x.forecast<0 || ref.shift<min(1200, x.p*4/5))return ref
            val same=pool.filter{it.excess==ref.excess && it.nominalExcess==ref.nominalExcess && it.poses.size==ref.poses.size && it.net<=ref.net+4.0 && it.gross<=ref.gross+4.0}
            val best=same.minOfOrNull{it.net+it.gross}?:return ref
            return same.filter{it.net+it.gross<=best+4.0}.minWithOrNull(compareBy<Candidate>({it.shift},{it.net+it.gross}).then(cmp))?:ref
        }
        val preferred=stabilize(out,preferred0)
        val cleanPool=out.filter{!it.a&&!it.b}
        val clean=stabilize(cleanPool,cleanPool.minWithOrNull(cmp))
        val decision=when{
            !complete->"SEARCH_LIMIT"
            preferred==null->"NO_TEMPLATE"
            preferred.excess>0 && (preferred.a||preferred.b)->"CONSENT_25_5_AND_STRUCTURE"
            preferred.excess>0->"CONSENT_25_5"
            !preferred.a&&!preferred.b->"AUTO"
            clean!=null&&clean.excess==0L->"STRUCTURAL_CHOICE"
            else->"STRUCTURAL_CONSENT_NO_CLEAN_SAFE_TEMPLATE"
        }
        return Result(out,complete,preferred,clean,decision)
    }
}
private fun encode(c:Candidate?):String=if(c==null)"-" else listOf(c.poses.joinToString(","),c.slots.joinToString(","),c.excess,c.a,c.b,c.nominalExcess,c.net,c.gross,c.shift).joinToString(";")
fun main(){
    // Tab separated fields; '-' automatic slots, '_' fixed empty slots.
    // One result per line, optional all templates after the header.
    generateSequence(::readLine).filter{it.isNotBlank()}.forEach{line->
        val f=line.split('\t'); val x=Input(f[1].toInt(),f[2].toInt(),f[3].toInt(),f[4].toInt(),f[5].toInt(),
            when(f[6]){"-"->null;"_"->emptyList();else->f[6].split(',').map{it.toInt()}},f[7],f[8].toInt(),f[9].toInt(),f[10].toInt(),f[11]=="1",f[12].toInt(),f[13].toInt(),f[14].toInt(),f[15].toInt(),f[16].toInt(),f[17].toInt())
        val r=UnifiedTail.solve(x)
        val fields=listOf(f[0],r.complete.toString(),r.decision,r.candidates.size.toString(),encode(r.preferred),encode(r.clean))
        println((fields+(if(f.getOrNull(18)=="ALL")r.candidates.map{encode(it)}else emptyList())).joinToString("\t"))
    }
}
