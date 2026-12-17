package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeOwnerLifecycle as L
import java.io.*
import java.nio.file.*
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** Trusted-local versioned research format, not Android wiring or authentication. */
object NativeCheckpointStore {
    private const val MAGIC=0x41544350
    private const val VERSION=3
    data class Read(val status:String,val checkpoint:L.Checkpoint?=null)
    private fun digest(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b)
    private fun bytes(block:DataOutputStream.()->Unit):ByteArray {
        val b=ByteArrayOutputStream();DataOutputStream(b).use{it.block()};return b.toByteArray()
    }
    private fun DataOutputStream.nLong(v:Long?){writeBoolean(v!=null);if(v!=null)writeLong(v)}
    private fun DataOutputStream.nInt(v:Int?){writeBoolean(v!=null);if(v!=null)writeInt(v)}
    private fun DataOutputStream.nText(v:String?){writeBoolean(v!=null);if(v!=null)writeUTF(v)}
    private fun DataInputStream.nLong()=if(readBoolean())readLong() else null
    private fun DataInputStream.nInt()=if(readBoolean())readInt() else null
    private fun DataInputStream.nText()=if(readBoolean())readUTF() else null
    private fun DataInputStream.count():Int=readInt().also{require(it>=0&&it<=available())}
    private fun DataOutputStream.phase(p:SchedulePhase){writeUTF(p.id);writeUTF(p.kind.name);writeInt(p.startSeconds);writeInt(p.endSeconds);nInt(p.poseNumber);nText(p.poseSource?.name);nText(p.openingGroupId);nInt(p.breakOrdinal)}
    private fun DataInputStream.phase()=SchedulePhase(readUTF(),PhaseKind.valueOf(readUTF()),readInt(),readInt(),nInt(),nText()?.let{PoseSource.valueOf(it)},nText(),nInt())
    private fun fingerprint(k:L.SessionKey)=digest(bytes{
        val r=k.rules;writeUTF(r.id);writeUTF(r.name);writeInt(r.totalSeconds);writeInt(r.summarySeconds)
        writeInt(r.openingGroups.size);for(g in r.openingGroups){writeUTF(g.id);writeInt(g.count);writeInt(g.poseSeconds);nInt(g.breakAfterSeconds)}
        writeInt(r.poseSeconds);writeInt(r.shortBreakSeconds);writeInt(r.specialBreakSeconds);writeInt(r.specialBreakCount);writeUTF(r.cycleStart.name)
        writeBoolean(r.placement.automatic);writeInt(r.placement.breakOrdinals.size);r.placement.breakOrdinals.forEach{writeInt(it)}
        writeInt(r.tailPoseExtensionSeconds);writeInt(r.preparationSeconds)
        writeInt(k.phases.size);k.phases.forEach{phase(it)};nText(k.choice?.mode?.name);nInt(k.choice?.firstPoseSeconds)
        writeInt(k.warnings.size);for(w in k.warnings){writeUTF(w.severity.name);writeUTF(w.code);writeUTF(w.message);nInt(w.offsetSeconds)}
    })
    private fun validate(session:ApprovedSession,cp:L.Checkpoint){
        require(cp.session==L.key(session));val s=cp.snapshot;val p=s.activePhases
        require(s.status in listOf(TimerStatus.RUNNING,TimerStatus.PAUSED,TimerStatus.STOPPED))
        require(p.isNotEmpty()&&p.first().startSeconds==0&&p.map{it.id}.distinct().size==p.size)
        require(p.all{it.endSeconds>it.startSeconds&&it.startSeconds>=0&&(it.kind!=PhaseKind.POSE||it.durationSeconds>=60)})
        require(p.zipWithNext().all{(a,b)->a.endSeconds==b.startSeconds}&&s.activeTotalMs==p.last().endSeconds*1000L)
        require(p.filter{it.kind==PhaseKind.SUMMARY}.sumOf{it.durationSeconds.toLong()}==session.rules.summarySeconds.toLong())
        require(s.activeTotalMs==(session.rules.totalSeconds.toLong()-s.lostSeconds)*1000L)
        val rounded=Math.floorDiv(s.lostMillis,1000L)+if(Math.floorMod(s.lostMillis,1000L)==0L)0 else 1
        require(rounded==s.lostSeconds.toLong()&&s.pauseRemainderMs in 0..999)
        val physical=Math.subtractExact(s.physicalDeadlineMs,s.originalStartMs)
        val residual=Math.subtractExact(physical,(session.rules.totalSeconds.toLong()-s.initialEndCorrectionSeconds)*1000L)
        require(residual in 0..999&&s.elapsedBeforeRunMs in 0 until s.activeTotalMs)
        require(s.observedFragments.all{it.durationSeconds>=0&&(it.durationSeconds>0||!it.observed)})
        require(s.repeatLockedPhaseId==null||p.any{it.id==s.repeatLockedPhaseId})
        if(s.status==TimerStatus.RUNNING)require(s.runningFromMs!=null&&s.suspendedFromMs==null&&s.runningFromMs in s.originalStartMs..cp.sampledMs)
        else require(s.runningFromMs==null&&s.suspendedFromMs!=null&&s.suspendedFromMs in s.originalStartMs..cp.sampledMs&&s.fragmentStartMs==s.elapsedBeforeRunMs)
        val saved=L.save(session,s,cp.sampledMs,cp.scope,cp.identityLedger).checkpoint
        require(saved!=null&&saved.scope==cp.scope&&saved.identityLedger==cp.identityLedger)
    }
    fun encode(session:ApprovedSession,cp:L.Checkpoint):ByteArray {
        validate(session,cp);val s=cp.snapshot
        val version=if(cp.identityLedger?.collapses?.isNotEmpty()==true)VERSION else 2
        val body=bytes{
            write(fingerprint(cp.session));writeLong(cp.sampledMs);writeUTF(s.status.name)
            writeLong(s.originalStartMs);writeLong(s.elapsedBeforeRunMs);nLong(s.runningFromMs);nLong(s.suspendedFromMs)
            writeInt(s.lostSeconds);writeLong(s.lostMillis);writeInt(s.initialEndCorrectionSeconds);writeLong(s.physicalDeadlineMs)
            writeInt(s.activePhases.size);s.activePhases.forEach{phase(it)};writeLong(s.activeTotalMs);nInt(s.lastPhaseIndex)
            writeBoolean(s.classFinishCueIssued);writeBoolean(s.nextHasOccurred);nText(s.repeatLockedPhaseId)
            writeInt(s.observedFragments.size);for(f in s.observedFragments){writeUTF(f.id);nText(f.kind?.name);writeInt(f.durationSeconds);writeBoolean(f.observed)}
            writeLong(s.fragmentStartMs);writeLong(s.pauseRemainderMs)
            writeInt(cp.scope.risk.size);for((id,v) in cp.scope.risk.toSortedMap()){writeUTF(id);writeLong(v)}
            val relations=cp.scope.relations.sortedWith(compareBy({it.key.type},{it.key.shortId},{it.key.laterId},{it.shortSeconds},{it.laterSeconds},{it.nominal}))
            writeInt(relations.size);for(r in relations){writeChar(r.key.type.code);writeUTF(r.key.shortId);writeUTF(r.key.laterId);writeLong(r.shortSeconds);writeLong(r.laterSeconds);writeLong(r.nominal)}
            NativeIdentityCheckpoint31.write(this,cp.identityLedger,version>=3)
        }
        return bytes{writeInt(MAGIC);writeInt(version);writeInt(body.size);write(body);write(digest(body))}
    }
    fun decode(session:ApprovedSession,data:ByteArray):Read {
        try {
            val input=DataInputStream(ByteArrayInputStream(data))
            if(input.readInt()!=MAGIC)return Read("INVALID_FORMAT")
            val version=input.readInt();if(version !in 1..VERSION)return Read("UNSUPPORTED_VERSION")
            val n=input.readInt();require(n>=0&&n==input.available()-32)
            val body=ByteArray(n);input.readFully(body);val hash=ByteArray(32);input.readFully(hash)
            if(!MessageDigest.isEqual(hash,digest(body)))return Read("CHECKSUM_MISMATCH")
            val d=DataInputStream(ByteArrayInputStream(body));val key=ByteArray(32);d.readFully(key)
            val sessionKey=L.key(session);if(!MessageDigest.isEqual(key,fingerprint(sessionKey)))return Read("SESSION_MISMATCH")
            val sampled=d.readLong();val status=TimerStatus.valueOf(d.readUTF());val start=d.readLong();val elapsed=d.readLong();val running=d.nLong();val suspended=d.nLong()
            val lost=d.readInt();val lostMs=d.readLong();val initial=d.readInt();val deadline=d.readLong()
            val phases=List(d.count()){d.phase()};val total=d.readLong();val index=d.nInt();val finish=d.readBoolean();val next=d.readBoolean();val lock=d.nText()
            val history=List(d.count()){RuntimeTimelineSegment(d.readUTF(),d.nText()?.let{PhaseKind.valueOf(it)},d.readInt(),d.readBoolean())}
            val fragment=d.readLong();val remainder=d.readLong();val risk=linkedMapOf<String,Long>();repeat(d.count()){val id=d.readUTF();val v=d.readLong();require(v>0&&risk.put(id,v)==null)}
            val relations=linkedSetOf<C.Relation>();repeat(d.count()){require(relations.add(C.Relation(C.Key(d.readChar(),d.readUTF(),d.readUTF()),d.readLong(),d.readLong(),d.readLong())))}
            val ledger=if(version==1)null else NativeIdentityCheckpoint31.read(d,phases,version>=3)
            require(d.available()==0)
            val s=ClassTimerSnapshot(status,start,elapsed,running,suspended,lost,lostMs,initial,deadline,phases,total,index,finish,next,lock,history,fragment,remainder)
            val cp=L.Checkpoint(sessionKey,sampled,s,T.Scope(risk,relations),ledger);validate(session,cp);return Read("READY",cp)
        }catch(e:IOException){return Read("INVALID_FORMAT")}catch(e:IllegalArgumentException){return Read("INVALID_CHECKPOINT")}catch(e:ArithmeticException){return Read("INVALID_CHECKPOINT")}
    }
    /** One writer per file. No fallback to non-atomic replacement. */
    fun write(path:Path,session:ApprovedSession,cp:L.Checkpoint):String {
        val data=encode(session,cp);val target=path.toAbsolutePath();val dir=target.parent
        val tmp=Files.createTempFile(dir,".atelier-",".tmp")
        try {
            FileOutputStream(tmp.toFile()).use{it.write(data);it.fd.sync()}
            Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return try { FileChannel.open(dir,StandardOpenOption.READ).use{it.force(true)};"STORED" }
            catch(e:IOException){"STORED_DIRECTORY_SYNC_UNCONFIRMED"}catch(e:UnsupportedOperationException){"STORED_DIRECTORY_SYNC_UNCONFIRMED"}
        } finally { Files.deleteIfExists(tmp) }
    }
    fun read(path:Path,session:ApprovedSession):Read = try {decode(session,Files.readAllBytes(path))}catch(e:NoSuchFileException){Read("MISSING")}catch(e:IOException){Read("IO_ERROR")}
}

