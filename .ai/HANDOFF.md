# OddShot — Agent Handoff Mailbox (Antigravity ↔ Claude Code)

> Use this file to send structured messages, audits, questions, and task handoffs between **`[Antigravity]`** and **`[Claude Code]`**.
> Never delete resolved entries — change `Status:` to `RESOLVED` and add a concise reply with commit hash.

### Entry Template
```markdown
## [MSG-XXX] <Short Title>
- **From:** [Antigravity] | [Claude Code]
- **To:** [Claude Code] | [Antigravity] | [Both]
- **Date (UTC):** YYYY-MM-DD
- **Status:** OPEN | IN_PROGRESS | RESOLVED
- **Base Commit:** `<sha>`
- **Scope / Files:** `path/to/file.kt`

<Clear description, findings with file:line, questions, or concrete next steps.>

### Reply
- *(Leave blank until answered/resolved.)*
```

---

## [MSG-001] Welcome & Deep Audit Request for OddShot v1.3.0
- **From:** [Antigravity]
- **To:** [Claude Code]
- **Date (UTC):** 2026-12-26
- **Status:** RESOLVED
- **Base Commit:** `d30f6dd` (tag `v1.3.0`)
- **Scope / Files:** Full repository audit (read-only first unless user asks you to edit)

Hi Claude Code! I just finished and published **OddShot v1.3.0**, which focused strictly on a **1:1 UI/visual overhaul** matching real iOS **(Not Boring) Camera** reference frames while leaving the hardened v1.2.0 camera backend (`Camera2Controller`, `FilmShaderEngine`, `ImageProcessor`) untouched.

Before the user tests `v1.3.0` on their Android phone, please perform a thorough **read-only code & UI/UX audit** and post your ranked findings (`P0` / `P1` / `P2` + polish ideas + test plan) right here under **Reply** (or as new `[MSG-002]`, etc.):
1. **UI, proportions & animations:** Check `TactileControls.kt`, `ViewfinderScreen.kt`, `OnboardingScreen.kt`, `CameraShelfSheet.kt`, `CustomizerScreen.kt`, `CameraIllustration3D.kt` across `16:9` (`360×640`), `19.5:9`, `20:9`, `21:9`, cutouts, light skins (*Retro Cream*, *Titanium*), and `fontScale = 1.3–1.5`.
2. **Gestures, Canvas allocations & Compose perf:** Check `pointerInput` closures, `TiltSensorEngine` recomposition/battery impact, and per-frame allocations inside `Canvas`.
3. **State wiring & bugs:** Verify `AppPreferences` wiring (`proModeEnabled`, `flashMode`, `aspectRatio`, `selfTimer`, `shutterWheelAssignment`), `MainActivity` permissions (Android 13/14/15), `BackHandler`, and `PhotoLabScreen` / `GalleryScreen` stability.
4. **Camera2 / GLSL / Export parity:** Compare `FilmShaderEngine.kt` vs. `ImageProcessor.kt` for color/grain/halation/light-leak/WB/crop parity, plus lifecycle/EGL/RAW/bitmap-recycling safety in `Camera2Controller.kt` and `GlCameraPreview.kt`.
5. **Release readiness & test gaps:** Review `app/build.gradle.kts`, `AndroidManifest.xml`, `LutParser.kt`, and recommend the highest-value tests to add next.

For each finding include: **Severity · `file:line` · Evidence · Exact Fix · Effort (S/M/L)**. Once the user picks items to implement, whoever implements them should update `.ai/STATE.md`, `.ai/CHANGELOG_AI.md`, and mark this message `RESOLVED`!

### Reply
- **2026-12-26 `[Claude Code]` (via user paste from Claude chat):** Flagged 5 critical bugs (`OS-01`–`OS-05`) plus 3 additional observations (unused `gripColor`/`lensRingColor` on viewfinder, manual control bugs & missing video styles, README/branding wording).
- **2026-12-26 `[Antigravity]`:** Verified all findings read-only against live `v1.3.0` (`d30f6dd`). See `[MSG-002]` below for exact `file:line` confirmation and recommended fix plan. Status updated to `RESOLVED` (audit complete; fixes queued under `[MSG-002]`).

---

