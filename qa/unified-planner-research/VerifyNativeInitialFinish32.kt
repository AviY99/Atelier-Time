package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeInitialFinish32 as F
import atelier.research.nativebridge.NativeEditor32 as E

fun main(){
    var checks=0;var points=0;var compared=0;var exact=0;var bounded=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    val engine=ScheduleEngine()
    val now=1_234_567L
    fun approved(r:SessionRules,mode:FinalPoseMode=FinalPoseMode.EVEN_SPLIT):ApprovedSession? {
        val draft=engine.generate(r)
        if(draft.hasBlockingIssues)return null
        val choice=if(!draft.needsFinalPoseChoice)null else if(!draft.canSplitFinalTwo)FinalPoseChoice.remainder()else when(mode){
            FinalPoseMode.EVEN_SPLIT->FinalPoseChoice.even()
            FinalPoseMode.REMAINDER->FinalPoseChoice.remainder()
            FinalPoseMode.CUSTOM_SPLIT->FinalPoseChoice.custom(120)
        }
        val final=engine.generate(r,choice)
        return if(final.hasBlockingIssues)null else engine.approve(final,true)
    }
    fun base(total:Int)=SessionRules("finish","finish",total*60,summarySeconds=60,poseSeconds=240,
        shortBreakSeconds=120,specialBreakSeconds=180)
    // Legacy opening-only, single regular, both modes; unchanged exact
    // approved plan must survive before any changed-finish pair requirement.
    for(r in listOf(base(5),base(6).copy(cycleStart=CycleStart.BREAK_FIRST,poseSeconds=180),
        base(5).copy(openingGroups=listOf(OpeningPoseGroup("legacy",2,120,null))))){
        val s=approved(r)!!
        val a=F.preview(s,F.Request(now,now+r.totalSeconds*1000L))
        ck(a.status=="UNCHANGED_APPROVED")
        ck(a.points.single().phases==s.phases)
        ck(a.points.single().required.risk.isEmpty()&&a.points.single().required.relations.isEmpty())
        ck(F.preview(s,F.Request(now,now+r.totalSeconds*1000L+1000)).status=="LEGACY_CHANGED_FINISH_NO_PAIR")
        exact++
    }
    // Minute-rounded old even 13/14 retains approval when unchanged.
    val old=approved(base(28).copy(summarySeconds=0,poseSeconds=840,shortBreakSeconds=60))!!
    ck(old.phases.filter{it.kind==PhaseKind.POSE}.map{it.durationSeconds}==listOf(780,840))
    val unchanged=F.preview(old,F.Request(now,now+old.rules.totalSeconds*1000L+999))
    ck(unchanged.status=="UNCHANGED_APPROVED"&&unchanged.points.single().phases==old.phases)
    ck(unchanged.points.single().report.structure.single().state=="UNCHANGED_APPROVED")
    val signature=PresetCatalog.signature(old)
    ck(F.preview(old,F.Request(now,now)).status=="FINISH_NOT_FUTURE")
    ck(F.preview(old,F.Request(now,now-1)).status=="FINISH_NOT_FUTURE")
    ck(F.preview(old,F.Request(Long.MIN_VALUE,Long.MAX_VALUE)).status=="FINISH_RANGE")
    ck(F.preview(old,F.Request(now,now+old.rules.totalSeconds*2000L+1000)).status=="FINISH_RANGE")
    ck(F.preview(old,F.Request(now,now+old.rules.totalSeconds*1000L+1000,budget=1)).status=="SEARCH_LIMIT")
    ck(PresetCatalog.signature(old)==signature)
    for(start in CycleStart.entries)for(last in listOf(null,1,2))for(special in listOf(0,1))for(length in listOf(1,2,3))for(auto in listOf(false,true))for(mode in FinalPoseMode.entries){
        // Select native-valid fixtures only; the new planner is tested on
        // all count strata of each approved fixture, not just native winner.
        val r=base(20).copy(cycleStart=start,openingGroups=if(last==null)emptyList()else listOf(OpeningPoseGroup("g",2,60,last*60)),
            preparationSeconds=if(last==null)0 else 5,specialBreakCount=special,specialBreakSeconds=length*60,
            placement=if(auto||special==0)SpecialBreakPlacement()else SpecialBreakPlacement.manual(listOf(1)))
        val s=(20..26).firstNotNullOfOrNull{approved(r.copy(totalSeconds=it*60),mode)}?:continue
        val oldPlan=s.phases;val sig=PresetCatalog.signature(s)
        val oldSlots=oldPlan.filter{it.breakOrdinal!=null};val lead=oldPlan.firstOrNull{it.openingGroupId==null}?.breakOrdinal!=null
        val fixed=oldPlan.takeWhile{it.openingGroupId!=null||it.poseSource==PoseSource.OPENING||it.kind==PhaseKind.PREPARATION}
        val fixedSeconds=fixed.sumOf{it.durationSeconds}
        for(diff in listOf(-241,217)){
            val total=s.rules.totalSeconds+diff
            val q=F.Request(now,now+total*1000L+777)
            val p=F.preview(s,q)
            ck(p.status in listOf("READY","NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER"),"${p.status} $r $mode")
            ck(p.seconds==total&&p.correction==-diff&&p.requested.targetMs==q.targetMs)
            val expected=(1..total/60).filter{n->
                val slots=n-1+if(lead)1 else 0
                val fixedSpecial=oldSlots.filter{it.kind==PhaseKind.SPECIAL_BREAK&&(!auto||length<=2)}
                slots>=special&&fixedSpecial.all{it.breakOrdinal!!<=slots}&&
                    total-s.rules.summarySeconds-fixedSeconds-(slots-special)*120-special*length*60>=n*60&&
                    (s.selectedChoice?.mode!=FinalPoseMode.CUSTOM_SPLIT||n>=2)
            }.toSet()
            ck(p.points.map{it.stratum.count}.toSet()==expected,"expected=$expected actual=${p.points.map{it.stratum}} $r")
            for(v in p.points){
                val actual=v.phases;ck(actual.take(fixed.size)==fixed)
                ck(NativeTopology31.audit(s.rules,actual,total).matches)
                ck(actual.last().endSeconds==total&&actual.last().durationSeconds==s.rules.summarySeconds)
                ck(actual.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}==oldSlots.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id})
                if(!auto||length<=2)ck(actual.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.breakOrdinal}==oldSlots.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.breakOrdinal})
                val oldC=E.consent(s.rules,oldPlan)
                ck(v.report==C.compare(oldC,E.consent(s.rules,actual),s.rules.poseSeconds.toLong(),C.exposure(oldC),C.relations(oldC,s.rules.poseSeconds.toLong()).values.toSet()))
                ck(v.ledger.active.keys==actual.map{it.id}.toSet())
                ck(v.ledger.issued.keys.containsAll(oldPlan.map{it.id}))
                points++
            }
            ck(sig==PresetCatalog.signature(s)&&oldPlan==s.phases)
            // Frozen RunEndTimePlanner is a comparator, not a domain cap.
            val native=runCatching{RunEndTimePlanner.plan(s,now,q.targetMs)}.getOrNull()
            if(native!=null){ck(native.adjustedDurationSeconds==total&&native.targetEndEpochMs==q.targetMs);compared++}
            bounded++
        }
    }
    ck(points>0&&bounded>0&&compared>0)
    println("initial_finish_requests=$bounded joint_points=$points frozen_comparator_success=$compared legacy_exact=$exact assertions=$checks")
}
