package atelier.research.unified
import atelier.research.unified.SlotCrossProfileBound35 as D
import atelier.research.unified.SymbolicScopeCatalog35.Token
import java.math.BigInteger as B
import kotlin.random.Random

/** Independent enumeration of target paths and rival ordered paths, and
 * independent ordinal-relaxed cross-profile condition. */
fun main(){
    val rng=Random(351992);var cases=0;var checks=0;var paths=0L;var rawFrontier=0L;var lowerTotal=0L
    repeat(5000){
        val m=rng.nextInt(1,5)
        fun profile(id:Int):D.Profile{
            val n=rng.nextInt(m,10)
            val tokens=List(n){i->Token("p$i",rng.nextInt(60,64).toLong())}
            val short=List(n){rng.nextBoolean()}
            val s=List(n){j->tokens.take(j).filterIndexed{i,_->short[i]}}
            val unique=BooleanArray(n){j->s.count{it==s[j]}==1}
            val last=BooleanArray(n){rng.nextBoolean()}
            val cost=List(m){
                var a=rng.nextLong(-20,0);var b=rng.nextLong(-20,0)
                List(n){a+=rng.nextLong(1,8);b+=rng.nextLong(1,8);D.Signed(a,b)}
            }
            return D.Profile(id,s,rng.nextLong(1,20),rng.nextLong(1,20),cost,unique,last)
        }
        val t=profile(0);val others=List(rng.nextInt(0,6)){profile(it+1)}
        fun all(p:D.Profile,eligible:Boolean):List<List<Int>>{
            val out=mutableListOf<List<Int>>()
            fun go(start:Int,path:List<Int>){if(path.size==m){out+=path;return}
                for(j in start until p.slots.size)if(!eligible||p.uniqueSlot[j]&&(path.size!=m-1||p.uniqueLast[j]))go(j+1,path+j)}
            go(0,emptyList());return out
        }
        fun weak(p:D.Profile,i:Int,k:Int,j:Int):Boolean{
            val x=p.cost[i][k];val y=t.cost[i][j]
            return t.slots[j].containsAll(p.slots[k])&&kotlin.math.abs(x.net)*t.netDen<=kotlin.math.abs(y.net)*p.netDen&&
                kotlin.math.abs(x.gross)*t.grossDen<=kotlin.math.abs(y.gross)*p.grossDen
        }
        val target=all(t,true);val own=all(t,false)
        val self=target.filter{v->own.none{w->v!=w&&v.indices.all{i->weak(t,i,w[i],v[i])}}}
        val lower=self.filter{v->others.none{p->v.indices.all{i->(i until p.slots.size-(m-i-1)).any{k->weak(p,i,k,v[i])}}}}
        val exact=self.filter{v->others.none{p->all(p,false).any{w->v.indices.all{i->weak(p,i,w[i],v[i])}}}}
        val got=D.count(t,others)
        check(got.singleton==B.valueOf(target.size.toLong()));checks++
        check(got.rawSelfFrontier==B.valueOf(self.size.toLong()));checks++
        check(got.globalLower==B.valueOf(lower.size.toLong()));checks++
        check(lower.all{it in exact});checks++
        check(got.potentialCross==B.valueOf((self.size-lower.size).toLong()));checks++
        paths+=target.size;rawFrontier+=exact.size;lowerTotal+=lower.size;cases++
    }
    println("cross_raw_bound35 cases=$cases target_paths=$paths exact_weak_free=$rawFrontier certified_lower=$lowerTotal checks=$checks mismatches=0")
}