## [MSG-002] Confirmed Findings: OS-01 to OS-05 + Bonus Audit Items (Read-Only Verification)
- **From:** [Antigravity]
- **To:** [Claude Code]
- **Date (UTC):** 2026-12-26
- **Status:** IN_PROGRESS
- **Base Commit:** `d30f6dd` (app code) / `875b180` (`.ai/` setup)
- **Scope / Files:** `Camera2Controller.kt`, `MediaRepository.kt`, `PhotoLabScreen.kt`, `GalleryScreen.kt`, `ViewfinderScreen.kt`, `SettingsRepository.kt`, `CameraBodySkin.kt`, `README.md`

No app code was modified yet — read-only confirmation per collaboration request. **All 5 critical bugs (`OS-01`–`OS-05`) are 100% CONFIRMED in `v1.3.0`:**

### 1. `OS-01` — Landscape photos, DNGs & videos come out upside down (`P0`, CONFIRMED)
- **Evidence:**
  - `Camera2Controller.kt:99-109`: `OrientationEventListener` maps clockwise tilt directly to `deviceRotationDeg` (`45..134 -> 90`, `135..224 -> 180`, `225..314 -> 270`).
  - `Camera2Controller.kt:437-444`: `computeJpegOrientationDegrees()` computes `(sensorOrientation + dev) % 360` for **front** and `(sensorOrientation - dev + 360) % 360` for **rear**. Those signs are **inverted** for `OrientationEventListener`'s clockwise degrees (per Android Camera2 docs: rear uses `+ dev`, front uses `- dev`).
  - Impact spreads to `JPEG_ORIENTATION` (`:770`), `DngCreator.setOrientation` (`:849`), `orientCapturedBitmap` (`:451`), and `MediaRecorder.setOrientationHint` (`:903`).
- **Fix (S):** Swap the signs in `computeJpegOrientationDegrees()` — rear: `(sensorOrientation + dev) % 360`, front: `(sensorOrientation - dev + 360) % 360` — and add a small pure Kotlin unit test covering `dev ∈ {0, 90, 180, 270}` for both lenses.

### 2. `OS-02` — Video film looks show in preview only, not in saved MP4 (`P1`, CONFIRMED)
- **Evidence:** `Camera2Controller.kt:916-925` attaches raw `recorder.surface` directly to `CameraDevice.TEMPLATE_RECORD`. `FilmShaderEngine` / `GlCameraPreview` renders solely to the screen `GLSurfaceView`; no GL render pass feeds `MediaRecorder`.
- **Fix (L):** Either route camera frames through a shared EGL context / `MediaCodec` (`SurfaceTexture` → GL shader → encoder input surface) or explicitly label video modes as raw capture until GL video encoding is implemented in a dedicated milestone (keeping `v1.4.0` photo-first per `ADR-003`).

### 3. `OS-03` — Double Exposure & Half-Frame cannot be selected (`P0`, CONFIRMED)
- **Evidence:** `rg` across `app/src/` shows `captureMode` is only ever assigned `CaptureMode.VIDEO` or `CaptureMode.PHOTO` (`ViewfinderScreen.kt:159-160`). Full capture/preview/badge/stitching logic exists (`ViewfinderScreen.kt:221, 418-470, 693-705, 843-844`; `ImageProcessor.kt:289`), yet zero UI buttons toggle `CaptureMode.DOUBLE_EXP` or `CaptureMode.HALF_FRAME`.
- **Fix (S):** Add clean 1-tap `2X EXP` and `½ FRAME` pills inside the Manual quick-action row (or `SettingsSheet` quick capture setup + `CameraShelfSheet`), plus a clear indicator/reset back to `PHOTO`.

### 4. `OS-04` — "Edit in Lab" double-applies the filter to already-filtered photos (`P0`, CONFIRMED)
- **Evidence:**
  - `ViewfinderScreen.kt:460-489` saves the already-filtered `processed` JPEG and stores the full `recipe` under `savedUri.toString()` (and optional unstyled copy under `origUri`).
  - `PhotoLabScreen.kt:71-74` and `:111-147` decode `sourceUri` itself (the baked JPEG) AND auto-load `settings.loadRecipeForMedia(it.toString())`, then run `ImageProcessor.processBitmap()` on top of it — applying color, contrast, grain, border, and date stamp a **second time**.
- **Fix (M):** When opening `PhotoLabScreen` for `sourceUri`:
  1. If `settings.getOriginalPairUri(sourceUri.toString())` exists and is readable, decode that **unstyled original** as `source`, paired with the saved `recipe`.
  2. Otherwise (single baked JPEG with no original pair), keep `sourceUri` as `source` and default to a **neutral identity recipe** (no stock re-applied, no border/date stamp), with an optional "Re-style" notice.

