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
    // Isolated comparison branch only. The default is bit-for-bit the
    // owner-approved quartic. The explicit JVM flag changes only U(d).
    private val experimentModel=System.getProperty("atelier.research.utility","quartic").also{
        require(it=="quartic"||it=="linear-symmetric")
    }
    fun utility(nominal:Int,seconds:List<Int>):X.Ratio {
        if(experimentModel=="quartic")return NativeSymmetricWorkEvidence33.score(nominal,seconds).smooth
        require(nominal>0&&seconds.all{it>=0})
        val p=java.math.BigInteger.valueOf(nominal.toLong())
        val sum=seconds.fold(java.math.BigInteger.ZERO){a,d->
            a+(p-(java.math.BigInteger.valueOf(d.toLong())-p).abs()).max(java.math.BigInteger.ZERO)
        }
        return X.Ratio.of(sum,p)
    }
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
        val values=eligible.associateWith{utility(rules,it)}
        val best=values.values.maxOrNull()!!
        return eligible.filter{values[it]==best}
    }
}
