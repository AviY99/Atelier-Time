package atelier.research.joint
import atelier.research.exact.*
import kotlin.math.abs

data class Context(val r:Request,val mode:String,val num:Int,val den:Int,val netBefore:Int,val grossBefore:Int,val grossTotal:Int,val consumed:Int,val forecast:Int,val runtime:Boolean,val movable:Boolean,val limit:Long,val policy:String="MODE",val band:Int=4)
data class Plan(val w:List<Int>,val rests:List<Int>,val slots:List<Int>,val loss:Long,val single:Int,val tail:Int,val net:Long,val gross:Long,val joint:Long,val shift:Int,val a:Boolean,val b:Boolean)
data class Selection(val status:String,val plan:Plan?,val nodes:Long)
object JointOptimizer {
    // Exact optimization within the safe, minimum-count, requested nominal-cap tier.
    // Every integer composition is eligible; profiles are objective targets only.
    fun solve(c:Context,clean:Boolean,cap:Boolean):Selection {
        val r=c.r
        require(c.policy in listOf("MODE","PLACEMENT","BAND")&&c.band in 0..100)
        val reference=if(c.policy=="BAND")solve(c.copy(policy="PLACEMENT"),clean,cap)else null
        if(reference!=null&&reference.status!="OPTIMAL")return reference
        val anchor=reference?.plan
        require(c.mode in listOf("EVEN","CUSTOM","REMAINDER")&&c.den>0&&c.num in 1 until c.den&&c.limit>0&&c.grossTotal>0&&c.netBefore>=0&&c.grossBefore>=0&&c.consumed>=0)
        val f=ExactFeasibility.solve(r,clean,cap)
        if(f.status!="FEASIBLE")return Selection(f.status,null,0)
        val n=f.witness!!.work.size
        if(n==0)return Selection("OPTIMAL",Plan(emptyList(),emptyList(),emptyList(),0,0,0,0,0,0,0,false,false),0)
        val W=r.seconds-((n-1)*r.ordinary+r.specialCount*(r.special-r.ordinary)+r.fixedRest.values.sumOf{it-r.ordinary})
        val tw=c.netBefore.toLong()+W;val tg=2L*c.grossTotal;val fractions=c.consumed+r.specialCount+1L
        var nodes=reference?.nodes?:0L;var limited=false;var best:Plan?=null
        val modeTier=compareBy<Plan>({it.loss},{it.single},{it.tail})
        val placementTier=compareBy<Plan>({if(c.runtime)it.net else it.gross},{it.joint})
        val tier=if(c.policy=="PLACEMENT")placementTier.then(modeTier)else modeTier
        val cmp=tier.then(placementTier).thenBy{it.shift}.thenBy{it.w.joinToString(",")}.thenBy{it.slots.joinToString(",")}
        val nd=tw*fractions;val gd=tg*fractions;val jd=tw*tg*fractions
        fun inBand(ne:Long,ge:Long):Boolean=anchor==null||(100*(ne-anchor.net)<=c.band*nd&&100*(ge-anchor.gross)<=c.band*gd&&100*(ne*tg+ge*tw-anchor.joint)<=c.band*jd)

        val pool=mutableListOf<Plan>()
        fun step():Boolean{if(limited)return false;if(++nodes>c.limit){limited=true;return false};return true}
        fun accept(p:Plan){
            if(best==null||tier.compare(p,best!!)<0){best=p;pool.clear()}
            if(tier.compare(p,best!!)==0){if(cmp.compare(p,best!!)<0)best=p;if(pool.size>=100000){limited=true;return};pool+=p}
        }
        val ks=when(c.mode){"EVEN"->(0 until n).toList();"CUSTOM"->listOf(maxOf(0,n-2));else->listOf(n-1)}
        val profiles=ks.map{k->
            val t=n-k;val w=W-k*r.nominal
            val tail=when(c.mode){
                "EVEN"->List(t){j->Math.floorDiv(w,t)+if(j>=t-Math.floorMod(w,t))1 else 0}
                "CUSTOM"->if(t==1)listOf(w)else {val first=Math.floorDiv(w.toLong()*c.num+c.den/2,c.den.toLong()).toInt();listOf(first,w-first)}
                else->listOf(w)
            }
            Triple(List(k){r.nominal}+tail,if(c.mode=="EVEN"&&n>1&&t==1&&w!=r.nominal)1 else 0,if(tail.all{it==r.nominal})0 else t)
        }.sortedWith(compareBy({it.second},{it.third}))
        fun topology(slots:List<Int>){
            if(!step())return
            val rests=List(n-1){i->if(i+1 in slots)r.special else r.fixedRest[i+1]?:r.ordinary}
            val max=if(cap)minOf(1500,r.nominal)else 1500
            val lo=IntArray(n){i->r.fixedWork[i+1]?:60};val hi=IntArray(n){i->minOf(max,r.fixedWork[i+1]?:max)}
            if(lo.indices.any{lo[it]>hi[it]})return
            val low=IntArray(n+1);val high=IntArray(n+1);val restBefore=IntArray(n)
            for(i in n-1 downTo 0){low[i]=low[i+1]+lo[i];high[i]=high[i+1]+hi[i]}
            for(i in 1 until n)restBefore[i]=restBefore[i-1]+rests[i-1]
            if(W !in low[0]..high[0])return
            for((target,single,tail) in profiles){
                if(!step())return
                val tsum=IntArray(n+1);val dist=LongArray(n+1)
                for(i in n-1 downTo 0){tsum[i]=tsum[i+1]+target[i];dist[i]=dist[i+1]+abs(target[i]-target[i].coerceIn(lo[i],hi[i]))}
                val work=IntArray(n)
                fun dfs(i:Int,used:Int,acc:Int,short:Boolean,a:Boolean,b:Boolean,loss:Long,net:Long,gross:Long,shift:Int){
                    if(!step())return
                    // Triangle inequality + per-position interval distance give admissible L1 bound.
                    val bound=loss+maxOf(dist[i],abs(W-used-tsum[i]).toLong())
                    // Lower bounds on all remaining Special coordinates, using exact
                    // integer cumulative-work intervals (relaxed block safety).
                    var nb=net;var gb=gross
                    if(c.policy!="MODE")for(s in slots.filter{it>i}){
                        val minU=maxOf(used+low[i]-low[s],W-high[s])
                        val maxU=minOf(used+high[i]-high[s],W-low[s])
                        if(minU>maxU)return
                        val ord=c.consumed+slots.indexOf(s)+1
                        fun minAbs(slope:Long,intercept:Long):Long{
                            val u=Math.floorDiv(-intercept,slope)
                            return minOf(abs(slope*u.coerceIn(minU.toLong(),maxU.toLong())+intercept),abs(slope*(u+1).coerceIn(minU.toLong(),maxU.toLong())+intercept))
                        }
                        nb+=minAbs(fractions,c.netBefore*fractions-tw*ord)
                        gb+=minAbs(2*fractions,(2L*(c.grossBefore+restBefore[s-1])+r.special)*fractions-tg*ord)
                    }
                    if(!inBand(nb,gb))return
                    val old=best
                    val modeWorse=old!=null&&(bound>old.loss||bound==old.loss&&(single>old.single||single==old.single&&tail>old.tail))
                    if(old!=null&&c.policy=="PLACEMENT"){
                        val primary=if(c.runtime)nb else gb;val prev=if(c.runtime)old.net else old.gross;val joint=nb*tg+gb*tw
                        if(primary>prev||primary==prev&&(joint>old.joint||joint==old.joint&&modeWorse))return
                    }else if(modeWorse)return
                    if(i==n){if(used==W)accept(Plan(work.toList(),rests,slots,loss,single,tail,net,gross,net*tg+gross*tw,shift,a,b));return}
                    val lower=maxOf(lo[i],W-used-high[i+1]);val upper=minOf(hi[i],W-used-low[i+1],1500-acc)
                    if(lower>upper)return
                    val middle=target[i].coerceIn(lower,upper)
                    fun visit(d:Int){
                        if(!step())return
                        val sh=short||d<r.nominal;val bb=b||short&&d>=r.nominal
                        val sp=i+1 in slots;val aa=a||sp&&r.special>r.ordinary&&sh
                        if(clean&&(aa||bb))return
                        val u=used+d;val start=c.grossBefore+u+restBefore[i];val ord=c.consumed+slots.count{it<=i+1}
                        val ne=if(sp)abs((c.netBefore+u)*fractions-tw*ord)else 0
                        val ge=if(sp)abs((2L*start+r.special)*fractions-tg*ord)else 0
                        work[i]=d;dfs(i+1,u,if(i<n-1&&rests[i]>=300)0 else acc+d,sh,aa,bb,loss+abs(d-target[i]),net+ne,gross+ge,if(sp&&r.specialCount==1&&c.forecast>=0)abs(start-c.forecast)else shift)
                    }
                    visit(middle)
                    for(delta in 1..maxOf(middle-lower,upper-middle)){
                        if(limited)return
                        if(c.policy!="PLACEMENT"&&best!=null&&loss+delta>best!!.loss)break
                        if(middle-delta>=lower)visit(middle-delta)
                        if(middle+delta<=upper)visit(middle+delta)
                    }
                }
                dfs(0,0,r.priorWork,r.priorShort,false,false,0,0,0,0)
            }
        }
        val free=(1 until n).filter{it !in r.fixedRest&&it !in r.fixedSpecial}
        fun choose(start:Int,left:Int,chosen:MutableList<Int>){
            if(limited)return
            if(left==0){topology((chosen+r.fixedSpecial).sorted());return}
            for(i in start..free.size-left){chosen.add(free[i]);choose(i+1,left-1,chosen);chosen.removeAt(chosen.lastIndex);if(limited)return}
        }
        choose(0,r.specialCount-r.fixedSpecial.size,mutableListOf())
        val ref=best
        if(c.policy!="PLACEMENT"&&!limited&&ref!=null&&c.runtime&&c.movable&&r.specialCount==1&&r.fixedSpecial.isEmpty()&&r.special>r.ordinary&&c.forecast>=0&&ref.shift>=minOf(1200,r.nominal*4/5)){
            val near=pool.filter{100*(it.net-ref.net)<=4*nd&&100*(it.gross-ref.gross)<=4*gd}
            val joint=near.minOf{it.joint}
            best=near.filter{100*(it.joint-joint)<=4*jd}.minWithOrNull(compareBy<Plan>({it.shift},{it.joint}).then(cmp))
        }
        return Selection(if(limited)"SEARCH_LIMIT" else if(best==null)"INTERNAL_MISMATCH" else "OPTIMAL",if(limited)null else best,nodes)
    }
}
private fun map(s:String)=if(s=="-")emptyMap()else s.split(',').associate{val p=it.split(':');p[0].toInt() to p[1].toInt()}
fun main(){generateSequence(::readLine).filter{it.isNotBlank()}.forEach{line->
    val f=line.split('\t');val r=Request(f[1].toInt(),f[2].toInt(),f[3].toInt(),f[4].toInt(),f[5].toInt(),f[6].toInt(),f[7]=="1",map(f[8]),map(f[9]),if(f[10]=="-")emptySet()else f[10].split(',').map{it.toInt()}.toSet())
    val c=Context(r,f[13],f[14].toInt(),f[15].toInt(),f[16].toInt(),f[17].toInt(),f[18].toInt(),f[19].toInt(),f[20].toInt(),f[21]=="1",f[22]=="1",f[23].toLong(),f.getOrNull(24)?:"MODE",f.getOrNull(25)?.toInt()?:4)
    val a=JointOptimizer.solve(c,f[11]=="1",f[12]=="1");val p=a.plan
    println((listOf(f[0],a.status,a.nodes.toString())+(if(p==null)listOf("-")else listOf(p.w.joinToString(","),p.rests.joinToString(","),p.slots.joinToString(","),p.loss,p.single,p.tail,p.net,p.gross,p.joint,p.shift,p.a,p.b))).joinToString("\t"))
}}
