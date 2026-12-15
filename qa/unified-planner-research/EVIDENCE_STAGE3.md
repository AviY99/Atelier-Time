# Stage 3 — joint ranking research, 2026-12-15
Executed research, NOT production-ready. Stable22/D168 frozen. Source JointOptimizer.kt blob bf1bee7f08c2d809d10fb160e9f8598ec99a6023, exact tested bytes. Full reproducibility bundle delivered in chat as Atelier-Time-Unified-Planner-Stage3.zip, SHA256 25a4629026e4f1f60736b31acbcebd9a6db8a0661736450511288abe066b5c9b. Contains Kotlin sources, independent Python oracle, archive scripts, aggregate JSON and detailed evidence; no private raw logs.

## Method and verification
For explicitly requested absolute-safe, clean/unrestricted, nominal-cap/uncapped tier, exact feasibility selects minimum count, then branch-and-bound searches unrestricted integer duration compositions and joint Special slots. Objective profiles are scoring targets rather than constraints. MODE: L1 mode loss, singleton penalty, tail count, then placement. PLACEMENT: raw gross (Editor-like) or net (runtime), joint, then mode. BAND: minimize mode loss within configurable 4pp net/gross/joint of raw reference. BAND tolerance is a research policy, not established equivalent to D169. MODE/BAND stability within comparable optimal-mode tier only, raw PLACEMENT no stability. Exact integer placement numerators; explicit search limits return no chosen plan. 
Local compilation passed. 576 small cases x 3 policies = 1728 independent exhaustive ranking comparisons; 540 optimal / 1188 infeasible, all matched. Six named examples (including deliberate limit); A0086 762+300+762, 53min preferred 1140+900+1140, clean 1500+900+780. During a performance probe a legal incumbent had a nonfinal profile score; corrected to null-on-limit, recompiled and reran oracle and sample successfully. 

## MODE archive comparison
1042 exact whole-second regular-to-rest Next snapshots, 2084 preferred/clean requests. 1042 preferred optimal, 1019 clean optimal, 23 clean infeasible as previously shown (prior protected shortening); 1016 preferred clean, 26 flagged including 23 prior-protected, 3 with distinct clean optimal plan. Not counts of new consent events. No limit on MODE requests. MODE comparison to Stage 1 research prototype on 435 remaining-Special snapshots (not D169 native outputs):
|Fixture|Samples|Net pp old/new|Gross pp old/new|Mean shift s old/new|
|---|---:|---|---|---|
|A|75|1.178 / 8.672|1.870 / 7.907|295.573 / 545.080|
|B|137|1.367 / 7.865|1.960 / 6.864|510.153 / 607.416|
|C|133|1.112 / 4.989|3.757 / 5.658|192.368 / 325.241|
|D|90|1.766 / 4.379|2.903 / 3.696|356.700 / 478.911|
Work time same within comparisons. Do NOT select MODE order as final: placement deteriorates markedly. Archive re-run with stricter search step accounting before final null-on-limit guard; optimal results unaffected by guard.

## Performance blocker
Full policy comparison on 435 snapshots timed out after 200s. Deterministic sample 8 per fixture (32), 192 policy/tier requests, 5000-step cap: MODE preferred 32 optimal, clean 30 optimal/2 infeasible. PLACEMENT and BAND each preferred 1 optimal/31 limited, clean 2 optimal/2 infeasible/28 limited. Only 1 matched preferred snapshot, no generalizable ranking claim. Independent oracle tests passed but the exact optimizer is NOT ready for practical runtime. Need compact cumulative-work-at-special-boundaries interval/DP or convex constrained optimization rather than enumerate every composition, compare joint tradeoff policy and stability with full archive and oracle before native integration. Still pending exact clock/state/phase adapter, scoped incremental consent/risk, all actions, Editor and full native dynamic replay. No APK, no app source changes, no paid CI/signing/upload. No further authorization needed for approved research.
