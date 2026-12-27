package atelier.research.unified
import java.math.BigInteger as B
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.ExactScopedNomination35 as Q

/** Exact indexed catalogue of distinct receipts in an ordered full-slot
 * prefix-token family. A receipt is determined by its fixed facts and
 * counts of consecutive ordinal Specials in each token-prefix bucket.
 * One representative path is returned only to certify native receipt
 * identity; it is NOT a preferred plan or a tie-break. */
internal class ReceiptIndex35<K>(input:List<S.Profile<K>>,private val specials:Int){
    data class Entry<K>(val scope:Q.Scope<K>,val representativeId:Int,val slots:List<Int>)
    private data class Key<K>(val fixed:K,val longest:List<S.Token>)
    private data class State(val k:Int,val used:Int,val profiles:B)
    private class Group<K>(val key:Key<K>,val profiles:List<S.Profile<K>>,
        val capacities:List<IntArray>,val m:Int){
        private val last=key.longest.size
        private val root=State(0,0,B.ONE.shiftLeft(profiles.size)-B.ONE)
        private val memo=mutableMapOf<State,B>()
        private val masks=Array(last+1){k->Array(m+1){n->
            profiles.indices.fold(B.ZERO){a,i->if(capacities[i][k]>=n)a.setBit(i)else a}
        }}
        private fun next(s:State,n:Int)=State(s.k+1,s.used+n,s.profiles.and(masks[s.k][n]))
        private fun count(s:State):B{
            if(s.profiles.signum()==0)return B.ZERO
            if(s.k>last)return if(s.used==m)B.ONE else B.ZERO
            return memo.getOrPut(s){
                var total=B.ZERO
                for(n in (if(s.k==last)1 else 0)..m-s.used)total+=count(next(s,n))
                total
            }
        }
        val size get()=count(root)
        fun at(rank:B):Entry<K>{
            var r=rank;var s=root;val tokens=mutableListOf<Set<S.Token>>()
            while(s.k<=last){
                var chosen=false
                for(n in (if(s.k==last)1 else 0)..m-s.used){
                    val q=next(s,n);val c=count(q)
                    if(r<c){
                        repeat(n){tokens+=key.longest.take(s.k).toSet()}
                        s=q;chosen=true;break
                    };r-=c
                }
                check(chosen)
            }
            check(r==B.ZERO&&tokens.size==m)
            val p=profiles[s.profiles.lowestSetBit]
            var prev=-1
            val slots=tokens.map{token->
                val j=(prev+1 until p.slots.size).first{p.slots[it].toSet()==token}
                prev=j;j
            }
            return Entry(Q.Scope(key.fixed,tokens),p.id,slots)
        }
    }
    private val groups:List<Group<K>>
    init{
        require(specials>0&&input.map{it.id}.distinct().size==input.size)
        val families=linkedMapOf<Key<K>,MutableList<Pair<S.Profile<K>,IntArray>>>()
        // Identical token SETs must denote identical prefix ordering. This
        // holds for the native persistent ordered regular identities.
        val canonical=mutableMapOf<Set<S.Token>,List<S.Token>>()
        for(p in input){
            require(p.slots.zipWithNext().all{(a,d)->d.take(a.size)==a}&&p.slots.all{it.distinct()==it})
            for(l in p.slots.distinct())require(canonical.getOrPut(l.toSet()){l}==l)
            val counts=p.slots.groupingBy{it.size}.eachCount()
            for(l in p.slots.distinct()){
                val cap=IntArray(l.size+1){counts[it]?:0}
                if(cap.sum()>=specials)families.getOrPut(Key(p.fixed,l)){mutableListOf()}+=p to cap
            }
        }
        groups=families.map{(k,v)->Group(k,v.map{it.first},v.map{it.second},specials)}
    }
    val count:B get()=groups.fold(B.ZERO){a,g->a+g.size}
    fun at(rank:B):Entry<K>{
        require(rank.signum()>=0&&rank<count)
        var r=rank
        val g=groups.first{if(r<it.size)true else {r-=it.size;false}}
        return g.at(r)
    }
}
