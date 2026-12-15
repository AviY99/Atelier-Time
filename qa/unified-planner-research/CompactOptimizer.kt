package atelier.research.compact
import atelier.research.exact.*
import atelier.research.joint.*
import kotlin.math.abs

/** Exact ranking in the Stage-3 minimum-count tier, for arbitrary Special and ordinary rest boundaries.
 * Enumerate segment sums at Special boundaries, not individual compositions. */
object CompactOptimizer {
    // A safety block ends at a qualifying rest; its upper total is a
    // cumulative 25/5 allowance, not a per-pose cap.
    private class Block(val lo:List<Int>,val hi:List<Int>,target:List<Int>,allowance:Int){
        val base=target.indices.map{target[it].coerceIn(lo[it],hi[it])}
        val min=lo.sum();val max=minOf(hi.sum(),allowance);val baseSum=base.sum()
        val middle=minOf(baseSum,max)
        val cost=target.indices.sumOf{abs(target[it].toLong()-base[it])}+abs(baseSum.toLong()-middle)
    }
    private class Segment(val blocks:List<Block>){
        val min=blocks.sumOf{it.min};val max=blocks.sumOf{it.max};val middle=blocks.sumOf{it.middle}
        val cost=blocks.sumOf{it.cost}
        fun loss(sum:Int)=cost+abs(sum.toLong()-middle)
        fun witness(sum:Int):List<Int>{
            val up=sum>=middle
            val lows=blocks.map{if(up)it.middle else it.min};val highs=blocks.map{if(up)it.max else it.middle}
            var rem=sum;var otherLo=lows.sum();var otherHi=highs.sum();val out=mutableListOf<Int>()
            for((j,b) in blocks.withIndex()){
                otherLo-=lows[j];otherHi-=highs[j]
                val increasing=up&&b.baseSum<=b.max
                val lower=if(increasing)b.base else b.lo;val upper=if(increasing)b.hi else b.base
                var l=lower.sum();var h=upper.sum();var used=0
                for(i in lower.indices){
                    l-=lower[i];h-=upper[i]
                    val localLo=maxOf(lows[j]-used,rem-otherHi);val localHi=minOf(highs[j]-used,rem-otherLo)
                    val d=lexMin(maxOf(lower[i],localLo-h),minOf(upper[i],localHi-l));out+=d;rem-=d;used+=d
                }
                check(used in lows[j]..highs[j])
            }
            check(rem==0);return out
        }
    }
    private fun lexMin(a:Int,b:Int):Int{
        require(a<=b&&a>=0);var best=a;var scale=1
        while(scale<=b){val x=((a.toLong()+scale-1)/scale)*scale;if(x<=b&&x.toString()<best.toString())best=x.toInt();if(scale>b/10)break;scale*=10}
        return best
    }
    private class Candidate(val seg:List<Segment>,val sums:List<Int>,val rests:List<Int>,val slots:List<Int>,val loss:Long,val single:Int,val tail:Int,val net:Long,val gross:Long,val joint:Long,val shift:Int,val r:Request,val coupled:CoupledAllocation?=null){
        val plan:Plan by lazy(LazyThreadSafetyMode.NONE){
            val w=coupled?.witness(sums,loss)?:seg.indices.flatMap{seg[it].witness(sums[it])};var short=r.priorShort;var a=false;var b=false
            for(i in w.indices){b=b||short&&w[i]>=r.nominal;short=short||w[i]<r.nominal;a=a||(i+1 in slots&&r.special>r.ordinary&&short)}
            Plan(w,rests,slots,loss,single,tail,net,gross,joint,shift,a,b)
        }
    }
    fun solve(c:Context,clean:Boolean,cap:Boolean):Selection{
        val r=c.r
        require(c.policy in listOf("MODE","PLACEMENT","BAND")&&c.band in 0..100&&c.limit>0)
        val f=ExactFeasibility.solve(r,clean,cap);if(f.status!="FEASIBLE")return Selection(f.status,null,0)
        val n=f.witness!!.work.size
        if(n==0)return Selection("OPTIMAL",Plan(emptyList(),emptyList(),emptyList(),0,0,0,0,0,0,0,false,false),0)
        val ref=if(c.policy=="BAND")solve(c.copy(policy="PLACEMENT"),clean,cap)else null
        if(ref!=null&&ref.status!="OPTIMAL")return ref
        val anchor=ref?.plan
        val W=r.seconds-((n-1)*r.ordinary+r.specialCount*(r.special-r.ordinary)+r.fixedRest.values.sumOf{it-r.ordinary})
        val tw=c.netBefore.toLong()+W;val tg=2L*c.grossTotal;val F=c.consumed+r.specialCount+1L
        val nd=tw*F;val gd=tg*F;val jd=tw*tg*F
        var nodes=ref?.nodes?:0L;var limited=false
        fun step():Boolean{if(limited)return false;if(++nodes>c.limit){limited=true;return false};return true}
        val mode=compareBy<Candidate>({it.loss},{it.single},{it.tail});val placement=compareBy<Candidate>({if(c.runtime)it.net else it.gross},{it.joint})
        val tier=if(c.policy=="PLACEMENT")placement.then(mode)else mode
        val cmp=tier.then(placement).thenBy{it.shift}.thenBy{it.plan.w.joinToString(",")}.thenBy{it.slots.joinToString(",")}
        var best:Candidate?=null;val pool=mutableListOf<Candidate>()
        val stabilize=c.policy!="PLACEMENT"&&c.runtime&&c.movable&&r.specialCount==1&&r.fixedSpecial.isEmpty()&&r.special>r.ordinary&&c.forecast>=0
        fun band(ne:Long,ge:Long)=anchor==null||(100*(ne-anchor.net)<=c.band*nd&&100*(ge-anchor.gross)<=c.band*gd&&100*(ne*tg+ge*tw-anchor.joint)<=c.band*jd)
        fun accept(p:Candidate){if(!band(p.net,p.gross))return;val old=best;if(old==null||tier.compare(p,old)<0){best=p;pool.clear()};if(tier.compare(p,best!!)==0){if(cmp.compare(p,best!!)<0)best=p;if(stabilize)pool+=p}}
        val ks=when(c.mode){"EVEN"->(0 until n).toList();"CUSTOM"->listOf(maxOf(0,n-2));"REMAINDER"->listOf(n-1);else->error("mode")}
        val profiles=ks.map{k->val t=n-k;val w=W-k*r.nominal;val tail=when(c.mode){"EVEN"->List(t){j->Math.floorDiv(w,t)+if(j>=t-Math.floorMod(w,t))1 else 0};"CUSTOM"->if(t==1)listOf(w)else{val first=Math.floorDiv(w.toLong()*c.num+c.den/2,c.den.toLong()).toInt();listOf(first,w-first)};else->listOf(w)};Triple(List(k){r.nominal}+tail,if(c.mode=="EVEN"&&n>1&&t==1&&w!=r.nominal)1 else 0,if(tail.all{it==r.nominal})0 else t)}
        fun topology(slots:List<Int>){
            if(!step())return
            val rests=List(n-1){i->if(i+1 in slots)r.special else r.fixedRest[i+1]?:r.ordinary}
            val minCut=if(clean&&r.special>r.ordinary)slots.maxOrNull()?:0 else 0
            val cuts=if(!clean)listOf(-1)else if(r.priorShort)listOf(0).filter{it>=minCut}else(minCut..n).toList()
            val restPrefix=IntArray(n);for(i in 1 until n)restPrefix[i]=restPrefix[i-1]+rests[i-1]
            val boundaries=listOf(0)+slots+n
            for(cut in cuts){
                val lo=List(n){i->maxOf(r.fixedWork[i+1]?:60,if(clean&&i<cut)r.nominal else 60)}
                val hi=List(n){i->minOf(r.fixedWork[i+1]?:1500,1500,if(cap)r.nominal else 1500,if(clean&&i>=cut)r.nominal-1 else 1500)}
                if(lo.indices.any{lo[it]>hi[it]}||W !in lo.sum()..hi.sum())continue
                for((target,single,tail) in profiles){
                    if(!step())return
                    val coupled=if(r.specialCount>0&&r.special<300)CoupledAllocation(lo,hi,target,boundaries,rests,r.priorWork)else null
                    // For crossing safety groups, segment bounds are a relaxation;
                    // the exact network enforces the coupled allowance at leaves.
                    val seg=boundaries.zipWithNext().map{(a,b)->
                        val blocks=mutableListOf<Block>();var start=a
                        for(i in a until b){if(i==b-1||rests[i]>=300){
                            blocks+=Block(lo.subList(start,i+1),hi.subList(start,i+1),target.subList(start,i+1),1500-if(start==0)r.priorWork else 0);start=i+1
                        }}
                        Segment(blocks)
                    }
                    if(seg.any{it.blocks.any{b->b.min>b.max}}||W !in seg.sumOf{it.min}..seg.sumOf{it.max})continue
                    val low=IntArray(seg.size+1);val high=IntArray(seg.size+1)
                    for(i in seg.lastIndex downTo 0){low[i]=low[i+1]+seg[i].min;high[i]=high[i+1]+seg[i].max}
                    val sums=IntArray(seg.size)
                    fun visit(i:Int,used:Int,loss:Long,net:Long,gross:Long,shift:Int){
                        if(!step())return
                        val old=best
                        val modeBound=loss+(i until seg.size).sumOf{j->seg[j].cost}+abs((W-used).toLong()-(i until seg.size).sumOf{j->seg[j].middle})
                        if(old!=null&&c.policy!="PLACEMENT"&&modeBound>old.loss)return
                        // Independent optimistic bounds for every remaining placement
                        // boundary. Correlations can only raise the true score.
                        if(r.specialCount>1){
                            var ne=net;var ge=gross;var loAcc=used;var hiAcc=used
                            fun lower(a:Long,b:Long):Long=if(a>0)a else if(b<0)-b else 0
                            for(j in i until seg.lastIndex){
                                loAcc+=seg[j].min;hiAcc+=seg[j].max
                                val lowU=maxOf(loAcc,W-high[j+1]);val highU=minOf(hiAcc,W-low[j+1]);if(lowU>highU)return
                                val ord=c.consumed+j+1;val offset=c.grossBefore+restPrefix[slots[j]-1]
                                ne+=lower((c.netBefore+lowU)*F-tw*ord,(c.netBefore+highU)*F-tw*ord)
                                ge+=lower((2L*(offset+lowU)+r.special)*F-tg*ord,(2L*(offset+highU)+r.special)*F-tg*ord)
                            }
                            if(!band(ne,ge))return
                            if(old!=null){
                                val primary=if(c.runtime)ne else ge;val p=if(c.runtime)old.net else old.gross;val joint=ne*tg+ge*tw
                                if(c.policy=="PLACEMENT"&&(primary>p||primary==p&&joint>old.joint))return
                                if(c.policy!="PLACEMENT"&&modeBound==old.loss){
                                    if(single>old.single||single==old.single&&tail>old.tail)return
                                    if(!stabilize&&single==old.single&&tail==old.tail&&(primary>p||primary==p&&joint>old.joint))return
                                }
                            }
                        }
                        val a=maxOf(seg[i].min,W-used-high[i+1]);val b=minOf(seg[i].max,W-used-low[i+1]);if(a>b)return
                        // Find strong incumbents early, but visit all unpruned integers.
                        val center=if(r.specialCount>1&&i<seg.lastIndex&&c.policy=="PLACEMENT"){
                            val ord=c.consumed+i+1
                            if(c.runtime)(tw*ord/F-c.netBefore-used).toInt() else ((tg*ord/F-r.special)/2-c.grossBefore-used-restPrefix[slots[i]-1]).toInt()
                        }else seg[i].middle
                        val ordered=if(r.specialCount>1)sequence{val x=center.coerceIn(a,b);yield(x);for(d in 1..maxOf(x-a,b-x)){if(x-d>=a)yield(x-d);if(x+d<=b)yield(x+d)}}else (a..b).asSequence()
                        for(v in ordered){
                            if(!step())return
                            val newLoss=loss+seg[i].loss(v);val u=used+v;sums[i]=v
                            if(i==seg.lastIndex){val exactLoss=if(coupled==null)newLoss else coupled.loss(sums.toList())?:continue;accept(Candidate(seg,sums.toList(),rests,slots,exactLoss,single,tail,net,gross,net*tg+gross*tw,shift,r,coupled));continue}
                            val ord=c.consumed+i+1;val start=c.grossBefore+u+restPrefix[slots[i]-1]
                            val ne=net+abs((c.netBefore+u)*F-tw*ord);val ge=gross+abs((2L*start+r.special)*F-tg*ord)
                            if(!band(ne,ge))continue
                            val prev=best
                            if(c.policy=="PLACEMENT"&&prev!=null){val primary=if(c.runtime)ne else ge;val p=if(c.runtime)prev.net else prev.gross;if(primary>p||primary==p&&ne*tg+ge*tw>prev.joint)continue}
                            visit(i+1,u,newLoss,ne,ge,if(r.specialCount==1&&c.forecast>=0)abs(start-c.forecast)else shift)
                        }
                    }
                    visit(0,0,0,0,0,0)
                }
            }
        }
        val free=(1 until n).filter{it !in r.fixedRest&&it !in r.fixedSpecial}
        fun choose(start:Int,left:Int,chosen:MutableList<Int>){if(limited)return;if(left==0){topology((chosen+r.fixedSpecial).sorted());return};for(i in start..free.size-left){chosen.add(free[i]);choose(i+1,left-1,chosen);chosen.removeAt(chosen.lastIndex);if(limited)return}}
        choose(0,r.specialCount-r.fixedSpecial.size,mutableListOf())
        val raw=best
        if(!limited&&stabilize&&raw!=null&&raw.shift>=minOf(1200,r.nominal*4/5)){
            val near=pool.filter{100*(it.net-raw.net)<=4*nd&&100*(it.gross-raw.gross)<=4*gd};val j=near.minOf{it.joint}
            best=near.filter{100*(it.joint-j)<=4*jd}.minWithOrNull(compareBy<Candidate>({it.shift},{it.joint}).then(cmp))
        }
        return Selection(if(limited)"SEARCH_LIMIT" else if(best==null)"INTERNAL_MISMATCH" else "OPTIMAL",if(limited)null else best?.plan,nodes)
    }
}
private fun map(s:String)=if(s=="-")emptyMap()else s.split(',').associate{val p=it.split(':');p[0].toInt() to p[1].toInt()}
fun main(){generateSequence(::readLine).filter{it.isNotBlank()}.forEach{line->
    val f=line.split('\t');val r=Request(f[1].toInt(),f[2].toInt(),f[3].toInt(),f[4].toInt(),f[5].toInt(),f[6].toInt(),f[7]=="1",map(f[8]),map(f[9]),if(f[10]=="-")emptySet()else f[10].split(',').map{it.toInt()}.toSet())
    val c=Context(r,f[13],f[14].toInt(),f[15].toInt(),f[16].toInt(),f[17].toInt(),f[18].toInt(),f[19].toInt(),f[20].toInt(),f[21]=="1",f[22]=="1",f[23].toLong(),f.getOrNull(24)?:"MODE",f.getOrNull(25)?.toInt()?:4)
    val a=CompactOptimizer.solve(c,f[11]=="1",f[12]=="1");val p=a.plan
    println((listOf(f[0],a.status,a.nodes.toString())+(if(p==null)listOf("-")else listOf(p.w.joinToString(","),p.rests.joinToString(","),p.slots.joinToString(","),p.loss,p.single,p.tail,p.net,p.gross,p.joint,p.shift,p.a,p.b))).joinToString("\t"))
}}
