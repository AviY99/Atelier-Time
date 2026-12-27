# Stage31d2b partial — research owner identity wiring
2026-12-17. Research baseline f82b157f64ea81b6102027039de15e71736b8b4e. Stable22 D168 Code63 frozen; approved rules and Repeat B unchanged. Stage31 OPEN.

Implemented pure NativeIdentityOwner31 state transitions: explicit tracked research mode, new Class initialization, legacy migration with incomplete provenance, checkpoint restore validation, exact proposed ledger compare/commit and sticky diagnostics after unsupported legacy identity reuse. Existing untracked comparator mode remains explicit. Added NativeTimerOwnerMembers31D.kt.txt and build_timer_owner31d.py (do not overwrite previous owner harness). Source routes ledger through capture, direct commit, clock-only rebase, Special certificate, routed commits, save and restore; validates pure update before live mutation; keeps owner monitor. Natural clock servicing remains independent. Legacy native planner calls are retained for historical comparator, and a tracked legacy identity fault is a research diagnostic, not approved product refusal. Full generated native owner and integrated checkpoint not compiled or run. No new policy.

Executed local Kotlin/JVM component verification (exact Models.kt cf0539e30b60891b78ae0a70fad9c511f9f35467, prior identity modules at exact hashes; NativeIdentityOwner31.kt 4453142274f7c812ea2bea294aee1d6d73c4bab1, VerifyIdentityOwner31.kt ac0a6531b9e7e1a5fd1e55994c55352193e53225):
```
kotlinc Models.kt NativeIdentityLedger31.kt NativeIdentityPlan31.kt NativeIdentityCheckpoint31.kt NativeIdentityOwner31.kt VerifyIdentityOwner31.kt -include-runtime -d verify.jar
java -jar verify.jar
cycles=1536 migrations=1536 detected_faults=1536 assertions=24709
```
Compiler exit0, JVM exit0; two unnecessary non-null assertion warnings in test only. Synthetic owner-state transitions, not actual timer calls, storage IO, v1/v2 full codec, CAS or clock certification tests. Direct GitHub DNS in compiler container failed again; exact tested component files locally available and Git blob hashes verified on upload.

Next full native compile with new owner generator and actual timer replay, both clock paths with ledger enabled, v1/v2 complete checkpoint save/claim/recovery, verify legacy comparator diagnostics and actual identity/consent/history; then remaining merged layout search and provenance. Stage32 not started. No Stable22, production, APK or Play changes.
