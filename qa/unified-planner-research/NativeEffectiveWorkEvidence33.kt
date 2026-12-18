package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import java.math.BigInteger as I

/**
 * Owner rejected break-relative minimum and maximizing full nominal count.
 * Compare two mathematical hypotheses for usefulness as a function of a
 * session's fraction of its configured nominal duration. Neither is an
 * approved product preference, a measured productivity claim, a hard
 * constraint, or a new time threshold. No use by the decision bridge.
 *
 * Smooth cubic: unique cubic with u(0)=0,u(1)=1,u'(0)=u'(1)=0;
 * short sessions have low contribution and near-nominal ones saturate.
 * Quadratic sensitivity comparator: shows dependence on the curve shape.
 * Work beyond nominal is saturated for this diagnostic only, not forbidden.
 * Break durations enter the actual feasible budget, not a second penalty.
 */
object NativeEffectiveWorkEvidence33 {
    data class Score(val smooth:X.Ratio,val quadratic:X.Ratio)
    private fun i(n:Int)=I.valueOf(n.toLong())
    fun score(nominal:Int,durations:List<Int>):Score{
        require(nominal>0&&durations.all{it>=0})
        val p=i(nominal)
        val ds=durations.map{ i(it.coerceAtMost(nominal)) }
        val smooth=ds.fold(I.ZERO){a,d->a+d*d*(p*I.valueOf(3)-d*I.TWO)}
        val quadratic=ds.fold(I.ZERO){a,d->a+d*d}
        return Score(X.Ratio.of(smooth,p.pow(3)),X.Ratio.of(quadratic,p.pow(2)))
    }
    data class Evaluated(val candidate:NativeNominalSelection33.Candidate,val structure:R.Evidence,val score:Score)
    data class Comparison(val all:List<Evaluated>,val smoothBest:List<Evaluated>,val quadraticBest:List<Evaluated>)
    /** Only compare candidates of the same captured request, approved exposure
     * and selected-ending quality. A single-short fallback when exact Even
     * exists is not a competing choice. Do not silently choose another mode.
     * Distinct scopes and D169 are deliberately outside this diagnostic. */
    fun compare(candidates:List<Evaluated>):Comparison {
        val cs=candidates.distinctBy{it.candidate.phases}
        if(cs.isEmpty())return Comparison(emptyList(),emptyList(),emptyList())
        val v=cs.first().candidate.vector
        require(cs.all{c->c.candidate.vector.input==v.input&&c.candidate.vector.exposure==v.exposure&&
            !v.exposure.modeDeviation&&c.structure.nominalSeconds==cs.first().structure.nominalSeconds&&
            c.score==score(c.structure.nominalSeconds,c.structure.regularSeconds)})
        val modeQuality=cs.minOf{it.candidate.vector.score.single}
        val eligible=cs.filter{it.candidate.vector.score.single==modeQuality}
        val sm=eligible.maxOf{it.score.smooth};val sq=eligible.maxOf{it.score.quadratic}
        return Comparison(cs,eligible.filter{it.score.smooth==sm},eligible.filter{it.score.quadratic==sq})
    }
}
