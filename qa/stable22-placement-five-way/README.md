# Five-way placement campaign — QA only (2026-12-15)

User approved comparison before any product change. Original reference campaign QA commit 4493165746058181a3eb0a284c3237c02a37ca1a, D167 3d488e3bbad9b5d1789f0b5e772c79eb3abc538a and D168 07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd. 1000 A and 1000 B scripts per variant (10000 main runs, additional targeted tests). Same seeds, chronological opportunities, action mix, recovery policy as previous native campaign. Original sources compiled unchanged for baseline engines. Experimental overlays are applied only to temporary extracted D168 source copies; never commit changed application files.

| Variant | Editor | Runtime |
|---|---|---|
| D167 | original gross | original net |
| D168 | original gross | original net |
| D168-Net | net | original net |
| D168-Gross | original gross | gross |
| D168-Hybrid | 50% net + 50% gross | 50% net + 50% gross |

For N specials, each target fraction i/(N+1). Gross error uses center of special within physical course duration excluding fixed Summary, including pauses. Net error uses performed plus future Pose time, excluding Preparation, rest, pause and summary. Normalize each error by its own total; Hybrid minimizes sum of average absolute normalized errors. No hysteresis in this experiment, keep original tie handling and eligibility/protection rules. Runtime scores candidate gross centers after accounting for changed break lengths and earlier selected slots; do not treat virtual time as elapsed time. Editor net/hybrid score includes approved Even split when legal. This fixed-end campaign does not test changed pre-start finish-time correction. Original one-special A/B fixtures must pass; supplemental multi-special fixtures may fail creation and are separately logged. Oracle covers one future special after accepted Next/Restart/Repeat; original source checks remain active. Exact private eight-Next log unavailable, approximate case retained.

Report shifts (forecast, net coordinate, net target, slot ID), reversal/return, warnings, fallback, recovery, completion, no-entry, and actual observed duration of Special Break. Gross entry metric = physical actual entry plus half configured duration, not actual midpoint if cut short. Net at entry = work performed before break divided by work performed + remaining planned; realized net uses actual work by end. Compare same-script paired cohorts, completed and completed-full-special (>=898 seconds observed) to expose selection effects. Synthetic profiles not real-world frequency. Do not change stable or promote a variant based on preliminary data. No signing, build of APK/AAB, installation, paid CI or upload.

Run on Samsung CoGo from repository root using pinned QA branch run.sh. It produces summary.txt, summary.json, full per-action and per-run logs and checksums in Download. Source anchor uniqueness checked via GitHub reads; compilation and run not yet verified by authoring environment (GitHub host cannot resolve locally). Only actual JVM outputs count as execution evidence.
