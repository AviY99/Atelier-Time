package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import com.ateliertime.domain.*

/** Owner-approved 2026-12-18: symmetric utility of actual nominal-relative
 * duration, 50% duration => 31.25% usefulness. The approved quartic, not the
 * historical rejected break/nominal-count ranking or square sensitivity
 * comparator. No duration cap, warning approval, or mode change.
 */
object ApprovedEffectiveWork33 {
    fun utility(nominal:Int,seconds:List<Int>):X.Ratio =
        NativeSymmetricWorkEvidence33.score(nominal,seconds).smooth
    fun evidence(rules:SessionRules,c:N.Candidate):R.Evidence =
        c.choice?.let(R::runtime)?:R.plan(rules,c.phases)
    fun utility(rules:SessionRules,c:N.Candidate):X.Ratio {
        val e=evidence(rules,c)
        return utility(e.nominalSeconds,e.regularSeconds)
    }
    /** Must consume a complete exact-profile cohort with identical request
     * and exposure/receipt. Honor actual selected-ending quality first.
     * Return all equal utility witnesses; existing nominal/topology and
     * placement proofs resolve ties, not a synthetic arbitrary tiebreak. */
    fun best(rules:SessionRules,candidates:List<N.Candidate>):List<N.Candidate>{
        if(candidates.isEmpty())return emptyList()
        val a=candidates.first()
        require(candidates.all{it.vector.input==a.vector.input&&it.vector.exposure==a.vector.exposure&&
            !it.vector.exposure.modeDeviation&&it.choice?.required==a.choice?.required&&
            it.choice?.historyReviewRequired==a.choice?.historyReviewRequired})
        val mode=candidates.minOf{it.vector.score.single}
        val eligible=candidates.filter{it.vector.score.single==mode}.distinctBy{it.phases}
        if(java.lang.Boolean.getBoolean("atelier.research.utilityProfileMemo")){
            // Exact utility depends only on nominal and the planned
            // regular durations from the selected target, not identities
            // or Special slots. Preserve all equal-utility candidates.
            val cache=mutableMapOf<Pair<Int,List<Int>>,X.Ratio>()
            val scored=eligible.map{c->
                val e=evidence(rules,c);c to cache.getOrPut(e.nominalSeconds to e.regularSeconds){utility(e.nominalSeconds,e.regularSeconds)}
            }
            val best=scored.maxOf{it.second}
            val result=scored.filter{it.second==best}.map{it.first}
            if(java.lang.Boolean.getBoolean("atelier.research.structuralQuotientVerify")){
                val old=eligible.associateWith{utility(rules,it)}
                val oldBest=old.values.maxOrNull()!!
                check(result==eligible.filter{old[it]==oldBest}){"utility memo changed ordered cohort"}
            }
            return result
        }
        val values=eligible.associateWith{utility(rules,it)}
        val best=values.values.maxOrNull()!!
        return eligible.filter{values[it]==best}
    }
}
