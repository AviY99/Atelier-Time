# D171 Code66 DEV · Run finish draft and graphical choices · 27 December 2026

The owner reported a successful CoGo build and installation of bb20b967. One Optimize Run screenshot records 3341 ms total, 46 ms Rank, 17 ms Select, 3146 ms Breaks, 128 ms Compare and 2 ms Display. These are measurements from the previous build only. The chosen fixed finish returned to review after confirmation.

## UI change
Following the owner's instruction, Change finish time opens an independent hour/minute draft. No per-step feasibility requests or speculative adjacent calculations. Cancel or dismiss discards the draft. OK closes the picker and submits one target for the selected mode. This replaces the Run wheel's previous intermediate red-stop behavior. The ordinary suggested finish still prepares on dialog entry. An already executing request may finish before the submitted one acquires the existing mutex. Only the current request key can supply a result. Mode changes invalidate the previous choice and approvals. The shared choice rows show a proportional phase strip, grouped regular durations and special offsets. Full Run schedule is expandable after selection. Exceptions remain explicit and DEV timings are collapsed.

## Remaining issue
The fixed target is exact. Whole seconds at OK may differ from whole seconds at confirmation and physical start. The UI now flags an expired preview instead of repeatedly submitting it. It cannot start an expired plan. Use original duration explicitly restores a moving finish and requires fresh confirmation. Scheduling a future start awaits an owner decision. Solver latency per call remains unaddressed. No model, planner, timer, preference, stable, or research change.

App tree 01f765613ffcd7cb0a375fed261ee412e6870243. Existing phone build helper updated only for its source pin. No build or tests run here. Android usability and performance remain unverified.
