# Unified planner research — Stage 1, actual local Kotlin evidence
2026-12-15. Owner approved holistic redesign; this is an independent research kernel, NOT an application candidate. Stable22 D168 Code63 remains frozen. D169/D170 are comparison artifacts, never merge them into production as incremental patches.

## Contents
- UnifiedTail.kt: integer-second homogeneous editable suffix solver. Enumerates feasible counts from budget, nominal outer blocks plus mode-specific ending, ordered special slot combinations (manual/fixed slots supported), 25/5 accumulation, structural A/B flags, gross/net, single-special stabilization and preferred vs clean candidate. No Android dependencies.
- verify.py: independent exhaustive duration-composition oracle over small inputs, filtered to the **same explicit template family**; independent arithmetic/risk/metric checks, targeted and seeded randomized cases. Does not claim global optimality outside the family.
- archive_slices.py: independent snapshot extraction from existing D169 native event logs. Exact whole-second, running, regular-to-rest Next only, fixed target break and Summary removed from budget. No action is actually committed, no subsequent event sequence is re-simulated. Other action types and fractional/paused cases excluded.
- EVIDENCE.md: verified results and limitations.

## Reproduce locally (no Android build/install)
From this directory, with Java, kotlinc, Python 3:
    kotlinc UnifiedTail.kt -include-runtime -d unified-tail.jar
    python3 verify.py
Optional archive comparison with the already extracted private archive directory:
    python3 archive_slices.py /path/to/Atelier-Time-User-Choice-20261215-163528
Do not upload raw private archives or logs to GitHub. Output JSON files generated locally. Python stdlib only. No cloud CI.

## Architecture gate
The current code is deliberately isolated. A finite exact result only means complete **within the implemented family and limits**. NO_TEMPLATE is not mathematical infeasibility; SEARCH_LIMIT is not a refusal justification. Do not connect to production until the general constrained planner, exact clock/state adapter, approvals, oracle, whole native action replay and performance gates pass. See approved contract in main documentation. No versionCode/APK changed.
