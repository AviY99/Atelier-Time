package atelier.research.nativebridge

import atelier.research.nativebridge.DecisionTree33 as D
import atelier.research.nativebridge.NativeConsentAlternatives33 as C
import atelier.research.nativebridge.NativeNominalSelection33 as N
import atelier.research.nativebridge.NativePreviewTransaction as T
import atelier.research.nativebridge.NativeBoundaryAdapter as A
import atelier.research.unified.UnifiedSearch as U
import com.ateliertime.domain.*

fun main(){
    var checks=0;var cases=0;var actual=0
    fun ck(ok:Boolean,msg:String=""){checks++;check(ok){msg}}
    val a=D.Option("a","a",D.Scope.ACCEPTED)
    val b=D.Option("b","b",D.Scope.ACCEPTED)
    val c=D.Option("c","c",D.Scope.EXPLICIT_APPROVAL_REQUIRED)
    val h=D.Option("h","h",D.Scope.HARD_INVALID)
    val unverified=D.Option("u","u",D.Scope.NOT_VALIDATED)
    val unique=D.PreferenceProof(D.Preference.UNIQUE,setOf("a"))
    val equal=D.PreferenceProof(D.Preference.EQUIVALENT,setOf("a","b"))
    val undefined=D.PreferenceProof(D.Preference.RULE_UNDEFINED,emptySet())
    val incomplete=D.PreferenceProof(D.Preference.PROOF_INCOMPLETE,emptySet())
    val within=D.PlacementProof(D.Placement.CERTIFIED_WITHIN_8PP)
    val above=D.PlacementProof(D.Placement.CERTIFIED_ABOVE_8PP,setOf("b"))
    val noSpecial=D.PlacementProof(D.Placement.NOT_APPLICABLE)
    val noPlacementProof=D.PlacementProof(D.Placement.PROOF_INCOMPLETE)
    val noException=D.ExceptionProof(D.ExceptionComparison.NOT_NEEDED)
    val needsConsent=D.ExceptionProof(D.ExceptionComparison.REQUIRED,setOf("c"))
    val cleanAndConsent=D.ExceptionProof(D.ExceptionComparison.REQUIRED,setOf("a","c"))
    val missingRule=D.ExceptionProof(D.ExceptionComparison.RULE_UNDEFINED)
    val missingProof=D.ExceptionProof(D.ExceptionComparison.PROOF_INCOMPLETE)
    fun route(expected:D.Outcome,selected:List<D.Option<String>>,exceptions:List<D.Option<String>> = emptyList(),
              preference:D.PreferenceProof=unique,placement:D.PlacementProof=within,exception:D.ExceptionProof=noException,
              search:D.Search=D.Search.COMPLETE,coverage:D.LegalCoverage=D.LegalCoverage.RESEARCH_DOMAIN_ONLY):D.Result<String>{
        cases++;val r=D.decide(search,coverage,selected,exceptions,preference,placement,exception)
        ck(r.outcome==expected,"${r.outcome} != $expected")
        ck(r.options.none{it.scope==D.Scope.HARD_INVALID||it.scope==D.Scope.NOT_VALIDATED})
        if(r.outcome==D.Outcome.AUTO_PROPOSAL)ck(r.options.size==1&&r.options.single().scope==D.Scope.ACCEPTED)
        return r
    }
    route(D.Outcome.AUTO_PROPOSAL,listOf(a,b,h))
    route(D.Outcome.AUTO_PROPOSAL,listOf(a),placement=noSpecial)
    route(D.Outcome.USER_EQUIVALENT_CHOICE,listOf(a,b),preference=equal)
    route(D.Outcome.USER_PLACEMENT_CHOICE,listOf(a,b),placement=above)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a),placement=above)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a),placement=noPlacementProof)
    route(D.Outcome.OWNER_GENERAL_RULE_REQUIRED,listOf(a,b),preference=undefined)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a,b),preference=incomplete)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a,unverified))
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a),search=D.Search.INCOMPLETE)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(h))
    route(D.Outcome.USER_BLOCKED_CHANGE_INPUT_OR_CANCEL,listOf(h),coverage=D.LegalCoverage.PROVEN_FULL_LEGAL_DOMAIN)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,emptyList(),coverage=D.LegalCoverage.RESEARCH_DOMAIN_ONLY)
    route(D.Outcome.USER_CONSENT_OR_MODE_CHOICE,emptyList(),listOf(c,h),exception=needsConsent)
    route(D.Outcome.USER_CONSENT_OR_MODE_CHOICE,listOf(a),listOf(c),exception=cleanAndConsent)
    route(D.Outcome.AUTO_PROPOSAL,listOf(a),listOf(c),exception=noException)
    route(D.Outcome.OWNER_GENERAL_RULE_REQUIRED,emptyList(),listOf(c),exception=missingRule)
    route(D.Outcome.OWNER_GENERAL_RULE_REQUIRED,listOf(a),listOf(c),exception=missingRule)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,listOf(a),listOf(c),exception=missingProof)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,emptyList(),listOf(c),exception=noException)
    route(D.Outcome.ENGINEERING_PROOF_REQUIRED,emptyList(),listOf(c),exception=needsConsent,search=D.Search.INCOMPLETE)
    // Exhaustive finite truth-table of proof states. Independent safety
    // invariants apply to every route; invalid proof payloads tested separately.
    for(search in D.Search.values())for(coverage in D.LegalCoverage.values())for(hasAccepted in listOf(false,true))
        for(hasConsent in listOf(false,true))for(pref in listOf(unique,equal,undefined,incomplete))
            for(placement in listOf(within,above,noSpecial,noPlacementProof))
                for(ex in listOf(noException,missingRule,missingProof,if(hasAccepted)cleanAndConsent else needsConsent)){
                    val selected=if(hasAccepted)listOf(a,b,h)else listOf(h)
                    val exceptions=if(hasConsent)listOf(c)else emptyList()
                    val r=D.decide(search,coverage,selected,exceptions,pref,placement,ex);cases++
                    ck(r.options.none{it.scope==D.Scope.HARD_INVALID||it.scope==D.Scope.NOT_VALIDATED})
                    if(search==D.Search.INCOMPLETE)ck(r.outcome==D.Outcome.ENGINEERING_PROOF_REQUIRED)
                    if(r.outcome==D.Outcome.AUTO_PROPOSAL)ck(hasAccepted&&pref.status==D.Preference.UNIQUE&&r.options.single().scope==D.Scope.ACCEPTED)
                    if(r.outcome==D.Outcome.USER_EQUIVALENT_CHOICE)ck(pref.status==D.Preference.EQUIVALENT&&r.options.size>1)
                    if(r.outcome==D.Outcome.USER_BLOCKED_CHANGE_INPUT_OR_CANCEL)ck(coverage==D.LegalCoverage.PROVEN_FULL_LEGAL_DOMAIN&&!hasAccepted&&!hasConsent)
                    if(r.outcome==D.Outcome.USER_CONSENT_OR_MODE_CHOICE)ck(ex.status==D.ExceptionComparison.REQUIRED&&r.options.any{it.scope==D.Scope.EXPLICIT_APPROVAL_REQUIRED})
                    if(r.outcome in listOf(D.Outcome.OWNER_GENERAL_RULE_REQUIRED,D.Outcome.ENGINEERING_PROOF_REQUIRED))ck(r.options.isEmpty())
                }
    ck(runCatching{D.PreferenceProof(D.Preference.EQUIVALENT,setOf("a"))}.isFailure)
    ck(runCatching{D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,listOf(a),emptyList(),D.PreferenceProof(D.Preference.UNIQUE,setOf("x")),within,noException)}.isFailure)
    // Actual frozen instrumented native proof states. No fabricated equality
    // or full-legal coverage, and no timer commit.
    val rules=SessionRules("tree33","tree",28*60,60,poseSeconds=360,shortBreakSeconds=60,specialBreakSeconds=180,specialBreakCount=1)
    val engine=ScheduleEngine();val initial=engine.generate(rules)
    val plan=if(initial.needsFinalPoseChoice)engine.generate(rules,FinalPoseChoice.remainder())else initial
    ck(plan.canApprove);val session=engine.approve(plan,true)
    val review=T.Review{p->T.Additional(p.report.structure.filter{it.state in listOf("NEW","CHANGED")}.map{it.relation}.toSet(),(p.reentryRisk?.excess?:0)>0)}
    val start=1_000_000L;var clock=start
    val timer=MonotonicSessionTimer(session){clock};timer.researchEnableIdentityTracking();timer.start();clock=start+11_345;timer.update()
    val snapshot=timer.recoverySnapshot()
    val rem=T.Request(A.Action.NEXT,session.phases[1].id,U.Mode.REMAINDER,U.Risk.ANY,budget=500_000)
    val frame=timer.researchCapture(rem).captured!!.frame
    val r=C.preview(frame,rem,review);actual++
    ck(r.route==C.Route.EXPLICIT_TRADEOFF_REVIEW&&r.acceptedExact.isEmpty())
    val options=(r.alternateEndings.flatMap{it.accepted}+r.unrestricted.filter{it.kind==C.Kind.NEW_APPROVAL_ZERO_MODE_LOSS}).mapIndexed{i,v->D.Option("native-$i",v,D.Scope.EXPLICIT_APPROVAL_REQUIRED)}
    ck(options.isNotEmpty())
    val detailed=D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,emptyList(),options,undefined,noPlacementProof,missingRule)
    ck(detailed.outcome==D.Outcome.OWNER_GENERAL_RULE_REQUIRED&&detailed.options.isEmpty())
    // A real nomination frontier with incompatible structure is not
    // certified equivalent merely because all witnesses are safe/accepted.
    val req=T.Request(A.Action.RESTART,session.phases[0].id,U.Mode.EVEN,U.Risk.ANY,budget=500_000)
    val captured=timer.researchCapture(req).captured!!.frame
    val n=N.runtime(captured,req,review);actual++
    ck(n.nomination.reason=="NOMINAL_TOPOLOGY_OR_ENDING_TRADEOFF_UNRESOLVED")
    val structural=n.nomination.candidates.mapIndexed{i,v->D.Option("structure-$i",v,D.Scope.ACCEPTED)}
    ck(structural.size>1)
    val unresolved=D.decide(D.Search.COMPLETE,D.LegalCoverage.RESEARCH_DOMAIN_ONLY,structural,emptyList(),undefined,noPlacementProof,noException)
    ck(unresolved.outcome==D.Outcome.OWNER_GENERAL_RULE_REQUIRED&&unresolved.options.isEmpty())
    ck(timer.recoverySnapshot()==snapshot)
    println("decision_tree33 assertions=$checks finite_proof_cases=$cases actual_native_requests=$actual native_exception_state=${detailed.outcome} native_structural_state=${unresolved.outcome}")
}