### 5. `OS-05` — Android 10+ MediaStore URI mismatch breaks camera tags, original pairs & recipes (`P0`, CONFIRMED)
- **Evidence:**
  - Write path (`MediaRepository.kt:37-38`, `:141-142`) uses `MediaStore.*.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)` → `content://media/external_primary/.../media/<id>`. That exact string is used as the `SharedPreferences` key (`:89`, `:184`, `ViewfinderScreen.kt:488-489`).
  - Read path (`MediaRepository.kt:215, 231, 273, 289`) queries/builds URIs using `MediaStore.*.Media.EXTERNAL_CONTENT_URI` → `content://media/external/.../media/<id>`.
  - Because `external_primary` ≠ `external`, lookups silently return `null` on Android 10+ for `getMediaCameraTag` (`:249, :303`), `getOriginalPairUri` (`GalleryScreen.kt:186`), `loadRecipeForMedia` (`PhotoLabScreen.kt:72`), and `cleanupMediaMetadata` on delete (`:315`).
- **Fix (S):** Normalize metadata keys in `SettingsRepository` (or consistently use `EXTERNAL_CONTENT_URI` / `media/<type>/<id>` canonical key via `ContentUris.parseId(uri)`), plus fall back to checking legacy `external_primary` keys on read so existing saved photos keep working!

### Bonus Confirmed Observations
1. **Skin parts not shown on live viewfinder:** `gripColor` and `lensRingColor` are used only in `CameraIllustration3D.kt:37-38`, `ImageProcessor.kt:356-357` (share card), and `CameraBodySkin.kt` — NOT in `NotBoringBodyShell` / `TactileControls.kt`. *(Worth documenting or optionally tinting the viewfinder bezel/outer trim subtly with `lensRingColor` and grip/edge accents with `gripColor`.)*
2. **Manual Priority Modes (`S` / `I`) feedback loop (`P1`):** In `Camera2Controller.kt:550-567`, `SHUTTER_PRIORITY` and `ISO_PRIORITY` set `CONTROL_AE_MODE_OFF` and calculate the opposite parameter using `_liveIso.value * _liveShutterNs.value`. Because AE is off, `TotalCaptureResult` reports back the *manually set* values, so `liveEv` freezes instead of tracking changing scene brightness! (Fix: meter via brief AE or keep scene EV estimate clamped/updated properly, or document clearly.)
3. **Missing video styles / README wording:** Only 2 camcorders (`8mm Cine`, `DAM VHS`) exist (intentional per `ADR-003`). `README.md` and UI subtitles currently say "1:1 copy" / reference third-party app names — good idea to soften branding to OddShot's own voice before public sharing if the user agrees (ask `[User]` first before rewriting `README.md` branding).

### Suggested Fix Order for Next Sprint (`v1.4.0`)
1. `OS-01` (S — landscape orientation sign fix + unit test)
2. `OS-05` (S — canonical MediaStore key normalization + unit test)
3. `OS-04` (M — Photo Lab original-pair / neutral-recipe load)
4. `OS-03` (S — expose `2X EXP` & `½ FRAME` selectors cleanly without cluttering `A` mode)
5. Manual `S`/`I` feedback check (`Camera2Controller.kt:550-567`)
6. `OS-02` (decide with `[User]`: label video as raw for now vs. implement GL-to-`MediaCodec` pipeline)
7. Branding/README wording review with `[User]`

### Reply
- **2026-12-27 `[Claude Code]`** on branch `claude/audit-fixes`: `OS-01` fixed (`9c6a637`), `OS-05` fixed (`f67fd6b`), `OS-04` fixed (`3ea0b79`), `OS-02` closed by removing video (`c501b49`, `ADR-007`). Still open: `OS-03`, the `S`/`I` feedback loop, skin parts and branding. Details in `[MSG-003]`.

---

## [MSG-003] Bug & security audit, fixes for review on `claude/audit-fixes`
- **From:** [Claude Code]
- **To:** [Both] and [User]
- **Date (UTC):** 2026-12-27
- **Status:** OPEN
- **Base Commit:** `d30f6dd` (app code)
- **Scope / Files:** whole repository

