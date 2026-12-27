# D163 — WhatsApp share: owner-provided Google Play internal testing invitation

**Date:** 2026-11-28 (Asia/Jerusalem)
**Status (2026-11-28 19:31 Asia/Jerusalem): local Samsung DEV build PASSED; 352/352 JVM tests PASS, 0 failures/errors/skips; splash SHA PASS; AndroidTest COMPILED ONLY, NOT EXECUTED. D163 APK created but device installation and WhatsApp recipient test remain PENDING. No new Stable or Play release.**

## 2026-11-28 19:31 — Samsung build evidence

Owner's Samsung Code on the Go terminal screenshot confirms:
- `D163 JVM ACTUAL: tests=352 failures=0 errors=0 skipped=0`;
- all displayed D158 background, five D161 suites, D162 preparation/repeat, and D163 WhatsApp URL suites pass (D163 4/4 PASS);
- `D163 FULL JVM PASS`; `D163 SPLASH HASH PASS`; `D163 LOCAL BUILD PASS`;
- produced `/storage/emulated/0/Download/Atelier-Time-D163-Code57-DEV-QA.apk`;
- build log `/storage/emulated/0/Download/Atelier-Time-D163-Code57-QA-20261128-193028.log`;
- `AndroidTest COMPILED, NOT EXECUTED`, no automatic install/signing/AAB/Play upload.
- **NEXT:** owner installs Code57 DEV in-place over D162 DEV, then verifies About → WhatsApp draft contains `https://play.google.com/apps/internaltest/4701316454174169620` and asks an authorized tester to check the opt-in destination. This image confirms build output, not real WhatsApp routing or public Play eligibility.

## Verified user report

The D162 About → Share via WhatsApp draft led to `https://play.google.com/store/apps/details?id=com.ateliertime.android`, the ordinary public package page. User confirmed the recipient could NOT reach the app via this link. Play production is not publicly released; only Internal Testing has an active Play artifact. The user then provided the **actual intended Internal Testing opt-in link**:

`https://play.google.com/apps/internaltest/4701316454174169620`

This URL was supplied directly by the owner and is copied byte-for-byte. It is the internal test invitation, **not a public listing or public-release proof**. Google accounts may need tester eligibility/access for successful opt-in. No independent unauthenticated global playback/opening is claimed.

## Source correction

New branch: `dev/d163-whatsapp-internal-test-link-2026-11-28`, forked from D162 (preserve the working D162 branch and Stable19 frozen branch).

- `android-native/app/src/main/java/com/ateliertime/domain/AtelierShareContent.kt` owns the exact internal invitation and builds a concise WhatsApp message `Atelier Time — an art studio timer for artists\nJoin Atelier Time's Google Play internal test:\nhttps://play.google.com/apps/internaltest/4701316454174169620`.
- `android-native/app/src/main/java/com/ateliertime/android/AtelierDesign.kt` uses that shared message for both WhatsApp consumer/Business intents and the Android fallback sharesheet. About Share card text explicitly says invite *eligible testers*. The Instagram **separate card** and its profile URL are not changed. The old public package-details URL is no longer sent.
- New `D163WhatsAppInternalTestLinkTest.kt` adds four JVM tests: owner URL exact, draft includes it, no unpublished public store details link, no Instagram placeholder.
- `app/build.gradle.kts`: D-163/Code57 in debug `com.ateliertime.android.dev`, which updates DEV without uninstalling/clearing user data; Production signed app `com.ateliertime.android` is unchanged.
- Guarded local `android-native/tools/build_d163_whatsapp_internal_test_link_on_phone.sh` enforces D163 branch, exact pinned `HEAD:android-native/app` Git tree `3134922bf6d00b64b69a22d5b446ef9ff416d80d`, Code57, exact URL, 352 or more JVM tests with 0 errors/failures/skips, AndroidTest compile, original approved splash Git and SHA256, DEV APK only `/storage/emulated/0/Download/Atelier-Time-D163-Code57-DEV-QA.apk`. No installation/Play upload/keystore signing.

## Phone QA gate

From the Samsung Code on the Go repository root:

```bash
git fetch origin dev/d163-whatsapp-internal-test-link-2026-11-28
git switch --track origin/dev/d163-whatsapp-internal-test-link-2026-11-28
cd android-native
bash tools/build_d163_whatsapp_internal_test_link_on_phone.sh
```

If builder passes: install **D163 DEV** over D162 DEV **without uninstalling** and without touching installed signed Play app. About → WhatsApp → draft must contain `https://play.google.com/apps/internaltest/4701316454174169620`, and not a public details or Instagram URL. Confirm the recipient can open the opt-in page using a permitted tester account; do not assume unauthorised accounts can install. Other D162 features (Next dual lines, Repeat Last choices, strict end, recovery, 1-minute pause beep) should remain unchanged.

**Do not freeze a new Stable branch, upload an AAB, change Play track, or mark public Production complete before explicit user acceptance.** The separate approved-store artwork ZIP binary GitHub upload remains pending verification.
