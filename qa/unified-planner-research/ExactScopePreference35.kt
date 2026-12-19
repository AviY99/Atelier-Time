package atelier.research.unified

import java.math.BigInteger as B
import atelier.research.unified.SymbolicScopeCatalog35 as S
import atelier.research.unified.OrderedDominanceFamily35 as D

/** Exact first step of the existing Optimize consent-scope nomination.
 * A scope is the fixed receipt facts plus the exact token SET for each
 * genuine Special in ordinal order. A profile is rejected only where
 * there exists a legal path with IDENTICAL scope and better ending quality
 * (single) or, at equal quality, better existing utility. No comparison
 * between different receipt scopes; no new ranking. The caller must
 * certify domain legality and identical request/history/ending semantics.
 *
 * This supplies the compact W.best cohort for Optimize, NOT the subsequent
 * nominal/edit frontier, placement reference, Preserve policy or final
 * native decision. No automatic consent or product enabling. */
internal object ExactScopePreference35 {
    data class Input<K>(val profile:S.Profile<K>,val allowed:List<List<Boolean>>)
    data class Cohort<K>(val input:Input<K>,val family:D){
        val paths:B get()=family.paths
    }
    fun <K> solve(input:List<Input<K>>,specials:Int):List<Cohort<K>>{
        require(specials>0&&input.map{it.profile.id}.distinct().size==input.size)
        for(x in input)require(x.profile.slots.isNotEmpty()&&x.allowed.size==specials&&
            x.allowed.all{it.size==x.profile.slots.size})
        val tokens=input.associate{it.profile.id to it.profile.slots.map{a->a.toSet()}}
        fun better(a:S.Profile<K>,b:S.Profile<K>)=a.single<b.single||a.single==b.single&&a.utility>b.utility
        return input.map{b->
            val bp=b.profile;val bt=tokens.getValue(bp.id)
            val comparisons=input.filter{a->a.profile.fixed==bp.fixed&&better(a.profile,bp)}.map{a->
                val at=tokens.getValue(a.profile.id)
                D.Comparison(List(specials){i->
                    bt.map{target->at.mapIndexed{j,other->if(a.allowed[i][j]&&other==target)1 else 0}}
                },true)
            }
            Cohort(b,D.solve(b.allowed,comparisons))
        }
    }
}
