# OddShot — Live Project State

> Updated at the end of every `[Antigravity]` or `[Claude Code]` session.

- **Current Version (branch `claude/audit-fixes`):** `v1.4.0-rc1` (`versionCode = 5`, `versionName = "1.4.0-rc1"`)
- **Latest Code Commit on `main`:** `d30f6dd` (tag `v1.3.0`) — **untouched (NOT merged)**
- **Unmerged work:** `claude/audit-fixes` (pre-release `v1.4.0-rc1`; awaiting user phone test before merging to `main` or cutting final `v1.4.0`)
- **Latest Stable Release APK (`v1.3.0`):** [`OddShot-v1.3.0-debug.apk`](https://github.com/Balaji-B-GIT/OddShot/raw/apk-releases/OddShot-v1.3.0-debug.apk) (branch `apk-releases` @ `4adb453`, SHA-256 `5bd8281f3b524b227af693700da37c678e17796bd0da98a8e35bcfc30344d7d8`)
- **Pre-Release APK (`v1.4.0-rc1`):** `OddShot-v1.4.0-rc1-debug.apk` (18 MB, SHA-256 `f3af9aa8a072b2ed520adbb910b6d3d443c46b718b7e4d08783987d5c38c814b`) — published via `v1.4.0-rc1` pre-release (asset or `apk-releases`)
- **Previous Releases Preserved on `apk-releases`:** `v1.0.0`, `v1.1.0`, `v1.2.0`, `v1.3.0`
- **Build, Lint & Unit Test Status:** `claude/audit-fixes`: **`BUILD SUCCESSFUL`** (`gradle --no-daemon testDebugUnitTest lintDebug assembleDebug`) — **25/25 passing** (`CaptureOrientationTest` 2, `DialAssignmentGuardTest` 2, `LabSourceTest` 4, `LutParserTest` 4, `MediaKeyTest` 3, `OddShotModelTest` 7, `PreviewCropTest` 3), **0 lint errors** (13 benign warnings: dependency/API notices, orientation manifest notices, 2 `ModifierParameter`, `DataExtractionRules`).
- **Physical Device Verification:** **Not device-tested** — pending user phone test of `v1.4.0-rc1`

## Active Work / Lock
- **Owner:** Ready for `[User]` device testing of `v1.4.0-rc1` on `claude/audit-fixes`
- **Branch:** `claude/audit-fixes`
- **Files Locked:** None

## Current Priorities
1. User phone test of `v1.4.0-rc1` pre-release (verify Flash AE precapture, film strength 0% vs sliders, Photo Lab export keeping edits + Undo, Shelf ≥1 camera rule, Pro in Settings only, Gallery/review-toast delete, portrait/landscape orientation).
2. Stage 2 (deferred — see `[MSG-004]`): full-res saving, manual WB, `S`/`I` priority, Double Exposure & Half-Frame UI, multi-photo import, custom date stamp, look preview.
3. Stage 3 (deferred — see `[MSG-004]`): stickers, achievements, widgets, collages, more film looks, battery/accessibility polish, signed R8 release builds.

## Known Limitations / Caveats
- **Not device-tested:** Cloud VM has no Android device/GPU. All compile, unit-test, lint, and independent diff-review checks passed cleanly, but real hardware behavior (especially Flash AE precapture timing and HAL quirks) requires user testing.
- `app/build.gradle.kts` currently has `isMinifyEnabled = false` and no release signing config yet (debug APK builds only).
