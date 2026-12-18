package atelier.research.nativebridge

import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.NativeStructuralRatio33 as R
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import com.ateliertime.domain.*
import java.math.BigInteger as Big

/** PROPOSED general comparison for owner review; NOT product policy or
 * a legal filter. No new absolute time or fraction constant. The ordinary
 * break from the actual rules gives the comparison scale. D169/BAND and
 * exact consent/clock authorization remain separate, unchanged. */
object NativeRatioPolicy33 {
    data class Key(val singleFallback:Int,val deficit:X.Ratio,val full:Int,
        val ordinaryRestSeconds:Long,val ordinaryCount:Int):Comparable<Key>{
        override fun compareTo(other:Key):Int=compareValuesBy(this,other,{it.singleFallback},{it.deficit},{-it.full},{it.ordinaryRestSeconds},{it.ordinaryCount})
    }
    data class Scored(val candidate:N.Candidate,val evidence:R.Evidence,val key:Key)
    data class Result(val status:String,val all:List<Scored>,val best:List<Scored>,
        val nomination:N.Nomination?=null,val reference:P.Result?=null)
    internal fun key(e:R.Evidence,single:Int):Key{
        val comparison=minOf(e.nominalSeconds,e.ordinarySeconds)
        val deficit=e.regularSeconds.sumOf{(comparison-it).coerceAtLeast(0).toLong()}
        return Key(single,X.Ratio.of(Big.valueOf(deficit),Big.valueOf(e.nominalSeconds.toLong())),
            e.nominalCount,e.ordinaryRestSeconds,e.ordinaryCount)
    }
    private fun scope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    private fun accepted(x:N.Candidate):Boolean{
        val v=x.vector;val e=v.exposure;val c=x.choice
        return e.increased.isEmpty()&&e.unverified.isEmpty()&&e.relations.isEmpty()&&e.replayExcess==0L&&(e.reentryExcess?:0L)==0L&&!e.modeDeviation&&
            (c==null||(!c.historyReviewRequired&&c.required.risk.isEmpty()&&c.required.relations.isEmpty()&&!c.required.replay&&!c.required.reentry))
    }
    internal fun assess(candidates:List<N.Candidate>,rules:SessionRules,before:List<SchedulePhase>,complete:Boolean):Result{
        if(!complete)return Result("SEARCH_INCOMPLETE",emptyList(),emptyList())
        if(candidates.isEmpty())return Result("NO_ACCEPTED_WITNESS_IN_SEARCHED_DOMAIN",emptyList(),emptyList())
        val first=candidates.first()
        // Validate before deduplication; mixed input or exposure cannot hide
        // behind a timeline that happens to equal another timeline.
        if(candidates.any{it.vector.input!=first.vector.input||it.vector.exposure!=first.vector.exposure||!accepted(it)})
            return Result("NONCOMPARABLE_SCOPE",emptyList(),emptyList())
        val all=candidates.distinctBy{it.phases}.map{c->
            val e=c.choice?.let(R::runtime)?:R.plan(rules,c.phases)
            Scored(c,e,key(e,c.vector.score.single))
        }
        val min=all.minOf{it.key};val best=all.filter{it.key==min}
        // Only after the proposed exact structural comparison are existing
        // topology-retention and placement ties applied. Never invent a
        // ranking among identity edits that are not ordered by containment.
        val n=N.nominate(best.map{it.candidate},before,true)
        val status=if(n.chosen==null)"PROPOSED_COMPARISON_STILL_UNRESOLVED"else "PROPOSED_NOMINATION"
        return Result(status,all,best,n)
    }
    private fun certify(r:Result,nominal:Int,reference:(N.Candidate)->P.Result):Result{
        val a=r.nomination?.chosen?:return r
        val ref=reference(a)
        val status=when(ref.decision.result){
            D.Result.KEEP_NOMINAL,D.Result.NOT_APPLICABLE->"PROPOSED_KEEP"
            D.Result.PRESENT_ALTERNATIVES->"PROPOSED_PLACEMENT_CHOICE"
            D.Result.REVIEW_REQUIRED->"PROPOSED_REFERENCE_UNRESOLVED"
        }
        return r.copy(status=status,reference=ref)
    }
    fun editor(rules:SessionRules,q:NativeEditor32.Request):Result{
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeEditor32.precisePreview(rules,request,scope=scope(),topologyWinners=true,profileWinners=true)
        if(p.status!="READY")return Result(p.status,emptyList(),emptyList())
        val r=assess(X.editor(p).zip(p.points).map{N.Candidate(it.first,it.second.phases)},rules,emptyList(),true)
        return certify(r,rules.poseSeconds){a->
            P.certify(a.vector,rules.poseSeconds){match->
                val ref=NativeEditor32.precisePreview(rules,request.copy(policy=U.Policy.PLACEMENT),scope=match)
                P.Search(ref.status,X.editor(ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    fun initial(session:ApprovedSession,q:NativeInitialFinish32.Request):Result{
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeInitialFinish32.scopedPreview(session,request,scope(),true,true)
        if(p.status!="READY")return Result(p.status,emptyList(),emptyList())
        val r=assess(X.initial(session,p).zip(p.points).map{N.Candidate(it.first,it.second.phases)},session.rules,session.phases,true)
        return certify(r,session.rules.poseSeconds){a->
            if(session.rules.specialBreakSeconds<=session.rules.shortBreakSeconds)
                P.Result(D.Decision(D.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
            else P.certify(a.vector,session.rules.poseSeconds){match->
                val ref=NativeInitialFinish32.scopedPreview(session,request.copy(policy=U.Policy.PLACEMENT),match)
                P.Search(ref.status,X.initial(session,ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    fun runtime(frame:T.Frame,request:T.Request,review:T.Review):Result{
        if(request.policy!=U.Policy.MODE||request.stabilize)return Result("SEPARATE_STABILIZATION_OR_POLICY",emptyList(),emptyList())
        val p=T.acceptedPreview(frame,request,review,scope(),topologyWinners=true,profileWinners=true)
        if(p.status!="READY")return Result(p.status,emptyList(),emptyList())
        val r=assess(p.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)},frame.capture.rules,frame.capture.phases,true)
        return certify(r,frame.capture.rules.poseSeconds){a->
            val chosen=a.choice!!
            P.certify(a.vector,frame.capture.rules.poseSeconds){match->
                val ref=T.scopedPreview(frame,request.copy(policy=U.Policy.PLACEMENT),review,match,chosen)
                P.Search(ref.status,ref.choices.map(X::runtime).zip(ref.choices.map{it.point.phases}))
            }
        }
    }
}
