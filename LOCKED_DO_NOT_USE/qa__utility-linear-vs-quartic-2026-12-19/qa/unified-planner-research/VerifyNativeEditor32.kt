package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.unified.UnifiedSearch as U
import atelier.research.nativebridge.NativeEditor32 as E
import atelier.research.nativebridge.NativeEditorRecovery32 as R

fun main(){
    var checks=0;var joint=0;var legacy=0;var recovery=0;var exactCounts=0
    fun ck(v:Boolean,msg:String=""){checks++;check(v){msg}}
    fun base(total:Int=28,pose:Int=14,rest:Int=1)=SessionRules("e32","Editor32",total*60,
        poseSeconds=pose*60,shortBreakSeconds=rest*60,specialBreakSeconds=5*60)
    // Independent count bound from the fixed blocks and every required break.
    // Check all counts and exact coverage, including short/equal replacements.
    for(start in CycleStart.entries)for(last in listOf(null,1,2))for(special in listOf(0,1,2))for(length in listOf(1,2,4))for(auto in listOf(false,true)){
        val r=base(12,4,2).copy(summarySeconds=60,cycleStart=start,
            openingGroups=if(last==null)emptyList()else listOf(OpeningPoseGroup("g",2,60,last*60)),
            preparationSeconds=if(last==null)0 else 10,specialBreakCount=special,specialBreakSeconds=length*60,
            placement=if(auto||special==0)SpecialBreakPlacement()else SpecialBreakPlacement.manual((1..special).toList()))
        val p=E.preview(r,E.Request(budget=500_000))
        val shared=last==2&&start==CycleStart.BREAK_FIRST
        val lead=start==CycleStart.BREAK_FIRST&&(last==null||shared)
        val prefix=if(last==null)0 else 130+if(shared)0 else last*60
        val expected=(1..11).filter{n->
            val slots=n-1+if(lead)1 else 0
            slots>=special&&r.workSeconds-prefix-(slots-special)*120-special*length*60>=60*n
        }.toSet()
        ck(p.status in listOf("READY","NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER"),"$r: ${p.status} ${p.issues}")
        ck(p.points.map{it.stratum.count}.toSet()==expected,"$r expected=$expected got=${p.points.map{it.stratum}}")
        exactCounts+=expected.size
        for(point in p.points){
            val v=point.phases
            ck(NativeTopology31.audit(r,v).matches)
            ck(v.last().endSeconds==r.totalSeconds)
            val poses=v.filter{it.poseSource==PoseSource.REGULAR}
            ck(poses.dropLast(1).all{it.durationSeconds%60==0})
            ck(v.count{it.kind==PhaseKind.PREPARATION}==if(last==null)0 else 1)
            ck(point.report==C.compare(emptyList(),E.consent(r,v),r.poseSeconds.toLong(),emptyMap(),emptySet()))
            joint++
        }
    }
    // The old Editor's shorter nominal pattern does not cap the joint domain.
    val grid=base().copy(summarySeconds=0)
    val even=E.preview(grid,E.Request())
    ck(even.status=="READY")
    val two=even.points.single{it.stratum.count==2}
    ck(two.phases.filter{it.kind==PhaseKind.POSE}.map{it.durationSeconds}==listOf(780,840))
    ck(two.report.structure.single().relation.key.type=='B')
    ck(two.required.relations.size==1)
    val custom=E.preview(grid,E.Request(U.Mode.CUSTOM,600))
    ck(custom.status=="READY")
    ck(custom.points.single{it.stratum.count==2}.phases.filter{it.kind==PhaseKind.POSE}.map{it.durationSeconds}==listOf(600,1020))
    ck(custom.points.none{it.stratum.count==1})
    ck(E.preview(grid,E.Request(budget=1)).status=="SEARCH_LIMIT")
    // Real frozen legacy catalog, old 13/14 and preparations 0/5, exact signatures,
    // old consent stays on the old revision; new approval requires fresh C03.
    var state=PresetCollection();var writes=0
    val store=object:PresetStore{override fun read()=state;override fun write(value:PresetCollection){writes++;state=value}}
    var next=0
    val catalog=PresetCatalog(store,newId={"legacy-${++next}"})
    val engine=ScheduleEngine()
    for(prep in listOf(0,5)){
        val rules=if(prep==0)grid else base(50,14,5).copy(openingGroups=listOf(OpeningPoseGroup("g",2,60,300)),preparationSeconds=prep)
        val first=engine.generate(rules);val choice=if(first.needsFinalPoseChoice)if(first.canSplitFinalTwo)FinalPoseChoice.even()else FinalPoseChoice.remainder()else null
        val approved=engine.approve(engine.generate(rules,choice),true)
        val recorded=catalog.save(approved,"old-$prep")
        val old=R.openLegacy(store,recorded.id)
        ck(old.session.phases==approved.phases&&old.signature==recorded.timelineSignature)
        ck(old.preserved.structure.all{it.state=="UNCHANGED_APPROVED"})
        ck(old.preserved.risk.all{it.state=="RETAINED_APPROVED"})
        legacy++
    }
    ck(writes==2)
    val tx=R.Transaction(grid)
    val p=tx.select(E.Request(),two.stratum)!!
    ck(tx.acknowledge(p,p.required.copy(relations=emptySet()))==null)
    val receipt=tx.acknowledge(p,p.required)!!
    tx.edit(grid)
    ck(tx.save(p,receipt)==null)
    val p2=tx.select(E.Request(),two.stratum)!!;val confirmed=tx.acknowledge(p2,p2.required)!!
    val revision=tx.save(p2,confirmed)!!
    ck(revision.approved.phases==p2.phases&&revision.signature==PresetCatalog.signature(revision.approved))
    ck(tx.save(p2,confirmed)==null&&writes==2)
    // Fresh valid prep=10 with seven one-minute opening poses gives exactly
    // one minute internal preparation; nominal terminal gaps 1..5 minutes.
    fun reported(remainder:Int,auto:Boolean)=SessionRules("d142","d142",(184+remainder)*60,
        summarySeconds=900,openingGroups=listOf(OpeningPoseGroup("g",7,60,300)),
        poseSeconds=1500,shortBreakSeconds=300,specialBreakSeconds=900,specialBreakCount=1,
        placement=if(auto)SpecialBreakPlacement()else SpecialBreakPlacement.manual(listOf(3)),preparationSeconds=10)
    // 8min opening work + 5min rest + 5*25 + (3*5+15) = 168min work; 183min total.
    for(auto in listOf(false,true))for(rem in 1..5){
        val r=reported(rem,auto).copy(totalSeconds=(183+rem)*60)
        val t=R.Transaction(r);val review=t.inspect()
        ck(review.gap?.remainingSeconds==rem*60,"gap ${review.gap} rem=$rem")
        ck(review.recommendation?.newSeconds==300+rem*60)
        ck(review.options.single{it.choice==R.Choice.FINAL_SESSION}.status=="READY")
        ck(review.options.single{it.choice==R.Choice.SUMMARY}.status=="READY")
        ck(t.selectAppliedExtension()==null)
        ck(t.apply(R.Choice.FINAL_SESSION))
        val extension=t.selectAppliedExtension()!!
        ck(extension.phases.last{it.kind==PhaseKind.POSE}.durationSeconds==1500+rem*60)
        ck(extension.required.risk.isNotEmpty())
        ck(t.acknowledge(extension,extension.required.copy(risk=emptyMap()))==null)
        val a=t.acknowledge(extension,extension.required)!!
        val saved=t.save(extension,a)!!
        ck(saved.approved.acknowledgedWarnings.any{it.code=="rest_25_5"})
        ck(saved.approved.phases.count{it.kind==PhaseKind.SPECIAL_BREAK}==1)
        val summaryTx=R.Transaction(r);ck(summaryTx.apply(R.Choice.SUMMARY))
        ck(summaryTx.rules.summarySeconds==900+rem*60&&summaryTx.rules.totalSeconds==r.totalSeconds)
        val edit=R.Transaction(r);ck(edit.apply(R.Choice.EDITOR)&&edit.rules==r)
        recovery++
    }
    // Required manual special at terminal may not be silently dropped.
    val blocked=base(36,10,5).copy(specialBreakCount=1,specialBreakSeconds=900,placement=SpecialBreakPlacement.manual(listOf(2)))
    val b=R.review(blocked);ck(b.gap?.attemptedSpecial==true)
    ck(b.options.filter{it.choice!=R.Choice.EDITOR}.all{it.status=="NOMINAL_TEMPLATE_UNAVAILABLE"})
    // The unified domain can still fit that required manual special.
    val alternative=E.preview(blocked,E.Request())
    ck(alternative.status=="READY"&&alternative.points.all{it.phases.any{p->p.breakOrdinal==2&&p.kind==PhaseKind.SPECIAL_BREAK}})
    val seconds=reported(1,false).copy(totalSeconds=184*60,openingGroups=listOf(OpeningPoseGroup("g",6,60,300)))
    val nonMinute=R.review(seconds)
    ck(nonMinute.status=="NON_MINUTE_RESIDUAL_REVIEW","$nonMinute")
    ck(nonMinute.options.filter{it.choice!=R.Choice.EDITOR}.all{it.status=="EXACT_MINUTE_FIELD_REVIEW"})
    println("editor_joint_points=$joint count_oracle=$exactCounts preserved_legacy=$legacy d142_explicit_cases=$recovery assertions=$checks")
}
