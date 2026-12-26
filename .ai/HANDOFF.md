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
- **Status:** OPEN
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
- *(Awaiting `[Claude Code]` audit findings.)*
