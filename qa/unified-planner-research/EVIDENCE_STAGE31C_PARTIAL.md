# Stage31c partial — identity ledger across plan revisions
2026-12-17. Research branch only. Stage31 remains OPEN. Starting head 3a2124666195c3eb920938f11a8cb80c2a291051 (Stage31b partial), not Stage30. Stable22/D168 Code63 frozen at 07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd; D169 unaccepted. Approved contract and Repeat B unchanged.

## Implemented
NativeIdentityLedger31 is a pure immutable per-Class-generation ledger of all issued phase IDs (including retired, never entered IDs), current active identity keys, and provenance completeness. Retained IDs keep kind, PoseSource, and openingGroupId; timing and display numbers are not identity keys. Fresh IDs are deterministic relative to the same ledger and proposal reservations; a candidate must allocate before solver scoring and scoped consent, never rename after scoring. Advance is pure; preview/cancel do not reserve IDs durably. Restore validates active identity metadata against issued records. Legacy bootstrap reserves known original, active and history IDs but explicitly cannot recover all retired unobserved IDs. The caller must exclude non-phase pause IDs from history input. No new legal restrictions, ranking, time limits, eligibility or consent policy. Reentry duration changes under Repeat B do not erase identity or history.

## Executed verification
Local Kotlin/JVM compilation with exact D168 Models.kt blob cf0539e30b60891b78ae0a70fad9c511f9f35467 (verified using git hash-object), new NativeIdentityLedger31.kt blob a4cd7abb794276934321e43a3f4c181118f2ed9e and VerifyIdentityLedger31.kt blob 78734adcac7b95840da10731dcea17aed4c68794. Compiler exit 0, JVM exit 0, empty compiler log.
```
kotlinc Models.kt NativeIdentityLedger31.kt VerifyIdentityLedger31.kt -include-runtime -d verify.jar
java -jar verify.jar
chains=96 transitions=11520 retired=11236 restore_values=2870 stale_rejections=5618 assertions=83530
```
Independent set oracle, repeated grow/shrink/reuse, known historical-ID collision, retained kind mutation, deterministic preview, restoration of ledger values, incomplete legacy provenance, immutable input/output. These are synthetic identity transitions against the native model, NOT timer action replays, solver comparisons, durable file recovery or a performance gate. Stale rejection count is cases, each with two assertions. The component has not been connected to solver, owner or checkpoint codec. It does not prove atomicity, generation fencing, complete legacy history, or physical time. The active key map is not an exact snapshot comparison; caller must use existing snapshot CAS and checkpoint generation/sequence.

## Next
Wire issued IDs into all topology generation before optimization and consent, carry ledger through exact preview and both clock revalidation paths, commit together with scope and snapshot, extend checkpoint codec and recovery under Stage30 generation fencing. Verify actual native timer full compile and action replays with both starts, opening/preparation, short/equal merge provenance, retired IDs, clock, recovery, cancellation and Repeat B. Complete remaining legal layouts; do not turn diagnostics into product refusals. Stage32 not started. Existing archived Stage05–30 and Stage31a/b retained. Local git DNS unavailable; text source transferred via GitHub connector and hashes checked. No Android, Stable22, signing or Play change.
