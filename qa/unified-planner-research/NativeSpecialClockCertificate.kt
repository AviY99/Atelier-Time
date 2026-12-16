package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeSnapshotTransition as S
import atelier.research.nativebridge.NativeSpecialOptimization as N
import atelier.research.unified.UnifiedSearch as U
import java.math.BigInteger as B

/** Research: same optimal plan at both ends of an affine interval implies
 * same lexicographic winner throughout. MODE/PLACEMENT, no stabilization.
 * Plan/consent equivalence is diagnostic, not final UI materiality. */
object NativeSpecialClockCertificate {
    class Certificate internal constructor(val start:S.Captured,val endMs:Long,
        internal val choice:T.Choice,internal val endScore:U.Score)
    data class Prepared(val status:String,val certificate:Certificate?=null,val fresh:T.Preview?=null)
    private fun relevant(c:A.Capture)=c.observed.filter{it.kind!=C.Kind.OTHER}
    private fun staticPoint(p:N.Point)=p.copy(score=p.score.copy(gross=B.ZERO,joint=B.ZERO,shift=B.ZERO))
    private fun sameChoice(a:T.Choice,b:T.Choice)=a.request==b.request&&staticPoint(a.point)==staticPoint(b.point)&&
        a.required==b.required&&a.boundary.targetCursorMs==b.boundary.targetCursorMs&&
        a.boundary.correctedSeconds==b.boundary.correctedSeconds&&a.boundary.totalSeconds==b.boundary.totalSeconds
    private fun sample(start:S.Captured,now:Long,request:T.Request)=S.capture(start.frame.capture.rules,
        start.originalRegularCount,start.snapshot,now,start.frame.capture.revision,start.frame.scope,request).captured
    private fun compatible(a:T.Choice,cap:S.Captured,b:A.Boundary)=a.frame.sameState(cap.frame)&&
        a.request.targetId in cap.frame.eligible&&relevant(a.frame.capture)==relevant(cap.frame.capture)&&
        b.targetCursorMs==a.boundary.targetCursorMs&&b.correctedSeconds==a.boundary.correctedSeconds&&
        b.totalSeconds==a.boundary.totalSeconds&&b.replayExcess==a.boundary.replayExcess
    private fun b(x:Long)=B.valueOf(x)
    /** All possible integer-second starts share the same lattice of gross roots. */
    internal fun horizon(cap:S.Captured,boundary:A.Boundary):Long {
        val c=cap.frame.capture;val now=c.clock.nowMs;val cursor=c.clock.cursorMs;val p=c.phases
        val current=cap.snapshot.lastPhaseIndex!!;val target=p.indexOfFirst{it.id==boundary.targetId}
        val genuine=A.consentPhases(c.rules,p).filter{it.genuine}
        val scored=genuine.withIndex().filter{(_,v)->p.indexOfFirst{it.id==v.id}>maxOf(current,target)}
        var delta=minOf(boundary.correctedSeconds*1000L-boundary.correctionMs,c.clock.physicalDeadlineMs-now-1)
        if(c.state==A.State.RUNNING){
            delta=minOf(delta,999-Math.floorMod(cursor-cap.snapshot.fragmentStartMs,1000L),p[current].endSeconds*1000L-cursor-1)
            if(scored.size==1)delta=minOf(delta,1000-Math.floorMod(cursor,1000L))
        }
        val f=b(genuine.size.toLong()+1);val slope=f*B.TWO;val period=slope*b(1000)
        val offset=b(now-c.clock.originalStartMs-boundary.targetCursorMs)
        val gross=b(c.clock.physicalDeadlineMs-c.clock.originalStartMs-c.rules.summarySeconds*1000L)
        for((j,v) in scored){
            val rootNumerator=gross*B.TWO*b(j.toLong()+1)-f*(offset*B.TWO+b(v.seconds)*b(1000))
            val rem=rootNumerator.mod(period)
            val next=if(rem==B.ZERO)1000L else (rem/slope).toLong()
            delta=minOf(delta,next)
        }
        return now+delta.coerceAtLeast(0)
    }
    fun certify(receipt:T.Receipt,start:S.Captured,review:T.Review):Prepared {
        if(!receipt.accepted)return Prepared("CANCELLED")
        val old=receipt.choice;val req=old.request
        if(receipt.acknowledged!=old.required)return Prepared("ACKNOWLEDGEMENT_MISMATCH")
        if(req.policy==U.Policy.BAND||req.stabilize)return Prepared("OUTSIDE_CERTIFICATE_POLICY")
        val f=start.frame
        if(!old.frame.sameState(f)||f.capture.clock.nowMs<old.frame.capture.clock.nowMs||
            f.capture.clock.cursorMs<old.frame.capture.clock.cursorMs)return Prepared("STATE_CHANGED")
        val fresh=T.preview(f,req,review)
        if(fresh.status!="READY")return Prepared(fresh.status,fresh=fresh)
        val chosen=fresh.choices.singleOrNull{it.point.stratum==old.point.stratum}
        if(chosen==null||!sameChoice(old,chosen)||!compatible(old,start,chosen.boundary))return Prepared("PROPOSAL_CHANGED",fresh=fresh)
        val end=horizon(start,chosen.boundary)
        val endCap=sample(start,end,req)?:return Prepared("BOUNDARY_CHANGED",fresh=fresh)
        val endBoundary=A.prepare(endCap.frame.capture,req.action,req.targetId).boundary?:return Prepared("BOUNDARY_CHANGED",fresh=fresh)
        if(!compatible(chosen,endCap,endBoundary))return Prepared("BOUNDARY_CHANGED",fresh=fresh)
        val last=if(end==f.capture.clock.nowMs)fresh else T.preview(endCap.frame,req,review)
        if(last.status!="READY")return Prepared(last.status,fresh=fresh)
        val endpoint=last.choices.singleOrNull{it.point.stratum==chosen.point.stratum}
        if(endpoint==null||!sameChoice(chosen,endpoint))return Prepared("ENDPOINT_PLAN_CHANGED",fresh=fresh)
        return Prepared("READY",Certificate(start,end,chosen,endpoint.point.score),fresh)
    }
    internal fun rebase(cert:Certificate,live:ClassTimerSnapshot,now:Long,revision:Long,scope:T.Scope,review:T.Review):NativeClockRebase.Result {
        val old=cert.choice;val start=cert.start;val f=start.frame;val req=old.request
        if(live!=start.snapshot||revision!=f.capture.revision||scope!=f.scope)return NativeClockRebase.Result("STATE_CHANGED")
        val first=f.capture.clock.nowMs
        if(now !in first..cert.endMs)return NativeClockRebase.Result("CERTIFICATE_EXPIRED")
        val cap=sample(start,now,req)?:return NativeClockRebase.Result("BOUNDARY_CHANGED")
        val bd=A.prepare(cap.frame.capture,req.action,req.targetId).boundary?:return NativeClockRebase.Result("BOUNDARY_CHANGED")
        if(!compatible(old,cap,bd))return NativeClockRebase.Result("BOUNDARY_CHANGED")
        val span=cert.endMs-first;val elapsed=now-first
        fun at(x:B,y:B):B{if(span==0L)return x;val qr=((y-x)*b(elapsed)).divideAndRemainder(b(span));check(qr[1]==B.ZERO);return x+qr[0]}
        val a=old.point.score;val z=cert.endScore
        val score=a.copy(gross=at(a.gross,z.gross),joint=at(a.joint,z.joint),shift=at(a.shift,z.shift))
        val point=old.point.copy(score=score);val required=T.requirements(point,review)
        if(required!=old.required)return NativeClockRebase.Result("ACKNOWLEDGEMENT_CHANGED")
        val choice=T.Choice(req,cap.frame,bd,point,required)
        return NativeClockRebase.Result("READY",cap,T.Intent(choice,T.nextScope(choice)))
    }
}
