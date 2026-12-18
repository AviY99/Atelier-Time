package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import java.math.BigInteger as B

/** Owner decision 4 (2026-12-18). Exact placement materiality only.
 * The caller must supply the nominal-structure option and a lawful placement
 * reference from a completed comparison in the same accepted domain.
 * Not a feasibility filter, new D169 band, or consent grant. */
object SpecialDistributionDecision33 {
    private val zero=X.Ratio.of(B.ZERO,B.ONE)
    val threshold=X.Ratio.of(B.valueOf(8),B.valueOf(100))
    enum class Result { KEEP_NOMINAL, PRESENT_ALTERNATIVES, NOT_APPLICABLE, REVIEW_REQUIRED }
    data class Axis(val ordinal:Int?,val metric:String,val additional:X.Ratio)
    data class Decision(val result:Result,val axes:List<Axis>,val reason:String)
    fun assess(nominal:X.Vector,reference:X.Vector,comparisonComplete:Boolean):Decision{
        if(!comparisonComplete)return Decision(Result.REVIEW_REQUIRED,emptyList(),"REFERENCE_NOT_PROVEN")
        if(nominal.input!=reference.input||nominal.runtime!=reference.runtime||
            nominal.automatic!=reference.automatic||nominal.perOrdinal.keys!=reference.perOrdinal.keys)
            return Decision(Result.REVIEW_REQUIRED,emptyList(),"DIFFERENT_PLANNING_INPUT")
        // Equality of exact scopes is sufficient, not necessary: different
        // scope needs the independently established safety/consent comparison.
        if(nominal.exposure!=reference.exposure)
            return Decision(Result.REVIEW_REQUIRED,emptyList(),"EXPOSURE_NOT_EQUIVALENT")
        if(!nominal.automatic||nominal.perOrdinal.isEmpty())
            return Decision(Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL")
        val axes=mutableListOf<Axis>()
        fun axis(ordinal:Int?,metric:String,n:X.Ratio,r:X.Ratio){
            axes+=Axis(ordinal,metric,maxOf(zero,n-r))
        }
        // Use the existing normalized aggregate placement errors and the
        // corresponding individual errors. Net/gross are distinct coordinates;
        // their sum is not an extra percentage-point displacement coordinate.
        fun add(ordinal:Int?,n:X.Balance,r:X.Balance){
            axis(ordinal,"gross",n.gross,r.gross)
            if(nominal.runtime)axis(ordinal,"net",n.net,r.net)
        }
        add(null,nominal.balance,reference.balance)
        for(o in nominal.perOrdinal.keys.sorted())add(o,nominal.perOrdinal.getValue(o),reference.perOrdinal.getValue(o))
        return if(axes.any{it.additional>threshold})
            Decision(Result.PRESENT_ALTERNATIVES,axes.toList(),"ADDITIONAL_DEVIATION_ABOVE_8PP")
        else Decision(Result.KEEP_NOMINAL,axes.toList(),"ADDITIONAL_DEVIATION_AT_MOST_8PP")
    }
}
