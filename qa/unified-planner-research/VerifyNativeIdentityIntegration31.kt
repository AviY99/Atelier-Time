package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeCheckpointLifecycle as L
import atelier.research.nativebridge.NativeCheckpointStore as S
import atelier.research.unified.UnifiedSearch as U
import java.io.*
import java.nio.file.Files
import java.security.MessageDigest

/** Actual frozen D168 timer with generated research owner. Synthetic lesson
 * fixtures and explicit test approvals, never historical replay or UI policy. */
fun main() {
    var assertions=0;var fixtures=0;var ordinary=0;var special=0;var recovered=0
    fun ck(ok:Boolean,why:String="assertion"){assertions++;check(ok){"$why at assertion $assertions"}}
    val engine=ScheduleEngine()
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    fun approved(start:CycleStart,prep:Int,length:Int?):ApprovedSession {
        for(total in 1080..1800 step 60){
            val r=SessionRules("fixture-$start-$prep-$length","research",total,60,
                listOf(OpeningPoseGroup("opening",2,60,120)),180,120,length?:120,
                if(length==null)0 else 1,start,preparationSeconds=prep)
            val initial=engine.generate(r)
            val c=if(initial.needsFinalPoseChoice)engine.generate(r,FinalPoseChoice.remainder()) else initial
            if(c.canApprove&&c.phases.count{it.poseSource==PoseSource.REGULAR}>=3)return engine.approve(c,true)
        }
        error("No native approved initial fixture")
    }
    // Reconstruct byte-identical v1 body from v2 null-ledger payload: old body
    // had no trailing ledger-present boolean. Checksum and version explicit.
    fun v1(session:ApprovedSession,cp:NativeOwnerLifecycle.Checkpoint):ByteArray {
        val v2=S.encode(session,cp)
        val d=DataInputStream(ByteArrayInputStream(v2));val magic=d.readInt()
        ck(d.readInt()==2);val n=d.readInt();val body=ByteArray(n);d.readFully(body)
        ck(body.last()==0.toByte());val old=body.copyOf(n-1)
        val buf=ByteArrayOutputStream()
        DataOutputStream(buf).use{out->out.writeInt(magic);out.writeInt(1);out.writeInt(old.size);out.write(old);out.write(MessageDigest.getInstance("SHA-256").digest(old))}
        return buf.toByteArray()
    }
    for(start in CycleStart.entries)for(prep in listOf(0,5,10))for(length in listOf<Int?>(null,60,120,180)){
        val session=approved(start,prep,length);var now=100_000L
        val timer=MonotonicSessionTimer(session){now};timer.researchEnableIdentityTracking();timer.start()
        val ledger=timer.researchIdentitySnapshot().ledger!!
        ck(ledger.completeFromStart);ck(NativeIdentityPlan31.matches(ledger,timer.recoverySnapshot().activePhases))
        val initial=timer.researchSaveCheckpoint().checkpoint!!;ck(initial.identityLedger==ledger)
        val dir=Files.createTempDirectory("atelier31-");val path=dir.resolve("checkpoint")
        try {
            val begin=L.begin(path,null,session,initial);ck(begin.status=="STORED",begin.status);val token=begin.token!!
            // Legacy data is intentionally incomplete; never manufacture retired IDs.
            val legacy=NativeOwnerLifecycle.Checkpoint(initial.session,initial.sampledMs,initial.snapshot,initial.scope)
            val old=S.decode(session,v1(session,legacy));ck(old.status=="READY"&&old.checkpoint!!.identityLedger==null)
            val migrated=MonotonicSessionTimer(session){now};migrated.researchEnableIdentityTracking()
            ck(migrated.researchRestoreCheckpoint(old.checkpoint!!,0)=="READY")
            ck(migrated.researchIdentitySnapshot().ledger!!.completeFromStart==false)
            now+=10_500
            val before=timer.recoverySnapshot();val target=before.activePhases[before.lastPhaseIndex!!+1]
            val req=T.Request(A.Action.NEXT,target.id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
            val cap=timer.researchCapture(req).captured?:error("Capture failed $start/$prep/$length")
            ck(cap.frame.capture.identityLedger==ledger)
            val preview=T.preview(cap.frame,req,review);ck(preview.status=="READY",preview.status)
            val choice=preview.choices.firstOrNull{it.point.topologyEvidence?.complete==true}
                ?:error("No topology-certified proposal $start/$prep/$length")
            ck(timer.recoverySnapshot()==before);ck(timer.researchIdentitySnapshot().ledger==ledger)
            val cancelled=timer.researchConfirmRouted(cap,T.Receipt(choice,false,choice.required))
            ck(cancelled.reason=="CANCELLED");ck(timer.recoverySnapshot()==before);ck(timer.researchIdentitySnapshot().ledger==ledger)
            val receipt=T.Receipt(choice,true,choice.required)
            val outcome=if(length==180){
                val proof=NativeActionRouting.certify(receipt,cap,review)
                val cert=proof.certificate?:error("Special proof not established: ${proof.reason}")
                // Move real time only inside the certificate's proven interval.
                now=minOf(now+50,cert.endMs)
                timer.researchCommitCertificateRouted(cert,review).also{special++}
            } else {
                now+=50
                timer.researchConfirmRouted(cap,receipt).also{ordinary++}
            }
            ck(outcome.route==NativeActionRouting.Route.COMMITTED,outcome.reason)
            val after=timer.recoverySnapshot();val next=timer.researchIdentitySnapshot().ledger!!
            ck(after.physicalDeadlineMs==before.physicalDeadlineMs)
            ck(after.activePhases==choice.point.phases);ck(after.observedFragments.take(before.observedFragments.size)==before.observedFragments)
            ck(next==NativeIdentityLedger31.advance(ledger,before.activePhases,after.activePhases).ledger)
            ck(NativeIdentityCheckpoint31.extends(ledger,next))
            ck(timer.researchConfirmRouted(cap,receipt).route!=NativeActionRouting.Route.COMMITTED)
            val cp=timer.researchSaveCheckpoint().checkpoint!!;ck(cp.identityLedger==next)
            val stored=L.save(path,token,session,cp);ck(stored.status=="STORED",stored.status)
            ck(L.save(path,token,session,cp).status=="STALE_TOKEN")
            val read=L.inspect(path,session);ck(read.status=="READY"&&read.checkpoint!!.identityLedger==next)
            val claimed=L.claim(path,stored.token!!,session,now,0);ck(claimed.status=="STORED",claimed.status)
            val fresh=MonotonicSessionTimer(session){now};fresh.researchEnableIdentityTracking()
            ck(fresh.researchRestoreCheckpoint(claimed.checkpoint!!,0)=="READY")
            ck(fresh.researchIdentitySnapshot().ledger==next);ck(fresh.recoverySnapshot()==after)
            ck(fresh.researchScopeSnapshot()==cp.scope)
            ck(L.retire(path,claimed.token!!).status=="STORED")
            ck(L.inspect(path,session).status=="TERMINAL")
            recovered++;fixtures++
            println("passed fixture=$start/$prep/$length")
        } finally {
            Files.deleteIfExists(path);Files.deleteIfExists(dir.resolve("checkpoint.lock"));Files.deleteIfExists(dir)
        }
    }
    ck(fixtures==24&&ordinary==18&&special==6&&recovered==24)
    println("fixtures=$fixtures ordinary_clock=$ordinary special_clock=$special recovered=$recovered assertions=$assertions")
}
