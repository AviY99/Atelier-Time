package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeTopology31 as T
import atelier.research.nativebridge.NativeTopologyPreview31 as P

/** Exact D168 model and Stage31a audit; synthetic proposals, not native timer execution. */
fun main(){
    var assertions=0;var fixtures=0;var projected=0;var diagnostic=0
    fun ck(ok:Boolean){assertions++;check(ok)}
    fun time(p:List<SchedulePhase>):List<SchedulePhase>{var s=0;return p.map{val e=s+it.durationSeconds;it.shifted(s,e).also{s=e}}}
    fun stripped(p:List<SchedulePhase>)=p.map{it.copy(poseNumber=null,breakOrdinal=null)}
    for(start in CycleStart.entries)for(prep in listOf(0,5,10))for(len in listOf(180,300,900))for(auto in listOf(false,true)){
        val r=SessionRules("f","f",3600,60,listOf(OpeningPoseGroup("g",2,120,300)),600,300,len,1,start,
            if(auto)SpecialBreakPlacement()else SpecialBreakPlacement.manual(listOf(1)),preparationSeconds=prep)
        val list=mutableListOf<SchedulePhase>()
        var pn=0;var bn=0
        fun pose(id:String,source:PoseSource,d:Int,g:String?=null){list+=SchedulePhase(id,PhaseKind.POSE,0,d,++pn,source,g)}
        fun rest(id:String,k:PhaseKind,d:Int,g:String?=null){list+=SchedulePhase(id,k,0,d,openingGroupId=g,breakOrdinal=if(g==null)++bn else null)}
        pose("o1",PoseSource.OPENING,120,"g")
        if(prep>0)list+=SchedulePhase("prep",PhaseKind.PREPARATION,0,prep,openingGroupId="g")
        pose("o2",PoseSource.OPENING,120,"g")
        if(start==CycleStart.POSE_FIRST)rest("group",PhaseKind.SHORT_BREAK,300,"g")
        else rest("special",PhaseKind.SPECIAL_BREAK,len)
        pose("p1",PoseSource.REGULAR,600)
        if(start==CycleStart.POSE_FIRST)rest("special",PhaseKind.SPECIAL_BREAK,len)else rest("b2",PhaseKind.SHORT_BREAK,300)
        pose("p2",PoseSource.REGULAR,600)
        rest("b3",PhaseKind.SHORT_BREAK,300);pose("p3",PoseSource.REGULAR,600)
        list+=SchedulePhase("sum",PhaseKind.SUMMARY,0,60)
        val before=time(list);val rules=r.copy(totalSeconds=before.last().endSeconds);fixtures++
        ck(T.audit(rules,before).matches)
        val raw=time(before.dropLast(1)+listOf(SchedulePhase("new-rest",PhaseKind.SHORT_BREAK,0,300),SchedulePhase("new-pose",PhaseKind.POSE,0,60,poseSource=PoseSource.REGULAR))+before.last())
        fun check(raw:List<SchedulePhase>,a:T.Action,current:SchedulePhase,target:SchedulePhase):P.Prepared{
            val t=raw.last().endSeconds;val cursor=current.startSeconds*1000L+1000
            val p=P.prepare(rules,before,raw,a,current.id,target.id,cursor,t)
            ck(p.evidence.complete);ck(p.evidence.issues.isEmpty());ck(stripped(raw)==stripped(p.phases));ck(T.audit(rules,p.phases,t).matches)
            ck(p==P.prepare(rules,before,raw,a,current.id,target.id,cursor,t));projected++
            return p
        }
        val growth=check(raw,T.Action.NEXT,before[0],before[1]);ck(growth.phases.single{it.id=="new-pose"}.poseNumber==pn+1)
        ck(growth.phases.single{it.id=="new-rest"}.breakOrdinal==bn+1)
        ck(growth.evidence.identities.count{it.origin==T.Origin.GENERATED}==2)
        check(raw,T.Action.RESTART,before[0],before[0])
        val o2=before.single{it.id=="o2"};val prior=before[before.indexOf(o2)-1]
        check(raw,T.Action.REPEAT_LAST,o2,prior)
        if(prep>0)check(raw,T.Action.REPEAT_LAST,o2,before[0])
        val p3=before.single{it.id=="p3"};val shrink=time(before.map{if(it.id==p3.id)it.copy(endSeconds=it.endSeconds-1)else it})
        check(shrink,T.Action.RESUME,p3,p3)
        val legacy=before.toMutableList().apply{this[0]=this[0].copy(poseNumber=null)}
        val bad=P.prepare(rules,legacy,legacy,T.Action.NEXT,legacy[0].id,legacy[1].id,1000L,legacy.last().endSeconds)
        ck(!bad.evidence.complete);ck(bad.evidence.issues.isNotEmpty());ck(bad.phases==legacy);ck(bad.evidence.identities.isEmpty());diagnostic++
        val merged=time(before.filter{it.id!="special"})
        val outside=P.prepare(rules,before,merged,T.Action.NEXT,before[0].id,before[1].id,1000L,merged.last().endSeconds)
        ck(!outside.evidence.complete);ck(outside.phases==merged);ck(outside.evidence.identities.isEmpty());diagnostic++
    }
    println("fixtures=$fixtures projected=$projected diagnostic=$diagnostic assertions=$assertions")
}
