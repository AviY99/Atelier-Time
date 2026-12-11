> **2026-12-11 16:00 — D165 CLEAN / Code60 SAMSUNG BUILD PASS, MANUAL QA PENDING.** Owner screenshot confirms full JVM gate PASS (>=373 tests; zero failures/errors/skips; exact aggregate line not visible), all 13 D165 new tests PASS, approved splash hash PASS, AndroidTest compiled but not executed, local `Download/Atelier-Time-D165-Code60-DEV-QA.apk` built. After initial one-test failure, only the special-break regression test consent path was corrected; production code unchanged. [Current D165 development handoff](https://github.com/AviY99/Atelier-Time/blob/dev/d165-clean-field-regressions-2026-12-11/docs/HANDOFF_D165_CLEAN_FIELD_REGRESSIONS_2026_12_11.md). Next: in-place DEV install and manual field QA, particularly screen-off audio. No stable acceptance yet; Stable20 and Google Play remain unchanged. No signing or upload.

> **2026-12-11 — D165 / Code59 DEV candidate (source committed, BUILD/QA PENDING):** User confirmed D164 field reports (sound, final-session Pause lock, unapproved >25m work), supplied six private logs and approved combined fixes. See [D165 current development handoff](https://github.com/AviY99/Atelier-Time/blob/dev/d165-field-regressions-2026-12-11/docs/HANDOFF_D165_FIELD_REGRESSIONS_2026_12_11.md) and the separate [DEV branch](https://github.com/AviY99/Atelier-Time/tree/dev/d165-field-regressions-2026-12-11). Stable20 remains the latest accepted checkpoint; no new Stable or Play release. Do not treat prepared code/tests as executed or accepted. Next: guarded local Samsung build and targeted device QA.

> **2026-12-11 — FIELD BUGS / CLEAN D165 CODE60 DEV CANDIDATE, NOT ACCEPTED.** Stable20/D164/Code58 remains the last accepted source; Google Play remains the last verified Stable19/Code54 Internal Testing. Owner authorized a fresh D165 after rejecting the earlier D165/Code59. Clean candidate [dev/d165-clean-field-regressions-2026-12-11](https://github.com/AviY99/Atelier-Time/tree/dev/d165-clean-field-regressions-2026-12-11) is based exclusively on Stable20; [development handoff and local QA](https://github.com/AviY99/Atelier-Time/blob/dev/d165-clean-field-regressions-2026-12-11/docs/HANDOFF_D165_CLEAN_FIELD_REGRESSIONS_2026_12_11.md), source checkpoint `4ae640647083be9f0ec4f12dd8595054fe653796`. The old `dev/d165-field-regressions-2026-12-11` is **REJECTED: never merge, build or install**; physical branch deletion still pending owner action. Changes: final Session Resume only shortens unperformed remainder; incremental Next correction and restored ending choice; new 25/5 planned-risk consent; Class start Awake ON and selected stream Max; private audio traces. Existing mathematical Next regression inputs now explicitly simulate new warning consent; their assertions are unchanged. 13 new JVM test methods plus 2,500 randomized tail budgets, 100 fractional pauses, anonymized six-report-derived sequences; require full >=373 tests, zero failures/errors/skips, splash SHA, AndroidTest compile. **Tests/build/install NOT RUN; audio screen-off root cause unproven.** Do not call D165 stable or resume public release until user acceptance. No signing, Play upload, paid build, uninstall or data wipe.


# CURRENT AUTHORITATIVE HANDOFF — Atelier Time Stable 20 / D-164 / Code 58 — user-accepted on Samsung, Google Play remains Stable19

**Date:** 2026-11-28 (Asia/Jerusalem).  
**Status:** **LATEST ACCEPTED SOURCE / DEVICE STABLE: Stable20 D-164 versionCode58**. **Google Play Internal Testing release is still Stable19 D-160 versionCode54**, not a signed/published Stable20.  
**This document supersedes the former current Stable19 handoff for future development, while retaining the older document as the historical authoritative Play Code54 record.**

## 1. Accepted checkpoint and immutable baseline

- User reported `הכל עובד ! זוהי גרסה יציבה חדשה` after Samsung installation/functional verification of D164, following previously confirmed D161–D163 working behavior.
- **Frozen by project convention:** [`stable/android-d164-qa20-user-accepted`](https://github.com/AviY99/Atelier-Time/tree/stable/android-d164-qa20-user-accepted).
- **Exact branch commit:** `6791358a237af48cdedf82506e2153c3798377c7`; Android app Git tree `a44b34f8b9833473d12476f6c2cf11ba255067b8`.
- Debug QA: `com.ateliertime.android.dev`; versionName `D-164`, versionCode `58`; local APK `/storage/emulated/0/Download/Atelier-Time-D164-Code58-DEV-QA.apk`.
- User Samsung build screenshot: **360/360 JVM PASS, 0 failures, errors or skips; 8/8 new D164 tests PASS; all previous D158/D161/D162/D163 suites PASS; approved original splash SHA PASS; debug APK LOCAL BUILD PASS; AndroidTest COMPILED, NOT EXECUTED**.
- **Stable19 preserved** unchanged: `stable/android-d160-qa19-finish-dialog-ui-user-accepted` commit `55e82d51788062368970cde7e747edc5b7e72bb1`. No direct updates to any stable branch. D164 DEV source branch also preserved.
- Full acceptance certificate: [Stable20 D164 user acceptance](STABLE20_D164_USER_ACCEPTANCE_2026_11_28.md).

## 2. Behavior in latest approved Stable20 source

- **D161:** 5-second preparation phases between opening-group Sessions **computed in Editor**, visible in full Class Timeline and included in total schedule under an **unchanged hard Class finish**; red Pause warning after more than one minute with repeated sound; Class checkpoint and restart/continue choice on Run when original date/end still valid.
- **D162:** **Next** shows Preparation and following Session together in **two lines**; **Repeat Last** after Preparation asks whether to repeat 5s preparation or previous full Session, with 25/5 safeguards and fixed end preserved.
- **D163:** About → Share with friend/WhatsApp sends exact user-provided Internal Testing enrollment URL `https://play.google.com/apps/internaltest/4701316454174169620` rather than Instagram/unavailable ordinary Play listing. Recipients may need to be eligible testers.
- **D164:** **compact red Pause warning** with three clear choices: Resume timer, Stay paused with reminder after **1/2/5/10/15/20 minutes**, or Stay paused without new reminders this Pause episode. Alarm beeps until one choice is made. Class and Free warning schedules independent.

**Do not infer additional implementations, actual Google service approval, or execution of Android instrumented tests.** The user's broad “everything works” statement is user acceptance, not a claim all possible corner cases were exhaustively measured.

## 3. Actual Google Play publishing state (historical Stable19 still active)

Stable19 `D-160` Code54 release was signed with the existing backed-up upload key, uploaded and shown on Google Play **Internal Testing** as Active / Available to internal testers on **2026-11-13 at 19:29 local**. User performed an **in-place Play update** that preserved saved data. It remains the last confirmed Play release. **No D164 signed AAB, artifact-library selection, track change, Console form update, Production submission, or public release has been reported or authorized as part of Stable20 acceptance.**

The actual Internal Testing opt-in link the owner supplied is `https://play.google.com/apps/internaltest/4701316454174169620`; not the unavailable public `store/apps/details` link. Source policy/Play readiness groundwork is in [Stable19 Production Batch A](STABLE19_GOOGLE_PLAY_PRODUCTION_BATCH_A_READINESS_2026_11_15.md) and [Batch B](STABLE19_GOOGLE_PLAY_PRODUCTION_BATCH_B_PREPARED_2026_11_15.md). Historical signed Play delivery/account and old status details remain in [previous Stable19 handoff](HANDOFF_CURRENT_STABLE19_TO_GOOGLE_PLAY_2026_11_13.md).

## 4. Other project tasks remain separate

- **Play public release Group C:** independently verify FGS specialUse declaration, reviewer-accessible demonstration video playback, privacy/data safety, screenshots and metadata, trader/App content statements, production eligibility/required Closed Testing and then actual approved Production release. Do not say Google approved anything not proven.
- **Play artwork ZIP:** a complete updated archive with seven revised screenshots was constructed locally and verified for integrity but **has not been independently verified replaced in GitHub** at `artwork/play-store/Atelier_Time_Google_Play_Approved_Assets_Complete_Pack.zip`. Need the owner-assisted browser upload of the binary and actual remote byte/sha verification before closing that task. Do not confuse this with uploaded individual screenshots to Play Console.
- Keep the owner's signed keystore/upload key private. No remote GitHub Actions, paid CI, code rewrites, APK uninstalls or data wipes to satisfy paperwork tasks.

## 5. Recommended next safe steps, pending separate user instructions

For continued development, fork a new DEV branch **from the Stable20 acceptance commit**, not Stable19, and preserve the frozen branch unchanged. Run full JVM + AndroidTest compile plus Samsung manual functional QA on DEV `.dev` APK before any future stable declaration. For a later Play update with D164 behavior, first request explicit approval for signing and uploading a new **production-package release AAB**; do not treat an installed debug DEV APK as a signed Play artifact. Complete Play Store asset ZIP documentation and remaining Production Console work separately.

**Record links:** [Stable20 certificate](STABLE20_D164_USER_ACCEPTANCE_2026_11_28.md) · [D164 source QA](D164_PAUSE_ALERT_THREE_CHOICES_2026_11_28.md) · [D163 WhatsApp share](D163_WHATSAPP_REAL_INTERNAL_TEST_INVITATION_FIX_2026_11_28.md) · [D162 Next/Repeat](D162_NEXT_PREPARATION_REPEAT_CHOICE_WHATSAPP_PLAY_LINK_2026_11_28.md) · [D161 requirements](D161_PROPOSED_OPENING_GROUP_TRANSITIONS_PAUSE_ALERT_CRASH_RECOVERY_2026_11_24.md).
