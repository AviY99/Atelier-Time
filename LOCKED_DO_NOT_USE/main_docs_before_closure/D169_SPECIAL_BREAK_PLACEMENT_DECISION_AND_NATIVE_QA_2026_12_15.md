# D167 → D168 → D169: special-break scheduling, evidence and approved decision
Date: 2026-12-15. Owner approved the final threshold/tolerance and requested documentation before preparing D169. D169 is a development candidate, not a frozen stable or Play release.

## 1. Source of truth and chronology
- D167 / Code62: 3d488e3bbad9b5d1789f0b5e772c79eb3abc538a. Volume synchronization, new Editor Preparation = 10s (legacy saved 5s retained). Same special-break positioning policy as D168.
- Stable22 D168 / Code63: 07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd, frozen branch stable/android-d168-qa22-user-accepted. Accepted by owner, immutable. D168 added secondary Even three-way ending and compact Preparation label. Compare exact D167/D168 source commits, not the documentation-only main branch.
- Approved D169 / planned Code64: retain ALL D168 behavior, with one limited conditional special-break controller at the existing runtime relocation points. No Editor/UI/preset/clock/notification/signing changes. Not promoted until device acceptance. No paid CI.

## 2. D167 and D168 placement and compensation, exact source behavior
### Editor (unchanged through D169)
ScheduleEngine.generate/chooseAutomatic: construct virtual ordinary timeline after subtracting N*(special duration - ordinary duration) from gross working budget, i.e. class length excluding Summary (NOT net Pose time). Ordinary replacement slots exclude explicit opening-group rests; shared initial regular break can be a slot. Ordered DP chooses N distinct legal ordinals to minimize sum of absolute distances from the centers of actual special breaks to i/(N+1) of gross work period. Actual center includes preceding special deltas. Equal score -> earlier lexicographic ordinal sequence. Build actual timeline; only THEN apply approved final-pose choice, including Even whole-minute floor for first of final pair and remainder to last. No second Editor placement pass. Manual ordinals fixed, count/length preserved, invalid configurations rejected; no automatic tail extension unless explicitly approved.
### Runtime (D145 onward; identical in D167 and D168)
MonotonicSessionTimer.recenterFutureSpecials calls SpecialBreakRebalancer.rebalanceByWork after native FinalPairCompensation.reflow for Next, Restart, Repeat Last. Preview for Next and actual action use the same proposal path; consent remains authoritative. Not invoked on natural phase boundary, Pause/Resume alone or Editor. Real observed Pose seconds include abandoned/repeated attempts, not skipped virtual time, Pause, Preparation, Summary or rests. Add all prospective Pose seconds from the newly entered phase's full start. For N original specials, place remaining specials in ordered distinct eligible unentered slots, minimizing sum |(N+1)*cumulativeWorkBeforeSlot - totalWork*ordinal|, with consumed ordinals retained. Ties minimize number of changed slots, then compare index-list strings deterministically as in source. Current/entered and consumed prefix protected; opening-group slots excluded; manual and special<=ordinary unchanged; genuine remaining specials only. Reassign kinds/durations at eligible slots, retime unentered suffix only; deadline, duration/count of special, total timeline, observed history and saved Class immutable. The older gross-coordinate rebalance helper is not this runtime path.
### Compensation difference
D167 native allocator normally compensates through editable ending pair/cycle rules. D168 does not replace that allocator: only Next, Even, fully unentered editable final pair with matching IDs, after legal ordinary proposal, if the two nearly equal ending durations exceed 25 min, both original intervening and configured extra rest >=5 min. Add exactly one ordinary work/rest cycle immediately before the pair; split remaining work minus extra break into three integer-second durations 1–25 min, difference <=1s. Keep original last two IDs and intervening break, protected prefix; same native validator and no increased planned 25/5 risk. Otherwise use ordinary proposal and existing warning/consent. No effect on Restart/Repeat/Resume or initial finish compensation path. Example B Next at 7.788s credits 1492s: D167 two 27:26 poses; D168 three 16:37/16:37/16:38 with 5-minute rests, total 59:52. This is an allocation change, not a change of placement objective.

