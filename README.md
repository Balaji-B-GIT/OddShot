# OddShot

A playful, tactile **3D film camera** built natively for Android (**Kotlin + Jetpack Compose + Camera2 + OpenGL ES 2.0**), combining the physical 3D craft, customizations, animations, and stereo audio of **(Not Boring) Camera** with the rich photo filter library and optical accessories of **Dazz Cam**.

> **Photo-First Design:** OddShot opens in a clean, joyful one-click **Auto** mode with zero clutter. Flip the physical **`A ↔ M` mechanical switch** anytime to slide open Pro manual controls (`ISO`, `Shutter`, `EV`, `WB`, `Focus Ring`, `Histogram`, `Zebras`, `2X EXP`, `½ FRAME`).

## What's New in v1.3.0
- **1:1 (Not Boring) Camera Visual Overhaul:** Rebuilt the live viewfinder shell, onboarding, and tactile controls directly from iOS `(Not Boring) Camera` measurements and reference frames:
  - **Matte Charcoal Sculpted Shell (`#1C1C1F`)** with lighter raised pucks & toggle knobs (`#3E3C41`), generous side bezels, and tilt-reactive specular lighting.
  - **Chunky Ribbed 3D Cylindrical Drums:** Top purple filter drum (`#5D18C9`, deep indigo `#190081` grooves, ~1.40 cylinder aspect) and bottom-right amber action drum (`#FFB200`, saturated burnt-orange `#E85200` grooves & ambient glow).
  - **Authentic Physical Switches:** Glowing vermilion red-orange Flash toggle (`OFF`/`ON`/`AUTO`/`LED`), clean Lens selector pill showing only the exposed opposite dot, and massive pearly domed Shutter Coin with soft silver `+` crosshair.
  - **Clean Manual Telemetry Strip:** 11 crisp white EV dots, sharp square-corner `[◆ 1/15]` shutter box, square ISO glyph, and droplet Kelvin indicator hugging the inside bottom edge of the viewfinder.
- **Responsive Android Ratios & Gesture Fixes:** Full `BoxWithConstraints` + `displayCutoutPadding()` scaling for 16:9, 19.5:9, 20:9, 21:9, and compact 360dp devices; `dp`-scaled drag thresholds and size-relative radial shading across DPIs; unified `awaitEachGesture` shutter tap/spin handling; fixed stale Flash closure and wired `proModeEnabled` + `shutterWheelAssignment` settings.

## Key Features
- **10 Studio Colorways + Customizer:** *Obsidian, Retro Cream, Saddle, Persimmon, Cobalt, Mint Studio, Titanium, Guava, Opal, Karat* + 7 customizable hardware parts, 4 surface finishes, shareable PNG cards, and `ODDSHOT:` colorway codes.
- **30 Photo-First Dazz Cam Stocks & Optics:** 28 photo film stocks (*Original !, CPM35, FXN R, Portra 400, Gold 200, CCD R, GRD R, FQS R, OFM, D Classic, D FunS, S Classic, Superia 400, CT2F, Velvia 50, 135 NE, 135 SR, Cine 800T, Altman 70s, Mono Tokyo, Mono Soft, Inst SQ, Inst C, PAF R, KV88, Hoga, Classic U, Lomo Purple*) + 2 camcorders (`8mm Cine`, `DAM VHS`).
- **Camera2 & Optics:** Multi-lens switching (`0.5×`, `1×`, `2×`/`3×`, `FRONT`), tap-to-focus/meter, pinch-to-zoom, SuperRAW / Basic / RAW+JPG (DNG), OIS/EIS stabilization, `A`/`S`/`I`/`M` priority modes, Kelvin WB, precision focus ring with Sobel peaking, and live RGB histogram / zebras.
- **Creative Photo Lab:** Non-destructive `EditRecipe` editing for any captured or imported photo, 3D `.cube` LUT import & live blending, clip-on lens FX (*Fisheye, Starburst, Prism, ND8, Pro-Mist*), front-camera color flash gels, Double Exposure (`2X EXP`), Half-Frame diptychs (`½ FRAME`), vintage LED date stamps, and classic film/instant borders.
- **100% Private & On-Device:** Zero ads, zero tracking, zero cloud uploads.

## Installing on Android
Download the latest APK (`OddShot-v1.3.0-debug.apk`) from the [Releases page](https://github.com/Balaji-B-GIT/OddShot/releases).

## Build from Source
- Android Studio Ladybug+ (or Gradle 8.8+ / JDK 17–21)
- Android SDK Platform 35 (`minSdk 26`, `targetSdk 35`)

```bash
gradle testDebugUnitTest assembleDebug
```

## Multi-Agent Development (Antigravity ↔ Claude Code)
This repo uses a shared, git-versioned collaboration workspace so **Antigravity** and **Claude Code** stay synchronized on every change:
- [AGENTS.md](AGENTS.md) — single source of truth for project rules, architecture, and sync protocol (loaded automatically by Antigravity and imported by [CLAUDE.md](CLAUDE.md)).
- [`.ai/STATE.md`](.ai/STATE.md) — live version, build/test status, active owner, and priorities.
- [`.ai/HANDOFF.md`](.ai/HANDOFF.md) — structured mailbox for audits, questions, and task handoffs.
- [`.ai/CHANGELOG_AI.md`](.ai/CHANGELOG_AI.md) — append-only log of every agent change.
- [`.ai/DECISIONS.md`](.ai/DECISIONS.md) — settled architecture and design decisions (ADR-lite).
- Run `./.ai/sync.sh status` at the start of any session.
