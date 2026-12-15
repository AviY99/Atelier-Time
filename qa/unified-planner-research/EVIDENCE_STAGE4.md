# Stage 4 — compact exact ranking research, 2026-12-15

Status: executed research, not integrated production code. Stable22/D168 frozen; no Android changes, APK, signing or distribution.

## Method and scope
CompactOptimizer.kt enumerates cumulative work sums at Special boundaries instead of individual work compositions. For each fixed count, topology, clean/unrestricted cut and target profile, intersect work-duration bounds with fixed work, nominal cap and safety. A block ends at a qualifying >=300s rest or segment end; its sum interval is capped by residual 1500s accumulated-work allowance. Minimum L1 cost at each feasible sum equals cost at the clipped preferred sum plus absolute distance. Independent blocks combine by adding intervals and costs. Reconstruct lexicographically first minimum-cost witness with residual feasibility intervals. Compare exact integer net/gross/joint numerators and all Stage-3 ties. Ordinary rests shorter than five minutes retain accumulated-work exposure. Special shorter than 300s is explicitly UNSUPPORTED with no plan; requires coupled safety intervals across that boundary. Exact ranking within Stage-3 minimum-count, absolute-safe, requested cap/clean tier, alternating suffix and qualifying Special boundary model. Not general native state or all count/tier choices. Bounded search returns SEARCH_LIMIT without plan; multiple Specials can still require large search. No post-hoc repair.

## Verification
Final Kotlin/JVM compile passed. Independent exhaustive composition oracle: 864 base inputs x three policies = 2592 comparisons; 510 OPTIMAL, 2082 INFEASIBLE, all matched exactly (durations, slots, scores and tie-break). Includes 200 short ordinary rest inputs, 24 two-Special inputs, and initial 640 base inputs. Six named examples verified including A0086, 53min clean/preferred, multi-Special, manual slots, deliberate SEARCH_LIMIT. Separate short-Special probe UNSUPPORTED. No assertion failures. Larger two-Special examples consumed 1733642 and 1595840 nodes: do not claim general real-time readiness. 

## Full archive comparison
Same 435 whole-second regular-to-rest Next static suffix snapshots with future Special; three policies x two tiers = 2610 requests. 2541 OPTIMAL, 69 INFEASIBLE (23 protected planned shortened Session snapshots x three), zero SEARCH_LIMIT; independent validity and score checks passed. Max nodes 103202; 27.944s local JVM batch runtime including process overhead, not Android latency. Stage 3 full comparison exceeded 200s limit. Final ordinary-short-rest extension reproduces initial compact archive aggregates.

|Preferred policy|Net error pp|Gross error pp|Forecast shift s|Mode L1 s|Structural flag fraction|Work s|
|---|---:|---:|---:|---:|---:|---:|
|MODE|6.4035|6.0196|483.8069|0|.0552|4580.7908|
|PLACEMENT|.5301|3.7749|285.6759|241.2552|.9218|4580.7908|
|BAND4|2.1693|3.4109|314.7011|15.6092|.6184|4580.7908|

## Sensitivity
435 snapshots x five preferred-tier BAND allowances = 2175 requests, all OPTIMAL and independently checked, 35.126s local JVM batch. Work unchanged.

|BAND pp|Net pp|Gross pp|Shift s|Mode L1 s|Flag fraction|
|---:|---:|---:|---:|---:|---:|
|0|.5301|3.7749|285.6759|241.2552|.9218|
|2|1.4835|3.7148|279.1103|104.3540|.7701|
|4|2.1693|3.4109|314.7011|15.6092|.6184|
|6|2.5572|3.6353|317.7885|6.0920|.5655|
|8|2.7781|3.7395|319.8644|1.2046|.5402|

BAND is a research cross-objective tolerance relative to placement anchor, NOT D169 stabilization tolerance. BAND4 useful intermediate research point, not final approved preference. Structural flags include protected earlier conditions, not new consent events. Static snapshots are not full dynamic timer replays, not native D169 outcome comparison. No final policy chosen.

## Next
Generalize nonqualifying Special boundaries, bound large multi-Special search, integrate count/eligibility tiers, fixed nonalternating blocks, native IDs/clock/operation adapter and scoped approvals, Editor and paired dynamic native replay. Verify shared preview/commit, atomic cancellation and actual Android resource/time measurement before production replacement. No further authorization needed for research; no production build or release.

## Reproduction
Kotlin/JVM: kotlinc ExactFeasibility.kt JointOptimizer.kt CompactOptimizer.kt -include-runtime -d compact.jar
Python 3: python3 verify_compact.py; python3 compact_policy.py <extracted owner archive>; python3 compact_sensitivity.py <extracted owner archive>.
CompactOptimizer.kt exact tested Git blob e66a9132e1e2849daef34d1efa81acdb55dde6d7, SHA256 74bc4adacb6d8e36ae41b3bd7facf1897d49aa076487d527baaebdee753af79b. Source commit 2f3fc5bbb72eac71c650b94ffd6c9e91b1927090 verified identical. Full local Stage-4 research bundle including scripts/JSON and source delivered in chat; SHA256 e106ae86c30239c50ac0f6a6c9e6c312740de06e8ed65efc6b20c2c3d5d48efa. No raw owner logs or binaries committed.
