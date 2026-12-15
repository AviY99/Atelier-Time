# Unified planner Stage 6 — exact interval optimization and explicit count/risk feasibility
2026-12-15. Baseline research commit 715d0abe210f39f042d4ca17a5a0d87192eca748; tested source checkpoint eb614a2167d6cdfed0372c401228dd16c6804d2e on qa/unified-planner-research-2026-12-15. Stable22/D168 Code63 frozen at 07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd. No Android production change, stable promotion, APK/AAB, signing, or Play activity. No new product rule or final preference policy.

## Provenance
Read the three authoritative handoffs/contract on main before development. Supplied Stage5 ZIP SHA256 dfc7cbb5d8f8f26940d27680771b92d06ecb69b137c0a70f000c08c6765e3310; supplied D170 archive SHA256 4dfa281ad4671ae499caee0350ca8b1612b673978125fcc3671084892ae10ecd. Both and all five original Kotlin blob hashes matched. Kotlin/JVM 1.9.0, JRE 21.0.12.1. Tested local source and GitHub blob responses match:
- ExactFeasibility.kt 2840f9e23e625d33dea7d14575fc680f749d049b
- CompactOptimizer.kt 792895cdb4d250955fd51a8afc655fab5d18c54c
- CoupledAllocation.kt ec172ac126f550c0e352ec5020f16eb644f8629b
- JointOptimizer.kt unchanged bf1bee7f08c2d809d10fb160e9f8598ec99a6023
- UnifiedTail.kt unchanged b89149b1751b30e1ddc7cbf0853d422e3d6ce17c

## Mathematical changes (not product rules)
1. Multi-Special branch-and-bound over integer segment-total intervals [l,h], bisect to singleton unless excluded by an admissible bound. Future cumulative-work intervals incorporate remaining-total constraints. Distance of each net/gross target to its allowed interval is a lower bound; existing nonnegative joint objective and strict score comparisons preserve equal-score candidates and tie rules. No new preference weights. Single-Special stabilization unchanged. SEARCH_LIMIT still returns no chosen plan, never INFEASIBLE.
2. Let m be current segment middle, M remaining segment middle sum, U fixed earlier work, W total, t=W-U-M. Minimum over v in [l,h] of |v-m|+|t-v| = |m-t| + 2*distance([l,h],[min(m,t),max(m,t)]). Triangle inequality gives admissible remaining L1 bound, plus constant segment costs. Exact leaf score retained.
3. For short Specials with safety groups spanning segment boundaries, upper bound any contiguous interval I of work slots by sum across groups G of min(sum hi inside G intersect I, cap_G - sum lo outside I in G). cap_G=1500-prior accumulated work in first group, 1500 otherwise, in absolute-safe tier only. Apply to future prefix sums and differences from fixed earlier prefixes. A short rest does not reset accumulated work. Independent full-group minimum L1 is another admissible bound.
4. CoupledAllocation accepts lower/upper segment totals and exact total W in a relaxed min-cost flow. Earlier fixed sums, current interval, later ranges and real safety group capacities respected. Lower-bound arcs use reward 2W+1: variation of L1 between feasible allocations is at most 2W, so mandatory arcs saturate if possible, and saturation is checked. This is mathematical constraint enforcement, NOT a product scoring weight. Relaxed flow returns an admissible minimum L1 bound or infeasibility of that interval; exact leaf cost and lexical witness retained. A further BAND-specific bound was tested and not retained because no extra original-cap cases were resolved.
5. Alternating skeleton count envelope: W(n)=R+B-nB-S(L-B)-sum(fixedRest-B). Since W(n)>=60n, n<=floor((R+B-S(L-B)-sum(fixedRest-B))/(60+B)); minimum n derived from ordered Special and fixed indexed slots. Empty R=0 handled separately. ExactFeasibility.solve and CompactOptimizer.solve accept optional requiredCount, with existing minimum-count behavior by default for regression. BAND anchor uses same specified count. No cross-count ranking adopted.
6. ExactFeasibility absoluteSafe=false removes 1500 work/safety-group bounds in a separate feasibility tier, not an auto-approval mechanism. For unconstrained structural/risk feasibility within the represented skeleton use clean=false, nominalCap=false, absoluteSafe=false. Positive durations, exact budget, fixed slots and ordered count remain. Prior work matters in absolute-safe tier; risk-allowed witness can be safe or risky. No incremental approval semantics or risky-candidate optimization implemented yet.

## Actual test results
| Test | Result |
|---|---|
| Stage2 exhaustive regression | 974: 246 feasible, 728 infeasible, no mismatch |
| Stage2 boundary/random/targeted | 510: 187 feasible, 262 infeasible, 61 explicit SEARCH_LIMIT; completed witnesses valid |
| Stage4 ranking regression | 2592: 510 optimal, 2082 infeasible; no mismatch |
| Stage5 short/coupled ranking regression | 870: 213 optimal, 657 infeasible; no mismatch |
| Stage6 explicit count feasibility oracle | 1500: 116 feasible, 1384 infeasible; no mismatch |
| Stage6 explicit count ranking oracle | 2250: 102 optimal, 2148 infeasible; no mismatch |
| D169 static archive | 6252 requests on 1042 snapshots: 6183 optimal, 69 strict-tier infeasible, zero limits; aggregate metrics match Stage5 |

