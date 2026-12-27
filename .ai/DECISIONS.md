# OddShot — Architecture & Design Decisions (ADR-Lite)

> Record deliberate decisions here so neither **`[Antigravity]`** nor **`[Claude Code]`** accidentally reverts or fights them.

## ADR-001: Release APKs Live on Orphan Branch `apk-releases`
- **Date:** 2026-12-25 · **By:** `[Antigravity]`
- **Decision:** Keep `main` free of `.apk` binaries; commit built APKs onto orphan branch `apk-releases` and link raw URLs from GitHub Releases.
- **Why:** Keeps repository clone/history small and works reliably in remote proxy environments where `uploads.github.com` asset uploads may return HTTP 401.

## ADR-002: Google Maven Central Mirror First in `settings.gradle.kts`
- **Date:** 2026-12-25 · **By:** `[Antigravity]`
- **Decision:** Declare Google's Maven Central mirror ahead of `mavenCentral()`.
- **Why:** Prevents intermittent HTTP 429 rate limits from `repo.maven.apache.org` in cloud build runners.

## ADR-003: Photo-First UX With `A ↔ M` Flip
- **Date:** 2026-12-25 · **By:** `[User]` / `[Antigravity]`
- **Decision:** Launch in clean **Auto (`A`)** mode showcasing the 28 photo stocks; keep the 2 retro camcorders (`8mm Cine`, `DAM VHS`) tucked in the Camcorder tab and hide manual telemetry (`EV`, `Shutter`, `ISO`, `WB`, `MF`, `Histogram`, `Zebras`) until the user flips to **Manual/Priority (`M`/`S`/`I`)**.
- **Why:** User explicitly prioritized playful one-click still photography matching iOS **(Not Boring) Camera**, with pro controls available on demand.

## ADR-004: Artifact-Free Live Preview Shader (`highp float` + `grainHash`)
- **Date:** 2026-12-25 · **By:** `[Antigravity]` (v1.2.0)
- **Decision:** Use `highp float`, isotropic wrapped `grainHash()`, `8-8-8-8` RGBA EGL config (`GlCameraPreview.kt`), and optical offsets before `uTexMatrix` in `FilmShaderEngine.kt`.
- **Why:** Fixed diagonal IGN banding and harsh vertical preview lines reported by the user on Android hardware.

## ADR-005: Measured iOS (Not Boring) Camera Obsidian Palette & Ratios
- **Date:** 2026-12-26 · **By:** `[Antigravity]` (v1.3.0)
- **Decision:** Obsidian uses `#1C1C1F` matte shell, `#3E3C41` raised pucks/knobs, `#5D18C9` top drum with `#190081` indigo grooves (~1.40–1.44 aspect), `#FFB200` amber action drum with `#E85200` burnt-orange grooves, and `#F4F2F6` shutter coin with soft `0.40f` `+` crosshair.
- **Why:** Directly measured from 5 real iOS `(Not Boring) Camera` reference screenshots (`1287`, `1328`, `1281`, `1282`, `1332`) — earlier darker `#232328` pucks and pure-black grooves looked flat/muddy on device.

## ADR-006: `AGENTS.md` + `.ai/` as Single Shared Bus
- **Date:** 2026-12-26 · **By:** `[Antigravity]`
- **Decision:** Store shared rules in `AGENTS.md` (natively discovered by Antigravity, imported by `CLAUDE.md` via `@AGENTS.md`) and shared live state/messages/decisions in `.ai/`.
- **Why:** Zero rule duplication, pure git-tracked Markdown, works across local machines and cloud VMs with zero extra infrastructure.

## ADR-007: Photo-Only Camera (supersedes the camcorder part of ADR-003)
- **Date:** 2026-12-27 · **By:** `[User]` / `[Claude Code]`
- **Decision:** No video recording and no microphone permission. The two camcorder entries stay in `FilmCameraCatalog` but are hidden; old clips stay viewable.
- **Why:** User asked for a photo-only camera that is easy for beginners.

## ADR-008: Rotate Captures In App; Never Re-Filter A Saved Photo
- **Date:** 2026-12-27 · **By:** `[Claude Code]`
- **Decision:** Stills request `JPEG_ORIENTATION = 0` and are rotated once in app. Photo Lab re-applies a saved recipe only to its clean original; otherwise it starts from the hidden `original` (no-op) film.
- **Why:** HAL rotation behaviour differs between devices; re-applying a baked recipe doubles the look.

## ADR-009: Pro Controls Reachable Only From Settings (supersedes the `A ↔ M` puck part of ADR-003)
- **Date:** 2026-12-27 · **By:** `[User]` / `[Antigravity]`
- **Decision:** Remove the top-left `A ↔ M` Pro toggle puck from the viewfinder (replaced with a non-Pro **Film Filters** puck to preserve the 2-puck visual balance). Pro / Manual mode is toggled **only** inside `SettingsSheet`. While Pro mode is off (`!proModeEnabled`), the shutter wheel and `scrubParam` must **never** switch `exposureMode` to `S`, `I`, or `M` or disable AWB — `DialAssignment.effectiveFor(false)` maps `SHUTTER`, `ISO`, and `WHITE_BALANCE` safely back to `EV`. Double Exposure and Half-Frame remain hidden for simplicity.
- **Why:** Keeps the main camera screen strictly simple and beginner-friendly with zero accidental jumps into manual exposure modes.

## ADR-010: Single-Scaled `filmIntensity` & OddShot-Own UI Naming (`v1.4.0-rc1`)
- **Date:** 2026-12-27 · **By:** `[User]` / `[Claude Code]` / `[Antigravity]`
- **Decision:**
  1. `filmIntensity` (`0..1`) scales **only** the film stock's default look (including `sCurve` and monochrome stocks via effective saturation). There is **no** second final `mix(raw, graded, filmIntensity)`. User sliders/overrides (`exposure`, `contrast`, `saturation`, `temperature`, `tint`, `fade`, `grain >= 0`, `halation >= 0`, `vignette >= 0`, `lightLeak >= 0`, `hdrRecovery`, `flashGelColor`, `dustScratches`, `lutIntensity`, `lensType`) remain active at `0%`.
  2. All user-visible UI strings use OddShot's own naming (no `DAZZ`, `!Camera`, or `Not Boring` in UI copy).
- **Why:** Fixes double-attenuation (`filmMix²`) preview/export mismatch, keeps Photo Lab adjustments predictable at 0% film strength, and gives OddShot its own clean brand voice.
