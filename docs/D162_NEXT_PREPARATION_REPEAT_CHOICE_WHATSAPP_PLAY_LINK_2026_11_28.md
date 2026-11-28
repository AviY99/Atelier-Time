# D162 — Next preparation summary, Repeat Last choice, WhatsApp share target (2026-11-28)

**Status (2026-11-28): D162/Code56 Samsung local BUILD PASSED and 348/348 JVM tests PASSED (0 failures/errors/skips); AndroidTest COMPILED BUT NOT EXECUTED. DEV APK available in Downloads. Installation, functional on-device QA and user acceptance still pending. Do not mark Stable20/Stable21 or a Play release.**

## 2026-11-28 18:43 (Asia/Jerusalem) — corrected D162 Samsung BUILD PASS

The user supplied a Samsung terminal screenshot proving the corrected D162/Code56 guarded script succeeded after the old D146 AndroidTest lambda signature was fixed. Exact reported outcomes:
- `D162 JVM ACTUAL: tests=348 failures=0 errors=0 skipped=0`.
- D158 background notification tests 8/8 PASS; all five D161 suites PASS (5 + 2 + 4 + 4 + 2); D162 preparation repeat-choice tests 5/5 PASS.
- `D162 FULL JVM PASS`, `D162 SPLASH HASH PASS`, `D162 LOCAL BUILD PASS`.
- Output APK: `/storage/emulated/0/Download/Atelier-Time-D162-Code56-DEV-QA.apk`.
- Build log: `/storage/emulated/0/Download/Atelier-Time-D162-Code56-QA-20261128-183626.log`.
- **AndroidTest COMPILED, NOT EXECUTED; no APK auto-install, no AAB or Google Play upload.**
- Debug application ID `com.ateliertime.android.dev` is separate from the installed Play package `com.ateliertime.android`.

**NEXT:** install the DEV APK **over existing D161 DEV** (do not uninstall/clear data), then check exact Next two-line Preparation+Session, both Repeat Last choices and physical finish, and WhatsApp draft containing the Play URL instead of Instagram. Report user results before accepting a new stable checkpoint.

## Nov 28 — user QA: all D162 features work EXCEPT WhatsApp recipient cannot open Play URL

User reports **all D162 features work** on phone except the outgoing WhatsApp link. Confirmed outgoing payload:
```text
Atelier Time — an art studio timer for artists
Google Play:
https://play.google.com/store/apps/details?id=com.ateliertime.android
```
The URL structure and package ID are correct, but Google Play Console last confirmed **Internal Testing only**, not publicly available Production. For uninvited recipients, the store listing link will not open an installable app. This is a **distribution/link availability issue**, not failure of the WhatsApp sharing intent or wrong package ID. The developer must obtain the **actual track opt-in link** in Play Console → Test and release → Testing → Internal testing → Testers → How testers join your test. Do not invent a `play.google.com/apps/testing/` or `apps/internaltest/` URL. Internal opt-in still needs authorized testers; **no public access until Production launch**. Once the real opt-in link is furnished, make an explicitly marked **testers-only** WhatsApp share or configurable/appropriate prelaunch share text on a separate DEV revision and QA it. After approved public rollout, use the official production listing URL. No code, AAB or stable branches changed in response to this user report.

**Acceptance status:** D162 timer/Next/Repeat Last behavior reported working by user; **D162 overall NOT fully accepted** because the WhatsApp link does not reach the app for recipients. Freeze working timer behavior; preserve Stable19 and the last accepted DEV build.

## User feedback after D161 phone testing

1. In the live Class timer, **Next** must NOT show a 5-second preparation phase as a stand-alone destination. Whenever Next enters an opening-group Preparation, show **two lines together**: the 5-second Preparation, then the following group Session (including exact duration and group-aware label). The Next action still enters the actual 5-second Preparation before that Session; time and the strict approved Class end do not change.
2. When the active group Session **immediately follows a 5-second Preparation**, tapping **Repeat Last** must ask whether to repeat **the previous 5-second Preparation** or **the prior group Session in full**. In the latter case, the Session naturally flows into its 5-second Preparation again before returning to the interrupted Session. Show two explicit choices, require selecting one, show the existing 25/5 safety acknowledgement when relevant, preserve previously observed work and the hard Class finish. If compensation cannot fit, reject atomically and leave the timer intact. All other Repeat Last cases keep their existing one-choice behavior and compatibility.
3. In About, the **Share with a friend / WhatsApp** card currently shares the Instagram profile as a temporary placeholder. Replace the shared message's destination with Atelier Time's Google Play listing derived from the actual Android package ID: `https://play.google.com/store/apps/details?id=com.ateliertime.android`. Preserve the separately displayed Instagram profile card. WhatsApp share remains an unsent user-controlled draft; retain normal WhatsApp / Business / sharesheet fallback. **The Play track was last verified as invite-only Internal Testing; uninvited recipients may be unable to open the listing until public release. Do not claim that public Production is published or that the link is publicly accessible.**

## Implementation

