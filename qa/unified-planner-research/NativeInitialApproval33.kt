package atelier.research.nativebridge

import com.ateliertime.domain.*
import atelier.research.consent.ScopedConsent as C
import atelier.research.nativebridge.NativePreviewTransaction as T

/** Bind initial consent to an exact saved approved session, not the current
 * Editor draft or an arbitrary same-duration timeline. Missing records remain
 * unverified; this route neither manufactures approval nor requests a new
 * approval for a previously approved unchanged revision. */
object NativeInitialApproval33 {
    class Receipt internal constructor(internal val session:NativeOwnerLifecycle.SessionKey,
        internal val signature:String, internal val scope:T.Scope)
    private fun receipt(session:ApprovedSession,signature:String):Receipt? {
        if(signature!=PresetCatalog.signature(session))return null
        val p=NativeEditor32.consent(session.rules,session.phases)
        return Receipt(NativeOwnerLifecycle.key(session),signature,
            T.Scope(C.exposure(p).filterValues{it>0},C.relations(p,session.rules.poseSeconds.toLong()).values.toSet()).frozen())
    }
    /** Use the existing exact legacy catalog validation and approved revision. */
    fun legacy(store:PresetStore,id:String):Receipt? {
        val opened=runCatching{NativeEditorRecovery32.openLegacy(store,id)}.getOrNull()?:return null
        if(opened.preserved.risk.any{it.state!="RETAINED_APPROVED"}||
            opened.preserved.structure.any{it.state!="UNCHANGED_APPROVED"})return null
        return receipt(opened.session,opened.signature)
    }
    /** Fresh research Editor revision requires the actual complete saved
     * report and matching acknowledged requirements, including ending. */
    fun saved(revision:NativeEditorRecovery32.SavedRevision):Receipt? {
        val s=revision.approved
        val p=NativeEditor32.consent(s.rules,s.phases)
        val report=C.compare(emptyList(),p,s.rules.poseSeconds.toLong(),emptyMap(),emptySet())
        if(report!=revision.report||
            NativeEditor32.requirements(report,revision.required.modeDeviation)!=revision.required)return null
        return receipt(s,revision.signature)
    }
    internal fun scope(s:ApprovedSession,r:Receipt):T.Scope? {
        if(r.session!=NativeOwnerLifecycle.key(s)||r.signature!=PresetCatalog.signature(s))return null
        val fresh=receipt(s,r.signature)?:return null
        return fresh.scope.takeIf{it==r.scope}
    }
}