## 3. Native evidence, fixture definition and reproducibility
Four phone campaigns compiled real pinned Kotlin domain + EditorInput with QA-only overlays, fixed synthetic clock, identical seeded input opportunities per compared variant (C/D also share inputs). 1000 scenarios per fixture per variant; 600 natural, 300 mixed, 100 intensive; varied Next, Restart, Repeat, Pause, warning consent, recovery attempts and natural progression until fixed deadline. Targeted boundary/late/rapid actions and manual cases. Check original source hashes, topology, physical budget, immutable observed prefix/presets, atomic rejection, warning gates, special lengths/counts, oracle and regression. Archive checksums verified on 2026-12-15 after upload; raw archives kept as owner/chat attachments, NOT committed in GitHub; the exact filenames, SHA256, runner commits and quantitative summary here allow identification/reproduction. Synthetic samples, not 62,000 independent people or evidence of real usage frequency; repeated baseline scripts across campaigns.

| Campaign | QA commit | Main | Supplemental records | Archive SHA256 |
|---|---|---:|---:|---|
| Native-Stress-20261215-111233 | 4493165746058181a3eb0a284c3237c02a37ca1a | 4,000 | 138 | 8192594468fd41a008134d72c174b43ee3a095141f0e9126636be0a2dc25d3e1 |
| Placement-5Way-20261215-115230 | d42d6bb38a890181e9e964fa181ef459048f2c7d | 10,000 | 345 | 5ccd16cea7b99f22c8e5fd8d80514b4b17e647d4853ce13e2c4a57bd3dd1229a |
| Placement-Control-20261215-122358 | 794f2f4bc702507fdf8304b5157f578268965d4e | 38,000 | 1,311 | 626fb6e9d00572a8327ae3bd6fc26193ec146a0fe4432618f7d126ae4012f100 |
| Placement-Short-20261215-123954 | e5ec06a7a7ecfaf471f96ff85dedc49dc688a0fb | 10,000 | 680 | 763a0661e75e545917e3c1ccd3ea43eb4bff78e4c3499736623fd7b78418fdfe |

Archive filename = Atelier-Time-<campaign>.tar.gz. Each contains source-manifest, runner.log, summary.txt/json, fixtures, compressed native per-event/run records and checksums; conditional campaigns also control-decisions.csv and run-metrics.csv. 62,000 main + 2,474 supplemental records, not all supplemental executed (invalid multi-special fixtures among them). All four summary integrity gates PASS, zero main harness faults/violations. No new engine compilation is implied by this evidence.

| Fixture (Even) | Gross total / Summary | Regular Pose / Break / Special | Opening | Initial special start | final regular pair |
|---|---|---|---|---|---|
| A Drawing | 180/15 min | 25/5/15 min | 4×1 + 4×4 min, 6×10s Preparation, shared 5m break | 81m | 17/17m |
| B Sculpture | 180/15 | 25/5/15 | none, Pose First | 85m | 15/15m |
| C | 90/10 | 14/5/10 | none, Break First | 38m | 13/14m |
| D | 90/10 | 14/5/10 | 4×1min, 3×10s Preparation, shared 5m break | 42m30s | 11/11m30s |

One special in every main scenario. C Break First avoids invalid terminal residual. D opening rest shared, not doubled. All initial schedules verified from actual fixture JSON. A/B gross budget 165 min, C/D 80 min. All long-course profiles used same seeds per variant; short-course input chronology adapted to 90 min.

## 4. Quantitative results and decisions
Metric: absolute change of predicted physical special START time between immediately-before and after accepted action, where future special exists on both sides. Threshold counts are runs with >=1 such delta (not counts of actions, not coordinate shift, not elapsed time since class approval). Slot moves counted separately. Paused deadline is modeled outcome (not crash); warnings counts are actions, not unique users. Gross balance uses physical break entry + half configured duration relative to class excluding Summary. Net at entry = actual work before / (observed+planned future work); realized net = actual work before / final actual work. Mean absolute normalized errors in percentage points, combined equal weights; no-entry cases excluded from entry scores; full special threshold allows 2s rounding (>=898s / >=598s). Analysis includes paired cohorts and actual replay, not offline rescoring.
### Stage 1: D167/D168 (2000 each)
| Metric | D167 | D168 |
|---|---:|---:|
| Normal / paused deadline | 1657/343 | 1657/343 |
| 25/5 warnings | 1477 | 1164 |
| fallback runs | 0 | 276 |
| slot move runs | 188 | 151 |
| forecast >=10min | 222 | 263 |
| forecast >=20min | 87 | 140 |
| recoveries | 266 | 271 |

D168 reduces warnings but increases large forecast deltas; not all shifts are caused by relocating slots, and either a natural action-driven shift or a relocation-driven shift matters for participants. Do not remove D168 allocation benefit.

