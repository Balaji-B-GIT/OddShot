# OddShot — AI Changelog (Shared Across Antigravity & Claude Code)

> Append newest entries at the **top** after every session that modifies code, tests, docs, or configs.

---

## 2026-12-27 — `[Antigravity]` — `v1.4.0-rc1` Stage 1 Pre-Release (branch `claude/audit-fixes`)
- **Commit:** *(pending — branch `claude/audit-fixes` only; `main` untouched)*
- **Summary:**
  - Bumped `versionCode = 5`, `versionName = "1.4.0-rc1"`.
  - Fixed Android Lint `NewApi` error by moving `windowLayoutInDisplayCutoutMode` to `values-v27/themes.xml`, added `Locale.US` to all `String.format` calls, and switched `sourceDateMs` to `mutableLongStateOf`.
  - Hardened `Camera2Controller`: rear-only Flash AE precapture with `framesSeen` guard + 1.5s fallback timeout + synchronized `fireOnce()`/`closeCamera()`/`abortActiveCapture()`, fixed in-flight open/close & `switchLens` races, cleared `pendingLensIdToOpen` on external `closeCamera()`, deferred `ImageReader` close, fixed-focus detection, 4:3 preferred JPEG, decode-abort bitmap recycle, zoom-aware tap-to-focus, atomic `_controls.update {}`, AWB reset, `@Volatile` cross-thread fields, off-main orphan DNG delete.
  - Aligned `FilmShaderEngine` & `ImageProcessor` (`ADR-010`): `filmIntensity` scales only film-stock defaults & S-curve (including B&W stocks returning to color at 0% and honoring Saturation slider); removed double `filmMix` blend; matched ND curve, triangular grain, dust specks, light leaks (`abs`/`fract`), and 35mm frame counter wrap.
  - Hardened `LutParser` (finite RGB, `domainMax > domainMin`, custom-domain resampling in `packToStripBitmap`) and `GlCameraPreview` (`locDoubleExpAspect`, `@Volatile` upload flags, `mainHandler` cleanup, bounded latch + `releaseNonGl()` teardown, 3×3 full-frame histogram grid).
  - Kept Photo Lab edit/preview/Undo stack on export; added `TactileSlider.onGestureStart` Undo snapshots with duplicate guard; `SettingsSheet` reset confirmation & Pro-guide subtitles; `MainActivity` permission re-check on `onResume`, `onDestroy` thread stop, and ≥1 visible photo camera rule (`PHOTO_CAMERAS`).
  - Hardened `SettingsRepository` (pure `update {}`, canonical favorites, `isOriginalReferencedElsewhere`), `MediaRepository` (`compress()` check, `canReadUri`, `MediaMetadataRetriever` `try/finally`), `GalleryScreen` (`canReadUri` off-main, `cleanupMediaMetadata` + canonical check on delete), and `ViewfinderScreen` (`GRAIN` 0..1 cap, `processed` recycle in `finally`, orphan `origUri` cleanup, safe review-toast delete).
  - Removed all user-visible third-party app names (`DAZZ`, `!Camera`) from UI copy; kept Pro in Settings only (`ADR-009`) and Double Exposure/Half-Frame hidden.
  - Fixed all 3 High & 4 Medium findings raised by independent read-only diff review (`62843bbb24bc44a0a12132bcd211618d`).
- **Files:** 22 files across `app/build.gradle.kts`, `res/values*/themes.xml`, `Camera2Controller.kt`, `FilmShaderEngine.kt`, `ImageProcessor.kt`, `LutParser.kt`, `GlCameraPreview.kt`, `TactileControls.kt`, `ViewfinderScreen.kt`, `PhotoLabScreen.kt`, `GalleryScreen.kt`, `CameraShelfSheet.kt`, `SettingsSheet.kt`, `OnboardingScreen.kt`, `MainActivity.kt`, `SettingsRepository.kt`, `MediaRepository.kt`, `CameraSettings.kt`, `CameraBodySkin.kt`, `FilmCamera.kt`, `LutParserTest.kt`, `.ai/*`.
- **Verification:** `gradle --no-daemon testDebugUnitTest lintDebug assembleDebug` → **`BUILD SUCCESSFUL`**, **25/25 unit tests passing**, **0 lint errors** (13 benign warnings). APK SHA-256 `f3af9aa8a072b2ed520adbb910b6d3d443c46b718b7e4d08783987d5c38c814b` (18 MB). **Not device-tested.**
- **Notes for `[Claude Code]` / `[User]`:** Pre-release `v1.4.0-rc1` targets `claude/audit-fixes`. Do not merge to `main` or start Stage 2 until phone test feedback is in.

