package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeEditor32 as Old
import atelier.research.nativebridge.NativeEditor33 as E
import atelier.research.nativebridge.NativeEditorRecovery32 as R
import atelier.research.consent.ScopedConsent as C

fun main(){
    var checks=0;var exact=0
    fun ck(v:Boolean,m:String=""){checks++;check(v){m}}
    fun base(total:Int=28,pose:Int=14,rest:Int=1)=SessionRules("precision33","Editor33",total*60,
        poseSeconds=pose*60,shortBreakSeconds=rest*60,specialBreakSeconds=5*60)
    val r=base()
    val old=Old.preview(r,Old.Request())
    val next=E.preview(r,Old.Request())
    ck(old.status=="READY"&&next.status=="READY")
    val two=next.points.single{it.stratum.count==2}
    fun poses(p:List<SchedulePhase>)=p.filter{it.poseSource==PoseSource.REGULAR}.map{it.durationSeconds}
    ck(poses(old.points.single{it.stratum.count==2}.phases)==listOf(780,840))
    ck(poses(two.phases)==listOf(810,810),"precise Even ${poses(two.phases)}")
    ck(two.report==C.compare(emptyList(),Old.consent(r,two.phases),r.poseSeconds.toLong(),emptyMap(),emptySet()))
    ck(two.report.structure.none{it.relation.key.type=='B'})
    val custom=E.preview(r,Old.Request(U.Mode.CUSTOM,600))
    ck(custom.status=="READY"&&poses(custom.points.single{it.stratum.count==2}.phases)==listOf(600,1020))
    ck(E.preview(r,Old.Request(U.Mode.CUSTOM,601)).status=="DRAFT_REVIEW")
    ck(E.preview(r.copy(summarySeconds=1),Old.Request()).status=="DRAFT_REVIEW")
    ck(E.preview(r.copy(tailPoseExtensionSeconds=1),Old.Request()).status=="DRAFT_REVIEW")
    ck(E.preview(r,Old.Request(budget=1)).status=="SEARCH_LIMIT")
    val tx=E.transaction(r);val p=tx.select(Old.Request(),two.stratum)!!
    ck(poses(p.phases)==listOf(810,810))
    val receipt=tx.acknowledge(p,p.required)!!;tx.edit(r);ck(tx.save(p,receipt)==null)
    val p2=tx.select(Old.Request(),two.stratum)!!;val a2=tx.acknowledge(p2,p2.required)!!
    val saved=tx.save(p2,a2)!!;ck(saved.approved.phases==p2.phases&&saved.signature==PresetCatalog.signature(saved.approved))
    ck(tx.save(p2,a2)==null)
    // D142 typed residual for valid fresh prep/opening and fixed/auto Special.
    fun fixture(total:Int,auto:Boolean)=SessionRules("d142-33","d142",total*60,
        summarySeconds=900,openingGroups=listOf(OpeningPoseGroup("g",6,60,300)),poseSeconds=1500,
        shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=1,
        placement=if(auto)SpecialBreakPlacement()else SpecialBreakPlacement.manual(listOf(3)),preparationSeconds=10)
    for(auto in listOf(false,true))for(total in 184..187){
        val rules=fixture(total,auto);val residual=130+(total-184)*60
        val review=E.review(rules)
        ck(review.gap?.remainingSeconds==residual,"gap ${review.gap} expected $residual")
        ck(review.status=="EXACT_RESIDUAL_REVIEW")
        for(choice in listOf(R.Choice.FINAL_SESSION,R.Choice.SUMMARY)){
            val option=review.options.single{it.choice==choice}
            ck(option.status=="READY","$choice ${option.status} $rules")
            val t=E.transaction(rules)
            ck(t.selectAppliedExtension()==null&&t.selectAppliedExactSummary()==null)
            ck(t.apply(choice))
            val shown=if(choice==R.Choice.FINAL_SESSION)t.selectAppliedExtension()!! else t.selectAppliedExactSummary()!!
            ck(shown.phases==option.phases&&shown.rules.totalSeconds==rules.totalSeconds)
            ck(shown.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)
            if(!auto)ck(shown.phases.single{it.kind==PhaseKind.SPECIAL_BREAK}.breakOrdinal==3)
            ck(shown.phases.last().endSeconds==rules.totalSeconds)
            ck(NativeTopology31.audit(shown.rules,shown.phases).matches)
            if(choice==R.Choice.FINAL_SESSION){
                ck(shown.rules.tailPoseExtensionSeconds==residual)
                ck(poses(shown.phases).last()==1500+residual)
                ck(shown.required.risk.isNotEmpty())
                ck(t.acknowledge(shown,shown.required.copy(risk=emptyMap()))==null)
            }else{
                ck(shown.rules.summarySeconds==900+residual)
                ck(shown.phases.last().durationSeconds==900+residual)
            }
            val applied=shown.rules;val approval=t.acknowledge(shown,shown.required)!!
            val saved=t.save(shown,approval)!!
            ck(saved.approved.phases==shown.phases&&saved.approved.rules==shown.rules)
            ck(t.save(shown,approval)==null)
            // Arbitrary exact field or same-value edit cannot reacquire Apply.
            t.edit(applied)
            ck(t.selectAppliedExtension()==null&&t.selectAppliedExactSummary()==null)
            ck(t.preview(Old.Request()).status=="DRAFT_REVIEW")
            exact++
        }
    }
    // Native blocked required terminal Special cannot be removed by D142.
    val blocked=base(36,10,5).copy(specialBreakCount=1,specialBreakSeconds=900,placement=SpecialBreakPlacement.manual(listOf(2)))
    ck(E.review(blocked).options.filter{it.choice!=R.Choice.EDITOR}.all{it.status=="NOMINAL_TEMPLATE_UNAVAILABLE"})
    println("native_editor_precision assertions=$checks explicit_exact_d142_options=$exact old_even_13_14_preserved=true fresh_even_13m30_equal=true")
}
