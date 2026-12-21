package com.ateliertime.android

import android.util.Base64
import atelier.research.math4a.ReceiptDomain4A as R
import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import com.ateliertime.domain.*
import com.ateliertime.domain.planner4a.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** Version-2 payload in the SAME active-run record. Reuse the approved
 * research identity codec including retired-pair lineage. Only explicit
 * recorded scope is stored/restored; do not infer approvals from phases. */
internal object UnifiedRunCheckpointPayload4A {
    data class Token(val generation:String,val sequence:Long){
        init{java.util.UUID.fromString(generation);require(sequence>=0)}
    }
    data class Stored(val token:Token,val sampledMs:Long,val revision:Long,
        val selection:RunPlanningSelection,val risk:Map<String,Long>,val relations:Set<R.Relation>,
        val ledger:L.Ledger) {
        fun restore(session:ApprovedSession,signature:String,snapshot:ClassTimerSnapshot):MonotonicSessionTimer.UnifiedCheckpoint?{
            if(selection.generation!=token.generation)return null
            val scope=NativeConsent4A.Scope.restore(session.rules,snapshot.activePhases,risk,relations)?:return null
            val state=NativeRunState4A(signature,selection,revision,scope,ledger)
            return if(NativeRunRecovery4A.valid(session,snapshot,sampledMs,state))
                MonotonicSessionTimer.UnifiedCheckpoint(sampledMs,snapshot,state) else null
        }
    }

    fun token(j:JSONObject)=Token(j.getString("generation"),j.getLong("sequence"))
    fun tokenJson(t:Token)=JSONObject().put("generation",t.generation).put("sequence",t.sequence)

    fun encode(t:Token,sampled:Long,v:NativeRunState4A):JSONObject {
        require(t.generation==v.selection.generation)
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use{C.write(it,v.ledger,withCollapses=true)}
        return tokenJson(t).put("sampledMs",sampled).put("revision",v.revision)
            .put("presetId",v.selection.presetId).put("mode",v.selection.mode.storageKey)
            .put("risk",JSONArray().apply{v.scope.risk.toSortedMap().forEach{(id,seconds)->
                put(JSONObject().put("id",id).put("seconds",seconds))
            }})
            .put("relations",JSONArray().apply{v.scope.relations.forEach{r->
                put(JSONObject().put("type",r.key.type.toString()).put("shortId",r.key.shortId)
                    .put("laterId",r.key.laterId).put("shortSeconds",r.shortSeconds)
                    .put("laterSeconds",r.laterSeconds).put("nominal",r.nominal))
            }})
            .put("identityLedger",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP))
    }

    fun decode(j:JSONObject,active:List<SchedulePhase>):Stored {
        val t=token(j)
        val id=j.getString("presetId")
        val selection=RunPlanningSelection(id,PlanningMode.fromStorage(j.getString("mode")),t.generation)
        val risk=j.getJSONArray("risk")
        val risks=linkedMapOf<String,Long>()
        for(i in 0 until risk.length()){
            val x=risk.getJSONObject(i);val k=x.getString("id");val s=x.getLong("seconds")
            require(k.isNotBlank()&&s>0&&risks.put(k,s)==null)
        }
        val relations=j.getJSONArray("relations")
        val records=linkedSetOf<R.Relation>()
        val keys=linkedSetOf<R.Key>()
        for(i in 0 until relations.length()){
            val x=relations.getJSONObject(i)
            val k=R.Key(x.getString("type").single(),x.getString("shortId"),x.getString("laterId"))
            require(k.type in listOf('A','B')&&keys.add(k))
            require(records.add(R.Relation(k,x.getLong("shortSeconds"),x.getLong("laterSeconds"),
                x.getLong("nominal"))))
        }
        val ledger=DataInputStream(ByteArrayInputStream(Base64.decode(j.getString("identityLedger"),Base64.NO_WRAP))).use{
            val decoded=requireNotNull(C.read(it,active,withCollapses=true))
            require(it.available()==0&&decoded.completeFromStart)
            decoded
        }
        val revision=j.getLong("revision")
        require(revision>=0)
        return Stored(t,j.getLong("sampledMs"),revision,selection,risks.toMap(),records.toSet(),ledger)
    }
}
