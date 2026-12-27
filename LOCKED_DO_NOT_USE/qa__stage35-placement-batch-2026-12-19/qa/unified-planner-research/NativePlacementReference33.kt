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
    data class Result(val decision:D.Decision,val references:List<X.Vector>,val timelines:List<List<SchedulePhase>> = emptyList(),val tiesCertified:Boolean=false)
    internal data class Search(val status:String,val witnesses:List<Pair<X.Vector,List<SchedulePhase>>>)
    internal fun comparePlacement(a:X.Vector,b:X.Vector):Int {
        val primary=if(a.runtime)a.balance.net.compareTo(b.balance.net)else a.balance.gross.compareTo(b.balance.gross)
        return if(primary!=0||!a.runtime)primary else a.balance.joint.compareTo(b.balance.joint)
    }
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
        val winner=placement.minWithOrNull(Comparator { a,b -> comparePlacement(a,b) })!!
        val best=placement.filter{comparePlacement(it,winner)==0}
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
    /** After optimizing the exact scope, prove there is no equally
     * optimal witness on the other side of 8pp, including inside the same
     * stratum. Complete empty opposite-search proves unanimity. */
    internal fun certify(nominal:X.Vector,nominalSeconds:Int,solve:(ExactExposure33)->Search):Result{
        if(notApplicable(nominal))return noSpecial()
        val best=solve(scope(nominal))
        val result=assess(nominal,best.witnesses.map{it.first},best.status=="READY")
        if(result.decision.result !in listOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES))return result
        val fullTimelines=best.witnesses.filter{it.first in result.references}.map{it.second}.distinct()
        val reference=result.references.first()
        val target=result.decision.result
        val opposite=solve(scope(nominal).andAlso { plan ->
            val v=X.rawReference(nominal,plan,nominalSeconds)
            comparePlacement(v,reference)==0&&D.assess(nominal,v,true).result in
                listOf(D.Result.KEEP_NOMINAL,D.Result.PRESENT_ALTERNATIVES).filter{it!=target}
        })
        return when(opposite.status){
            "NO_WITNESS_IN_TIER","NO_WITNESS_IN_DOMAIN"->result.copy(timelines=fullTimelines,tiesCertified=true)
            "READY"->{
                check(opposite.witnesses.isNotEmpty()&&opposite.witnesses.all{(v,_)->
                    comparePlacement(v,reference)==0&&D.assess(nominal,v,true).result!=target
                })
                Result(D.Decision(D.Result.REVIEW_REQUIRED,emptyList(),"OPTIMAL_REFERENCE_TIE_REQUIRES_REVIEW"),
                    result.references+opposite.witnesses.map{it.first},
                    fullTimelines+opposite.witnesses.map{it.second})
            }
            else->Result(D.Decision(D.Result.REVIEW_REQUIRED,emptyList(),"REFERENCE_TIE_PROOF_"+opposite.status),
                result.references,fullTimelines)
        }
    }
    fun editor(r:SessionRules,q:NativeEditor32.Request,nominalStratum:U.Stratum):Result {
        val preferred=NativeEditor33.preview(r,q.copy(policy=U.Policy.MODE))
        if(preferred.status!="READY")return review(preferred.status)
        val candidate=X.editor(preferred).singleOrNull{it.stratum==nominalStratum}?:return review("NO_NOMINAL_CANDIDATE")
        if(notApplicable(candidate))return noSpecial()
        return certify(candidate,r.poseSeconds){match->
            val p=NativeEditor32.precisePreview(r,q.copy(policy=U.Policy.PLACEMENT),scope=match)
            Search(p.status,X.editor(p).zip(p.points.map{it.phases}))
        }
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
        return certify(candidate,session.rules.poseSeconds){match->
            val p=NativeInitialFinish32.scopedPreview(session,q.copy(policy=U.Policy.PLACEMENT),match)
            Search(p.status,X.initial(session,p).zip(p.points.map{it.phases}))
        }
    }
    fun runtime(frame:T.Frame,q:T.Request,reviewer:T.Review,nominalStratum:U.Stratum):Result {
        // Do not override the established single-Special D169 stabilization
        // decision; retain a stabilized preview if it is the nominated A.
        val preferred=T.preview(frame,q,reviewer)
        if(preferred.status!="READY")return review(preferred.status)
        val candidate=preferred.choices.singleOrNull{it.point.stratum==nominalStratum}?:return review("NO_NOMINAL_CANDIDATE")
        val v=X.runtime(candidate)
        if(notApplicable(v))return noSpecial()
        return certify(v,frame.capture.rules.poseSeconds){match->
            val p=T.scopedPreview(frame,q.copy(policy=U.Policy.PLACEMENT,stabilize=false),reviewer,match,candidate)
            Search(p.status,p.choices.map(X::runtime).zip(p.choices.map{it.point.phases}))
        }
    }
}
