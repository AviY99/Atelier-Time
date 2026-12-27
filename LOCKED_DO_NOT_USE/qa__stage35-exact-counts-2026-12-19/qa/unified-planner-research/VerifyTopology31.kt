package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeTopology31 as T

/** Actual frozen D168 ScheduleEngine for initial fixtures; synthetic candidate
 * edits for projection tests, explicitly NOT native timer action executions. */
fun main(){
    var assertions=0;var generated=0;var invalid=0;var accepted=0;var projected=0
    var shared=0;var openingOnly=0;var manual=0;var short=0;var equal=0;var genuine=0
    var grows=0;var shrinks=0;var reentries=0;var resumes=0;var replays=0;var mutations=0;var moves=0
    val startCoverage=mutableMapOf<CycleStart,Int>();val prepCoverage=mutableMapOf<Int,Int>();val groupCoverage=mutableMapOf<String,Int>()
    val engine=ScheduleEngine()
    fun ck(b:Boolean,lazy:()->String={"failed"}){assertions++;check(b,lazy)}
    fun regular(v:SchedulePhase)=v.kind==PhaseKind.POSE&&v.poseSource==PoseSource.REGULAR
    fun retime(p:List<SchedulePhase>):List<SchedulePhase>{var s=0;return p.map{val e=s+it.durationSeconds;it.shifted(s,e).also{s=e}}}
    fun checkProjection(r:SessionRules,before:List<SchedulePhase>,raw:List<SchedulePhase>,action:T.Action,current:SchedulePhase,target:SchedulePhase,cursor:Long=current.startSeconds*1000L):List<SchedulePhase>{
        val result=T.project(r,before,raw,action,current.id,target.id,cursor,raw.last().endSeconds)
        ck(result.complete){"${r.id} $action ${result.issues}"}
        val p=result.phases!!;projected++
        ck(T.audit(r,p,p.last().endSeconds).matches)
        ck(p.map{it.copy(poseNumber=null,breakOrdinal=null)}==raw.map{it.copy(poseNumber=null,breakOrdinal=null)})
        ck(p.map{it.id}.distinct().size==p.size)
        ck(p.filter{it.kind==PhaseKind.POSE}.map{it.poseNumber}==(1..p.count{it.kind==PhaseKind.POSE}).toList())
        ck(p.filter{it.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&it.openingGroupId==null}.map{it.breakOrdinal}==(1..p.count{it.kind in listOf(PhaseKind.SHORT_BREAK,PhaseKind.SPECIAL_BREAK)&&it.openingGroupId==null}).toList())
        ck(result.identities.filter{it.origin==T.Origin.GENERATED}.map{it.id}.toSet()==p.map{it.id}.toSet()-before.map{it.id}.toSet())
        ck(result.identities.filter{it.origin==T.Origin.REMOVED}.map{it.id}.toSet()==before.map{it.id}.toSet()-p.map{it.id}.toSet())
        return p
    }
    fun exercise(r:SessionRules,groupLabel:String){
        generated++
        val first=engine.generate(r)
        if(first.hasBlockingIssues){invalid++;return}
        val selected=if(first.needsFinalPoseChoice)engine.generate(r,if(first.canSplitFinalTwo&&generated%2==0)FinalPoseChoice.even()else FinalPoseChoice.remainder())else first
        if(!selected.canApprove){invalid++;return}
        val p=engine.approve(selected,true).phases;accepted++
        val audit=T.audit(r,p)
        ck(audit.matches){"${r.id} $r ${audit.issues}"}
        ck(p.last().endSeconds==r.totalSeconds)
        startCoverage[r.cycleStart]=(startCoverage[r.cycleStart]?:0)+1
        prepCoverage[r.preparationSeconds]=(prepCoverage[r.preparationSeconds]?:0)+1
        groupCoverage[groupLabel]=(groupCoverage[groupLabel]?:0)+1
        if(audit.sharedOpeningSlot){shared++;val slot=p[audit.openingPhases];ck(slot.breakOrdinal==1&&slot.openingGroupId==null)}
        if(audit.regularPoses==0){openingOnly++;return}
        if(!r.placement.automatic&&r.specialBreakCount>0)manual++
        if(r.specialBreakCount>0)when{r.specialBreakSeconds<r.shortBreakSeconds->short++;r.specialBreakSeconds==r.shortBreakSeconds->equal++;else->genuine++}
        val last=p.indexOfLast(::regular);val head=p.take(last+1);val foot=p.drop(last+1)
        // Add a legal ordinary cycle using missing metadata, preserve all old IDs,
        // and keep the Summary fixed in duration, not in virtual start.
        if(last>=1){
            val raw=retime(head+listOf(SchedulePhase("new-rest",PhaseKind.SHORT_BREAK,0,r.shortBreakSeconds),SchedulePhase("new-pose",PhaseKind.POSE,0,60,poseSource=PoseSource.REGULAR))+foot)
            val normalized=checkProjection(r,p,raw,T.Action.NEXT,p[0],p[1]);grows++
            ck(normalized.single{it.id=="new-pose"}.poseNumber==p.count{it.kind==PhaseKind.POSE}+1)
            ck(normalized.single{it.id=="new-rest"}.breakOrdinal==audit.regularSlots+1)
            ck(normalized.take(2)==p.take(2))
            // Remove the generated, unentered ordinary pair; no reuse/renaming of retained IDs.
            val removed=checkProjection(r,normalized,p,T.Action.NEXT,normalized[0],normalized[1]);shrinks++
            ck(removed==p)
            // For a fresh Repeat-B regular attempt, change its full duration but preserve the replay target.
            val reentry=p.indices.firstOrNull{it>0&&it<last&&regular(p[it])&&p[it-1].kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)}
            if(reentry!=null){val v=p[reentry];val q=retime(p.map{if(it==v)it.copy(endSeconds=it.endSeconds+7)else it})
                val n=checkProjection(r,p,q,T.Action.REPEAT_LAST,v,p[reentry-1],v.startSeconds*1000L+2000);reentries++
                ck(n.single{it.id==v.id}.durationSeconds==v.durationSeconds+7)
                ck(n[reentry-1]==p[reentry-1])
            }
            val replay=p.indices.firstOrNull{it<last&&p[it].kind in listOf(PhaseKind.POSE,PhaseKind.SHORT_BREAK)}
            if(replay!=null){checkProjection(r,p,raw,T.Action.RESTART,p[replay],p[replay]);replays++}
            val final=p[last]
            if(final.durationSeconds>=61){val q=retime(p.map{if(it==final)it.copy(endSeconds=it.endSeconds-1)else it})
                val n=checkProjection(r,p,q,T.Action.RESUME,final,final,final.startSeconds*1000L+500);resumes++
                ck(n.single{it.id==final.id}.durationSeconds==final.durationSeconds-1)
            }
            // Swap an unentered genuine automatic Special with an ordinary slot.
            // The Special ID/length is preserved, slot ordinal changes; manual,
            // short/equal and Resume cases must instead remain diagnostic review.
            val sp=p.indices.firstOrNull{it>1&&p[it].kind==PhaseKind.SPECIAL_BREAK}
            val ordinary=p.indices.firstOrNull{it>1&&p[it].kind==PhaseKind.SHORT_BREAK&&p[it].openingGroupId==null}
            if(sp!=null&&ordinary!=null){val q=retime(p.toMutableList().apply{this[sp]=p[ordinary];this[ordinary]=p[sp]})
                val expected=r.placement.automatic&&r.specialBreakSeconds>r.shortBreakSeconds&&p.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}==q.filter{it.kind==PhaseKind.SPECIAL_BREAK}.map{it.id}
                val result=T.project(r,p,q,T.Action.NEXT,p[0].id,p[1].id,0,q.last().endSeconds)
                ck(result.complete==expected){"swap ${r.id}: $expected ${result.issues}"};mutations++
                if(expected){moves++;ck(result.phases!!.single{it.id==p[sp].id}.breakOrdinal==p[ordinary].breakOrdinal)}
                val resume=T.project(r,p,q,T.Action.RESUME,p[0].id,p[0].id,0,q.last().endSeconds)
                ck(!resume.complete);mutations++
            }
            val bad=raw.toMutableList().apply{this[0]=this[0].copy(id="changed-prefix")}
            ck(!T.project(r,p,bad,T.Action.NEXT,p[0].id,p[1].id,0,bad.last().endSeconds).complete);mutations++
            val duplicate=raw.toMutableList().apply{this[1]=this[1].copy(id=this[0].id)}
            ck(!T.project(r,p,duplicate,T.Action.NEXT,p[0].id,p[1].id,0,duplicate.last().endSeconds).complete);mutations++
            // Legacy/incomplete metadata must not be silently repaired in an observed prefix.
            val legacy=p.toMutableList().apply{this[0]=this[0].copy(poseNumber=if(this[0].kind==PhaseKind.POSE)null else 99)}
            ck(!T.project(r,legacy,legacy,T.Action.NEXT,legacy[0].id,legacy[1].id,0,legacy.last().endSeconds).complete);mutations++
        }
    }
    val groups=listOf("none" to emptyList(),"legacy" to listOf(OpeningPoseGroup("a",3,120)),
        "shared" to listOf(OpeningPoseGroup("a",3,120,300)),"different" to listOf(OpeningPoseGroup("a",2,180,180)),
        "multi" to listOf(OpeningPoseGroup("a",3,60,0),OpeningPoseGroup("b",2,120,120),OpeningPoseGroup("c",2,180,300)))
    for((label,g) in groups)for(prep in listOf(0,5,10))for(start in CycleStart.entries)
        for(special in listOf(180,300,900))for(count in 0..2)for(auto in listOf(true,false))
            for(total in listOf(60,80,100,120,150,180))for(pose in listOf(720,1500)){
                if(!auto&&count==0)continue
                val placement=if(auto)SpecialBreakPlacement()else SpecialBreakPlacement.manual((1..count).map{it*2-1})
                val r=SessionRules("fixture-$generated","Topology",total*60,if(total%3==0)300 else 0,g,pose,300,special,count,start,placement,preparationSeconds=prep)
                exercise(r,label)
            }
    for(prep in listOf(0,5,10))for(start in CycleStart.entries){
        val count=when(prep){0->2;5->13;else->7};val total=count*60+(count-1)*prep
        exercise(SessionRules("opening-only-$prep-$start","Legacy",total+60,60,listOf(OpeningPoseGroup("a",count,60)),720,cycleStart=start,preparationSeconds=prep),"opening-only")
    }
    ck(accepted>0&&openingOnly==6&&shared>0&&manual>0&&short>0&&equal>0&&genuine>0)
    ck(startCoverage.size==2&&prepCoverage.size==3&&groupCoverage.size==6)
    ck(grows>0&&shrinks>0&&reentries>0&&resumes>0&&replays>0&&moves>0)
    println("generated=$generated invalid_or_unresolved=$invalid approved_native=$accepted assertions=$assertions")
    println("start=$startCoverage prep=$prepCoverage group=$groupCoverage")
    println("shared=$shared opening_only=$openingOnly manual=$manual short=$short equal=$equal genuine=$genuine")
    println("projection_checks=$projected growth=$grows shrink=$shrinks repeatB=$reentries resumeFinal=$resumes restart=$replays automaticSpecialMoves=$moves mutation_checks=$mutations")
}
