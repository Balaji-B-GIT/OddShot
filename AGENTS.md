# AGENTS.md — OddShot Shared Multi-Agent Operating Manual

This file is the **single source of truth** for **Antigravity** and **Claude Code** collaborating on **OddShot** (`com.oddshot.camera`).
Both agents MUST read and follow this protocol on every session so every change, decision, and review is understood across tools.

---

## 1. Collaboration Protocol (Antigravity ↔ Claude Code)

Because Antigravity and Claude Code may run in different environments (cloud VM vs. local machine), **Git + `.ai/` is the shared communication bus**.

### Start of Every Session (Mandatory)
1. Sync with GitHub before reading or editing:
   ```bash
   git fetch origin && git status -s && git log -n 8 --oneline
   ```
   (Pull/rebase onto `origin/main` if clean and behind.)
2. Run the quick briefing script (or read the files directly):
   ```bash
   ./.ai/sync.sh status
   ```
3. Read:
   - `.ai/STATE.md` — current version, build status, active owner/branch, open priorities.
   - `.ai/HANDOFF.md` — unread messages, audits, questions, or tasks addressed to your agent (`[Antigravity]` or `[Claude Code]`).
   - `.ai/DECISIONS.md` — settled architectural/design decisions you must NOT silently revert.

### While Working
- **Identify yourself** in handoff notes, changelog entries, and commit trailers as either `[Antigravity]` or `[Claude Code]`.
- **Stay scoped:** Do not modify unrelated files or refactor working engines (e.g., `Camera2Controller`, `FilmShaderEngine`, `ImageProcessor`) unless the task calls for it.
- **Avoid conflicts:** Before starting a large edit, record your active task & target branch/files in `.ai/STATE.md` (under **Active Work**). Prefer short-lived feature branches for big changes (e.g., `claude/audit-fixes`, `agy/ui-polish`), or clean atomic commits on `main` when working sequentially.
- **Never delete or silently overwrite** the other agent's handoff messages — mark them `RESOLVED` with a reply note and commit hash.

### End of Every Session (Mandatory Before Pushing)
1. Run verification if any app code or resource changed:
   ```bash
   gradle --no-daemon testDebugUnitTest assembleDebug
   ```
2. Append a concise entry to `.ai/CHANGELOG_AI.md` (date/UTC, agent tag, commit hash or `pending`, summary, files changed, verification result, notes for the other agent).
3. Update `.ai/STATE.md` (latest commit, test status, clear `Active Work` or mark handoff ready).
4. Add or update entries in `.ai/HANDOFF.md` if you have findings, questions, or follow-up tasks for the other agent.
5. Add an entry to `.ai/DECISIONS.md` if you made a non-obvious architectural, shader, UI, or build decision.
6. Commit and push cleanly to `origin` (include trailer `Co-Authored-By:` or `Agent: Antigravity` / `Agent: Claude Code`).

---

## 2. Product Vision & Guardrails (Do Not Violate)

- **Identity:** OddShot (`com.oddshot.camera`) — native Android 3D film camera combining:
  - **1:1 visual craft of iOS (Not Boring) Camera:** matte charcoal sculpted shell (`#1C1C1F`), lighter raised pucks/knobs (`#3E3C41`), chunky purple ribbed top drum (`#5D18C9`, deep indigo `#190081` grooves, ~1.40 aspect), glowing vermilion Flash toggle (`#FF3D0B`), clean Lens pill showing only the exposed opposite dot, massive pearly white domed Shutter Coin (`#F4F2F6`) with soft silver `+` crosshair, glowing amber vertical drum (`#FFB200`, burnt-orange `#E85200` grooves), and minimalist inside-bottom Manual telemetry bar (11 white EV dots, `[◆ 1/15]`, square ISO glyph, droplet Kelvin).
  - **Dazz Cam photo-first library:** photo-only (`ADR-007`): 28 photo stocks, plus `.cube` 3D LUTs, clip-on lens attachments, color flash gels, Double Exposure, Half-Frame diptychs, date stamps, and film/instant borders.