New count tests: 180 small randomized contexts (all possible counts in their work-budget envelope plus impossible counts) and two named cases at counts 1/2. Two feasibility tiers, three research ranking policies; 48 context/count pairs feasible in risk-allowed tier but not absolute-safe. Not consent rates. Existing Stage2 diagnostic limits remain explicit.

### Multi-Special paired compiled Stage5/Stage6 (identical 72 requests)
| Node cap | Stage5 optimal/infeasible/limit | Stage6 optimal/infeasible/limit | Same completed full plan/status | Batch elapsed Stage5/Stage6 |
|---|---|---|---|---|
| 100000 | 36/3/33 | 67/3/2 | 39/39 | 3.061/3.079 s |
| 2000000 | 61/3/8 | 69/3/0 | 64/64 | 8.334/2.852 s |

At identical cap 31 of 33 previously limited requests resolved, 93.9% fewer limits. At extended cap both remaining preferred BAND cases resolved (m4 three Specials 274149 nodes, m7 four Specials 173962 nodes). Independently checked validity and score of every new completed plan; exact equality of full plans/status on cases where both searches completed. Not exhaustive oracle for large cases newly resolved. Range and point nodes are not directly equivalent compute units; single JVM batch timing includes startups, not Android latency. Three strict nominal-cap/clean-tier infeasibilities do not mean product impossibility.

Static archive with future Special: 435 contexts x6=2610 requests, 2541 optimal/69 strict-tier infeasible, 14.037s. Without future Special: 607 x6=3642 all optimal, 7.385s. Same recorded aggregate precision as Stage5 (not paired per-plan archive equivalence). The 69 are 23 prior protected-short contexts repeated across three policies, not 69 distinct classes. No new full timer replay or consent-rate claim.

### Explicit-count examples
A-0086 R1824 P1500 B300: n=1 feasible with risk allowed, absolute-safe infeasible (1824s without rest); n=2 762+300+762; n=3 three 408s work and two 300s rests; n=4 four 231s and three 300s rests; n=5 124/125/125/125/125s and four 300s rests. Work totals 1824/1524/1224/924/624s. S53 R3180 P1500 B300 L900: all n=2..8 feasible in the non-clean absolute-safe example; work totals 2280/1980/1680/1380/1080/780/480s. n=2 preferred centered 1140+900+1140; clean 1500+900+780 (regression). No selected cross-count policy, no automatic extra rest, no BAND4 adoption. Examples use nominalCap=false and are static hypothetical plans, not native replays.

## Reproduction
Stage6 full reproducibility bundle Atelier-Time-Unified-Planner-Stage6.zip SHA256 08cc243547c2cac01f34feee40721ad64693b1db38a73a04239f07388f360629, CRC checked, delivered in chat; includes exact Kotlin, prior Stage5 baseline sources, independent Python scripts, JSON/logs, count examples and detailed evidence. Raw private archive not committed/bundled. Compile and run from extracted ZIP:
    kotlinc ExactFeasibility.kt JointOptimizer.kt CompactOptimizer.kt CoupledAllocation.kt -include-runtime -d compact.jar
    kotlinc ExactFeasibility.kt -include-runtime -d exact-feasibility.jar
    python3 verify_exact.py
    python3 verify_compact.py
    python3 verify_coupled.py
    python3 verify_count_stage6.py
    python3 multi_stage5.py
    python3 multi_stage6_extended.py
    (cd baseline-stage5 && kotlinc *.kt -include-runtime -d compact.jar)
    python3 paired_stage6.py baseline-stage5
    python3 compact_policy.py /path/to/extracted/Atelier-Time-User-Choice-20261215-163528
    python3 stage5_no_special.py /path/to/extracted/Atelier-Time-User-Choice-20261215-163528
Original scripts retain original output names; multi_stage5.json in new ZIP is Stage6, multi_stage5_baseline.json is original reference. Detailed local evidence Git blob 444abaccbacb3c884e874ad99dda6d5356603bba; this remote summary includes same results and bundle provenance. No paid CI.

## Remaining research/integration gates
Research kernel still not complete Class planner: 43200s/100-Special numeric research envelope, diagnostic pattern/node budgets, indexed alternating skeleton with homogeneous Special length and fixed indexed slots, default minimum-count research behavior. Explicit count queries not yet a joint global cross-count ranking/frontier. Absolute-safe optimization excludes risk, including existing acknowledged risk; risk-allowed feasibility is not risk-aware optimization or consent. Need generalized fixed nonalternating blocks (openings/prep, manual/entered/consumed IDs, short/equal replacements, both cycle start modes), physical millisecond adapter, incremental planned/observed risk and scoped approval model, cross-count/structure frontier and work/rest/net/gross/delta/stability tradeoff research. BAND4 is experimental, no final policy or arbitrary weights. Preserve provisional D169 single-Special trigger/tolerance in approved scope, retest. Then full native D168/D169/new planner replays on all historical campaigns, A/B/C/D, targeted defects, complex actions/clock/Editor/recovery/persistence/cues and device profiling. No incomplete solver connected to app. No Android build, stable/data or distribution changes. New product priority/rule requires explicit approval; computational limits are not proof of no legal solution.
