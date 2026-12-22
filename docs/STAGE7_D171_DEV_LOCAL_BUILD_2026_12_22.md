# Stage 7 — D171 / Code66 DEV local build (step 1 of 4)

2026-12-22. Owner approved step 1 of the four-step continuation: compile and build isolated DEV only. Owner reconfirmed the standard development workflow: assistant prepares the source and code/command; user runs it in Samsung Code on the Go. The project is out of research and back in development. Follow [phone-only cost/build policy](https://github.com/AviY99/Atelier-Time/blob/07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd/docs/COST_AND_BUILD_POLICY_2026_10_29.md), the existing D168/D169 local-build scripts and Android on-device procedure. No GitHub-hosted Android build/CI dispatch, no paid cloud processing, no release.

## Identifiers and source

- DEV branch `dev/unified-planner-v4-stage7-2026-12-21`. The preceding source integration is `4b7b91480413cfa6ecf3b9a5818bd60224e86758`; documentation checkpoint `cf2a18508c723c37b879d336f6cfc62e69bb7eb8`.
- D171 / Code66 designated as the new DEV identifier only, ahead of D169/Code64 (built, not accepted), reserving the historical D170 research iteration; not an acceptance or Stable update. Only DEV Gradle version metadata changes, no algorithm, app behavior or V4 core change. App tree after metadata change: `3092067ae201cd623f902b5ae043e4a91b1edfce`.
- Stable22 D168/Code63 at `07a1ebfc7cce10ed1d57ad70154dba81e6a5a3bd` remains frozen, including Git branch `stable/android-d168-qa22-user-accepted`. Research V4 at `8bc84a3bba2a2b7db2ebebe4e76800ccf0a21486` unchanged.
- Existing debug package `com.ateliertime.android.dev`, label Atelier Time DEV, app's original approved splash SHA256 preserved. DEV APK does not replace Play package `com.ateliertime.android`.

## Local execution

From the existing CoGo Atelier Time terminal, switch with guarded git fetch/switch/fast-forward to the dedicated DEV branch, without reset or modifying existing tracked local edits. Open/use `android-native` project; run `bash tools/build_d171_v4_dev_on_phone.sh`. The helper uses the real CoGo Gradle 9.6.1 launcher and native Android SDK36 AAPT2 override, inherited from D168/D169. Runs only `:app:assembleDebug`. No unit/instrumentation tests, no solver runs, no Android install, no signing/upload of AAB, no Play operation. Checks only source identity/version/package, APK output metadata and approved image/artifact hashes, not planner correctness.

Download directory outputs:
- `Atelier-Time-D171-Code66-DEV-<shortSHA>.apk` (not a released/verified APK).
- `Atelier-Time-D171-Code66-DEV-<shortSHA>-manifest.txt`.
- `Atelier-Time-D171-Code66-DEV-<shortSHA>-build-<timestamp>.log`.

No automatic overwrite/cleanup/push. User returns local success/error output and log/manifest details. Do not report a successful APK or move to step 2 until actual evidence. Step 2 integrated verification, step 3 performance, step 4 documented closure remain separate approval gates. Existing 122/158 proposed verification scope unchanged; zero tests authorized in build step.

## Phone-build preflight correction (2026-12-22)

The user's terminal screenshot showed successful Git fetch/switch to the DEV branch, then `D android-native/app/src/main/assets/atelier_splash_approved_d139.png` and `STOP: Tracked phone-side source edits; preserve them before building.` Gradle was not reached; no compilation outcome or APK was observed. The D171 script had omitted the approved-app-artwork recovery step already present in D168 and D169. Restore that established order: verify the artwork Git object, restore only the missing approved file from HEAD (without replacing existing files or symlinks), verify its hash, then check for any other tracked edits. Keep all other tracked changes protected. The correction changes only the local-build helper and documentation, not Android app source, V4, release state or test authorization. Resume from the already-selected DEV branch with `git pull --ff-only && bash tools/build_d171_v4_dev_on_phone.sh`. No new QA run or cloud build.

## First Kotlin compilation result and UI-only correction (2026-12-22)

Phone build at `223cf6142aa45500d91e56e663bd8028273a3ea8` reached `:app:compileDebugKotlin` and failed after 2m 28s. The screenshot reported unresolved `clock` at SessionEditorScreen.kt:1835 followed by type-inference and `displayName` errors on the same expression. The timer tab already declares `val timer = liveTimer`; the active planning mode label must read `timer?.planningMode`, not the out-of-scope `clock` variable. The single-line UI correction does not alter calculation, mode choice, persistence or timer behavior. The corrected app tree is `013c457867c1aeee26511fe4aad7655fc55a834a`; update only the existing build helper's pinned app-tree hash. D171/Code66 stays unchanged, no new testing or CI build. Re-run from the existing phone terminal using the same pull/build command; Android compilation remains unverified until a successful user build.

## Successful local Android DEV build — 2026-12-23

Owner supplied a terminal screenshot at approximately 00:39 Israel time confirming the corrected D171/Code66 build on the Samsung Code on the Go environment. Evidence transcribed from the screenshot (the raw APK, log and manifest remain on the device and were not independently downloaded):

- Built commit: `b8ccf7e950a2b0339e888da2f17f0163ffaab66f` (app tree `013c457867c1aeee26511fe4aad7655fc55a834a`).
- Build: Gradle 9.6.1 / SDK 36 / `:app:assembleDebug`.
- Output: `DEV PACKAGE/VERSION METADATA AND APPROVED SPLASH PASS`; `D171 LOCAL DEV BUILD PASS`.
- APK: `/storage/emulated/0/Download/Atelier-Time-D171-Code66-DEV-b8ccf7e9.apk`.
- Reported APK SHA256: `1d49c605820f67563f039d00e36349e1dc02267252902eabf45eab4947668f9b`.
- Manifest: `/storage/emulated/0/Download/Atelier-Time-D171-Code66-DEV-b8ccf7e9-manifest.txt`.
- Log: `/storage/emulated/0/Download/Atelier-Time-D171-Code66-DEV-b8ccf7e9-build-20261223-002527.log`.

Step 1 (compile and assemble isolated DEV) is complete. This is an observed build success, not execution or correctness evidence for V4 on Android. No tests, installation, AAB signing, Play upload or release performed. The next step requires explicit approval for integrated verification at the already proposed scope (122 scenarios, 158 planned user planning requests, up to 200 actual planner calls), with the 8 performance scenarios included in that scope, not extra. Stable22 remains frozen; DEV is not promoted. Preserve the built commit identity even as subsequent documentation-only commits advance the branch.

## First installation and startup blocker — 2026-12-23

Owner reports D171 DEV installed successfully but crashes a few seconds after opening. This is the user's observed startup failure; exception type, cause and exact startup path are not yet known. Request the existing Termux wireless ADB crash-buffer excerpt scoped to process `com.ateliertime.android.dev`. Do not clear logs/data, uninstall, change the model, or run broader tests to diagnose this report. No separate QA scenario execution or performance results claimed. Step 1 build PASS remains valid; Android runtime acceptance is blocked pending crash diagnosis and a focused correction.

## Root cause from actual Android bug report — 2026-12-23

The owner's interactive Android bug report contains three D171 DEV crash records on 2026-12-23 (00:43:54, 00:44:04, 00:44:21 Israel time), all `java.lang.OutOfMemoryError`. The VM reports a 268435456-byte (256 MiB) growth limit and approximately 6 MB free when a 6299224-byte allocation fails. Device properties: `dalvik.vm.heapgrowthlimit=256m`, `dalvik.vm.heapsize=512m`. See [filtered crash evidence](STAGE7_D171_STARTUP_CRASH_EXCERPT_2026_12_23.txt); full device report is intentionally not uploaded to GitHub because it may contain personal/system data.

Stack: SessionEditorScreen.kt:657 → V4Planning.editor:359 → placementChoices:102 → Decisions4A.independentReference:148 → Placement4A.reference:119 → Placement4A.solve:219 → Network.minimize:62 → ExactAlgebra4A.Integer.min/less → ExactAlgebra4A.operation/node:24. This is the actual independent Special-break placement reference computation reached after nomination, not a compiler/installation failure. ExactAlgebra4A is byte-identical to pinned V4; the failing Network.minimize, reference and independentReference bodies are identical to pinned V4 (the Android export/identity interfaces added other code). Editor evaluates on startup when no saved approval is present. Existing fresh defaults are 180 min total, 15 min summary, 25 min session, 5 min ordinary break, one 15 min automatic Special, no opening, Pose-first, default Even/Optimize. These are the source defaults, not a separately logged raw input from the crash. The previous 513 MiB research peak was total JVM RSS, not Android Java heap; it cannot establish device compatibility.

Recommended next action, **not authorized/executed**: isolate a DEV-only Android manifest `android:largeHeap="true"` configuration experiment (device declared larger heap 512 MiB; actual sufficiency not established); rebuild locally with the established CoGo helper, then one startup retest of the unchanged default input. No model, user rules, default input, reference decision, or solver change. If still insufficient, investigate exact allocation reduction and correct reference invocation without changing mathematical results; propose any engine/logic change separately for owner approval. Even a successful startup at 512 MiB does not prove acceptable integrated performance or full-domain safety. No new tests or builds executed in this diagnosis.

## Owner decision: normal Android memory budget only (2026-12-23)

Owner rejected the proposed larger-heap configuration; do not enable largeHeap or require extra memory settings on user devices. Supersedes the prior largeHeap recommendation. Alternative proposed, not approved for implementation: inspect ownership and live heap retention (including whether overlapping editor computations retain stale structures; actual overlap has not been demonstrated), then compact the exact algebra representation. `ExactAlgebra4A` currently retains an object-list of Node records, a boxed HashMap unique table and boxed `Op` memo keys/values; failure occurred growing that list. Use compact primitive indexed storage/interning (node identity and exact operations preserved), eliminate redundant per-entry object allocations, and consider lifecycle/recomputation of purely memoized results only where exact equivalence is demonstrated. Do not remove a legal domain coordinate, bypass independent-placement reference rules, introduce heuristic search, change mathematical weights/thresholds/modes or change input defaults. Actual savings unknown until measured. Before modifying core implementation or running verification, obtain owner approval and agree on small focused correctness/performance scope, beginning with unchanged startup case on the 256 MiB device. If exact compact representation is still insufficient, present further evidence and a new proposal rather than increasing heap. No code or test changes in this documentation commit.

## Owner-approved exact storage optimization — 2026-12-23

Owner approved proceeding after rejecting largeHeap. See [implementation and proposed verification scope](STAGE7_D171_EXACT_ALGEBRA_MEMORY_COMPACTION_2026_12_23.md). Android copy of ExactAlgebra4A replaces boxed node list/unique table with chunked primitive storage and exact full-key interning; operation cache is a bounded exact-key disposable memo, never a bound on the admissible planning domain. Mathematical operators, plans, balances, rules, UI defaults and heap settings are unchanged. New app tree `6b9a8e97e7069306b4fa357819cecf58f46b12f6`; only update the same D171 local build helper's app-tree guard. Kotlin/Android build and runtime memory outcomes unverified; no QA executions authorized or performed here. D171/Code66 unchanged, research V4 and Stable22 preserved.
