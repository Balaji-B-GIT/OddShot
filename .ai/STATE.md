# OddShot — Live Project State

> Updated at the end of every `[Antigravity]` or `[Claude Code]` session.

- **Current Version:** `v1.3.0` (`versionCode = 4`, `versionName = "1.3.0"`)
- **Latest Code Commit on `main`:** `d30f6dd` (tag `v1.3.0`)
- **Unmerged work:** `claude/audit-fixes` (awaiting `[User]` review; see `[MSG-003]`)
- **Latest Published APK:** [`OddShot-v1.3.0-debug.apk`](https://github.com/Balaji-B-GIT/OddShot/raw/apk-releases/OddShot-v1.3.0-debug.apk) (branch `apk-releases` @ `4adb453`, SHA-256 `5bd8281f3b524b227af693700da37c678e17796bd0da98a8e35bcfc30344d7d8`)
- **Previous Releases Preserved on `apk-releases`:** `v1.0.0`, `v1.1.0`, `v1.2.0`
- **Build & Unit Test Status:** `main`: `BUILD SUCCESSFUL`, 9/9. `claude/audit-fixes`: **Gradle build not run**; 19/19 in a kotlinc stand-in harness, Compose files not compiled.
- **Physical Device Verification:** Pending

## Active Work / Lock
- **Owner:** None. Next: build and device-test `claude/audit-fixes`, then merge
- **Branch:** `claude/audit-fixes`
- **Files Locked:** None

## Current Priorities
1. `gradle --no-daemon testDebugUnitTest assembleDebug` on the branch, then the test plan in `[MSG-003]`.
2. Flash AE precapture and the `S`/`I` metering loop.
3. `[User]` decisions: Pro toggle placement, two-shot modes, branding wording.

## Known Limitations / Caveats
- Physical Android device rendering could not be executed in Antigravity's cloud VM; visual verification for `v1.3.0` was done statically against real iOS `(Not Boring) Camera` reference screenshots (`1287`, `1328`, `1281`, `1282`, `1332`).
- `app/build.gradle.kts` currently has `isMinifyEnabled = false` and no release signing config yet (debug APK releases only).
