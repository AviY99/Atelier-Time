package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.ApprovedEffectiveWork33 as W
import atelier.research.nativebridge.CrossCountEvidence33 as X
import atelier.research.nativebridge.NativePlacementReference33 as P
import atelier.research.nativebridge.SpecialDistributionDecision33 as D
import atelier.research.unified.UnifiedSearch as U
import atelier.research.consent.ScopedConsent as C
import java.math.BigInteger as B

private fun fixture(start:CycleStart,l:Int):ApprovedSession {
    val e=ScheduleEngine()
    for(total in 600..1500 step 60)for(slot in 1..8){
        val r=SessionRules("merge-$start-$l","merge",total,60,emptyList(),180,120,l,1,start,SpecialBreakPlacement.manual(listOf(slot)))
        val c=runCatching{val p=e.generate(r);if(p.needsFinalPoseChoice)e.generate(r,FinalPoseChoice.remainder())else p}.getOrNull()?:continue
        val merge=NativeFinalMerge31.pair(c.phases)?:continue
        if(c.canApprove&&merge.restKind==PhaseKind.SPECIAL_BREAK&&c.phases.indexOfFirst{it.id==merge.survivorId}>0&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)
            return e.approve(c,true)
    }
    error("no terminal fixture")
}
private fun standard(specials:Int,short:Int):ApprovedSession{
    val e=ScheduleEngine();val r=SessionRules("boundary","boundary",3*3600,900,poseSeconds=1500,shortBreakSeconds=short,
        specialBreakSeconds=900,specialBreakCount=specials,cycleStart=CycleStart.POSE_FIRST,preparationSeconds=10)
    val p=e.generate(r);val c=if(p.needsFinalPoseChoice)e.generate(r,FinalPoseChoice.even())else p
    check(c.canApprove);return e.approve(c,true)
}
private data class Totals(var cases:Int=0,var raw:Int=0,var groups:Int=0,var queries:Int=0,var projections:Int=0,var merged:Int=0,var review:Int=0)
private fun verify(session:ApprovedSession,current:Int,target:Int,action:A.Action,now:Long,cursor:Long,
    history:List<C.Fragment>,tot:Totals,forceFixed:Boolean,removed:String?=null){
    val p=session.phases;val r=session.rules;val start=100_000L;val deadline=start+r.totalSeconds*1000L
    if(now<start+cursor||now>=deadline)return
    val seed=NativeIdentityLedger31.start(p).ledger!!
    val cap=A.Capture.of(r,p,history,A.Clock(now,start,deadline,cursor,0),A.State.PAUSED,null,0,historicalGaps=history.any{!it.observed},identityLedger=seed)
    val consent=A.consentPhases(r,p)
    val f=T.Frame(cap,T.Scope(C.exposure(consent).filterValues{it>0},C.relations(consent,r.poseSeconds.toLong()).values.toSet()),setOf(p[target].id))
    val review=T.constantScopeReview35;val preserve=W.preservePrefixResearch
    for(mode in U.Mode.entries){
        val q=T.Request(action,p[target].id,mode,U.Risk.ANY,num=2,den=3,budget=500_000)
        if(A.prepare(cap,action,q.targetId).boundary==null)continue
        val full=T.exactProfiles(f,q,review)
        check(full.status in listOf("READY","NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_TIER")){"original ${full.status}"}
        val query=(if(forceFixed)NativeFixedReceiptQuery35.prove(f,q,review)else ReplayDecision35.proveScopes(f,q,review))
            ?:error("scope proof unsupported action=$action mode=$mode current=$current target=$target fixed=$forceFixed")
        val groups=full.choices.map{N.Candidate(X.runtime(it),it.point.phases,it)}.groupBy{
            Triple(it.vector.exposure,it.choice!!.required,it.choice.historyReviewRequired)
        }
        check(query.scopes==B.valueOf(groups.size.toLong())){"count action=$action mode=$mode expected=${groups.size} actual=${query.scopes}"}
        tot.cases++;tot.raw+=full.choices.size;tot.groups+=groups.size
        tot.merged+=if(removed==null)0 else full.choices.count{c->c.point.phases.none{it.id==removed}}
        tot.review+=full.choices.count{it.historyReviewRequired}
        val ranks=if(forceFixed)(0 until query.scopes.intValueExact()).map{B.valueOf(it.toLong())}
            else if(query.scopes.signum()==0)emptyList()else listOf(B.ZERO,query.scopes/B.TWO,query.scopes-B.ONE).distinct()
        val seen=mutableSetOf<Triple<X.Exposure,T.Requirements,Boolean>>()
        for(rank in ranks){
            val got=query.at(rank,preserve);val anchor=got.representative;val v=X.runtime(anchor)
            val key=Triple(v.exposure,anchor.required,anchor.historyReviewRequired)
            check(seen.add(key));val group=groups.getValue(key);check(group.any{it.phases==anchor.point.phases})
            val expected=N.nominateConsentScope(W.best(r,group),p,true)
            val nom=(expected.chosen?.let{listOf(it)}?:expected.candidates).map{it.phases}.toSet()
            val ng=got.selection.nominations?:error("nomination missing")
            val actual=(0 until ng.count.intValueExact()).map{ng.at(B.valueOf(it.toLong())).phases}.toSet()
            check(actual==nom&&ng.count==B.valueOf(nom.size.toLong())){"nomination mismatch"}
            val applicable=v.automatic&&v.perOrdinal.isNotEmpty()
            check(got.selection.placementApplicable==applicable)
            if(applicable){
                val best=group.minWithOrNull(Comparator{a,d->P.comparePlacement(a.vector,d.vector)})!!
                val refs=group.filter{P.comparePlacement(it.vector,best.vector)==0}.distinctBy{it.phases}
                val rg=got.selection.references?:error("reference missing")
                check((0 until rg.count.intValueExact()).map{rg.at(B.valueOf(it.toLong())).phases}.toSet()==refs.map{it.phases}.toSet())
                val present=refs.count{D.assess(v,it.vector,true).result==D.Result.PRESENT_ALTERNATIVES}
                check(got.selection.referencePresent==B.valueOf(present.toLong())&&got.selection.referenceKeep==B.valueOf((refs.size-present).toLong()))
                tot.projections+=rg.count.intValueExact()
            }else check(got.selection.references==null)
            tot.queries++;tot.projections+=ng.count.intValueExact()
        }
    }
}
fun main(){
    val start=100_000L;val t=Totals()
    for(cycle in CycleStart.entries)for(l in listOf(60,120,180)){
        val s=fixture(cycle,l);val p=s.phases;val pair=NativeFinalMerge31.pair(p)!!
        val target=p.indexOfFirst{it.id==pair.survivorId};val current=target-1
        val cursor=p[current].startSeconds*1000L+1000L
        for(seconds in listOf(59,60,90,120,179,180,181,240,300)){
            val desired=p[target].startSeconds+seconds+s.rules.summarySeconds
            val now=start+(p[target].startSeconds+s.rules.totalSeconds-desired)*1000L
            verify(s,current,target,A.Action.NEXT,now,cursor,emptyList(),t,true,pair.restId)
        }
    }
    check(t.merged>0)
    println("FIXED_TERMINAL_RECEIPT_OK preserve="+W.preservePrefixResearch+" "+t)
    val boundary=Totals();val s=standard(0,300);val p=s.phases
    val first=p.indexOfFirst{it.kind==PhaseKind.POSE};val last=p.indexOfLast{it.kind==PhaseKind.POSE}
    for(action in listOf(A.Action.RESTART,A.Action.RESUME)){
        val target=first;val cursor=p[target].startSeconds*1000L+1000L
        val desired=p[target].endSeconds+s.rules.summarySeconds
        val now=start+(if(action==A.Action.RESUME)cursor else p[target].startSeconds*1000L)+(s.rules.totalSeconds-desired)*1000L
        verify(s,target,target,action,now,cursor,emptyList(),boundary,true)
    }
    val cur=p[last];val cursor=cur.startSeconds*1000L+1000L
    val desired=cur.endSeconds+s.rules.summarySeconds-10
    verify(s,last,last,A.Action.RESUME,start+cursor+(s.rules.totalSeconds-desired)*1000L,cursor,emptyList(),boundary,true)
    check(boundary.raw>0)
    println("ZERO_AND_ACTIVE_TERMINAL_RECEIPT_OK preserve="+W.preservePrefixResearch+" "+boundary)
    // Actual unknown evidence is retained as review, not inferred work/approval.
    val gap=Totals();val gs=standard(2,180);val gp=gs.phases
    val gcur=gp.indexOfFirst{it.kind==PhaseKind.POSE};val gcursor=gp[gcur].startSeconds*1000L+11_345
    for(action in listOf(A.Action.RESTART,A.Action.NEXT)){
        val target=if(action==A.Action.NEXT)gcur+1 else gcur
        verify(gs,gcur,target,action,start+gcursor,gcursor,listOf(C.Fragment(C.Kind.POSE,11,true),C.Fragment(C.Kind.POSE,5,false)),gap,false)
    }
    check(gap.review>0)
    println("UNRESOLVED_HISTORY_RECEIPT_OK preserve="+W.preservePrefixResearch+" "+gap)
}
