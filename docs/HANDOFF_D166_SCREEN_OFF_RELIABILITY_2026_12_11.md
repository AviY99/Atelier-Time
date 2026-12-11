# D166 / Code 61 — screen-off reliability (2026-12-11)

Owner approval: implement targeted D166 repair and prepare revised Play declaration; no Play upload or acceptance authorized. Parent D165 001ae69f8193c231ec8f07bf9f8243bb901b3d33, full previous local JVM gate passed; manual-lock audio failed in long run. See D165 handoff for raw-log-derived findings (raw logs private). Stable20 frozen unchanged.

## Implementation
One existing specialUse foreground service, no new service or timer owner. POST_NOTIFICATIONS only gates shade posting; FGS requested for active Class and Free independently, including paused state. Add normal WAKE_LOCK permission, non-reference-counted PARTIAL_WAKE_LOCK in service. Acquire only after successful foreground promotion, 15-second timed lease, renew every 5 seconds only on existing live 200ms tick; no self-renewing service worker. This keeps CPU active even with screen off (does not light display). Shared ownership, independent slot end, finite finishing cue protection (configured seconds + 3s, max 65s), clear on task removal/destruction and final idle. Finishing cue window is a safety estimate, not proof of actual playback completion. Explicit Exit cancels corresponding slot. If loop stalls, lease expires. Long user-started sessions may hold lock repeatedly for their duration: real battery/Play Vitals risk, not a claim of exemption. No exact alarms, battery exemption, new playback policy, changed deadline, scheduling, 25/5, recovery or stale-cue decisions. UI ticker remains sole owner; Activity/process loss and system stop not guaranteed recoverable.

Diagnostics: sampled interactive/keyguard transitions, elapsed-vs-uptime estimate of CPU sleep, >2s loop gap, actual FGS/wake flags, existing audio trace, and late/multi-phase cue suppression reason. Missing transition logging fixed by comparing last published phase. Keyguard samples do not directly identify physical power-button press. No raw logs committed.

## QA and publication
11 new JVM tests (8 wake-policy, 3 existing cue-boundary behavior/diagnostic regressions), existing 373+ preserved; required total >=384, zero errors/failures/skips, D165 suite 13, AndroidTest compile only, splash source/APK check. Tests not run until Samsung build. New APK D166 Code61. Mandatory manual tests: manual lock >5 min across a cue (repeat long run); auto timeout; Media/Alarm; Class/Free both; pause reminder and deadline; end cue; Exit and Recents cleanup; denied notifications; saved data and D165 open tests. Check battery/thermal impact and actual audio, not merely player-start trace. Stable acceptance only after owner. See revised [Play declaration](D166_PLAY_FGS_DECLARATION_2026_12_11.md). Before next Play submission, update specialUse declaration, verify merged release manifest, record reviewer-accessible demonstration video showing manual-lock cue and stop, verify release metadata and Data safety. No upload until authorized. Do not reuse old rationale as current. No paid CI, signing, install or data wipe.

```bash
cd /storage/emulated/0/CodeOnTheGoProjects/Atelier-Time-Android/Atelier-Time/android-native
git fetch origin refs/heads/dev/d166-screen-off-reliability-2026-12-11:refs/remotes/origin/dev/d166-screen-off-reliability-2026-12-11
git switch -c dev/d166-screen-off-reliability-2026-12-11 --track origin/dev/d166-screen-off-reliability-2026-12-11
bash tools/build_d166_screen_off_reliability_on_phone.sh
```
