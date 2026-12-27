package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.AlternatingDomain as D
import atelier.research.unified.UnifiedSearch as U
import java.util.Collections

/** Research Editor adapter. All initial count/slot/duration alternatives are
 * searched jointly, on the approved minute grid with exact final residue.
 * No cross-count selection, automatic D142 resolution, or saved-Class write. */
object NativeEditor32 {
    data class Request(val mode:U.Mode=U.Mode.EVEN,val customFirstSeconds:Int?=null,
        val risk:U.Risk=U.Risk.ANY,val structure:U.Structure=U.Structure.ANY,
        val policy:U.Policy=U.Policy.MODE,val budget:Long=500_000)
    data class Requirements(val risk:Map<String,Long>,val relations:Set<C.Relation>,val modeDeviation:Boolean)
    data class Point(val stratum:U.Stratum,val phases:List<SchedulePhase>,val score:U.Score,
        val report:C.Report,val required:Requirements)
    data class Preview(val status:String,val rules:SessionRules,val request:Request,val points:List<Point>,
        val issues:List<String> = emptyList(),val nominalGap:TailBreakRemainder?=null,val nodes:Long=0,val nominalCompared:Boolean=false)
    private fun <T> frozen(list:List<T>):List<T> = Collections.unmodifiableList(ArrayList(list))
    private fun freeze(r:SessionRules)=r.copy(openingGroups=frozen(r.openingGroups),placement=r.placement.copy(breakOrdinals=frozen(r.placement.breakOrdinals)))
    /** H01/H09 and existing Editor text adapter. Legacy untouched records
     * use exact frozen reproduction, not this fresh-approval validation. */
    fun inputIssues(r:SessionRules,q:Request):List<String> = inputIssuesInternal(r,q,false)
    private fun inputIssuesInternal(r:SessionRules,q:Request,exactSummary:Boolean):List<String>{
        val out=mutableListOf<String>()
        fun ck(ok:Boolean,code:String){if(!ok)out+=code}
        ck(r.totalSeconds>0&&r.summarySeconds in 0 until r.totalSeconds,"TIME_BUDGET")
        ck(r.poseSeconds>=60&&r.shortBreakSeconds>0&&r.specialBreakSeconds>0&&r.specialBreakCount>=0,"DURATIONS")
        ck(r.tailPoseExtensionSeconds>=0&&r.tailPoseExtensionSeconds%60==0,"TAIL_EXTENSION_PRECISION")
        ck((listOf(r.totalSeconds,r.poseSeconds,r.shortBreakSeconds,r.specialBreakSeconds)+(if(exactSummary)emptyList()else listOf(r.summarySeconds))+
            r.openingGroups.flatMap{listOfNotNull(it.poseSeconds,it.breakAfterSeconds)}).all{it%60==0},"MINUTE_PRECISION")
        ck(r.openingGroups.all{it.count>0&&it.poseSeconds>=60&&(it.breakAfterSeconds?:0)>=0},"OPENING_GROUP")
        // Do not guess missing historical group rest values on explicit reapproval.
        ck(r.openingGroups.all{it.breakAfterSeconds!=null},"OPENING_REST_INPUT_REQUIRED")
        ck(r.openingGroups.isEmpty()||(r.openingGroups.last().breakAfterSeconds?:0)>0,"FINAL_GROUP_REST")
        ck(r.preparationSeconds in listOf(0,10)&&(!r.openingGroups.any{it.count>1}||r.preparationSeconds==10),"FRESH_PREPARATION_INPUT")
        if(!r.placement.automatic&&r.specialBreakCount>0)
            ck(r.placement.breakOrdinals.size==r.specialBreakCount&&r.placement.breakOrdinals.all{it>0}&&
                r.placement.breakOrdinals.distinct().size==r.specialBreakCount,"MANUAL_ORDINALS")
        ck(q.budget>0,"RESEARCH_BUDGET")
        ck(q.policy!=U.Policy.BAND,"EDITOR_BAND_POLICY_REVIEW")
        ck(if(q.mode==U.Mode.CUSTOM)q.customFirstSeconds?.let{it>=60&&it%60==0}==true else q.customFirstSeconds==null,"CUSTOM_FIRST_INPUT")
        return out
    }
    /** Builds protected opening and shared break shape independent of the
     * old engine's nominal work count or terminal remainder. */
    private data class Prefix(val phases:List<SchedulePhase>,val leading:Boolean,val elapsed:Long)
    private fun prefix(r:SessionRules):Prefix {
        val phases=mutableListOf<SchedulePhase>();var now=0L;var pose=0
        fun add(k:PhaseKind,d:Int,group:String,source:PoseSource?=null){
            val end=Math.addExact(now,d.toLong())
            phases+=SchedulePhase("editor-fixed-${phases.size+1}",k,now.toInt(),end.toInt(),if(k==PhaseKind.POSE)++pose else null,source,group)
            now=end
        }
        val rest=r.openingGroups.lastOrNull()?.breakAfterSeconds
        val shared=r.cycleStart==CycleStart.BREAK_FIRST&&rest==r.shortBreakSeconds
        for((i,g) in r.openingGroups.withIndex()){
            repeat(g.count){j->
                add(PhaseKind.POSE,g.poseSeconds,g.id,PoseSource.OPENING)
                if(j+1<g.count&&r.preparationSeconds>0)add(PhaseKind.PREPARATION,r.preparationSeconds,g.id)
            }
            val d=g.breakAfterSeconds?:0
            if(d>0&&!(i==r.openingGroups.lastIndex&&shared))add(PhaseKind.SHORT_BREAK,d,g.id)
        }
        return Prefix(phases,r.cycleStart==CycleStart.BREAK_FIRST&&(rest==null||shared),now)
    }
    // The old diagnostic DP stores ordinal vectors at each slot. Bound its
    // conservative work separately; absence is not evidence of no gap.
    internal fun nominalBudget(r:SessionRules,budget:Long):Boolean {
        val count=r.specialBreakCount.toLong()
        val slots=(r.workSeconds.toLong()+count*(r.shortBreakSeconds.toLong()-r.specialBreakSeconds)).coerceAtLeast(0)/60+1
        if(slots>budget)return false
        if(r.placement.automatic&&count>0&&count>budget/slots/count)return false
        return true
    }
    internal fun nominal(r:SessionRules,budget:Long):ScheduleCandidate? =
        if(nominalBudget(r,budget))ScheduleEngine().generate(r)else null
    internal fun exactNominal(r:SessionRules,budget:Long):ScheduleCandidate? {
        if(!nominalBudget(r,budget))return null
        return ExactD142Template33().generate(r)
    }
    fun consent(r:SessionRules,p:List<SchedulePhase>)=NativeBoundaryAdapter.consentPhases(r,p)
    fun requirements(report:C.Report,modeDeviation:Boolean)=Requirements(
        Collections.unmodifiableMap(report.risk.filter{it.state=="NEW_OR_INCREASED"||it.state=="RETAINED_UNVERIFIED"}.associate{it.id to it.after}),
        Collections.unmodifiableSet(report.structure.filter{it.state!="UNCHANGED_APPROVED"}.map{it.relation}.toSet()),modeDeviation)
    fun preview(input:SessionRules,q:Request):Preview = previewInternal(input,q,false,false)
    // Research adapter entry after Stage33 owner approval. The only caller
    // authorizing exact Summary is the validated D142 Apply transaction.
    internal fun precisePreview(input:SessionRules,q:Request,exactSummary:Boolean=false,scope:atelier.research.unified.ExactExposure33?=null,topologyWinners:Boolean=false,profileWinners:Boolean=false):Preview =
        previewInternal(input,q,true,exactSummary,scope,topologyWinners,profileWinners)
    private fun previewInternal(input:SessionRules,q:Request,preciseEven:Boolean,exactSummary:Boolean,scope:atelier.research.unified.ExactExposure33?=null,topologyWinners:Boolean=false,profileWinners:Boolean=false):Preview {
        val r=freeze(input);val issues=inputIssuesInternal(r,q,exactSummary)
        if(issues.isNotEmpty())return Preview("DRAFT_REVIEW",r,q,emptyList(),issues)
        if(r.tailPoseExtensionSeconds>0)return Preview("D142_EXPLICIT_RESOLUTION_REQUIRED",r,q,emptyList())
        // Exact budget checks before allocating fixed blocks. Distinguish a
        // mathematically impossible prefix from a resource-limited search.
        val shared=r.cycleStart==CycleStart.BREAK_FIRST&&r.openingGroups.lastOrNull()?.breakAfterSeconds==r.shortBreakSeconds
        var opening=0L;var blocks=0L
        for((i,g) in r.openingGroups.withIndex()){
            val work=g.count.toLong()*g.poseSeconds+(g.count-1L)*r.preparationSeconds
            val rest=if(shared&&i==r.openingGroups.lastIndex)0L else (g.breakAfterSeconds?:0).toLong()
            if(work>r.workSeconds.toLong()-opening||rest>r.workSeconds.toLong()-opening-work)
                return Preview("NO_WITNESS_FIXED_PREFIX",r,q,emptyList())
            opening+=work+rest
            blocks+=g.count.toLong()+(if(r.preparationSeconds>0)g.count-1L else 0L)+(if(rest>0)1 else 0)
        }
        if(blocks>=q.budget)return Preview("SEARCH_LIMIT",r,q,emptyList(),nodes=0)
        val h=prefix(r);check(h.elapsed==opening)
        val lead=if(h.leading)1L else 0L;val remaining=r.workSeconds.toLong()-h.elapsed
        val premium=r.specialBreakCount.toLong()*(r.specialBreakSeconds.toLong()-r.shortBreakSeconds)
        val maxCount=(remaining+r.shortBreakSeconds*(1L-lead)-premium)/(60L+r.shortBreakSeconds)
        val minCount=maxOf(1L,r.specialBreakCount+1L-lead)
        // D142 metadata is the *native nominal pattern's* typed gap, not
        // proof that the new count/slot space has no lawful witness.
        val comparator=if(exactSummary) null else nominal(r,q.budget-blocks)
        val gap=comparator?.tailBreakRemainder
        if(maxCount<minCount||r.specialBreakCount.toLong()>maxCount-1+lead)
            return Preview("NO_WITNESS_IN_DOMAIN",r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null)
        if(r.specialBreakCount.toLong()>=q.budget-blocks||maxCount>Int.MAX_VALUE/2L)
            return Preview("SEARCH_LIMIT",r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null)
        val prefix=h.phases.map{v->
            U.Phase(v.id,C.Kind.valueOf(v.kind.name),v.durationSeconds.toLong(),
                source=if(v.poseSource==PoseSource.OPENING)C.Source.OPENING else C.Source.NONE,modeAdjustable=false)
        }
        val foot=if(r.summarySeconds==0)emptyList()else listOf(U.Phase("editor-summary",C.Kind.SUMMARY,r.summarySeconds.toLong(),modeAdjustable=false))
        val genuine=r.specialBreakSeconds>r.shortBreakSeconds
        // On initial, even short/equal automatic replacements are placed
        // by ordered gross positions. Runtime does not get that permission.
        if(r.placement.automatic&&!genuine&&r.specialBreakCount>0&&maxCount>q.budget-blocks)
            return Preview("SEARCH_LIMIT",r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null)
        val autoSlots=if(r.placement.automatic&&!genuine&&r.specialBreakCount>0)
            ((1-lead).toInt() until maxCount.toInt()).toSet() else null
        val manual=r.placement.breakOrdinals.sorted()
        val specials=(1..r.specialBreakCount).map{i->
            val allowed=if(r.placement.automatic)autoSlots else setOf(manual[i-1]-lead.toInt())
            D.Special("editor-special-$i",r.specialBreakSeconds.toLong(),genuine,i,allowed)
        }
        val domain=D.generate(D.Request(r.totalSeconds.toLong(),r.shortBreakSeconds.toLong(),prefix,foot,specials,
            emptyMap(),emptyMap(),{i->"editor-pose-$i"},{i->"editor-rest-$i"},q.budget-blocks,h.leading))
        if(domain.status!="COMPLETE"||domain.steps>=q.budget-blocks)
            return Preview("SEARCH_LIMIT",r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null,nodes=blocks+domain.steps)
        // New Editor requires regular work after explicit final group break.
        // Custom is the explicit last-pair selection, never a one-pose ratio.
        val layouts=domain.topologies.filter{t->
            val count=t.phases.count{it.source==C.Source.REGULAR}
            count>=if(q.mode==U.Mode.CUSTOM)2 else 1
        }
        if(layouts.isEmpty())return Preview("NO_WITNESS_IN_DOMAIN",r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null,nodes=blocks+domain.steps)
        val solved=U.solve(U.Context(r.totalSeconds.toLong(),r.poseSeconds.toLong(),q.mode,
            grossTotal=r.workSeconds.toLong(),totalOrdinals=r.specialBreakCount,runtime=false,policy=q.policy,
            budget=q.budget-blocks-domain.steps,editorMinuteGrid=!(preciseEven&&q.mode==U.Mode.EVEN),editorCustomFirst=q.customFirstSeconds?.toLong()),
            layouts,emptyList(),q.risk,q.structure,exactScope=scope,topologyWinners=topologyWinners,profileWinners=profileWinners)
        if(solved.status!="COMPLETE")return Preview(solved.status,r,q,emptyList(),nominalGap=gap,nominalCompared=comparator!=null,nodes=blocks+domain.steps+solved.nodes)
        val byId=h.phases.associateBy{it.id}
        val points=solved.points.mapNotNull{v->v.plan?.let{plan->
            var now=0;var pose=0;var slot=0
            val phases=plan.phases.map{p->
                val kind=PhaseKind.valueOf(p.kind.name);val end=Math.addExact(now,p.seconds.toInt())
                val fixed=byId[p.id];val source=when(p.source){C.Source.OPENING->PoseSource.OPENING;C.Source.REGULAR->PoseSource.REGULAR;else->null}
                SchedulePhase(p.id,kind,now,end,if(kind==PhaseKind.POSE)++pose else null,source,fixed?.openingGroupId,
                    if(kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&fixed?.openingGroupId==null)++slot else null).also{now=end}
            }
            check(phases.take(h.phases.size)==h.phases&&now==r.totalSeconds)
            val audit=NativeTopology31.audit(if(r.specialBreakCount==0)r.copy(placement=SpecialBreakPlacement())else r,phases);check(audit.matches){audit.issues.toString()}
            val report=C.compare(emptyList(),consent(r,phases),r.poseSeconds.toLong(),emptyMap(),emptySet())
            check(report==plan.report)
            Point(v.stratum,frozen(phases),plan.score,report,requirements(report,plan.score.loss.signum()!=0))
        }}
        return Preview(if(points.isEmpty())"NO_WITNESS_IN_TIER" else "READY",r,q,frozen(points),nominalGap=gap,nominalCompared=comparator!=null,
            nodes=blocks+domain.steps+solved.nodes)
    }
}
