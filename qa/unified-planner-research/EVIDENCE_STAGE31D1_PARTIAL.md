# Stage31d1 partial — identity ledger propagation into proposal paths
2026-12-17. Starting head 1aff735e69d25f5caad8a300e2d46348bc9a2e61. Stage31 remains OPEN. Stable22 D168 Code63 frozen at 07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd. Research only, approved product rules and Repeat B unchanged.

## Source changes (integration NOT yet compiled)
NativeIdentityPlan31 centralizes pre-solver deterministic namespace allocation from all issued IDs and pure expected/live ledger compare-and-advance. NativeBoundaryAdapter Capture carries immutable optional ledger; exact/same-state checks include ledger. NativeSpecialOptimization, NativeTailOptimization and NativeTailDomain allocate new IDs from reserved namespace before scoring and consent. NativeSnapshotTransition capture validates ledger/active identity match, apply checks live ledger, derives the next ledger before any proposed history/state update and returns it with the pure Update. Both clock revalidation paths propagate/check the ledger. Legacy null ledger remains an explicit research comparator compatibility path with no complete provenance; actual owner still calls null until wired. IDENTITY_LEDGER_MISMATCH and IDENTITY_LEDGER_REVIEW are research diagnostics, not approved product refusal rules. No changed timing, ranking, approval or legal topology policy.

## Executed component verification
Exact local source hashes checked: Models.kt cf0539e30b60891b78ae0a70fad9c511f9f35467, NativeIdentityLedger31.kt a4cd7abb794276934321e43a3f4c181118f2ed9e, ScopedConsent.kt 2b235da9a6396401cc6042b763f6ead46e71a4a0, NativeIdentityPlan31.kt ea77d6a32d9ade8e9061fdb39ccd64073c63eb2d, VerifyIdentityPlan31.kt 8080f463840e5770a5de375137420db9318d36b3.
```
kotlinc Models.kt NativeIdentityLedger31.kt ScopedConsent.kt NativeIdentityPlan31.kt VerifyIdentityPlan31.kt -include-runtime -d verify.jar
java -jar verify.jar
cycles=1280 consent_comparisons=2560 assertions=19203
```
Compiler and JVM exit 0, empty compiler log. Synthetic identity growth/removal/regrowth, deterministic namespace, stale and retired ID rejection, actual ScopedConsent compare with old 25/5 and B approvals, and fresh relationship IDs. Both namespace prefixes tested. No actual optimizer or timer run, no A-specific fixture, no checkpoint IO, no performance gate. Eight integration source files changed by exact anchor replacement, not compiled together. Local direct GitHub DNS still unavailable; connector text copied for the tested components and exact Git blobs checked.

## Remaining
Wire actual owner and persistent checkpoint codec with Stage30 fencing, migration and legacy comparator handling. Compile complete native research source and replay both clock paths, cancellation, Restart/Repeat B, and recovery with the ledger enabled; verify no legacy null path in unified owner. Complete remaining topology including merged ordinary/short/equal and provenance. Stage32 not started; no APK/Play/stable change.
