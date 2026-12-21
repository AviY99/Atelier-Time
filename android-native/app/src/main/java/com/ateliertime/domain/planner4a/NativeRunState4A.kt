package com.ateliertime.domain.planner4a

import atelier.research.nativebridge.NativeIdentityCheckpoint31 as C
import atelier.research.nativebridge.NativeIdentityLedger31 as L
import com.ateliertime.domain.*

/** One committed generation. Store with the native timer snapshot, never
 * with mutable preferences and never with a speculative preview. */
internal data class NativeRunState4A(
    val signature:String,
    val selection:RunPlanningSelection,
    val revision:Long,
    val scope:NativeConsent4A.Scope,
    val ledger:L.Ledger,
) {
    fun valid(session:ApprovedSession,snapshot:ClassTimerSnapshot):Boolean =
        signature==PresetCatalog.signature(session)&&selection.presetId==session.rules.id&&
            revision>=0&&ledger.completeFromStart&&
            session.phases.all{ledger.issued[it.id]==L.Key(it.kind,it.poseSource,it.openingGroupId)}&&
            C.known(ledger,snapshot.activePhases,snapshot.observedFragments.mapNotNull{f->f.kind?.let{f.id to it}})&&
            NativeConsent4A.Scope.restore(session.rules,snapshot.activePhases,scope.risk,scope.relations)==scope
}