- Development branch: `dev/d162-preparation-next-repeat-and-whatsapp-2026-11-28`, based on the working D161 development branch. Frozen Stable19 / D160 / Code54 untouched; D161 branch preserved.
- `MonotonicSessionTimer.kt`: `repeatLastTargets()` returns two eligible phases immediately after an opening-group Preparation; `repeatLastFullKeepingEndTime(..., targetPhaseId)` validates the selected phase, reuses full-compensation and previously observed work protection. `repeatLastRequiresRestWarning(targetPhaseId)` checks the selected target. All other callers retain default parameter compatibility.
- `SessionTimerScreen.kt`: Next info block and Next confirmation show Preparation + following Session in two lines. Repeat Last requires radio selection when two eligible alternatives exist; label/action and Help explain how the previous Session repeats preparation. No re-layout of the five Class control buttons.
- `SessionEditorScreen.kt`: forwards the selected repeat-phase ID to the domain timer through existing error/diagnostic/checkpoint event paths.
- `AtelierDesign.kt`: replaces the temporary Instagram share text with the app's actual Google Play details URL and clarifies the tester-access limitation; external Instagram card unchanged.
- `app/build.gradle.kts`: isolated DEV version **D-162 / versionCode 56**, application ID `com.ateliertime.android.dev` (update to separate DEV app, never Play-signed production package).
- `D162PreparationRepeatChoiceTest.kt`: five JVM regression cases for two target choices, full work/preparation replay, hard Class deadline, rejection on wrong target and legacy single-option behavior. Existing 343 D161/D158 tests must all continue to pass.

## 2026-11-28 evening — First Samsung build failure, targeted fix committed

User's Samsung terminal screenshot at 18:19 showed D162 builder reached `:app:compileDebugAndroidTestKotlin` and **FAILED** on the actual incompatible test callback `android-native/app/src/androidTest/java/com/ateliertime/android/D146CompactUserFeedbackUiTest.kt:57:40`: `onRepeatLast = {}` was still a no-argument lambda, but D162 `SessionTimerScreen` now requires `(String?, Boolean) -> Unit`. The other three printed `SessionEditorScreen` warnings were nonblocking, not the cause of the failure. **No D162 APK was exported from this failed run.**

**Correction on `dev/d162-preparation-next-repeat-and-whatsapp-2026-11-28`:**
- Updated the existing AndroidTest's one callback to `onRepeatLast = { _, _ -> }` without altering the test's actual behavioral assertions.
- Repinned `android-native/tools/build_d162_next_repeat_whatsapp_on_phone.sh` to the new exact app Git tree `5f4d3ce24d3e71e873d7d3b2260497136fd39069`.
- Previous failed log remains at `/storage/emulated/0/Download/Atelier-Time-D162-Code56-QA-20261128-181802.log`; this is diagnostic only.
- **The fixed build has NOT yet been re-run on Samsung.** User must `git pull --ff-only` on the existing D162 branch, rerun `bash tools/build_d162_next_repeat_whatsapp_on_phone.sh` from `android-native`, and provide final `D162 JVM ACTUAL` / `D162 FULL JVM PASS` / `D162 SPLASH HASH PASS` / `D162 LOCAL BUILD PASS` screenshot before installation. Preserve Stable19/Play installation and D161 DEV data.

## Samsung-local QA gate

Guarded script `android-native/tools/build_d162_next_repeat_whatsapp_on_phone.sh`, run from `android-native` on the D162 branch after a clean checkout. The script checks the pinned app Git tree, branch and Code56/DEV package, original splash SHA-256 (source + resulting APK), **348 or more JVM tests without failures, errors or skipped**, all D158/D161/D162 regression cases, debug APK and AndroidTest compilation (but no AndroidTest runtime). Produces `/storage/emulated/0/Download/Atelier-Time-D162-Code56-DEV-QA.apk` if all pass, without installing/signing/AAB uploading/Play publishing.

On-phone acceptance tests after a confirmed PASS:
- In Editor create/save a Class with 4×1-minute Sessions and verify three 5-second internal Preparation gaps; hard Class finish unchanged.
- Start Run; when Next would enter a 5-second preparation, verify the Next info and its confirmation each show Preparation and the following Session **together on two lines**; Next actually enters preparation, not the work Session prematurely.
- Enter Session 2 just after Preparation. Tap Repeat Last and verify radio choices **Preparation** vs **previous Session**; each in separate test runs. Preparation repeats exactly five seconds; previous Session repeats for full minute then preparation occurs again. Verify no early/late Class finish and protected 25/5 warnings.
- Verify repeat of normal work/rest and Repeat Last lock/reset unaffected, and Class/Free timers remain independent.
- About: tap the WhatsApp Share card; verify draft message contains `play.google.com/store/apps/details?id=com.ateliertime.android` **not** an Instagram profile URL; no message auto-sent; Instagram card still opens the developer's original profile. Note only approved testers may follow the Play link now.
- Uninstall neither Play nor DEV; test as an in-place update to the D161 `.dev` install and ensure stored DEV user data is preserved.

## Separately tracked work

Google Play public release declarations and the verified approved-asset ZIP binary upload to GitHub are separate from this D162 change. The user has not yet confirmed the ZIP replacement. No source/code changes on frozen stable branches or Play AAB.