### Stage 2: five-way, 2000 each
| Policy | warnings | slot move runs | forecast >=10/20m | mean joint entry error pp |
|---|---:|---:|---:|---:|
| D167 original | 1477 | 188 | 222/87 | 6.485 |
| D168 original | 1164 | 151 | 263/140 | 6.581 |
| D168 Net (Editor/runtime net) | 1164 | 151 | 263/140 | 6.581 |
| D168 Gross (Editor/runtime gross) | 1164 | 98 | 296/184 | 6.672 |
| D168 Hybrid (50/50 Editor/runtime) | 1163 | 149 | 262/140 | 6.586 |

All 1657 normal, 343 paused. Net produced same results on A/B, not proof for other shapes. Gross fewer moves but worse forecast; permanent 50/50 no material benefit. Retain original Editor/net runtime; use joint balance only when considering exceptional shift. Ten invalid supplemental fixtures in this campaign; no claim for multiple special breaks.

### Stage 3: factorial conditional control (19 policies, 2000 each)
Rows list trigger/actual interventions, runs >=20m, >=25m, mean joint entry error pp.
| Setting | trigger/change | >=20m | >=25m | joint pp |
|---|---:|---:|---:|---:|
| D168 | 0/0 | 140 | 76 | 6.581 |
| S5-T1 | 538/45 | 101 | 35 | 6.533 |
| S5-T2 | 539/54 | 96 | 33 | 6.537 |
| S5-T4 | 546/72 | 81 | 25 | 6.527 |
| S10-T1 | 303/45 | 101 | 35 | 6.533 |
| S10-T2 | 304/54 | 96 | 33 | 6.537 |
| S10-T4 | 309/72 | 81 | 25 | 6.527 |
| S15-T1 | 219/45 | 101 | 35 | 6.533 |
| S15-T2 | 220/54 | 96 | 33 | 6.537 |
| S15-T4 | 222/72 | 81 | 25 | 6.527 |
| S20-T1 | 148/45 | 101 | 35 | 6.533 |
| S20-T2 | 150/52 | 96 | 33 | 6.531 |
| S20-T4 | 151/69 | 81 | 25 | 6.520 |
| S25-T1 | 78/42 | 104 | 36 | 6.532 |
| S25-T2 | 78/44 | 102 | 34 | 6.533 |
| S25-T4 | 78/52 | 94 | 26 | 6.533 |
| half pose-T1 | 266/45 | 101 | 35 | 6.533 |
| half pose-T2 | 267/54 | 96 | 33 | 6.537 |
| half pose-T4 | 270/72 | 81 | 25 | 6.527 |

S20-T4: >=5/10/15/20/25m runs 416/263/198/140/76 -> 411/214/145/81/25. >=20m down 42.1% (paired -2.95pp, approx 95% interval -3.69 to -2.21pp, 59 baseline-only, zero variant-only), >=25m down 67.1%. Mean absolute action delta 5.657->4.832min. A 38->30, B 102->51 >=20m. Gross/net/joint entry 6.123/7.038/6.581 -> 6.069/6.971/6.520pp; joint realized 6.950->6.914. Small mean score changes, no claim of broad real-world improvement. Warnings 1164->1159; normal 1657 unchanged; full special 1716->1711; recovery 271->269 (small adverse differences disclosed). Changed-slot runs 151->190, changes 161->206, returns 10->15; entry drift mean 5.146->4.587min; max forecast drift remains 2226.971s =37.116min; average max drift 224.38->193.96s. Controller stabilizes predicted time, NOT slot identity. It does not anchor to initial approved forecast; less drift is expected, not proof no bias. 38 supplemental fixture errors, not crashes.
Example A-0665 Next: physical forecast 91:32.6 -> native 61:15.5 -> controlled 91:15.5; delta about 30:17 -> 0:17; net/gross cost ~0.22/1.53pp. Select 4pp and 20m for A/B, because lower thresholds trigger more checks with little extra benefit; 25m worse.

### Stage 4: short C/D, 2000 each
| Policy | trigger/change | >=5/10/14/20m runs | joint entry pp | full special |
|---|---:|---:|---:|---:|
| D168 | 0/0 | 362/154/51/3 | 7.561 | 1667 |
| S20-T4 | 3/0 | 362/154/51/3 | 7.561 | 1667 |
| P100-T4 14m | 53/4 | 361/152/47/3 | 7.569 | 1668 |
| P80-T4 11m12s | 115/4 | 361/152/47/3 | 7.569 | 1668 |
| P50-T4 7m | 313/4 | 361/152/47/3 | 7.569 | 1668 |