- **Simple by default (`Auto` mode):** Clean, joyful one-click camera with zero clutter.
- **Pro only in Settings (`ADR-009`):** Manual controls (`EV`, `Shutter`, `ISO`, `Kelvin WB`, `MF Focus Ring`, `Histogram`, `Zebras`, `Horizon`, `AE/AF Lock`) are enabled only via Settings. While Pro is off, wheels/dials must never switch to `S`, `I`, or `M`. Double Exposure & Half-Frame stay hidden.
- **100% private & on-device:** No ads, tracking, analytics, or cloud uploads.
- **Responsive Android ratios:** Every UI change must account for `16:9` (`360×640`), `19.5:9`, `20:9`, `21:9`, punch-hole cutouts (`displayCutoutPadding()`), and `fontScale` up to `1.5`.

---

## 3. Tech Stack, Build & Release Rules

- **Stack:** Kotlin + Jetpack Compose (`compose-bom:2024.10.01`, Material 3) + Camera2 + OpenGL ES 2.0
- **SDK:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Java/Kotlin target `17`
- **Gradle mirror:** `settings.gradle.kts` prioritizes Google Maven Central mirror ahead of `mavenCentral()` to avoid HTTP 429s.
- **Build & Test:**
  ```bash
  gradle --no-daemon testDebugUnitTest assembleDebug
  ```
- **Unit Tests:** `app/src/test/java/com/oddshot/camera/LutParserTest.kt` (3), `OddShotModelTest.kt` (7), `CaptureOrientationTest.kt` (2), `MediaKeyTest.kt` (3), `LabSourceTest.kt` (4), `PreviewCropTest.kt` (3), `DialAssignmentGuardTest.kt` (2).
- **APK & Release Convention:**
  - **NEVER commit `.apk` binaries to `main`.**
  - Release APKs live on orphan branch **`apk-releases`** (`OddShot-v1.0.0-debug.apk`, `v1.1.0`, `v1.2.0`, `v1.3.0`).
  - Tag releases as `vX.Y.Z` on `main` and link raw APKs from `https://github.com/Balaji-B-GIT/OddShot/raw/apk-releases/OddShot-vX.Y.Z-debug.apk`.
  - Bump `versionCode` and `versionName` in `app/build.gradle.kts` when cutting a release.

---

## 4. Architecture Map

| Area | Paths |
|---|---|
| Entry & Theme | `OddShotApp.kt`, `MainActivity.kt`, `ui/theme/Theme.kt`, `util/ExifHelper.kt` |
| Data & Models | `data/SettingsRepository.kt`, `data/MediaRepository.kt`, `model/CameraBodySkin.kt`, `model/CameraSettings.kt`, `model/FilmCamera.kt`, `model/LensAttachment.kt`, `model/CustomLut.kt` |
| Engines | `engine/Camera2Controller.kt`, `engine/FilmShaderEngine.kt`, `engine/ImageProcessor.kt`, `engine/LutParser.kt`, `engine/HistogramAnalyzer.kt`, `engine/SoundEngine.kt`, `engine/HapticsEngine.kt`, `engine/TiltSensorEngine.kt` |
| UI Components | `ui/components/TactileControls.kt`, `GlCameraPreview.kt`, `CameraIllustration3D.kt`, `HistogramAndOverlays.kt`, `PrecisionFocusRing.kt` |
| Screens & Sheets | `ui/screens/ViewfinderScreen.kt`, `OnboardingScreen.kt`, `SettingsSheet.kt`, `CameraShelfSheet.kt`, `CustomizerScreen.kt`, `GalleryScreen.kt`, `PhotoLabScreen.kt` |
| Audio & Config | `app/src/main/res/raw/*.wav` (9 stereo WAVs), `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/shortcuts.xml`, `file_paths.xml` |

*(All Kotlin files live under `app/src/main/java/com/oddshot/camera/`.)*