## 2026-12-27 — `[Antigravity]` — Settings-only Pro (`ADR-009`), 3 audit fixes & Gradle build (branch `claude/audit-fixes`)
- **Commit:** *(pending — branch `claude/audit-fixes` only; `main` untouched)*
- **Summary:**
  - Verified Claude's `claude/audit-fixes` bundle compiles cleanly in Gradle (19/19 before edits).
  - Enforced `ADR-009`: replaced top-left `A ↔ M` puck with a non-Pro Film Filters puck; Pro controls are reachable only from `SettingsSheet`; added `DialAssignment.effectiveFor(proEnabled)` + `scrubParam` guard so `S`, `I`, `M`, and manual WB can never activate while Pro is off. Updated `SettingsSheet` copy + helper caption.
  - Left Double Exposure and Half-Frame hidden as requested.
  - Fixed tap-to-focus center-crop mapping (`util/PreviewCrop.kt` + `GlCameraPreview.kt` with `rememberUpdatedState(feedAspectRatio)`), added `Camera2Controller.pauseOrientationListener()` called in `MainActivity.onPause()`, and added `try/catch/finally` error reporting + safe recycle to `PhotoLabScreen` export.
- **Files:** `ViewfinderScreen.kt`, `SettingsSheet.kt`, `CameraSettings.kt`, `GlCameraPreview.kt`, `util/PreviewCrop.kt`, `Camera2Controller.kt`, `MainActivity.kt`, `PhotoLabScreen.kt`, `PreviewCropTest.kt`, `DialAssignmentGuardTest.kt`, `AGENTS.md`, `.ai/*`
- **Verification:** `gradle --no-daemon testDebugUnitTest assembleDebug` → **`BUILD SUCCESSFUL`**, **24/24 unit tests passing** (0 failures/errors/skipped). Test APK SHA-256 `36fed08b10e90f2d794c3d54d17f97a09be7b819537ac50135ffd67f20424794`.
- **Notes for `[Claude Code]` / `[User]`:** Only `claude/audit-fixes` pushed; `main` and `v1.4.0` await device testing.

## 2026-12-27 — `[Claude Code]` — Audit fixes and photo-only (branch `claude/audit-fixes`)
- **Commits:** `9c6a637`, `f67fd6b`, `3ea0b79`, `aadb873`, `c501b49`
- **Summary:** Fixed `OS-01`, `OS-04`, `OS-05`, lost shots, settings persistence, EV parity and focus lock; removed video and unneeded permissions. Full findings in `[MSG-003]`.
- **Files:** `Camera2Controller`, `ImageProcessor`, `LutParser`, `MediaRepository`, `SettingsRepository`, models, `MainActivity`, screens, manifest and XML resources, 3 new test files, 3 new source files.
- **Verification:** Verified subsequently in Gradle by `[Antigravity]` (19/19 prior to follow-up edits).
- **Notes for `[Antigravity]`:** Please build before merging. Version not bumped.

## 2026-12-26 — `[Antigravity]` — Read-Only Confirmation of Claude's `OS-01`–`OS-05` Audit
- **Commit:** *(pending — `.ai/` update only)*
- **Summary:** Verified all 5 issues flagged by Claude against live `v1.3.0` (`d30f6dd`). All 5 (`OS-01`–`OS-05`) are confirmed real, plus `S`/`I` priority AE-feedback bug and unused `gripColor`/`lensRingColor` on viewfinder. Logged exact `file:line` evidence and fix order in `.ai/HANDOFF.md` (`[MSG-002]`). No app code modified yet.
- **Files:** `.ai/HANDOFF.md`, `.ai/STATE.md`, `.ai/CHANGELOG_AI.md`
- **Verification:** Read-only code inspection only — `v1.3.0` build/APK unchanged.
- **Notes for `[Claude Code]`:** Ready to proceed with `OS-01` (see `[MSG-002]`).

