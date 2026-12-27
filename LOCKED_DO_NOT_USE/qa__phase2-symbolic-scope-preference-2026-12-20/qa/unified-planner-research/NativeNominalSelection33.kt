package atelier.research.nativebridge

import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.unified.UnifiedSearch as U
import atelier.research.unified.ExactExposure33
import com.ateliertime.domain.*

/** Decision 4 research preview selector. No approval, persistence or timer
 * commit. Nominate A over every completed topology winner that honors the
 * selected ending without new/unverified risk/relations or actual warnings.
 * If nominal preservation and preservation of a previously approved ordinary
 * topology conflict, keep the nondominated options for engineering review
 * rather than invent a cross-count weight or a product dialog. */
object NativeNominalSelection33 {
    data class Candidate(val vector:X.Vector,val phases:List<SchedulePhase>,val choice:T.Choice?=null)
    data class Edits(val addedRegular:Set<String>,val removedRegular:Set<String>,
        val addedOrdinary:Set<String>,val removedOrdinary:Set<String>){
        fun noMore(other:Edits)=other.addedRegular.containsAll(addedRegular)&&other.removedRegular.containsAll(removedRegular)&&
            other.addedOrdinary.containsAll(addedOrdinary)&&other.removedOrdinary.containsAll(removedOrdinary)
    }
    data class Nomination(val candidates:List<Candidate>,val chosen:Candidate?,val reason:String)
    data class Result(val status:String,val nomination:Nomination,val reference:P.Result?=null,
        val unchanged:List<SchedulePhase> = emptyList())
    private fun acceptedScope()=ExactExposure33(emptySet(),emptySet(),emptySet(),false)
    private fun accepted(x:X.Vector)=x.exposure.increased.isEmpty()&&x.exposure.unverified.isEmpty()&&x.exposure.relations.isEmpty()&&
        x.exposure.replayExcess==0L&&(x.exposure.reentryExcess?:0L)==0L&&!x.exposure.modeDeviation
    private fun ordinary(p:List<SchedulePhase>)=p.filter{it.kind==PhaseKind.SHORT_BREAK&&it.openingGroupId==null}.map{it.id}.toSet()
    private fun edits(c:Candidate,before:List<SchedulePhase>):Edits {
        val old=ordinary(before);val next=ordinary(c.phases)
        return Edits(c.vector.introducedRegular,c.vector.removedRegular,next-old,old-next)
    }
    private fun sameStructure(a:Candidate,b:Candidate,before:List<SchedulePhase>):Boolean =
        a.vector.nominalCount==b.vector.nominalCount&&a.vector.score.single==b.vector.score.single&&
            if(before.isEmpty())a.vector.ordinarySlots==b.vector.ordinarySlots else edits(a,before)==edits(b,before)
    private fun dominates(a:Candidate,b:Candidate,before:List<SchedulePhase>):Boolean {
        val x=a.vector;val y=b.vector
        if(x.nominalCount<y.nominalCount||x.score.single>y.score.single)return false
        if(before.isEmpty()){
            // Fresh Class has no previous ordinary topology. A necessary extra
            // slot can retain a nominal session; do not prefer a smaller count
            // at the expense of that session. Only equal nominal structure
            // makes an extra ordinary split redundant (placement is certified later).
            if(x.nominalCount==y.nominalCount&&x.ordinarySlots>y.ordinarySlots)return false
        }else if(!edits(a,before).noMore(edits(b,before)))return false
        return !sameStructure(a,b,before)
    }
    private fun slots(c:Candidate):List<Int>? {
        val v=c.vector;val byId=c.phases.associateBy{it.id}
        return v.coordinates.scored.entries.sortedBy{it.value}.map{(id,_)->byId[id]?.breakOrdinal?:return null}
    }
    private fun compareSlots(a:List<Int>,b:List<Int>):Int{
        for(i in a.indices){val v=a[i].compareTo(b[i]);if(v!=0)return v};return a.size.compareTo(b.size)
    }
    private fun placementCmp(a:Candidate,b:Candidate,before:List<SchedulePhase>):Int {
        val v=a.vector
        if(!v.automatic||v.perOrdinal.isEmpty())return 0
        val balance=P.comparePlacement(v,b.vector);if(balance!=0)return balance
        // Established Editor earlier-ordinal tie and runtime fewer slot moves.
        val x=slots(a)?:return 0;val y=slots(b)?:return 0
        if(before.isEmpty())return compareSlots(x,y)
        val old=before.associateBy{it.id}
        val previous=v.coordinates.scored.entries.sortedBy{it.value}.map{(id,_)->old[id]?.breakOrdinal?:return 0}
        return x.indices.count{x[it]!=previous[it]}.compareTo(y.indices.count{y[it]!=previous[it]})
    }
    /** All candidates must come from a complete same-input accepted search.
     * Never interpret an empty accepted slice as an empty legal domain. */
    internal fun nominate(input:List<Candidate>,before:List<SchedulePhase>,completed:Boolean):Nomination =
        nominateInScope(input,before,completed,false)
    /** Exact matching exposure/receipt only. Nomination is not authorization. */
    internal fun nominateConsentScope(input:List<Candidate>,before:List<SchedulePhase>,completed:Boolean):Nomination =
        nominateInScope(input,before,completed,true)
    private fun nominateInScope(input:List<Candidate>,before:List<SchedulePhase>,completed:Boolean,consentScope:Boolean):Nomination {
        val vs=input.distinctBy{it.phases}
        if(!completed)return Nomination(vs,null,"NOMINAL_SEARCH_INCOMPLETE")
        if(vs.isEmpty())return Nomination(vs,null,"NO_ACCEPTED_EXACT_ENDING_WITNESS")
        val first=vs.first().vector
        if(vs.any{it.vector.input!=first.input||it.vector.exposure!=first.exposure||
                if(consentScope)it.choice==null||it.choice.required!=vs.first().choice?.required||it.choice.historyReviewRequired!=vs.first().choice?.historyReviewRequired
                else !accepted(it.vector)||it.choice?.historyReviewRequired==true||it.choice?.required?.let{r->r.risk.isNotEmpty()||r.relations.isNotEmpty()||r.replay||r.reentry}==true})
            return Nomination(vs,null,"NONCOMPARABLE_OR_UNAPPROVED_SCOPE")
        val start=Stage35SearchTiming.mark()
        // Exact quotient of the existing dominance relation: it depends
        // only on nominal count, ending quality and identity edits (or
        // fresh editor ordinary slots), never on placement or durations
        // beyond these fields. Compute frontier between equivalence
        // classes, then restore EVERY member in original order.
        val grouped=java.lang.Boolean.getBoolean("atelier.research.structuralQuotient")
        val shadow=java.lang.Boolean.getBoolean("atelier.research.structuralQuotientVerify")
        fun oldFrontier()=vs.filter{b->vs.none{a->a!==b&&dominates(a,b,before)}}
        val frontier=if(grouped||shadow){
            data class Key(val nominal:Int,val single:Int,val ordinary:Int?,val edits:Edits?)
            fun key(c:Candidate)=Key(c.vector.nominalCount,c.vector.score.single,
                if(before.isEmpty())c.vector.ordinarySlots else null,if(before.isEmpty())null else edits(c,before))
            val keyed=vs.map{it to key(it)}
            val classes=keyed.map{it.second}.distinct()
            fun dominatesKey(a:Key,b:Key):Boolean{
                if(a.nominal<b.nominal||a.single>b.single)return false
                if(before.isEmpty()){
                    if(a.nominal==b.nominal&&a.ordinary!!>b.ordinary!!)return false
                }else if(!a.edits!!.noMore(b.edits!!))return false
                return a!=b
            }
            val surviving=classes.filter{b->classes.none{a->dominatesKey(a,b)}}.toSet()
            val result=keyed.filter{it.second in surviving}.map{it.first}
            if(shadow){
                check(result==oldFrontier()){"structural quotient changed exact ordered frontier"}
                Stage35SearchTiming.record("structural_quotient_shadow","classes=${classes.size}","IDENTICAL",Stage35SearchTiming.mark(),vs.size.toLong(),result.size)
            }
            Stage35SearchTiming.record("structural_quotient","classes=${classes.size}","COMPLETE",start,vs.size.toLong(),result.size)
            result
        }else oldFrontier()
        if(frontier.any{!sameStructure(it,frontier.first(),before)})
            return Nomination(frontier,null,"NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED")
        val best=frontier.minWithOrNull(Comparator{a,b->placementCmp(a,b,before)})!!
        val tied=frontier.filter{placementCmp(it,best,before)==0}
        if(tied.size!=1)return Nomination(tied,null,"EXACT_STRUCTURAL_TIE_UNRESOLVED")
        return Nomination(frontier,best,"NOMINAL_STRUCTURE_NOMINATED")
    }
    private fun result(n:Nomination,reference:((Candidate)->P.Result)):Result {
        val a=n.chosen?:return Result("REVIEW_REQUIRED",n)
        val r=reference(a)
        val status=when(r.decision.result){
            D.Result.KEEP_NOMINAL,D.Result.NOT_APPLICABLE->"KEEP_NOMINAL"
            D.Result.PRESENT_ALTERNATIVES->"PRESENT_ALTERNATIVES"
            D.Result.REVIEW_REQUIRED->"REVIEW_REQUIRED"
        }
        return Result(status,n,r)
    }
    private fun notReady(status:String)=Result("REVIEW_REQUIRED",Nomination(emptyList(),null,status))
    fun editor(r:SessionRules,q:NativeEditor32.Request):Result {
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeEditor32.precisePreview(r,request,scope=acceptedScope(),topologyWinners=true)
        if(p.status!="READY")return notReady(p.status)
        val n=nominate(X.editor(p).zip(p.points).map{(v,point)->Candidate(v,point.phases)},emptyList(),true)
        return result(n){a->P.certify(a.vector,r.poseSeconds){match->
            val ref=NativeEditor32.precisePreview(r,request.copy(policy=U.Policy.PLACEMENT),scope=match)
            P.Search(ref.status,X.editor(ref).zip(ref.points.map{it.phases}))
        }}
    }
    fun initial(session:ApprovedSession,q:NativeInitialFinish32.Request):Result {
        val request=q.copy(policy=U.Policy.MODE)
        val p=NativeInitialFinish32.scopedPreview(session,request,acceptedScope(),true)
        if(p.status=="UNCHANGED_APPROVED")return Result("UNCHANGED_APPROVED",Nomination(emptyList(),null,p.status),unchanged=session.phases)
        if(p.status!="READY")return notReady(p.status)
        val n=nominate(X.initial(session,p).zip(p.points).map{(v,point)->Candidate(v,point.phases)},session.phases,true)
        return result(n){a->
            if(session.rules.specialBreakSeconds<=session.rules.shortBreakSeconds)
                P.Result(D.Decision(D.Result.NOT_APPLICABLE,emptyList(),"NO_ELIGIBLE_AUTOMATIC_SPECIAL"),emptyList())
            else P.certify(a.vector,session.rules.poseSeconds){match->
                val ref=NativeInitialFinish32.scopedPreview(session,request.copy(policy=U.Policy.PLACEMENT),match)
                P.Search(ref.status,X.initial(session,ref).zip(ref.points.map{it.phases}))
            }
        }
    }
    fun runtime(frame:T.Frame,q:T.Request,review:T.Review):Result {
        val request=q.copy(policy=U.Policy.MODE,stabilize=false)
        val p=T.acceptedPreview(frame,request,review,acceptedScope(),topologyWinners=true)
        if(p.status!="READY")return notReady(p.status)
        var n=nominate(p.choices.map{Candidate(X.runtime(it),it.point.phases,it)},frame.capture.phases,true)
        if(n.chosen==null)return Result("REVIEW_REQUIRED",n)
        if(q.stabilize||q.policy==U.Policy.BAND){
            // Preserve D169/BAND's existing per-stratum proof and parameters.
            // Never reinterpret it as a per-topology stabilization.
            val stable=T.acceptedPreview(frame,q.copy(policy=if(q.policy==U.Policy.BAND)U.Policy.BAND else U.Policy.MODE),
                review,acceptedScope(),topologyWinners=false)
            val base=n.chosen!!
            val chosen=stable.choices.singleOrNull{it.point.stratum==base.vector.stratum}
            if(stable.status!="READY"||chosen==null)return notReady("STABILIZED_SCOPE_NOT_PROVEN_"+stable.status)
            val c=Candidate(X.runtime(chosen),chosen.point.phases,chosen)
            if(!sameStructure(c,base,frame.capture.phases)||c.vector.exposure!=base.vector.exposure)
                return Result("REVIEW_REQUIRED",n.copy(chosen=null,reason="STABILIZATION_STRUCTURE_REQUIRES_REVIEW"))
            n=n.copy(chosen=c)
        }
        return result(n){a->
            val chosen=a.choice!!
            P.certify(a.vector,frame.capture.rules.poseSeconds){match->
                val ref=T.scopedPreview(frame,chosen.request.copy(policy=U.Policy.PLACEMENT,stabilize=false),review,match,chosen)
                P.Search(ref.status,ref.choices.map(X::runtime).zip(ref.choices.map{it.point.phases}))
            }
        }
    }
}