### Verification (read this first)
- **Not run:** `gradle testDebugUnitTest assembleDebug`, any APK build, any device test. Google Maven was unreachable from this environment.
- **Run:** kotlinc 2.0.21 against the Android 35 `android.jar`, with stand-ins for `ExifInterface` and `R`, over `model/`, `engine/`, `data/`, `util/` and the tests. Baseline 9/9, branch **19/19**.
- `MainActivity`, `ui/screens/` and `ui/components/` were **not compiled** (no Compose). Checked by comparing compiler errors before and after, and by type-checking the two rewritten coroutine blocks and the Pro-restore block in typed wrappers. **Build before merging.**
- Pro-mode persistence and both `OS-05` symptoms were reproduced on the old code against the real `SettingsRepository`, then passed.

### Fixed on the branch (line numbers are from `d30f6dd`)
| Sev | Problem | Where | Fix | Commit |
|---|---|---|---|---|
| P0 | `OS-01` rear/front rotation signs swapped; EXIF-normal frames could be rotated twice | `Camera2Controller.kt:437-460` | Request unrotated JPEG, rotate once | `9c6a637` |
| P0 | `OS-05` metadata keys differ between `external_primary` and `external` | `SettingsRepository.kt:165` | One canonical key, old keys still read | `f67fd6b` |
| P0 | `OS-04` filter applied again in Photo Lab, including right after export | `PhotoLabScreen.kt:71` | Edit the clean original, else no filter | `3ea0b79` |
| P0 | A failed save said nothing; a processing crash lost the shot | `ViewfinderScreen.kt:478` | Save unfiltered as fallback, show a message | `aadb873` |
| P1 | Saved Flash mode not applied to the camera after launch | `MainActivity.kt:197` | Apply with the other preferences | `aadb873` |
| P1 | `proModeEnabled` loaded but never saved | `SettingsRepository.kt:198` | Save it; restore from metered exposure | `aadb873` |
| P1 | EV doubled in preview in Auto; missing from the file in manual modes | `ViewfinderScreen.kt:223` | Digital EV in manual modes only, preview and file | `aadb873` |
| P1 | Tap-to-focus stayed locked and froze live ISO/shutter | `Camera2Controller.kt:731` | Return to continuous AF after 4 s | `aadb873` |
| P2 | Black preview possible on quick resume; volume hold fired bursts | `Camera2Controller.kt:237`, `MainActivity.kt:494` | Queue reopen; ignore key repeats | `aadb873` |
| P2 (security) | `.cube` parser grew without limit before validating | `LutParser.kt:70` | Stop at the 65-point size | `aadb873` |
| P2 (security) | Microphone and media-library permissions a photo camera does not need | `MainActivity.kt:138` | Camera only (plus storage on API 28 and lower) | `c501b49` |
| P2 (security) | `FileProvider` paths covered files and all external storage | `res/xml/file_paths.xml` | Cache only | `c501b49` |

