# Atelier Time — Stable 20 / D-164 / versionCode 58 — user-accepted timer, recovery, sharing and Pause UI

**Acceptance date:** 2026-11-28 (Asia/Jerusalem).  
**Status:** **USER-ACCEPTED STABLE 20** based on actual Samsung testing. A GitHub source checkpoint has been frozen by convention, **not Play-published**.  
**Canonical frozen branch:** [`stable/android-d164-qa20-user-accepted`](https://github.com/AviY99/Atelier-Time/tree/stable/android-d164-qa20-user-accepted)  
**Exact commit:** `6791358a237af48cdedf82506e2153c3798377c7`  
**Exact Git Android app tree:** `a44b34f8b9833473d12476f6c2cf11ba255067b8`  
**Source development branch (unchanged):** `dev/d164-pause-alert-actions-2026-11-28`, same commit at freezing.  
**Local debug package:** `com.ateliertime.android.dev`, label Atelier Time DEV; `versionName D-164`, `versionCode 58`.  
**Actual signed Google Play package remains:** `com.ateliertime.android` Stable19/D160/Code54, invite-only Internal Testing. Do not claim Stable20 is on Play or a public release.

## User's explicit acceptance

Following a successful D164 Code58 local build, the user was told to install DEV over DEV and test the three red Pause alert choices. The user replied:

> **"הכל עובד ! זוהי גרסה יציבה חדשה"**

English: Everything works! This is a new stable version.

This is explicit user acceptance of the on-phone behavior and authorizes recording a **new Stable20 source checkpoint**. It is not an authorization to sign, upload, replace the Play track, or publish the app. Do not claim Android instrumentation was executed.

## Scope of accumulated user-accepted changes since Stable19

The D164 snapshot contains the cumulative work that the user tested across D161–D164:

- **D161:** Automatic five-second Preparation between consecutive opening-group Sessions, scheduled **already in the Editor** and preview/Complete Class Timeline, with a strictly fixed Class end; Class/Free Pause alert after >60s; crash/interruption recovery only on Run for the affected saved Class when original date and fixed end permit, with Continue/Start again/Cancel and private run checkpoint, independent of saved preset store.
- **D162:** Next combines Preparation and following Session in **two lines** rather than reporting Preparation alone; after a Preparation, Repeat Last asks whether to replay the five-second Preparation or the **previous Session in full**, subject to compensation/25-5 safety and fixed Class end. About WhatsApp sharing was first redirected from Instagram to a presumed public Google Play listing, but the latter was unavailable.
- **D163:** About WhatsApp share now uses **exact owner-supplied, real Internal Testing opt-in link** `https://play.google.com/apps/internaltest/4701316454174169620`, not the unavailable public details page or Instagram. The separate Instagram card remains. The user explicitly confirmed this revision worked before requesting the D164 refinement. The opt-in link is not guaranteed accessible to uninvited accounts.
- **D164:** Red >60s Pause warning shortened to **three user actions**: **Resume**; **Stay Paused + reminder after 1, 2, 5, 10, 15 or 20 minutes**; and **Stay Paused with no additional alerts for that episode**. The sound continues until an explicit choice, and stops on that choice. The reminder count begins from the user action, not from the original Pause. Class and Free timer Pause schedules remain independent, including concurrent operation. All safety/actual-end constraints remain as previously modeled.

## Samsung execution evidence

The user supplied a terminal screenshot dated **2026-11-28 approximately 20:04 (Asia/Jerusalem)**:

```text
D164 JVM ACTUAL: tests=360 failures=0 errors=0 skipped=0
D158BackgroundNotificationsTest: 8 passed
D161PreparationInEditorTimelineTest: 5 passed
D161PauseWarningTrackerTest: 2 passed
D161ClassCrashRecoverySnapshotTest: 4 passed
D161ClassCrashRecoveryTest: 4 passed
D161PreparationPresetCompatibilityTest: 2 passed
D162PreparationRepeatChoiceTest: 5 passed
D163WhatsAppInternalTestLinkTest: 4 passed
D164PauseWarningActionsTest: 8 passed
D164 FULL JVM PASS
D164 SPLASH HASH PASS
D164 LOCAL BUILD PASS
AndroidTest COMPILED, NOT EXECUTED.
```

- Local Samsung APK: `/storage/emulated/0/Download/Atelier-Time-D164-Code58-DEV-QA.apk`. The screenshot confirms it was built; it is a local phone artifact and was not uploaded as GitHub Release.
- Local QA log: `/storage/emulated/0/Download/Atelier-Time-D164-Code58-QA-20261128-195235.log`.
- Build script: `android-native/tools/build_d164_pause_alert_choices_on_phone.sh`, source branch pinned to the exact Android app tree above, original approved splash checksum verified in source and APK, and only DEV package generated. The script did **not** install, sign/upload AAB, publish, or run instrumentation.
- Subsequent explicit user statement confirms device functional acceptance; do not claim every automated Compose UI test was run or every rare interruption scenario was demonstrated manually.

## Stability / version preservation policy

- **Freeze Stable20** at exact commit `6791358a237af48cdedf82506e2153c3798377c7`; never add features or fixes directly to the stable branch. New features require a new development branch and a new versionCode with regression tests before separate user acceptance.
- Preserve **Stable19** frozen branch `stable/android-d160-qa19-finish-dialog-ui-user-accepted` commit `55e82d51788062368970cde7e747edc5b7e72bb1` and all earlier stable checkpoints.
- Preserve intermediate D161–D164 DEV histories and the user-approved splash/branding resources, saved Class data and Sound settings. Do not uninstall or clear user data in future QA.

## Work still pending, independently of Stable20 acceptance

1. **Google Play Internal Testing remains Code54 / Stable19** until the owner authorizes and completes a new signed AAB/update; new stable source acceptance alone does not update Play.
2. Public Production readiness work (FGS `specialUse` declaration, publicly playable demonstration video, Data Safety, listing/artwork, App content/trader status and testing/access gates) is separate and not automatically completed by source acceptance.
3. The locally rebuilt **full approved Play artwork ZIP** with seven revised screenshots is still **NOT verified uploaded to GitHub**. Original archive remains at `artwork/play-store/Atelier_Time_Google_Play_Approved_Assets_Complete_Pack.zip`; never mark replaced without comparing remote binary.
4. The user-supplied Play Internal Testing opt-in link is `https://play.google.com/apps/internaltest/4701316454174169620`; treat it as tester enrollment, not a public store URL.

**Latest canonical handoff:** [Stable20 → Google Play and next work](HANDOFF_CURRENT_STABLE20_TO_GOOGLE_PLAY_2026_11_28.md).  
**Feature / QA detail:** [D164 Pause warning choices](D164_PAUSE_ALERT_THREE_CHOICES_2026_11_28.md), [D163 WhatsApp link](D163_WHATSAPP_REAL_INTERNAL_TEST_INVITATION_FIX_2026_11_28.md), [D162 Next/Repeat](D162_NEXT_PREPARATION_REPEAT_CHOICE_WHATSAPP_PLAY_LINK_2026_11_28.md), [D161 features](D161_IMPLEMENTATION_STATUS_AND_SAMSUNG_QA_2026_11_26.md).  
**Previous stable record:** [Stable19 acceptance](STABLE19_D160_FINISH_DIALOG_UI_USER_ACCEPTANCE_2026_11_13.md).
