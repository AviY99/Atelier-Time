# Stage31d2a partial — checkpoint ledger payload and storage contract
2026-12-17. Research branch only, baseline 858c24dca524ce5544c281c91cc39a86f7a07b8c. Stage31 OPEN. Stable22 D168 Code63 remains frozen. No changed product rules, approval, priority, Repeat B, timing, eligibility or production release.

## Implemented
NativeIdentityCheckpoint31 serializes issued metadata, active ID membership and completeness in the same binary payload. Existing checkpoint body checksum and generation/sequence CAS remain the intended protection. Version 2 inner checkpoint writes the optional ledger; decoder accepts v1 without claiming provenance (null), and v2 with validated ledger; outer envelope version unchanged. OwnerLifecycle pure save/restore carries ledger, validates history IDs excluding pause records. Lifecycle save refuses ledger regression (erasure, retired-ID resurrection, changed prior identity or completeness). These three integration files are source edits only, not yet compiled or executed; old owner still uses null unless next integration enables it. Null legacy comparator path remains for reproduction, not a product policy. Existing legacy checkpoints cannot recover missing retired unobserved IDs; no complete history claim. No full checkpoint or native timer action newly tested.

## Executed component verification
Local Kotlin/JVM with exact D168 Models.kt cf0539e30b60891b78ae0a70fad9c511f9f35467, prior NativeIdentityLedger31.kt a4cd7abb794276934321e43a3f4c181118f2ed9e and NativeIdentityPlan31.kt ea77d6a32d9ade8e9061fdb39ccd64073c63eb2d. New NativeIdentityCheckpoint31.kt 435371d72ac9c29480db349f7d94096f133df3aa and VerifyIdentityCheckpoint31.kt f9138230271f9972e55a8b389ee9f024078f8500 exact hashes matched before upload.
```
kotlinc Models.kt NativeIdentityLedger31.kt NativeIdentityPlan31.kt NativeIdentityCheckpoint31.kt VerifyIdentityCheckpoint31.kt -include-runtime -d verify.jar
java -jar verify.jar
rounds=1600 truncated=1600 assertions=20812
```
Final compiler and JVM exit0, empty compiler log. First component run failed at assertion24: serializing issued IDs without explicit active membership allowed reconstruction using a retired phase in a mismatched active plan. Added explicit active membership and validation; final rerun passes. Tests use real byte-array serialization and synthetic plans, not disk IO, outer lifecycle, actual timer actions or native optimizer. Full source checkout blocked by DNS in compiler container; connector works.

## Next
Enable ledger in actual research owner at Class start, preserve on both clock paths, handle old checkpoint migration explicitly, never silently fall back to null after identity fault. Verify v1/v2 full checkpoint compatibility, CAS saves/claims/recovery, actual timer and full research compile. Complete merged layouts and remaining Stage31 gates. Stage32–39 unchanged.
