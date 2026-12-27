package atelier.research.unified
import java.math.BigInteger as B

/** Diagnostic ordered-path count. Caller has established SAME exact
 * request/capture, exposure subset, utility/ending quality and identity
 * subset for a seed vs one entire fixed profile. A local mask says the
 * seed's normalized net and gross errors are both no worse at this slot;
 * strict means at least one is strictly better. Aggregate net/gross/joint
 * then follow from per-ordinal axes. Counts union of strictly dominated
 * paths over seeds without double counting, never drops a tied path.
 * Does NOT establish certified scope elimination or change routing.
 */
internal object SlotDominanceBound35 {
    enum class Local { WORSE,EQUAL,STRICT }
    data class Seed(val globallyStrict:Boolean,val local:List<List<Local>>)
    data class Key(val alive:B,val strict:B)
    data class Result(val total:B,val dominated:B)
    fun count(n:Int,first:Int,m:Int,seeds:List<Seed>):Result{
        require(n>=1&&first in 0..1&&m>=0&&seeds.all{it.local.size==m&&it.local.all{x->x.size==n}})
        val slots=n-first
        if(m>slots)return Result(B.ZERO,B.ZERO)
        var total=B.ONE
        for(i in 1..m)total=total*B.valueOf((slots-i+1).toLong())/B.valueOf(i.toLong())
        val all=B.ONE.shiftLeft(seeds.size)-B.ONE
        var gs=B.ZERO
        seeds.forEachIndexed{i,s->if(s.globallyStrict)gs=gs.setBit(i)}
        if(m==0)return Result(total,if(gs.signum()>0)total else B.ZERO)
        if(seeds.isEmpty())return Result(total,B.ZERO)
        fun add(map:MutableMap<Key,B>,k:Key,v:B){map[k]=(map[k]?:B.ZERO)+v}
        var previous=Array(n){linkedMapOf<Key,B>()}
        for(i in 0 until m){
            val next=Array(n){linkedMapOf<Key,B>()};val earlier=linkedMapOf<Key,B>()
            for(j in first until n){
                if(i>0&&j>first)for((k,v) in previous[j-1])add(earlier,k,v)
                var allowed=B.ZERO;var strict=B.ZERO
                seeds.forEachIndexed{k,s->when(s.local[i][j]){
                    Local.WORSE->Unit
                    Local.EQUAL->allowed=allowed.setBit(k)
                    Local.STRICT->{allowed=allowed.setBit(k);strict=strict.setBit(k)}
                }}
                fun extend(k:Key,v:B){
                    val active=k.alive.and(allowed)
                    if(active.signum()>0)add(next[j],Key(active,k.strict.or(strict).and(active)),v)
                }
                if(i==0)extend(Key(all,gs),B.ONE)else for((k,v) in earlier)extend(k,v)
            }
            previous=next
        }
        val dominated=previous.fold(B.ZERO){a,mp->a+mp.entries.filter{it.key.strict.signum()>0}.fold(B.ZERO){v,e->v+e.value}}
        check(dominated<=total)
        return Result(total,dominated)
    }
}
