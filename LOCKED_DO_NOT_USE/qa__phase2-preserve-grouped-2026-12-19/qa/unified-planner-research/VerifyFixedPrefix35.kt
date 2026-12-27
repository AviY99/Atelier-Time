package atelier.research.unified
import atelier.research.consent.ScopedConsent as C
import kotlin.random.Random

fun main(){
    val rng=Random(20261219);var checks=0;var accepted=0;var rejected=0
    fun checkOne(p:List<UnifiedSearch.Phase>,d:List<Long>,work:Long,caps:Map<String,Long>,prefix:Map<Int,LongRange>,required:Map<String,Long>){
        val prior=PrefixFlow.solve(p,d,d,work,caps,prefix,emptyMap(),emptyMap(),requiredExposure=required)?.durations
        val direct=FixedPrefixFeasibility35.solve(p,d,work,caps,prefix,required)
        checks++;check(prior==direct){"singleton discrepancy work=$work phases=$p d=$d caps=$caps prefix=$prefix required=$required old=$prior direct=$direct"}
        if(direct==null)rejected++ else accepted++
    }
    // Specific real safety-group and prefix edge cases.
    for(rest in listOf(299L,300L))for(cap in listOf(0L,1L,500L,1000L))for(wanted in listOf<Long?>(null,1,500,1000)){
        val p=listOf(UnifiedSearch.Phase("a",C.Kind.POSE,1000,1000,C.Source.REGULAR),UnifiedSearch.Phase("break",C.Kind.SHORT_BREAK,rest),UnifiedSearch.Phase("b",C.Kind.POSE,1000,1000,C.Source.REGULAR))
        val d=p.map{it.lo};val req=if(wanted==null)emptyMap()else mapOf("b" to wanted)
        checkOne(p,d,2000,mapOf("b" to cap),mapOf(2 to 1000L..1000L),req)
    }
    repeat(6000){index->
        val p=mutableListOf<UnifiedSearch.Phase>()
        repeat(rng.nextInt(1,8)){i->
            if(i>0&&rng.nextBoolean()){
                val t=listOf(0L,60L,299L,300L,301L,600L)[rng.nextInt(6)]
                val kind=if(t==0L)C.Kind.PREPARATION else if(rng.nextBoolean())C.Kind.SHORT_BREAK else C.Kind.SPECIAL_BREAK
                p+=UnifiedSearch.Phase("rest$i",kind,t)
            }
            val d=rng.nextLong(60,2101);p+=UnifiedSearch.Phase("pose$i",C.Kind.POSE,d,d,C.Source.REGULAR)
        }
        val d=p.map{it.lo};val work=p.filter{it.kind==C.Kind.POSE}.sumOf{it.lo}+when(index%9){0->-1;1->1;else->0}
        val caps=mutableMapOf<String,Long>();val req=mutableMapOf<String,Long>();var group=0L;var global=0L
        val pref=mutableMapOf<Int,LongRange>()
        for((i,x) in p.withIndex()){
            if(rng.nextInt(5)==0)pref[i]=when(rng.nextInt(4)){0->(global+1)..(global+1);1->0L..maxOf(0L,global-1);else->global..global}
            if(x.kind==C.Kind.POSE){
                group+=x.lo;global+=x.lo
                val exposure=(group-1500L).coerceAtLeast(0L)
                caps[x.id]=when(rng.nextInt(4)){0->0L;1->exposure;2->(exposure-1).coerceAtLeast(0L);else->work.coerceAtLeast(0L)}
                if(rng.nextInt(5)==0)req[x.id]=when(rng.nextInt(4)){0->0L;1->exposure;2->exposure+1;else->1L}
            }else if(x.kind in listOf(C.Kind.SHORT_BREAK,C.Kind.SPECIAL_BREAK)&&x.lo>=300L)group=0
        }
        if(rng.nextInt(5)==0)pref[p.size]=global..global
        checkOne(p,d,work,caps,pref,req)
    }
    check(accepted>0&&rejected>0)
    println("fixed_prefix_differential checks=$checks accepted=$accepted rejected=$rejected mismatches=0")
}
