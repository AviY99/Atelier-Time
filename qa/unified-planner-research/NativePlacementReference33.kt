package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

/** Build the decision-4 placement reference from a complete joint search,
 * not from a selected arbitrary local layout. Existing placement objective:
 * Editor gross; runtime net then joint. No new scalar weights, safety tier
 * or count ranking. Caller names the structurally preferred exact candidate.
 * Complete reference search now runs INSIDE the exact scope. Generic assess
 * still refuses an unrestricted global winner with noncomparable exposure. */
object NativePlacementReference33 {
    data class Result(val decision:D.Decision,val references:List<X.Vector>)
    private fun review(reason:String)=Result(D.Decision(D.Result.REVIEW_REQUIRED,emptyList(),reason),emptyList())
    internal fun assess(nominal:X.Vector,placement:List<X.Vector>,completed:Boolean):Result {
        if(!completed||placement.isEmpty())return review("PLACEMENT_SEARCH_NOT_COMPLETE")
        if(placement.any{it.input!=nominal.input||it.runtime!=nominal.runtime||
                it.automatic!=nominal.automatic||it.perOrdinal.keys!=nominal.perOrdinal.keys})
            return review("DIFFERENT_PLANNING_INPUT")
        if(!nominal.automatic||nominal.perOrdinal.isEmpty())
            return Result(D.Decision(D.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
        // Same objective as U.PLACEMENT; ratios ensure cross-count normalizers
        // are not compared as raw integer numerators.
        fun cmp(a:X.Vector,b:X.Vector):Int {
            val primary=if(nominal.runtime)a.balance.net.compareTo(b.balance.net)else a.balance.gross.compareTo(b.balance.gross)
            return if(primary!=0||!nominal.runtime)primary else a.balance.joint.compareTo(b.balance.joint)
        }
        val winner=placement.minWithOrNull(Comparator { a,b -> cmp(a,b) })!!
        val best=placement.filter{cmp(it,winner)==0}
        val comparable=best.filter{it.exposure==nominal.exposure}
        if(comparable.isEmpty())return review("BEST_REFERENCE_EXPOSURE_REQUIRES_REVIEW")
        val decisions=comparable.map{D.assess(nominal,it,true)}
        // Equal optimal references can have different ordinal distributions.
        // Do not invent a reference tie-break, prompt or auto-selection.
        if(decisions.map{it.result}.distinct().size!=1)return review("OPTIMAL_REFERENCE_TIE_REQUIRES_REVIEW")
        val result=decisions.first().result
        val exactAxes=decisions.flatMap{it.axes}.distinct()
        return Result(D.Decision(result,exactAxes,decisions.first().reason),comparable)
    }
    private fun scope(v:X.Vector)=ExactExposure33(v.exposure.increased,v.exposure.unverified,v.exposure.relations,v.exposure.modeDeviation)
    private fun notApplicable(v:X.Vector)=!v.automatic||v.perOrdinal.isEmpty()
    private fun noSpecial()=Result(D.Decision(D.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
    fun editor(r:SessionRules,q:NativeEditor32.Request,nominalStratum:U.Stratum):Result {
        val preferred=NativeEditor33.preview(r,q.copy(policy=U.Policy.MODE))
        if(preferred.status!="READY")return review(preferred.status)
        val candidate=X.editor(preferred).singleOrNull{it.stratum==nominalStratum}?:return review("NO_NOMINAL_CANDIDATE")
        if(notApplicable(candidate))return noSpecial()
        val placement=NativeEditor32.precisePreview(r,q.copy(policy=U.Policy.PLACEMENT),scope=scope(candidate))
        return assess(candidate,X.editor(placement),placement.status=="READY")
    }
    fun initial(session:ApprovedSession,q:NativeInitialFinish32.Request,nominalStratum:U.Stratum):Result {
        val preferred=NativeInitialFinish32.preview(session,q.copy(policy=U.Policy.MODE))
        if(preferred.status!="READY")return review(preferred.status)
        val candidate=X.initial(session,preferred).singleOrNull{it.stratum==nominalStratum}?:return review("NO_NOMINAL_CANDIDATE")
        // Short/equal replacements are fixed for initial finish; do not
        // promote them to eligible automatic recentering.
        if(session.rules.specialBreakSeconds<=session.rules.shortBreakSeconds)
            return Result(D.Decision(D.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
        if(notApplicable(candidate))return noSpecial()
        val placement=NativeInitialFinish32.scopedPreview(session,q.copy(policy=U.Policy.PLACEMENT),scope(candidate))
        return assess(candidate,X.initial(session,placement),placement.status=="READY")
    }
    fun runtime(frame:T.Frame,q:T.Request,reviewer:T.Review,nominalStratum:U.Stratum):Result {
        // Do not override the established single-Special D169 stabilization
        // decision; retain a stabilized preview if it is the nominated A.
        val preferred=T.preview(frame,q,reviewer)
        if(preferred.status!="READY")return review(preferred.status)
        val candidate=preferred.choices.singleOrNull{it.point.stratum==nominalStratum}?:return review("NO_NOMINAL_CANDIDATE")
        val v=X.runtime(candidate)
        if(notApplicable(v))return noSpecial()
        val placement=T.scopedPreview(frame,q.copy(policy=U.Policy.PLACEMENT,stabilize=false),reviewer,scope(v),candidate)
        return assess(v,placement.choices.map(X::runtime),placement.status=="READY")
    }
}
