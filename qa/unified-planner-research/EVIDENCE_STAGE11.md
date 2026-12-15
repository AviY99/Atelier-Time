# Stage 11 — exact independent safety-group allocation and unique optimum shortcut
2026-12-15. Baseline Stage10 23242b5c8dbd5dfe9228c333121a70558dab8c95. Tested source checkpoint 1083589619c99a9791861c7ac222ebd84cb2f186. IndependentAllocation.kt blob ea2493675247603ab4463c2a210949616f988750; UnifiedSearch.kt blob c61d57901f7c57bcbfe02fac2b53a03601661acc. Both verified identical to compiled local source. No new product limit, rule, ranking, Android integration, build or release.

## Exact simplification
Within unified joint search, if there are no scored Special boundaries, structural tier is ANY and each consecutive pair of work phases is separated by qualifying rest >=300s, safety capacities are independent per ID. For fixed profile targets t_i and intervals [l_i,h_i], m_i=clamp(t_i,l_i,h_i), minimum L1 for fixed work W is sum |m_i-t_i| + |W-sum m_i|. Feasible optimum coordinates all deviate from m_i in the same direction. Use [m_i,h_i] if W>=sum m_i, else [l_i,m_i], and suffix interval sums to choose the same decimal textual tie as Stage10. Fixed opening/nonregular work unchanged. Optional per-ID caps remain identical to PrefixFlow; not product eligibility restrictions. General flow remains when prerequisites fail. Additionally loss=0 fixes every regular duration to target and all nonregular durations are fixed, so canonical tie needs no repeated flow solves; cross-layout ties still compared. No cross-count pruning or new policy.

## Actual validation
- 2700 previous exhaustive requests: 3132 strata, 1098 optimal/2034 no witness in requested tier, all exact plan/score/status matches (1.315s JVM batch).
- 2160 new independent-group exhaustive requests: 80 deterministic contexts x3 modes x3 risk tiers x3 policies, 1377 optimal/783 no witness in tier, all exact matches independent Python enumeration (0.752s). Bounds around 100,1000,1500, old exposure, fixed opening, rest 300/301/900 and textual ties.
- 607 domain generation/integration requests rerun, 603 independent generation comparisons/1346 layouts, two integrated examples and two deliberate limits, all passed.
- 42 targeted probes: 41 COMPLETE/1 deliberate SEARCH_LIMIT, 205 optimal/7 no-witness strata, independently checked. 12.847s while two compiler processes ran; no speed comparison.
- 288 paired archive requests across 16 static contexts x first two safe counts x3 modes x3 policies, exact plan/score match with Stage6 (2.466s with other processes running). Stabilization/forecast disabled as before. Not native timer replay.

## Practical duration
Identical Stage10 inputs, 7s host timeout, 30000 diagnostic nodes, Even/MODE/SAFE/ANY, P25/B5. Separate JVM per request incl startup; witnesses checked exact budget, bounds and zero exposure.
|Hours|All counts (no Special)|Stage10 seconds|Stage11 seconds|Stage11 optimal/no witness in safe tier|One Special typical count Stage10/11 seconds|
|---:|---:|---:|---:|---:|---:|
|3|30|2.530|0.294|24/6|0.224/0.216|
|6|60|>7 timeout|0.568|48/12|0.527/0.275|
|9|90|>7 timeout|1.224|72/18|1.242/0.343|
|12|120|>7 timeout|3.019|96/24|2.966/0.494|
All eight COMPLETE. No counts discarded. One 15m auto Special, all possible slots at typical counts 6/12/18/24, 5/11/17/23 layouts. 3h all-count elapsed speedup 8.6x in separate host measurements, not statistical device benchmark. Long all-count multi-Special workload not measured here; no claim every 12h configuration fast. No ceiling adopted.

## Reproduce
Stage11 ZIP Atelier-Time-Unified-Planner-Stage11.zip SHA256 671ada112a777ba527e9df67e5cb6fff6da78d7e3cca8021b128a277999e3501, 131 files, 233859 bytes, CRC verified. Contains exact tested sources, new verify_independent_stage11.py, prior tests/evidence, logs, and Stage10 source snapshot (txt), no JAR/private archive. Compile:
    kotlinc ScopedConsent.kt ScopedFeasibility.kt PrefixFlow.kt IndependentAllocation.kt UnifiedSearch.kt UnifiedCli.kt -include-runtime -d unified.jar
    kotlinc ScopedConsent.kt ScopedFeasibility.kt PrefixFlow.kt IndependentAllocation.kt UnifiedSearch.kt AlternatingDomain.kt DomainCli.kt -include-runtime -d domain.jar
    kotlinc ExactFeasibility.kt JointOptimizer.kt CompactOptimizer.kt CoupledAllocation.kt -include-runtime -d compact.jar
    python3 verify_unified.py
    python3 verify_independent_stage11.py
    python3 verify_domain.py
    python3 probe_unified.py
    python3 compare_stage10_allpolicies.py
    python3 practical_duration_stage10.py 3 6 9 12
Logs verify11.log, independent11.log, domain11verify.log, probe11.log, archive11.log, practical11.log. Two existing Kotlin shadowed-name warnings only.

## Next
Prioritize approved D169 single-Special stabilization (not yet integrated), native immutable topology/state/clock adapter and complete scope lifecycle. Also compare all-count multiple-Special performance and cross-count tradeoffs; no BAND4 default or arbitrary weights. Keep 3/6/9/12h workload tests. Full paired actual native D168/D169/new replays and device/persistence regression before production replacement and DEV. Stable22 frozen. No signing/Play.