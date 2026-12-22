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
