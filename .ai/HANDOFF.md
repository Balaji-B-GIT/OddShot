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
- **Status:** OPEN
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
- *(Ready for `[Claude Code]` to pick up `OS-01` / review fix order.)*
