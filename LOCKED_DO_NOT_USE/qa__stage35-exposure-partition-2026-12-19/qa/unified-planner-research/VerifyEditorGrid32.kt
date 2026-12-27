package atelier.research.unified

import atelier.research.consent.ScopedConsent as C
import java.math.BigInteger as B

/** Independent small whole-minute-plus-final-residue oracle. No native timer
 * action: this verifies the common optimizer's exact Editor lattice. */
fun main(){
    var checks=0;var cases=0;var vectors=0
    fun ck(ok:Boolean,why:String){checks++;check(ok){"$why (#$checks)"}}
    fun b(v:Long)=B.valueOf(v)
    fun compare(a:UScore,d:UScore,placement:Boolean):Int{
        val mode=compareValuesBy(a,d,{it.loss},{it.single},{it.tail})
        val place=compareValuesBy(a,d,{it.gross},{it.joint})
        return if(placement){if(place!=0)place else mode}else if(mode!=0)mode else place
    }
    fun oracle(ctx:UnifiedSearch.Context,domain:List<UnifiedSearch.Topology>,
        risk:UnifiedSearch.Risk,clean:Boolean):UScore? {
        var best:UScore?=null
        for(t in domain){
            val p=t.phases;val reg=p.indices.filter{p[it].source==C.Source.REGULAR}
            val available=ctx.seconds-p.filterIndexed{i,_->i !in reg}.sumOf{it.lo}
            val totalWork=ctx.seconds-p.filter{it.kind!=C.Kind.POSE}.sumOf{it.lo}
            val choices=when(ctx.mode){
                UnifiedSearch.Mode.EVEN->(0 until reg.size).toList()
                UnifiedSearch.Mode.REMAINDER->listOf(reg.size-1)
                UnifiedSearch.Mode.CUSTOM->listOf(maxOf(0,reg.size-2))
            }
            val d=p.map{it.lo}.toMutableList()
            fun witness(left:Long,j:Int){
                if(j==reg.size){
                    if(left!=0L)return
                    vectors++
                    var accumulated=0L;var shortSeen=false;var bad=false;var unsafe=false
                    var elapsed=0L;var work=0L;var net=0L;var gross=0L
                    for(i in p.indices){
                        val v=p[i];val len=d[i];val regular=v.source==C.Source.REGULAR
                        if(regular&&len>=ctx.nominal&&shortSeen||v.kind==C.Kind.SPECIAL_BREAK&&v.genuine&&shortSeen)bad=true
                        if(regular&&len<ctx.nominal)shortSeen=true
                        if(v.kind==C.Kind.POSE){
                            accumulated+=len;if(accumulated>1500)unsafe=true
                        }else if(v.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&len>=300)accumulated=0
                        if(v.ordinal!=null){
                            val f=ctx.totalOrdinals+1L;val ord=v.ordinal.toLong()
                            net+=kotlin.math.abs(work*f-totalWork*ord)
                            gross+=kotlin.math.abs((2*elapsed+len)*f-2*ctx.grossTotal*ord)
                        }
                        if(v.kind==C.Kind.POSE)work+=len
                        elapsed+=len
                    }
                    if(clean&&bad||risk!=UnifiedSearch.Risk.ANY&&unsafe)return
                    for(k in choices){
                        val count=reg.size-k;val rem=available-k*ctx.nominal
                        val target=when(ctx.mode){
                            UnifiedSearch.Mode.EVEN->{
                                // Number of whole minutes in each ending work
                                // phase, larger entries last, residue last.
                                val whole=Math.floorDiv(rem,60L);val quotient=Math.floorDiv(whole,count.toLong())
                                val extra=Math.floorMod(whole,count.toLong()).toInt()
                                List(count){i->60*(quotient+if(i>=count-extra)1 else 0)+(if(i==count-1)Math.floorMod(rem,60L)else 0)}
                            }
                            UnifiedSearch.Mode.REMAINDER->listOf(rem)
                            UnifiedSearch.Mode.CUSTOM->if(count==1)listOf(rem)else listOf(ctx.editorCustomFirst!!,rem-ctx.editorCustomFirst)
                        }
                        val profile=List(k){ctx.nominal}+target
                        val loss=profile.indices.sumOf{i->kotlin.math.abs(profile[i]-d[reg[i]])}
                        val single=if(ctx.mode==UnifiedSearch.Mode.EVEN&&reg.size>1&&count==1&&rem!=ctx.nominal)1 else 0
                        val tail=if(target.all{it==ctx.nominal})0 else count
                        val score=UScore(b(loss),single,tail,b(net),b(gross),b(net)*b(2*ctx.grossTotal)+b(gross)*b(totalWork),B.ZERO)
                        if(best==null||compare(score,best!!,ctx.policy==UnifiedSearch.Policy.PLACEMENT)<0)best=score
                    }
                    return
                }
                val i=reg[j];val v=p[i]
                if(j==reg.lastIndex){
                    if(left in v.lo..v.hi){d[i]=left;witness(0,j+1)}
                }else{
                    var x=((v.lo+59)/60)*60
                    while(x<=minOf(v.hi,left)){
                        d[i]=x;witness(left-x,j+1);x+=60
                    }
                }
            }
            witness(available,0)
        }
        return best
    }
    fun trial(n:Int,work:Long,prep:Long,length:Long?,mode:UnifiedSearch.Mode,risk:UnifiedSearch.Risk,
        clean:Boolean,placement:Boolean,nominal:Long=180,custom:Long=120){
        val opening=if(prep==0L)emptyList()else listOf(
            UnifiedSearch.Phase("o1",C.Kind.POSE,60,source=C.Source.OPENING,modeAdjustable=false),
            UnifiedSearch.Phase("prep",C.Kind.PREPARATION,prep,modeAdjustable=false),
            UnifiedSearch.Phase("o2",C.Kind.POSE,60,source=C.Source.OPENING,modeAdjustable=false))
        val slots=if(length==null)listOf(-1)else (1 until n).toList()
        if(slots.isEmpty())return
        val summary=UnifiedSearch.Phase("summary",C.Kind.SUMMARY,60,modeAdjustable=false)
        val total=opening.sumOf{it.lo}+work+(n-1)*120L+(if(length==null)0 else length-120)+60
        val domain=slots.map{slot->
            val phases=opening.toMutableList()
            for(i in 1..n){
                phases+=UnifiedSearch.Phase("p$i",C.Kind.POSE,60,work,C.Source.REGULAR)
                if(i<n)phases+=if(i==slot)UnifiedSearch.Phase("special",C.Kind.SPECIAL_BREAK,length!!,genuine=length>120L,ordinal=1)
                else UnifiedSearch.Phase("b$i",C.Kind.SHORT_BREAK,120)
            }
            UnifiedSearch.Topology("slot$slot",phases+summary)
        }
        val ctx=UnifiedSearch.Context(total,nominal,mode,grossTotal=total-60,totalOrdinals=if(length==null)0 else 1,
            runtime=false,policy=if(placement)UnifiedSearch.Policy.PLACEMENT else UnifiedSearch.Policy.MODE,budget=500_000,
            editorMinuteGrid=true,editorCustomFirst=if(mode==UnifiedSearch.Mode.CUSTOM)custom else null)
        val expected=oracle(ctx,domain,risk,clean)
        val result=UnifiedSearch.solve(ctx,domain,emptyList(),risk,if(clean)UnifiedSearch.Structure.CLEAN else UnifiedSearch.Structure.ANY)
        ck(result.status=="COMPLETE","grid status ${result.status} n=$n/$work")
        val plan=result.points.single().plan
        ck(plan?.score==expected,"grid optimum n=$n work=$work prep=$prep length=$length mode=$mode risk=$risk clean=$clean got=${plan?.score} expected=$expected")
        if(plan!=null){
            val poses=plan.phases.filter{it.source==C.Source.REGULAR}
            ck(poses.dropLast(1).all{it.seconds%60L==0L},"minute precision")
            ck(poses.sumOf{it.seconds}==work&&poses.last().seconds%60==work%60,"exact final residue")
        }
        cases++
    }
    for(n in 1..4)for(prep in listOf(0L,5L,10L))for(mode in UnifiedSearch.Mode.entries)
        for(extra in listOf(0L,60L,120L,240L)){
            val work=n*60L+extra+if(prep==0L)0 else 60-prep
            trial(n,work,prep,null,mode,UnifiedSearch.Risk.ANY,false,false)
            if(n>=2)trial(n,work,prep,360,mode,UnifiedSearch.Risk.ANY,true,true)
        }
    for(n in 2..3)for(length in listOf(60L,120L,360L))for(placement in listOf(false,true))
        for(risk in listOf(UnifiedSearch.Risk.SAFE,UnifiedSearch.Risk.ANY))
            trial(n,1680,0,length,UnifiedSearch.Mode.EVEN,risk,false,placement,nominal=900)
    // D141/Q5 concrete legacy 13/14 pair: floor first minute, no
    // automatic avoidance of newly disclosed B relationship.
    run{
        val p=listOf(UnifiedSearch.Phase("a",C.Kind.POSE,60,1620,C.Source.REGULAR),
            UnifiedSearch.Phase("break",C.Kind.SHORT_BREAK,300),
            UnifiedSearch.Phase("b",C.Kind.POSE,60,1620,C.Source.REGULAR))
        val c=UnifiedSearch.Context(1920,840,UnifiedSearch.Mode.EVEN,runtime=false,editorMinuteGrid=true)
        val r=UnifiedSearch.solve(c,listOf(UnifiedSearch.Topology("rounding",p)),emptyList(),UnifiedSearch.Risk.ANY,UnifiedSearch.Structure.ANY)
        val plan=r.points.single().plan!!
        ck(plan.phases.filter{it.kind==C.Kind.POSE}.map{it.seconds}==listOf(780L,840L),"Editor floor/remaining")
        ck(plan.report.structure.single().relation.key.type=='B'&&plan.report.structure.single().state=="NEW","new rounding B disclosed")
    }
    println("grid_exact_oracle_cases=$cases enumerated_vectors=$vectors assertions=$checks")
}
private typealias UScore = UnifiedSearch.Score
