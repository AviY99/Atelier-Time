# Stage 27 — history-aware recovery and scoped suspended checkpoints
2026-12-17. Stage26 checkpoint 3e4b3f457ffe3d61e591ec8f0db834f9a13d7e15; tested research source checkpoint c7da6465fe06d0740caab703c58cbfd5ac2790d9. Stable22 D168 remains frozen; no production dispatch, Android build, release, or new product policy. Owner-approved Repeat B unchanged.

## Implementation and limitations
Native capture explicitly distinguishes retrospective history (including unknown recovery gaps) from the old archive input convention of an observed prefix followed by planned future. The old convention remains default for archive callers. NativeHistoryEvidence sums every documented work fragment, even after gaps; accumulates documented work since the last documented qualifying rest, retains unknown duration/fragment count and a separate unresolved-gap flag. Unknown is neither actual work nor qualifying rest. Only observed SHORT_BREAK/SPECIAL_BREAK >=300 seconds resets documented accumulation and unresolved-gap relevance; OTHER/pause does not. Reentry projection uses all documented past work and actual proposed future, not old virtual work. Native history-aware optimizer and clock-only/certificate comparisons use the historical input; existing planned risk and ranking are unchanged. Running recovery now preserves a zero-second unobserved marker for a positive subsecond missing interval. Unknown durations still have native whole-second granularity, not exact millisecond measurement.
Replay/reentry calculations with missing history are diagnostic documented-work estimates, not a claim about true exposure. Choice exposes explicit evidence and a research-only review-required flag for unresolved work replay or unresolved reentry without an intervening qualifying proposed rest. Such a choice is not applied by research transaction/commit. This is an unresolved consent-policy gate, NOT a newly approved product prohibition or warning. Other research proposals can be examined/applied using documented-work placement and existing planned-risk requirements. The flag clears for a subsequently documented qualifying rest; full qualifying Repeat rest clears the projected reentry accumulation (not the historical gap). No inferred approval. Clock revalidation includes unknown markers and all subsequent relevant observations. No final user-facing materiality/unknown-gap policy.
Scoped PAUSED/STOPPED restore checks approved session key, clock translation, deadline, cursor and suspension consistency, retains exact suspended state, history, scope and pause carry. A subsequent explicit existing Resume transaction is evaluated at actual current clock and fixed deadline. This isolated restore path does not alter existing legacy auto-resume behavior or establish a new UI flow. No durable serialization/Android storage yet. Original synchronized owner remains; new owner revision invalidates previous receipts. No final terminal/eligibility, retry or UI wiring.

## Executed validation
Full isolated timer27.jar compile exit0 (six existing warnings). VerifyRecovery27.kt blob 481f3f1d3e5f022740f76a03755d098a8c89fd1f:2213 counted assertions,32 suspended scoped restores and explicit resumes,48 missing-gap running restores (32 same-phase including16 subsecond markers;16 across-rest),32 unresolved replay diagnostics with no mutation,32 observed qualifying-rest resets and16 full Repeat rest projected resets. Checks archive-vs-retrospective distinction, 299/300-second rest boundary, unknown pause/rest not counted as real rest, continued documented work, deadline/clock/session mismatch, scope, pause carry and duplicate receipt. All passed. These are synthetic fixtures, not historical archive replays.
VerifyLifecycle27Regression.kt 7ff02d8bb204d3dcf61b7b78b691e3446ac74708: adapted precisely one expected historical-gap capture status OUTSIDE_CAPTURE_DOMAIN -> READY. 2976 assertions pass,32 sequences/140 normal commits/12 real two-thread contests/456 distinct revisions, same prior aggregate outcomes. VerifyTimer26Regression:3603 checks/120 paired accepted and committed. VerifySpecialClock26Regression:2798 checks,96 contexts/93 certified/applied/2 unproven/1 no witness/465 full oracle matches, same aggregate outcomes. VerifyReentry15:241 targeted assertions. Total11831 counted assertions across five suites. Separately VerifyNativeBoundary:2400 boundary requests (2396 prepared/4 outside) and4792 fixed-layout tier requests (3740 witnesses/1052 no witness); immutability and exact risk predicates pass. All six test compile and execution exit0. Not distinct lessons or historical replay; no new moving-clock, device, long-duration, storage/audio evidence. Stage25 latency blocker remains.

## Source provenance
Exact local/remote Git blobs at tested research checkpoint:
- NativeHistoryEvidence.kt 6403193bd0602cd7fce60a3bd83773d6fae5e7dd
- NativeBoundaryAdapter.kt aced910dfda2e70f493c4dcb349ba6f5d1b744bd
- NativeSnapshotTransition.kt d5c563f4e55a7190e59f00c380a0bc88b510aaba
- NativeTailOptimization.kt 432cdc7adc4c83cb4876f78edbda5a6af917f4a6
- NativeSpecialOptimization.kt 463acb0440a452c6682b9a5c1f6063ab14b170e0
- NativePreviewTransaction.kt 2b1971c181c3490bee557775865dc0456a8336c2
- NativeClockRebase.kt 900f99b24f31ea99e456bca3b6eebe855ca2bb11
- NativeSpecialClockCertificate.kt 877fb4e00dd0bc9f99c5fbf69514fce75eed5237
- NativeOwnerLifecycle.kt ad181c5d072105338e0874ff843194d9b707c498
- NativeTimerOwnerMembers27.kt.txt ef8d9ae426db351a4b7ac778e5ab7379fc0c7dfc
- build_timer_owner27.py 39907caf1d8c49653a4644eeb3605bd17dec51a8

## Reproduce
Stage26 ZIP SHA256 303e11d160c89d469cb85d4825d365fafbf966b4a88a4a4309aeb04f3b0fd201 checked. Stage27 ZIP Atelier-Time-Unified-Planner-Stage27.zip SHA256 c0118dac30c9f1b22ae7a300509aa0e21bab268aa88ef847056c9ca857437dd9,441 files/600414 bytes CRC verified. Bundle includes current sources, generated isolated timer, tests/logs/prior evidence; no compiled jars/raw archive.
    python3 build_timer_owner27.py native-normalized native-owner27
    bash compile27.sh
    bash run27.sh
    kotlinc -classpath timer27.jar -Xfriend-paths=timer27.jar VerifyNativeBoundary.kt -d VerifyNativeBoundary27.jar
    java -Xmx768m -cp VerifyNativeBoundary27.jar:timer27.jar atelier.research.nativebridge.VerifyNativeBoundaryKt

## Next authorized gates
Durable checkpoint/scope encoding and validated restoration (no premature Android production wiring), typed retry/refresh/terminal routing, precise unknown-gap UI/consent decision without silent safety relaxation. Complete remaining topology/identity/Editor/opening/prep/both starts/D142/legacy, historical D168/D169/new paired multi-action replay, 3/6/9/12-hour multi-Special workload, robust moving-clock latency, device/storage/audio/clock tests. Only after validation sole production path and DEV for owner acceptance. Stable22 frozen; no new product rule or promotion.
