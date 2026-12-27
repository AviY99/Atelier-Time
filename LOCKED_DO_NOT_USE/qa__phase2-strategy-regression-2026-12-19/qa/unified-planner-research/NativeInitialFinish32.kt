package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.AlternatingDomain as D
import atelier.research.unified.UnifiedSearch as U
import java.util.Collections

/** D141/H13 initial finish research preview. No observed work, no mutation of
 * a saved revision. Exact millisecond deadline is separate from whole-second
 * timeline. No cross-count ranking or live clock/start commit here. */
object NativeInitialFinish32 {
    data class Request(val nowMs:Long,val targetMs:Long,val risk:U.Risk=U.Risk.ANY,
        val structure:U.Structure=U.Structure.ANY,val policy:U.Policy=U.Policy.MODE,val budget:Long=500_000)
    data class Point(val stratum:U.Stratum,val phases:List<SchedulePhase>,val score:U.Score?,
        val report:C.Report,val required:NativeEditor32.Requirements,val ledger:NativeIdentityLedger31.Ledger)
    data class Preview(val status:String,val requested:Request,val seconds:Int?,val correction:Int?,
        val sourceSignature:String,val points:List<Point>,val nodes:Long=0)
    private fun regular(p:SchedulePhase)=p.kind==PhaseKind.POSE&&p.poseSource==PoseSource.REGULAR
    private fun slot(p:SchedulePhase)=p.openingGroupId==null&&p.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)
    private fun fixed(p:SchedulePhase)=p.openingGroupId!=null||p.poseSource==PoseSource.OPENING||p.kind==PhaseKind.PREPARATION
    private fun <T> freeze(p:List<T>)=Collections.unmodifiableList(ArrayList(p))
    private fun phase(p:SchedulePhase,r:SessionRules)=U.Phase(p.id,C.Kind.valueOf(p.kind.name),p.durationSeconds.toLong(),
        source=when(p.poseSource){PoseSource.OPENING->C.Source.OPENING;PoseSource.REGULAR->C.Source.REGULAR;else->C.Source.NONE},
        genuine=p.kind==PhaseKind.SPECIAL_BREAK&&r.specialBreakSeconds>r.shortBreakSeconds,modeAdjustable=false)
    fun preview(session:ApprovedSession,q:Request):Preview=previewInternal(session,q,null)
    internal fun scopedPreview(session:ApprovedSession,q:Request,scope:atelier.research.unified.ExactExposure33,topologyWinners:Boolean=false,profileWinners:Boolean=false):Preview=
        previewInternal(session,q,scope,topologyWinners,profileWinners)
    private fun previewInternal(session:ApprovedSession,q:Request,scope:atelier.research.unified.ExactExposure33?,topologyWinners:Boolean=false,profileWinners:Boolean=false):Preview {
        val r=session.rules;val before=freeze(session.phases);val signature=PresetCatalog.signature(session)
        fun result(status:String,seconds:Int?=null,correction:Int?=null,points:List<Point> = emptyList(),nodes:Long=0)=
            Preview(status,q,seconds,correction,signature,freeze(points),nodes)
        val delta=runCatching{Math.subtractExact(q.targetMs,q.nowMs)}.getOrNull()?:return result("FINISH_RANGE")
        if(delta<=0)return result("FINISH_NOT_FUTURE")
        val sec=delta/1000L
        if(sec !in 1L..Int.MAX_VALUE.toLong()||sec>2L*r.totalSeconds)return result("FINISH_RANGE")
        val total=sec.toInt();val correction=r.totalSeconds-total
        val old=NativeEditor32.consent(r,before)
        // ApprovedSession is the immutable, previously approved input. Its
        // exact grandfathered A/B relations and existing risk are not new consent.
        val risk=C.exposure(old);val relations=C.relations(old,r.poseSeconds.toLong()).values.toSet()
        if(correction==0){
            val ledger=NativeIdentityCheckpoint31.initial(before,before)?:return result("IDENTITY_REVIEW",total,correction)
            val report=C.compare(old,old,r.poseSeconds.toLong(),risk,relations)
            return result("UNCHANGED_APPROVED",total,0,listOf(Point(
                U.Stratum(before.count(::regular),before.filter{it.kind==PhaseKind.POSE}.sumOf{it.durationSeconds.toLong()}),
                before,null,report,NativeEditor32.requirements(report,false),ledger)))
        }
        val pair=before.indices.filter{regular(before[it])}.takeLast(2)
        if(pair.size!=2||pair[1]!=pair[0]+2||!slot(before[pair[0]+1]))return result("LEGACY_CHANGED_FINISH_NO_PAIR",total,correction)
        if(q.budget<=0||q.policy==U.Policy.BAND)return result("RESEARCH_POLICY_REVIEW",total,correction)
        val auditRules=if(r.specialBreakCount==0)r.copy(placement=SpecialBreakPlacement())else r
        if(!NativeTopology31.audit(auditRules,before).matches)return result("SOURCE_TOPOLOGY_REVIEW",total,correction)
        val prefix=before.takeWhile(::fixed);val summary=before.takeLastWhile{it.kind==PhaseKind.SUMMARY}
        val oldSlots=before.filter(::slot);val oldRegular=before.filter(::regular)
        val leading=before.getOrNull(prefix.size)?.let(::slot)==true
        val lead=if(leading)1 else 0
        val genuine=r.specialBreakSeconds>r.shortBreakSeconds
        val specials=oldSlots.filter{it.kind==PhaseKind.SPECIAL_BREAK}.mapIndexed{i,p->
            D.Special(p.id,p.durationSeconds.toLong(),genuine,i+1,
                if(r.placement.automatic&&genuine)null else setOf(p.breakOrdinal!!-lead))
        }
        // Generate fresh placeholder IDs outside the old namespace. Map
        // pre-existing regular and ordinary-rest identities before scoring,
        // so risk/structure are based on the exact candidate presented.
        val oldIds=before.map{it.id}.toHashSet()
        var tag="initial32-"
        while(oldIds.any{it.startsWith(tag)})tag+="x"
        val domain=D.generate(D.Request(sec,r.shortBreakSeconds.toLong(),prefix.map{phase(it,r)},summary.map{phase(it,r)},
            specials,emptyMap(),emptyMap(),{i->"${tag}pose-$i"},{i->"${tag}rest-$i"},q.budget,leading))
        if(domain.status!="COMPLETE"||domain.steps>=q.budget)return result("SEARCH_LIMIT",total,correction,nodes=domain.steps)
        val mode=when(session.selectedChoice?.mode){
            FinalPoseMode.CUSTOM_SPLIT->U.Mode.CUSTOM
            FinalPoseMode.REMAINDER->U.Mode.REMAINDER
            else->U.Mode.EVEN
        }
        val layouts=domain.topologies.mapNotNull{t->
            val n=t.phases.count{it.source==C.Source.REGULAR}
            if(n==0||mode==U.Mode.CUSTOM&&n<2)return@mapNotNull null
            var i=0;var ordinal=0
            val phases=t.phases.map{p->
                when{
                    p.source==C.Source.REGULAR->{
                        i++
                        // Retain original final pair when present (native
                        // runtime references these IDs); reuse untouched
                        // leading ordinals, allocate new IDs only for growth.
                        val old=when{
                            i==n->oldRegular.last()
                            i==n-1->oldRegular[oldRegular.lastIndex-1]
                            i<=oldRegular.size-2->oldRegular[i-1]
                            else->null
                        }
                        if(old==null)p else p.copy(id=old.id)
                    }
                    p.kind==C.Kind.SPECIAL_BREAK-> {ordinal++;p}
                    p.kind==C.Kind.SHORT_BREAK&&p.id.startsWith(tag)->{
                        ordinal++
                        val old=oldSlots.getOrNull(ordinal-1)?.takeIf{it.kind==PhaseKind.SHORT_BREAK}
                        if(old==null)p else p.copy(id=old.id)
                    }
                    else->p
                }
            }
            check(phases.map{it.id}.distinct().size==phases.size)
            t.copy(phases=phases)
        }
        if(layouts.isEmpty())return result("NO_WITNESS_IN_DOMAIN",total,correction,nodes=domain.steps)
        val numerator=if(mode==U.Mode.CUSTOM)before[pair[0]].durationSeconds.toLong() else 1
        val denominator=if(mode==U.Mode.CUSTOM)numerator+before[pair[1]].durationSeconds else 2
        val solved=U.solve(U.Context(sec,r.poseSeconds.toLong(),mode,numerator,denominator,
            grossTotal=sec-r.summarySeconds,totalOrdinals=specials.size,runtime=true,policy=q.policy,
            budget=q.budget-domain.steps),layouts,old,q.risk,q.structure,risk,relations,exactScope=scope,topologyWinners=topologyWinners,profileWinners=profileWinners)
        if(solved.status!="COMPLETE")return result(solved.status,total,correction,nodes=domain.steps+solved.nodes)
        val oldById=before.associateBy{it.id}
        val points=solved.points.mapNotNull{v->v.plan?.let{plan->
            var cursor=0;var pose=0;var ordinal=0
            val phases=freeze(plan.phases.map{p->
                val k=PhaseKind.valueOf(p.kind.name);val end=Math.addExact(cursor,p.seconds.toInt())
                val source=when(p.source){C.Source.OPENING->PoseSource.OPENING;C.Source.REGULAR->PoseSource.REGULAR;else->null}
                val group=oldById[p.id]?.openingGroupId
                SchedulePhase(p.id,k,cursor,end,if(k==PhaseKind.POSE)++pose else null,source,group,
                    if(group==null&&k in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK))++ordinal else null).also{cursor=end}
            })
            check(prefix==phases.take(prefix.size)&&cursor==total)
            check(NativeTopology31.audit(auditRules,phases,total).matches)
            check(summary.map{it.id to it.durationSeconds}==phases.filter{it.kind==PhaseKind.SUMMARY}.map{it.id to it.durationSeconds})
            val ledger=NativeIdentityCheckpoint31.initial(before,phases)?:error("Identity projection failed")
            val report=C.compare(old,NativeEditor32.consent(r,phases),r.poseSeconds.toLong(),risk,relations)
            check(report==plan.report)
            Point(v.stratum,phases,plan.score,report,NativeEditor32.requirements(report,plan.score.loss.signum()!=0),ledger)
        }}
        return result(if(points.isEmpty())"NO_WITNESS_IN_TIER" else "READY",total,correction,points,domain.steps+solved.nodes)
    }
}