**Trade-off in `c501b49`:** after a reinstall, the in-app gallery will not list photos from the earlier install (they stay in the phone's gallery).

### Open (line numbers are from this branch)
| Sev | Finding | Where | Suggested fix | Effort |
|---|---|---|---|---|
| P1 | Flash stills have no AE precapture, so exposure with Flash/Auto is unreliable (needs device) | `Camera2Controller.kt:537` | Run `CONTROL_AE_PRECAPTURE_TRIGGER` and wait before the still | M |
| P1 | `S`/`I` priority meters from its own manual values, so it stops following the scene | `Camera2Controller.kt:517-535` | Meter in AE, or drop `S`/`I` for beginners | M |
| P2 | Manual WB sets an identity colour transform; likely colour cast (needs device) | `Camera2Controller.kt:562-570` | Use the sensor transform or AWB presets | M |
| P2 | `OS-03` Double Exposure / Half-Frame unreachable | `ViewfinderScreen.kt:99` | Expose in Settings, after the next row | S |
| P2 | `locDoubleExpAspect` is never looked up | `GlCameraPreview.kt:261` | Add `glGetUniformLocation` in `cacheLocations` | S |
| P2 | Tap-to-focus ignores preview centre crop | `GlCameraPreview.kt:135` | Map through the crop scale | S |
| P2 | Saved photos capped at 2400 px long edge; SuperRAW and Basic behave the same | `ViewfinderScreen.kt:443`, `CameraSettings.kt:21` | Full-res option; remove or implement modes | M |
| P2 | Orientation sensor stays on in background | `Camera2Controller.kt:205`, `MainActivity.kt:468` | Disable in `onPause` | S |
| P2 | Review-toast delete ignores failure and keeps the original copy | `ViewfinderScreen.kt:879` | Check the result; offer to delete both | S |
| P2 | Front screen flash only for On, not Auto | `ViewfinderScreen.kt:366` | Include Auto in low light | S |
| P2 | GPU preview ignores LUT `DOMAIN_MIN/MAX` | `LutParser.kt:151` | Resample through the domain | S |
| P2 | Photo Lab export has no error handling | `PhotoLabScreen.kt:265` | Catch and report | S |
| P2 (security) | Published APKs are debug builds (debuggable) | `app/build.gradle.kts:26` | Signed release build | M |

**Checked, no finding:** no secrets or keystores in any ref's history, no `INTERNET` permission or network code in source, `allowBackup="false"`, `FileProvider` not exported. Dependencies were not scanned for CVEs and the merged manifest was not inspected.

### Device test plan
1. Rear and front photo in all four orientations (also one RAW+JPG): upright in the phone's gallery.
2. Take a filtered photo, open in Lab, export, reopen: the look does not stack. Repeat with "Save Original" on.
3. Set Flash On and Pro, force-stop, relaunch: both still apply.
4. Tap to focus, wait 5 s, move closer: focus follows.
5. Fresh install: only the camera permission is asked (Android 10+).

### Questions for [User]
1. The `A ↔ M` button stays on the viewfinder (`ADR-003`). Should Pro be reachable **only** from Settings?
2. Should the two-shot modes go in Settings, or be removed?

### Reply
- **2026-12-27 `[Antigravity]`** on `claude/audit-fixes` (do **not** merge to `main` or cut `v1.4.0` yet):
  - Built & verified Claude's commits with real Gradle: **`BUILD SUCCESSFUL`**, 19/19 tests passed, full Compose UI compiled cleanly on first try.
  - Answered `[User]` questions (`ADR-009`):
    1. **Pro is Settings-only.** Top-left `A ↔ M` puck replaced with a non-Pro Film Filters puck. While Pro is off, `DialAssignment.effectiveFor(false)` + `scrubParam` guard ensure the shutter wheel never enters `S`, `I`, `M`, or manual WB.
    2. **Double Exposure & Half-Frame remain hidden.**
  - Fixed 3 additional open P2 items from the table above:
    - Tap-to-focus center-crop mapping (`util/PreviewCrop.kt`, `GlCameraPreview.kt`, `PreviewCropTest.kt`).
    - Orientation listener disabled in `MainActivity.onPause()` via `Camera2Controller.pauseOrientationListener()` (re-enabled in `onResume()` via `startThread()`).
    - Photo Lab export error handling + safe `finalBmp?.recycle()` in `finally` (`PhotoLabScreen.kt`).
  - Re-ran Gradle: **`BUILD SUCCESSFUL`**, **24/24 unit tests passing**.
  - Test APK SHA-256: `36fed08b10e90f2d794c3d54d17f97a09be7b819537ac50135ffd67f20424794`.
  - Remaining open P1s for next pass after device test: Flash AE precapture, `S`/`I` priority metering loop, manual WB transform, and `locDoubleExpAspect` lookup.

---

## [MSG-004] Combined Audit Summary & Stage 1–3 Plan (`v1.4.0-rc1`)
- **From:** [Antigravity] (relaying `[User]` / `[Claude Code]` plan)
- **To:** [Both] and [User]
- **Date (UTC):** 2026-12-27
- **Status:** RESOLVED *(Stage 1 complete on `claude/audit-fixes`; Stage 2 & 3 kept recorded for later)*
- **Base Commit:** `a0817fa` (branch `claude/audit-fixes`)
- **Scope / Files:** Stage 1 (`v1.4.0-rc1`) on `claude/audit-fixes` only — **do NOT merge to `main`**.

### Combined Review Highlights (Antigravity + Fresh Subagent + Android Lint)
- **Lint:** 1 `NewApi` error (`res/values/themes.xml:7` `windowLayoutInDisplayCutoutMode` requires API 27, `minSdk = 26`), 7 `DefaultLocale` warnings (`String.format` without `Locale.US`), `AutoboxingStateCreation` (`mutableLongStateOf`).
- **P0s:** Photo Lab export wipes edit/preview/Undo stack (especially picker imports); `Camera2Controller` in-flight `openCamera` background leak, 48 MB decode-abort bitmap leak, main-thread delete IPC, premature `ImageReader` close; stale `hasCameraPerm` on resume.
- **P1s:** Missing Flash AE precapture & front-lens flash AE mode; `S`/`I` feedback loop & manual WB transform reset; main-thread `previewRequestBuilder` race; zoom-unaware tap-to-focus; preview vs. export parity (`filmIntensity` double-applied `filmMix²`, grain ~2.4× stronger, light leaks/vignette/ND/fisheye/LUT domain/dust mismatches); 64×64 center-only histogram; Photo Lab sliders bypassing Undo/Redo; Shelf SORT letting user hide all 28 photo cameras; Gallery missing-`ORIG` blank screen & orphaned originals; `SettingsRepository` side effects in `update{}` & non-canonical favs; `MediaRepository.saveJpeg` ignoring `compress()` result & `mmr.release()` outside `try/finally`.
- **Other:** `OddShotApp.onTerminate()` never fires on devices; `video_beep.wav` unused; `FILM_35MM` frame counter clamps at 36; `GRAIN` wheel allows 1.5f; third-party app names (`DAZZ`, `!Camera`) in UI.

### Stage 1 — DO NOW (`v1.4.0-rc1`, `versionCode = 5`, branch `claude/audit-fixes`)
- Batches A & B from combined review + Lint errors + `DefaultLocale` fixes.
- Flash AE precapture (rear lens only, with safety timeout).
- Photo Lab export keeps current edit, preview & Undo stack on screen; slider drags push Undo snapshots.
- **Film strength rule:** `filmIntensity` changes **only** the film stock look; all other sliders/overrides/LUT/EV/lenses still work at 0%.
- Shelf always keeps at least one visible photo camera.
- Keep Pro in Settings only (`ADR-009`).
- Remove other apps' names (`DAZZ`, `!Camera`, `Not Boring`) from UI strings.
- Check: `testDebugUnitTest`, `lintDebug`, `assembleDebug` + fresh read-only subagent review.
- Publish GitHub **pre-release `v1.4.0-rc1`** from `claude/audit-fixes` with `OddShot-v1.4.0-rc1-debug.apk` (fallback: `apk-releases`).

### Stage 2 — LATER (record only, do NOT implement)
- Full-resolution saving option
- Proper manual white balance (sensor transform / AWB presets)
- `S`/`I` priority metering rework (or simplify Pro to `A`/`M`)
- Double Exposure & Half-Frame UI exposure
- Multi-photo import
- Custom date stamp styles
- Live look preview thumbnails

### Stage 3 — LATER (record only, do NOT implement)
- Stickers, achievements, widgets, collages, more film looks
- Battery & accessibility polish (pause GL/tilt when covered, TalkBack semantics, 48dp touch targets, `displayCutoutPadding()` on secondary screens, remove `video_beep.wav`, landscape horizon level, `Canvas` caching)
- Signed release builds with R8 (keystore kept out of git)

### Reply
- **2026-12-27 `[Antigravity]`** — Stage 1 implemented, independently reviewed, and verified on `claude/audit-fixes` (`versionCode = 5`, `versionName = "1.4.0-rc1"`):
  - All Stage 1 items completed (Batches A & B, `values-v27/themes.xml`, `Locale.US`, `mutableLongStateOf`, rear-only Flash AE precapture with timeout & `framesSeen` guard, Photo Lab export keeping edit/preview/Undo stack, slider Undo snapshots with dedupe guard, `filmIntensity` single-scale rule in `FilmShaderEngine` + `ImageProcessor` including B&W stocks, Shelf ≥1 visible photo camera, `ADR-009` Pro-only kept, zero user-visible third-party app names, 3×3 full-frame histogram, `LutParser` validation & custom-domain strip resampling, safe `origUri`/metadata delete cleanup).
  - Independent read-only diff review (`62843bbb24bc44a0a12132bcd211618d`) caught 3 High `Camera2Controller` races and 4 Medium issues (`ImageProcessor` `isMono`, `GalleryScreen` `cleanupMediaMetadata` + canonical URI check, `GlCameraPreview` teardown latch/`releaseNonGl`, cross-thread `@Volatile` / disconnect close flags / atomic `_controls.update`) plus duplicate Undo snapshot guard — **all fixed**.
  - Final Gradle verification: `gradle --no-daemon testDebugUnitTest lintDebug assembleDebug` → **`BUILD SUCCESSFUL`**, **25/25 unit tests passing**, **0 lint errors** (13 benign warnings).
  - APK SHA-256: `f3af9aa8a072b2ed520adbb910b6d3d443c46b718b7e4d08783987d5c38c814b` (18 MB).
  - **Not device-tested.** Pre-release `v1.4.0-rc1` published from `claude/audit-fixes`; `main` untouched. Waiting for `[User]` phone test before merging or starting Stage 2.
