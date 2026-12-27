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
    // Direct homogeneous canonical count feasibility and exact maximum
    // clean slot. Keep the existing vector oracle for invalid/nonstandard
    // input or research flag OFF. No new law, scope, or preference.
    private fun arithmetic(n:Int,work:Long,nominal:Long,num:Long,den:Long)=
        java.lang.Boolean.getBoolean("atelier.research.countArithmetic35")&&
            n>0&&work>=0&&nominal>=60&&den>0&&num in 1 until den
    private fun b(x:Long)=BigInteger.valueOf(x)
    private val min=b(60)
    private val max=b(1500)
    private fun tail(n:Int,w:BigInteger,p:BigInteger,mode:UnifiedSearch.Mode,num:Long,den:Long):Pair<Int,List<BigInteger>>{
        check(mode!=UnifiedSearch.Mode.EVEN)
        val k=if(mode==UnifiedSearch.Mode.REMAINDER)n-1 else maxOf(0,n-2)
        val rem=w-p*b(k.toLong())
        if(n-k==1)return k to listOf(rem)
        // Same integer half-up ratio as UnifiedSearch.profiles; negative
        // remaining work cannot be a valid profile, return a failing bound.
        if(rem.signum()<0)return k to listOf(rem,BigInteger.ZERO)
        val a=(rem*b(num)+b(den/2))/b(den)
        return k to listOf(a,rem-a)
    }
    fun exactCount(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long,forceArithmetic:Boolean=false):Boolean {
        if(!arithmetic(n,work,nominal,num,den)&&!(forceArithmetic&&n>0&&work>=0&&nominal>=60&&den>0&&num in 1 until den))return exactCountVector(n,work,mode,nominal,num,den)
        val w=b(work);val p=b(nominal)
        if(w<min*b(n.toLong()))return false
        // Equal distribution with zero nominal prefix suffices for Even
        // whenever the total minimum duration is met. Other canonical
        // modes have only one fixed nominal prefix and at most two tails.
        if(mode==UnifiedSearch.Mode.EVEN)return true
        val (k,ds)=tail(n,w,p,mode,num,den)
        return (k==0||p<=w)&&ds.all{it>=min&&it<=w}
    }
    /** Exact necessary/sufficient canonical duration feasibility when
     * the existing lawful terminal merge caps its survivor at nominal P.
     * No new cap; not used for general nonzero-loss profiles. */
    fun exactTerminalCount(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Boolean{
        require(n>0&&nominal>=60&&work>=0&&den>0&&num in 1 until den)
        val w=b(work);val p=b(nominal);val count=b(n.toLong())
        if(w<min*count)return false
        if(mode==UnifiedSearch.Mode.EVEN)return w<=p*count
        val(k,ds)=tail(n,w,p,mode,num,den)
        return (k==0||p<=w)&&ds.all{it>=min&&it<=w}&&ds.last()<=p
    }
    internal fun exactCountVector(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Boolean =
        UnifiedSearch.zeroLossTargets(n,work,mode,nominal,num,den).any{v->
            v.all{it>=min&&it<=b(work)}
        }
    fun slotLimit(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Int? {
        if(!arithmetic(n,work,nominal,num,den))return slotLimitVector(n,work,mode,nominal,num,den)
        val w=b(work);val p=b(nominal);val count=b(n.toLong())
        if(w<min*count||w>max*count)return null
        if(mode==UnifiedSearch.Mode.EVEN){
            // When nominal itself exceeds the existing unapproved exposure
            // bound, zero nominal prefix is the only possible clean profile.
            if(p>max)return 0
            val deficit=p*count-w
            if(deficit.signum()<=0)return n-1
            // For shortened tail size t: w_tail=P*t-deficit.
            // All tail sessions >=60 requires deficit <= (P-60)*t.
            // All tail sessions <P (no later B) requires t <= deficit.
            // Smallest feasible t maximizes the first-short position.
            val width=p-min
            if(width.signum()<=0)return null
            val t=(deficit+width-BigInteger.ONE)/width
            return if(t>=BigInteger.ONE&&t<=count&&t<=deficit)n-t.intValueExact() else null
        }
        val(k,ds)=tail(n,w,p,mode,num,den)
        if((k>0&&p>max)||ds.any{it<min||it>max})return null
        val first=ds.indexOfFirst{it<p}
        if(first<0)return n-1
        if(ds.drop(first+1).any{it>=p})return null
        return k+first
    }
    internal fun slotLimitVector(n:Int,work:Long,mode:UnifiedSearch.Mode,nominal:Long,num:Long,den:Long):Int? {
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
