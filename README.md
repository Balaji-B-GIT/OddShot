# OddShot

A playful, tactile **3D film camera** built natively for Android (**Kotlin + Jetpack Compose + Camera2 + OpenGL ES 2.0**), combining the physical 3D craft, customizations, animations, and stereo audio of **(Not Boring) Camera** with the rich photo filter library and optical accessories of **Dazz Cam**.

> **Photo-First Design:** OddShot opens in a clean, joyful one-click **Auto** mode with zero clutter. Flip the physical **`A ↔ M` mechanical switch** anytime to slide open Pro manual controls (`ISO`, `Shutter`, `EV`, `WB`, `Focus Ring`, `Histogram`, `Zebras`, `2X EXP`, `½ FRAME`).

## What's New in v1.2.0
- **True 1:1 Tactile 3D Camera Shell:** The entire viewfinder screen now wears your chosen skin's colors **and** real procedural surface finish (*Matte*, *Pebbled Leather + stitching*, *Brushed Anodized Aluminum*, *Gloss clear-coat*), complete with a machined top-plate bevel seam, corner hardware screws, and accelerometer-driven specular light sweep.
- **Simple by Default, Pro on Flip (`A ↔ M`):** Clean top-plate pucks, analog `01A–36A` frame counter window, **3D curved Style Film Drum Dial**, tilted **Polaroid print gallery button**, giant coin-sized **3D domed shutter plunger**, and slide-down instant Polaroid review card. Flip **`M`** for full manual & creative controls; flipping back to **`A`** cleanly restores point-and-shoot auto exposure and autofocus.
- **Artifact-Free Live Preview Shader:** Upgraded `FilmShaderEngine` to `highp float` + isotropic wrapped pixel hash grain (`grainHash`), forced `8-8-8-8` RGBA EGL surface (eliminating `RGB_565` banding), fixed all GLSL ES 1.00 `smoothstep` ordering, aligned optical effects (`Fisheye`, `CA`, `Prism`, `Gate Weave`) before `uTexMatrix`, and removed harsh live vertical scratch lines.
- **Expanded Photo-First Dazz Cam Library (30 Stocks):** 28 photo stocks prioritized first with friendly vibe labels (*Original !, CPM35, FXN R, Portra 400, Gold 200, CCD R, GRD R, FQS R, OFM, D Classic, D FunS, S Classic, Superia 400, CT2F, Velvia 50, 135 NE, 135 SR, Cine 800T, Altman 70s, Mono Tokyo, Mono Soft, Inst SQ, Inst C, PAF R, KV88, Hoga, Classic U, Lomo Purple*), plus 2 retro camcorders (`8mm Cine`, `DAM VHS`) tucked in the `Camcorder` tab.
- **Upgraded Stereo Audio & Skin Cohesion:** Warmer Leica-inspired stereo SoundPool clicks and shutter resonance, skin-tinted Filters & Settings sheets, WCAG-accurate `contrastInk()` readability across all 10 presets (including bright *Retro Cream* and *Titanium*), and dynamic navigation bar contrast.

## Key Features
- **10 Studio Colorways + Customizer:** *Obsidian, Retro Cream, Saddle, Persimmon, Cobalt, Mint Studio, Titanium, Guava, Opal, Karat* + 7 customizable hardware parts, 4 surface finishes, shareable PNG cards, and `ODDSHOT:` colorway codes.
- **Camera2 & Optics:** Multi-lens switching (`0.5×`, `1×`, `2×`/`3×`, `FRONT`), tap-to-focus/meter, pinch-to-zoom, SuperRAW / Basic / RAW+JPG (DNG), OIS/EIS stabilization, `A`/`S`/`I`/`M` priority modes, Kelvin WB, precision focus ring with Sobel peaking, and live RGB histogram / zebras.
- **Creative Photo Lab:** Non-destructive `EditRecipe` editing for any captured or imported photo, 3D `.cube` LUT import & live blending, clip-on lens FX (*Fisheye, Starburst, Prism, ND8, Pro-Mist*), front-camera color flash gels, Double Exposure (`2X EXP`), Half-Frame diptychs (`½ FRAME`), vintage LED date stamps, and classic film/instant borders.
- **100% Private & On-Device:** Zero ads, zero tracking, zero cloud uploads.

## Installing on Android
Download the latest APK (`OddShot-v1.2.0-debug.apk`) from the [Releases page](https://github.com/Balaji-B-GIT/OddShot/releases).

## Build from Source
- Android Studio Ladybug+ (or Gradle 8.8+ / JDK 17–21)
- Android SDK Platform 35 (`minSdk 26`, `targetSdk 35`)

```bash
gradle testDebugUnitTest assembleDebug
```
