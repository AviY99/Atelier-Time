# Stage 10 — integral prefix flow and practical duration probes
2026-12-15. Stage9 baseline 2a90f29502adf8cac9503e0b930d3e77b5151015. Tested Stage10 source checkpoint 61b0437313abad5dc2269ad921bdfeb2656171ec. PrefixFlow.kt blob 6a6c39a0a9a2abd66c675fa0e3db49e3693267eb and UnifiedSearch.kt blob 725ffa769542460b9dfaa71d931620c1dbad7103 verified identical to local compiled source. Stable22 unchanged. No new rule/preference, app integration/build, signing or release.

## Method
For each fixed topology and ending profile, represent work seconds as integral flow through two ordered chains. A global prefix chain supplies each pose; its flow at boundary j equals cumulative work through j. Per-rest-group chain collects pose durations, with caps 1500+old exposure per ID in NO_INCREASE, 1500 in SAFE and budget-equivalent cap in ANY. Qualifying rest resets local chain; short rest/preparation does not. Every feasible allocation corresponds to a feasible integral flow and vice versa. Pose and global prefix bounds represented by arc capacity and mandatory lower-bound arcs. Convex absolute-deviation objectives represented by finitely many constant marginal-cost pieces. Dominating mandatory-arc reward exceeds possible full objective variation; saturation checked. This is mathematical constraint enforcement, not product preference. Exact lexicographic scalarization using proven score variation bounds within stratum preserves Stage9 research priority; no discretionary weights. BigInteger costs, Long flow. On fixed profile single/tail are constants. Preserve previous textual tie by computing extrema of each coordinate in optimal integral-flow face, selecting lexicographically first integer and fixing it before next coordinate. Research tie preservation, not new final product policy.
MODE and PLACEMENT close a box if canonical optimum meets requested structural tier. BAND constrains sums of convex absolute deviations across global prefixes; independent term minima derive necessary prefix ranges by binary search (exact for single boundary). If canonical optimum violates BAND, split a global prefix range; if violates structural tier, split a pose range. Never discard entire box merely because a witness is disallowed. Research risk/structure tiers remain optional, not product eligibility. D169 stabilization not yet included, no cross-count final ranking. Diagnostic node cap does not bound all computation within one flow.

## Actual tests
- 2700 Stage9 exhaustive oracle requests rerun: 3132 strata, 1098 optimal/2034 no witness in tier; exact plan/score/status matches. Even 810, Remainder 1080, Custom 810. Local batch 1.102s.
- 607 generation/integration requests rerun: 603 independent generation comparisons/1346 layouts, targeted examples and deliberate limits, no mismatches.
- Identical 42-request Stage9 probe: Stage9 23 COMPLETE/19 SEARCH_LIMIT, Stage10 41 COMPLETE/1 deliberate SEARCH_LIMIT. All 18 previous genuine limits resolved; 205 optimal/7 no-witness completed strata vs 124/7 before. Independent witness checks. Max reported nodes 1608 (mixed-SAFE-BAND); Stage10 batch 5.787s. Node work differs, no Android benchmark. Flow-only experiment left six genuine BAND limits; prefix projection/branching resolved them. Two harmless Kotlin shadowed-name warnings.
- 96 archive requests previously timed out now exact matches with Stage6. Expanded to 288 requests on same 16 static contexts, first two zero-excess counts, 3 modes x3 policies, all Stage6 OPTIMAL and Stage10 COMPLETE, exact full plan/score parity. The 96 are subset, not additional independent tests. Stage10 JVM batch 1.791s, no device timing/full native replay. SAFE/unrestricted structure; D169 stabilization and forecast disabled for parity.

## Practical durations — owner clarification
Owner said normal 3h, long 6–9h; potential cap 9–12h only if computationally needed. Do NOT adopt cap: S53 (53 minutes) was already Stage9 performance problem, resolved in Stage10. Complexity depends on counts, placements and constraints, not just duration. Test MODE/Even/SAFE/ANY structure, 25m nominal, 5m rest. All counts without Special vs ONE typical count floor((T+300)/1800) with all possible placements of one 15m Special. Separate JVM per request; 7-second host diagnostic timeout, 30000 box-node budget. Every returned witness independently checked for budget, bounds and safety.
|Hours|All counts no Special|Typical count, one movable Special|
|---|---|---|
|3|30 counts COMPLETE, 24 optimal/6 no witness in safe tier, 2.530s|6 work, 5 layouts COMPLETE, 0.224s|
|6|60 counts HOST_TIMEOUT 7.024s|12 work, 11 layouts COMPLETE, 0.527s|
|9|90 counts HOST_TIMEOUT 7.015s|18 work, 17 layouts COMPLETE, 1.242s|
|12|120 counts HOST_TIMEOUT 7.020s|24 work, 23 layouts COMPLETE, 2.966s|
No timeout interpreted as infeasibility. 3h all counts still slow for interactive use; need exact cross-count comparison/dominance bounds and flow tie optimization rather than unapproved count/duration gates. Typical-count probes do not prove all-count multi-Special performance. Continue representative 3/6/9/12h workloads and actual device profiling. No product duration ceiling adopted.

## Reproduce
Stage10 ZIP Atelier-Time-Unified-Planner-Stage10.zip SHA256 60740f5262c06fe2982666c3a76425b15074878e52678f6acb0fca6129921f30, 118 files, 216035 bytes, CRC verified; includes exact tested code, scripts, logs, local evidence, earlier evidence and static derived fixtures. No private raw archive or JAR. Stage9 ZIP SHA256 88e892cc0971f67b7816e269a3afb7381470dd4e8670a420e348e2e84a394856 verified.
    kotlinc ScopedConsent.kt ScopedFeasibility.kt PrefixFlow.kt UnifiedSearch.kt UnifiedCli.kt -include-runtime -d unified.jar
    kotlinc ScopedConsent.kt ScopedFeasibility.kt PrefixFlow.kt UnifiedSearch.kt AlternatingDomain.kt DomainCli.kt -include-runtime -d domain.jar
    kotlinc ExactFeasibility.kt JointOptimizer.kt CompactOptimizer.kt CoupledAllocation.kt -include-runtime -d compact.jar
    python3 verify_unified.py
    python3 verify_domain.py
    python3 probe_unified.py
    python3 compare_unified_archive_extended.py
    python3 compare_stage10_allpolicies.py
    python3 practical_duration_stage10.py 3 6 9 12

## Next gates
Efficient exact cross-count/topology search and flow tie optimization; all relevant risk/mode/structure/work-rest/net/gross/delta/stability tradeoffs; D169 approved single-break stabilization retest. Native structure generation/IDs/manual/entered/consumed/short-equal, opening and preparation, both starts; exact physical clock, immutable transaction adapter, Editor D142, action semantics, scope lifecycle and actual replay risk. Full actual paired native D168/D169/new replays and device/storage regression before sole production path and DEV. No new product duration/count limit or BAND4 default. Stable22 frozen.
