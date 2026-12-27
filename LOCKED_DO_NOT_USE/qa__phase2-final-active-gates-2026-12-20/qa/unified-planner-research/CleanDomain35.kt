package atelier.research.unified

import java.math.BigInteger

/** Exact NECESSARY conditions for an empty-approval, zero-loss accepted
 * tail. No product constraint: the existing exposure/relationship laws imply
 * each regular duration <=1500 (otherwise cumulative excess is positive)
 * and no short regular precedes a nominal-or-longer regular (B) or genuine
 * Special (A). For each count take the UNION of Special slot eligibility
 * over all feasible canonical profiles; keep a conservative superset, then
 * existing exact solver proves each witness. The normal full exception
 * domain is never filtered by this function.
 */
internal object CleanDomain35 {
    val enabled=java.lang.Boolean.getBoolean("atelier.research.cleanDomain")
    val verify=java.lang.Boolean.getBoolean("atelier.research.cleanDomainVerify")
    val exactCountEnabled=java.lang.Boolean.getBoolean("atelier.research.exactProfileCounts")
    // Necessary and sufficient for a canonical target vector to fit the
    // *unconstrained durations* of this alternating suffix. No risk,
    // history, placement, or consent pruning: those tests still occur.
    fun exactCount(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Boolean =
        UnifiedSearch.zeroLossTargets(n,work,mode,nominal,num,den).any{v->
            v.all{it>=BigInteger.valueOf(60)&&it<=BigInteger.valueOf(work)}
        }
    fun slotLimit(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Int? {
        val result=UnifiedSearch.zeroLossTargets(n,work,mode,nominal,num,den)
        val max=BigInteger.valueOf(1500)
        val min=BigInteger.valueOf(60)
        val nominalB=BigInteger.valueOf(nominal)
        var best:Int?=null
        for(ds in result){
            if(ds.any{it<min||it>max})continue
            val first=ds.indexOfFirst{it<nominalB}
            // Any later nominal/longer pose creates a new B relation.
            if(first>=0&&ds.drop(first+1).any{it>=nominalB})continue
            // Slot j is after regular j; zero for protected leading rest.
            // first is zero-based; all genuine Specials must precede it.
            val limit=if(first<0)n-1 else first
            best=maxOf(best?:limit,limit)
        }
        return best
    }
}
