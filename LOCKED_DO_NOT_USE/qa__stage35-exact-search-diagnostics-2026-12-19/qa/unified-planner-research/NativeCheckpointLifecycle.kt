package atelier.research.nativebridge

import com.ateliertime.domain.ApprovedSession
import java.io.*
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import java.util.UUID
import atelier.research.nativebridge.NativeOwnerLifecycle as L
import atelier.research.nativebridge.NativeCheckpointStore as S

/** Trusted-private-directory JVM research store. The stable lock file must not
 * be removed while any process uses this slot. No automatic restore/start policy. */
object NativeCheckpointLifecycle {
    data class Token(val generation:UUID,val sequence:Long)
    data class Result(val status:String,val token:Token?=null,val checkpoint:L.Checkpoint?=null)
    private data class Entry(val token:Token,val payload:ByteArray?)
    private data class Loaded(val status:String,val entry:Entry?=null)
    private const val MAGIC=0x41544c46
    private const val VERSION=1
    private fun hash(a:ByteArray)=MessageDigest.getInstance("SHA-256").digest(a)
    private fun encode(e:Entry):ByteArray {
        val out=ByteArrayOutputStream()
        DataOutputStream(out).use{d->
            d.writeInt(MAGIC);d.writeInt(VERSION);d.writeLong(e.token.generation.mostSignificantBits)
            d.writeLong(e.token.generation.leastSignificantBits);d.writeLong(e.token.sequence)
            d.writeInt(e.payload?.size?:-1);e.payload?.let{d.write(it)}
        }
        val body=out.toByteArray();return body+hash(body)
    }
    private fun load(path:Path):Loaded {
        try {
            val data=Files.readAllBytes(path);require(data.size>=68)
            val body=data.copyOfRange(0,data.size-32)
            if(!MessageDigest.isEqual(hash(body),data.copyOfRange(data.size-32,data.size)))return Loaded("CORRUPT")
            val d=DataInputStream(ByteArrayInputStream(body))
            require(d.readInt()==MAGIC);if(d.readInt()!=VERSION)return Loaded("UNSUPPORTED_VERSION")
            val id=UUID(d.readLong(),d.readLong());val seq=d.readLong();require(seq>=0)
            val n=d.readInt();require((n==-1&&d.available()==0)||(n>0&&n==d.available()))
            val payload=if(n==-1)null else ByteArray(n).also{d.readFully(it)}
            return Loaded("READY",Entry(Token(id,seq),payload))
        }catch(e:NoSuchFileException){return Loaded("MISSING")}catch(e:IOException){return Loaded("IO_ERROR")}catch(e:IllegalArgumentException){return Loaded("CORRUPT")}
    }
    // JVM monitor handles overlapping locks within this process; OS file lock
    // serializes cooperating processes. Canonical private parent, stable lock name.
    @Synchronized private fun locked(path:Path,block:(Path)->Result):Result {
        try {
            val abs=path.toAbsolutePath();val p=abs.parent.toRealPath().resolve(abs.fileName)
            val lock=p.resolveSibling(p.fileName.toString()+".lock")
            return FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE).use{ch->ch.lock().use{block(p)}}
        }catch(e:IOException){return Result("IO_ERROR")}catch(e:ArithmeticException){return Result("INVALID_CHECKPOINT")}
    }
    private fun persist(p:Path,e:Entry,cp:L.Checkpoint?=null):Result {
        val tmp=Files.createTempFile(p.parent,".atelier-life-",".tmp")
        try {
            FileOutputStream(tmp.toFile()).use{it.write(encode(e));it.fd.sync()}
            Files.move(tmp,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            val status=try{FileChannel.open(p.parent,StandardOpenOption.READ).use{it.force(true)};"STORED"}
            catch(e:IOException){"STORED_DIRECTORY_SYNC_UNCONFIRMED"}catch(e:UnsupportedOperationException){"STORED_DIRECTORY_SYNC_UNCONFIRMED"}
            return Result(status,e.token,cp)
        }finally{Files.deleteIfExists(tmp)}
    }
    private fun next(t:Token)=t.copy(sequence=Math.addExact(t.sequence,1))
    private fun decoded(e:Entry,s:ApprovedSession):Result {
        val bytes=e.payload?:return Result("TERMINAL",e.token)
        val read=S.decode(s,bytes);return Result(read.status,e.token,read.checkpoint)
    }
    fun inspect(path:Path,session:ApprovedSession):Result=locked(path){p->
        val l=load(p);val e=l.entry
        if(e==null)Result(l.status) else decoded(e,session)
    }
    /** Explicit new-Class intent; caller must present the exact current token
     * (null only for a missing slot). No implicit replacement on corrupt read. */
    fun begin(path:Path,expected:Token?,session:ApprovedSession,cp:L.Checkpoint):Result=locked(path){p->
        val l=load(p)
        if(l.status!="MISSING"&&l.entry==null)return@locked Result(l.status)
        if(l.entry?.token!=expected)return@locked Result("STALE_TOKEN",l.entry?.token)
        val data=try{S.encode(session,cp)}catch(e:IllegalArgumentException){return@locked Result("INVALID_CHECKPOINT")}
        persist(p,Entry(Token(UUID.randomUUID(),0),data),cp)
    }
    fun save(path:Path,expected:Token,session:ApprovedSession,cp:L.Checkpoint):Result=locked(path){p->
        val l=load(p);val e=l.entry?:return@locked Result(l.status)
        if(e.token!=expected)return@locked Result("STALE_TOKEN",e.token)
        val old=decoded(e,session);val prev=old.checkpoint?:return@locked old
        val a=prev.snapshot;val b=cp.snapshot
        if(!NativeIdentityCheckpoint31.extends(prev.identityLedger,cp.identityLedger))return@locked Result("CHECKPOINT_IDENTITY_REGRESSION",e.token)
        // Relative physical time survives an explicitly translated monotonic clock.
        if(Math.subtractExact(cp.sampledMs,b.originalStartMs)<Math.subtractExact(prev.sampledMs,a.originalStartMs)||
            Math.subtractExact(b.physicalDeadlineMs,b.originalStartMs)!=Math.subtractExact(a.physicalDeadlineMs,a.originalStartMs)||
            b.observedFragments.take(a.observedFragments.size)!=a.observedFragments)
            return@locked Result("CHECKPOINT_REGRESSION",e.token)
        val data=try{S.encode(session,cp)}catch(ex:IllegalArgumentException){return@locked Result("INVALID_CHECKPOINT")}
        persist(p,Entry(next(e.token),data),cp)
    }
    /** Transfer ownership by CAS, retaining original checkpoint until a new save.
     * A crash after claim therefore does not erase the recoverable history. */
    fun claim(path:Path,expected:Token,session:ApprovedSession,now:Long,shift:Long):Result=locked(path){p->
        val l=load(p);val e=l.entry?:return@locked Result(l.status)
        if(e.token!=expected)return@locked Result("STALE_TOKEN",e.token)
        val old=decoded(e,session);val cp=old.checkpoint?:return@locked old
        val valid=L.restore(session,cp,now,shift)
        if(valid.status!="READY")return@locked Result(valid.status,e.token)
        persist(p,Entry(next(e.token),e.payload),cp)
    }
    /** Caller has explicitly completed/abandoned this generation. Durable
     * tombstone instead of deleting the slot and forgetting its identity. */
    fun retire(path:Path,expected:Token):Result=locked(path){p->
        val l=load(p);val e=l.entry?:return@locked Result(l.status)
        if(e.token!=expected)return@locked Result("STALE_TOKEN",e.token)
        if(e.payload==null)return@locked Result("TERMINAL",e.token)
        persist(p,Entry(next(e.token),null))
    }
}