All normal 1571 / paused 429, warnings 354. P80 vs original: mean delta 4.039->3.987min, recoveries 297->298, returns 10->8; C >=14m 21->19, D 30->28. C joint 5.304->5.324, D 9.825->9.820pp. Realized joint 8.194->8.212pp. Four corrections C-0832 14:22->4:38, C-0952 15:11->3:49, D-0792 16:53->2:07, D-0952 18:22->0:38. Relative 80% (and 50%) also caught two extra targeted cases relative to 100%. 680 supplemental records, no fixture errors. Absolute 20m unsuitable on 14m sessions. Choose capped 80% as balanced policy for all four. No trials of combined formula in final production integration yet; formula exactly matches tested A/B S20-T4 and C/D P80-T4. No proof for other durations or multiple special breaks.

## 5. Owner-approved D169 algorithm (normative)
Pure, deterministic post-processing of existing D168 runtime proposal at Next/Restart/Repeat (including preview); no persisted state, no new setting, no initial anchor. The control is not a cap on forecast shift. Work on single genuine automatic special strictly future both before and after action. Do not alter manual, current/entered, consumed, multiple or equal/shorter specials; do not add behavior on Resume alone. No extra safety permission, no modification of 25/5/physical deadline or native final reflow.
- P = configured regular Pose duration (not opening duration or runtime-adjusted ending duration). Trigger in ms = min(1,200,000, P_seconds * 800). Inclusive >=. For 25m: 20m, 14m: 11m12s. (No arbitrary minimum.) T = 4.0 percentage points.
- Let now be monotonic clock, oldCursor virtual elapsed immediately before operation, priorStart virtual start of old future special. F_old=now+priorStart*1000-oldCursor. After D168 native reflow and net relocation, new entered phase is at its full start C_new; F_native=now+nativeSpecialStart*1000-C_new. D_native=abs(F_native-F_old). If below threshold, return D168 unchanged. Both signs and natural/algorithm-driven causes treated equally. If large, merely evaluate; never automatically force smaller delta.
- Enumerate native proposal plus each strictly unentered ordinary slot outside opening group with configured ordinary duration. Swap kinds/durations, retime suffix; protect prefix, total, count, contiguity. Exclude candidates increasing PlanRestRisk relative to native proposal; original gate still checks active->chosen. For each, W=observed Pose seconds + future Pose from full entered phase, w=observed+future Pose before candidate. G=physical deadline - originalStart - Summary ms. F=physical forecast start. Net E_n=100*abs(w/W-0.5). Gross E_g=100*abs((F-originalStart+half special duration)/G-0.5). E_joint=(E_n+E_g)/2. D=abs(F-F_old). If no positive work/gross budget, native unchanged.
- Let E_best be minimum E_joint of safe candidates incl native. Alternative eligible iff safe, D<D_native, E_joint<=E_best+4pp, E_n<=E_n(native)+4pp, E_g<=E_g(native)+4pp (tiny floating tolerance 1e-9). 4pp is additional permitted error, not absolute error cap or 4% of baseline. At 165min gross 4pp=6m36s extra distance to gross midpoint; 80min=3m12s. Net analog uses actual+future work. Choose smallest D, then E_joint, then prior slot ID if tied, then earlier physical forecast. If no eligible alternative return native regardless of large delta. Never track original approved break forecast in selection.
- Preserve D168 final-three fallback, current warnings, consent/rejection atomicity, immutable saved Class, exact deadline, notification/audio and existing recovery. Do not claim Android QA passed until new DEV build and real-device acceptance. Regression risk of untested forms explicitly recorded.

## 6. Delivery gate
D169 isolated dev from frozen D168. VersionName D-169 and Code64, debug .dev package. Production controller is the tested QA logic without JVM properties or logging globals, with min(20m,0.8*P) constants. Existing full JVM suite plus new regression tests; AndroidTest compile only, no install by script; local Samsung CoGo, no paid CI, no signing/upload. Re-run actual native campaign on integrated source before considering stable, compare to archived accepted policy counts. Device check Next/Restart/Repeat, consent previews, Pause/Resume unchanged, exact finish, background and saved data. Stable22 remains frozen until separate owner approval. Public release/Play declarations remain separate.
