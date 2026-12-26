# OddShot — Live Project State

> Updated at the end of every `[Antigravity]` or `[Claude Code]` session.

- **Current Version:** `v1.3.0` (`versionCode = 4`, `versionName = "1.3.0"`)
- **Latest Code Commit on `main`:** `d30f6dd` (tag `v1.3.0`)
- **Latest Published APK:** [`OddShot-v1.3.0-debug.apk`](https://github.com/Balaji-B-GIT/OddShot/raw/apk-releases/OddShot-v1.3.0-debug.apk) (branch `apk-releases` @ `4adb453`, SHA-256 `5bd8281f3b524b227af693700da37c678e17796bd0da98a8e35bcfc30344d7d8`)
- **Previous Releases Preserved on `apk-releases`:** `v1.0.0`, `v1.1.0`, `v1.2.0`
- **Build & Unit Test Status:** `BUILD SUCCESSFUL` (`gradle --no-daemon testDebugUnitTest assembleDebug`) — 9/9 passing (`LutParserTest`: 2/2, `OddShotModelTest`: 7/7)
- **Physical Device Verification:** Pending user testing of `v1.3.0`

## Active Work / Lock
- **Owner:** Ready for `[Claude Code]` (or `[Antigravity]`) to implement `OS-01` first
- **Branch:** `main`
- **Files Locked:** None

## Current Priorities
1. Fix confirmed `P0` bugs from `[MSG-002]`: **`OS-01`** (inverted landscape orientation math), **`OS-05`** (Android 10+ `external_primary` vs `external` MediaStore URI key mismatch), **`OS-04`** (Photo Lab double-filtering), **`OS-03`** (expose `2X EXP` & `½ FRAME` UI selectors).
2. Review/fix **`S`/`I` priority mode AE feedback loop** (`Camera2Controller.kt:550-567`).
3. Confirm with `[User]` how to handle **`OS-02`** (label video raw vs. build GL-to-`MediaCodec` pipeline), `gripColor`/`lensRingColor` on viewfinder, and README/branding wording before public sharing.
4. Keep `v1.4.0` photo-first per `ADR-003`.

## Known Limitations / Caveats
- Physical Android device rendering could not be executed in Antigravity's cloud VM; visual verification for `v1.3.0` was done statically against real iOS `(Not Boring) Camera` reference screenshots (`1287`, `1328`, `1281`, `1282`, `1332`).
- `app/build.gradle.kts` currently has `isMinifyEnabled = false` and no release signing config yet (debug APK releases only).