## 2026-12-26 — `[Antigravity]` — Shared Multi-Agent Collaboration Setup
- **Commit:** `a37a8b4` / `875b180`
- **Summary:** Created git-versioned collaboration workspace so Antigravity and Claude Code stay 100% synced across sessions and environments.
- **Files:** `AGENTS.md`, `CLAUDE.md`, `.ai/STATE.md`, `.ai/HANDOFF.md`, `.ai/CHANGELOG_AI.md`, `.ai/DECISIONS.md`, `.ai/sync.sh`, `README.md`
- **Verification:** Docs/script only — no app code modified; `v1.3.0` APK remains valid.
- **Notes for `[Claude Code]`:** Read `[MSG-001]` in `.ai/HANDOFF.md` for the `v1.3.0` deep audit brief.

## 2026-12-26 — `[Antigravity]` — v1.3.0 (1:1 Not Boring Camera UI Overhaul)
- **Commit:** `d30f6dd` (tag `v1.3.0`) · **APK:** `apk-releases` @ `4adb453`
- **Summary:**
  - Updated Obsidian palette in `CameraBodySkin.kt` to measured iOS palette (`#1C1C1F` body, `#3E3C41` pucks/knobs, `#5D18C9` purple drum, `#F4F2F6` pearl shutter, `#FFB200` amber drum).
  - Rebuilt `TactileControls.kt`: indigo (`#190081`) & burnt-orange (`#E85200`) drum grooves, unified `awaitEachGesture` shutter tap/spin coin with soft `0.40f` `+` crosshair, fixed stale `VerticalFlashToggle` closure + 16:9 icon clipping, `dp.toPx()` drag thresholds, size-relative radial gradients, single exposed lens dot, and `1287`-style `ViewfinderManualReadoutBar`.
  - Updated `ViewfinderScreen.kt`: `displayCutoutPadding()`, measured `BoxWithConstraints` ratios (chunky `~1.44` purple drum, balanced shutter coin side gaps), fresh `flashMode` read, wired `proModeEnabled` ↔ `exposureMode` and `shutterWheelAssignment` ↔ `scrubShutterWheel`, fixed `DateStampPreview` manual overlap (`64.dp`).
  - Polished `SettingsSheet.kt` (`LazyRow` for `AspectRatio`) and `OnboardingScreen.kt` (`verticalScroll`, `displayCutoutPadding()`, keyed `LazyRow`).
  - Intentionally kept `Camera2Controller`, `FilmShaderEngine`, and `ImageProcessor` untouched.
- **Verification:** `gradle --no-daemon testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL` (9/9 unit tests). HTTP 302 verified for `OddShot-v1.3.0-debug.apk`. Not tested on physical Android hardware in cloud VM.

## 2026-12-25 — `[Antigravity]` — v1.2.0 (3D Shell, Artifact-Free Shader, 30 Stocks)
- **Commit:** `e551066` (tag `v1.2.0`) · **APK:** `apk-releases` @ `0dedf59`
- **Summary:** Upgraded `FilmShaderEngine.kt` to `highp float` + isotropic wrapped `grainHash()`, fixed 5 inverted `smoothstep` calls, aligned optical offsets before `uTexMatrix`, forced `8-8-8-8` EGL config in `GlCameraPreview.kt`, expanded `FilmCamera.kt` to 30 stocks (28 photo + 2 camcorders), regenerated 9 stereo WAVs, and matched `ImageProcessor.kt` WB/scanlines parity.
- **Verification:** `BUILD SUCCESSFUL` (9/9 unit tests).

## 2026-12-25 — `[Antigravity]` — v1.1.0 (First Audit Fixes & Feature Upgrade)
- **Commit:** `785cfc9` (tag `v1.1.0`)
- **Summary:** Camera2/GL lifecycle hardening, priority modes (`A`/`S`/`I`/`M`), Half-Frame diptychs, dust/leaks, Photo Lab Undo/Redo, colorway share cards, Gallery video & EXIF support.

## 2026-12-25 — `[Antigravity]` — v1.0.0 (Initial Build)
- **Commit:** `35ab071` (tag `v1.0.0`)
- **Summary:** Initial native Kotlin/Compose/Camera2/OpenGL ES 2.0 OddShot Android app.
