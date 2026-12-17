package atelier.research.nativebridge

import com.ateliertime.domain.TimerTick
import atelier.research.nativebridge.NativePreviewTransaction as T

/** Research dispatch result, not a product refusal, UI wording or retry policy. */
object NativeActionRouting {
    enum class Route { READY, COMMITTED, CANCELLED, ACKNOWLEDGE, REFRESH, RETRY_PROOF,
        SERVICE_CLOCK, TERMINAL, DOMAIN_REVIEW, HISTORY_REVIEW, INVALID, UNKNOWN }
    data class Result(val route:Route,val reason:String,val tick:TimerTick?=null,val preview:T.Preview?=null,
        val captured:NativeSnapshotTransition.Captured?=null,val certificate:NativeSpecialClockCertificate.Certificate?=null)
    fun status(reason:String,preview:T.Preview?=null):Result = Result(when(reason){
        "READY"->Route.READY
        "CANCELLED"->Route.CANCELLED
        "ACKNOWLEDGEMENT_MISMATCH","ACKNOWLEDGEMENT_CHANGED"->Route.ACKNOWLEDGE
        "STATE_CHANGED","CLOCK_CHANGED","BUDGET_CHANGED","OBSERVATION_CHANGED","BOUNDARY_CHANGED",
        "PROPOSAL_CHANGED","STALE_SNAPSHOT","STALE_BOUNDARY","CONCURRENT_CHANGE","ELIGIBILITY_NOT_ESTABLISHED"->Route.REFRESH
        "CERTIFICATE_EXPIRED","PLACEMENT_REVALIDATION_REQUIRED","INTERVAL_UNPROVEN","ENDPOINT_PLAN_CHANGED","SEARCH_LIMIT"->Route.RETRY_PROOF
        "NATIVE_BOUNDARY_PENDING"->Route.SERVICE_CLOCK
        "DEADLINE_REACHED","OUTSIDE_ACTIVE_STATE","TERMINAL_PROTECTED"->Route.TERMINAL
        "HISTORY_REVIEW_REQUIRED"->Route.HISTORY_REVIEW
        "NO_WITNESS_IN_DOMAIN","NO_WITNESS_IN_FIXED_LAYOUT","OUTSIDE_ALTERNATING_DOMAIN","OUTSIDE_TAIL_DOMAIN",
        "OUTSIDE_ADAPTER","OUTSIDE_CAPTURE_DOMAIN","OUTSIDE_BOUNDARY","OUTSIDE_CERTIFICATE_POLICY"->Route.DOMAIN_REVIEW
        "INVALID_PROPOSAL"->Route.INVALID
        else->Route.UNKNOWN
    },reason,preview=preview)
    fun preview(captured:NativeSnapshotTransition.Captured,request:T.Request,review:T.Review):Result {
        val p=T.preview(captured.frame,request,review)
        return status(p.status,p).copy(captured=captured)
    }
    fun certify(receipt:T.Receipt,captured:NativeSnapshotTransition.Captured,review:T.Review):Result {
        receipt(receipt)?.let{return it}
        val p=NativeSpecialClockCertificate.certify(receipt,captured,review)
        return status(p.status,p.fresh).copy(certificate=p.certificate)
    }
    fun committed(tick:TimerTick)=Result(Route.COMMITTED,"COMMITTED",tick)
    fun receipt(receipt:T.Receipt):Result? = when {
        !receipt.accepted->status("CANCELLED")
        receipt.acknowledged!=receipt.choice.required->status("ACKNOWLEDGEMENT_MISMATCH")
        receipt.choice.historyReviewRequired->status("HISTORY_REVIEW_REQUIRED")
        else->null
    }
}
