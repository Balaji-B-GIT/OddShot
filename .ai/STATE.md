# OddShot — Live Project State

> Updated at the end of every `[Antigravity]` or `[Claude Code]` session.

- **Current Version:** `v1.3.0` (`versionCode = 4`, `versionName = "1.3.0"`)
- **Latest Code Commit on `main`:** `d30f6dd` (tag `v1.3.0`) — **untouched (not merged yet)**
- **Unmerged work:** `claude/audit-fixes` (pushed to `origin/claude/audit-fixes`; awaiting user device test before merge / `v1.4.0`)
- **Latest Published Release APK (`v1.3.0`):** [`OddShot-v1.3.0-debug.apk`](https://github.com/Balaji-B-GIT/OddShot/raw/apk-releases/OddShot-v1.3.0-debug.apk) (branch `apk-releases` @ `4adb453`, SHA-256 `5bd8281f3b524b227af693700da37c678e17796bd0da98a8e35bcfc30344d7d8`)
- **Branch Test APK (`claude/audit-fixes`):** Built locally & attached (`OddShot-claude-audit-fixes-debug.apk`, 17 MB, SHA-256 `36fed08b10e90f2d794c3d54d17f97a09be7b819537ac50135ffd67f20424794`)
- **Previous Releases Preserved on `apk-releases`:** `v1.0.0`, `v1.1.0`, `v1.2.0`
- **Build & Unit Test Status:** `claude/audit-fixes`: **`BUILD SUCCESSFUL`** (`gradle --no-daemon testDebugUnitTest assembleDebug`) — **24/24 passing** (`CaptureOrientationTest` 2, `DialAssignmentGuardTest` 2, `LabSourceTest` 4, `LutParserTest` 3, `MediaKeyTest` 3, `OddShotModelTest` 7, `PreviewCropTest` 3).
- **Physical Device Verification:** Pending user testing of `claude/audit-fixes` debug APK

## Active Work / Lock
- **Owner:** Ready for `[User]` device testing on `claude/audit-fixes`
- **Branch:** `claude/audit-fixes`
- **Files Locked:** None

## Current Priorities
1. Device-test `claude/audit-fixes` using the plan in `[MSG-003]` (plus verify: Pro only in Settings, shutter wheel never enters `S`/`I`/`M` while Pro is off, tap-to-focus accuracy on cropped previews, orientation listener pause, Photo Lab export error handling).
2. Flash AE precapture and the `S`/`I` priority metering loop (remaining P1 items from `[MSG-003]`).
3. Merge `claude/audit-fixes` → `main` and publish `v1.4.0` once user approves after testing.

## Known Limitations / Caveats
- Physical Android device rendering could not be executed in Antigravity's cloud VM; Gradle compilation and all 24 unit tests pass cleanly on `claude/audit-fixes`.
- `app/build.gradle.kts` currently has `isMinifyEnabled = false` and no release signing config yet (debug APK builds only).
