# OddShot

A tactile, 3D-inspired pro & vintage film camera built natively for Android (**Kotlin + Jetpack Compose + Camera2 + OpenGL ES 2.0**), fusing the playful physical craft of **(Not Boring) Camera** with the analog camera roster and optical accessories of **Dazz Cam**.

## Highlights

### Tactile 3D UI & Customization
- **Dynamic tilt specular lighting** driven by the device accelerometer so the camera body, dials, and coated lens glass react as you move your phone.
- **Full 3D Camera Body Customizer** with bouncy spring morph transitions, 10 studio colorway presets (*Obsidian, Retro Cream, Saddle, Persimmon, Cobalt, Mint Studio, Titanium, Guava, Opal, Karat*), 7 customizable hardware parts (*Body, Top Plate, Dials, Shutter, Lens Ring, Grip, Accent*), 4 surface finishes (*Matte, Leather, Anodized, Gloss*), and copy/import `ODDSHOT:` colorway share codes.
- **Physical Hardware Controls**:
  - Top **ribbed knurled dial wheel** with haptic detent ticks and stereo mechanical sounds.
  - Recessed dark **OLED LCD telemetry bar** displaying live ISO, shutter speed, EV, white balance Kelvin, focus distance, and active film stock.
  - Domed **3D shutter button** surrounded by a **rotatable outer EV/Control wheel**.
  - Pull-up **Precision Focus Ring** arc with AF/MF lock, distance scale (`8cm` to `∞`), and **Sobel focus peaking**.
  - **Custom stereo SoundPool audio** (`shutter_mechanical`, `shutter_disposable`, `shutter_polaroid`, `dial_tick`, `focus_tick`, `film_wind`, `toggle_click`, `morph_whoosh`, `video_beep`).
- **Architectural Onboarding** with slowly drifting glowing particles, grid background, floating 3D camera silhouette, and starter colorway cards.

### Pro Camera2 & Optical Pipeline
- **Multi-lens discovery** (`0.5×`, `1×`, `2×`/`3×`, `FRONT`) + smooth pinch-to-zoom + double-tap flip + tap-to-focus/meter with animated reticle.
- **Manual controls**: ISO, shutter speed, EV compensation, Kelvin white balance (2500K–8500K), manual focus distance, and AE/AWB lock.
- **SuperRAW, Basic, and RAW + JPG (DNG)** capture modes using Android `DngCreator`.
- **Real-time OpenGL ES 2.0 GLSL shader pipeline**: live film grading, organic animated grain, halation bloom, light leaks, radial chromatic aberration, CRT scanlines, gate weave, **live RGB/Luminance histogram**, **exposure zebra stripes**, and **focus peaking**.
- **3D `.cube` LUT Import & Live Blending**: import 17/32/33/64-point Adobe `.cube` LUTs from Lightroom or DaVinci Resolve and blend them live in the viewfinder or Photo Lab.

### Vintage Film Cameras, Lenses & Camcorders
- **18 Film, CCD, Instant, Medium-Format, Toy & Video Camcorders**:
  - *35mm Film*: `Original ! (SuperRAW)`, `CPM35`, `FXN R`, `FQS R`, `OFM`, `S Classic`, `D FunS`, `Mono Tokyo (AgBr)`, `135 SR`
  - *CCD & Digital*: `GRD R`, `CCD R`
  - *Instant*: `Inst SQ`, `PAF R`
  - *Medium & Toy*: `KV88`, `Hoga`, `Classic U`
  - *Video Camcorders*: `8mm Cine (18fps)`, `DAM VHS (24fps)`
- **Selectable film color profiles** (e.g., `FXN-1` / `FXN-2` / `Chrome`, `CCD` / `FX3-3` / `Cyber`, `07FF` / `A709` / `Portra 400` / `Cine 800T`, `Mono Tokyo` / `Mono Expired`).
- **Clip-on Optical Lens Attachments**: *Fisheye, Starburst, Prism, ND8 Filter, Pro-Mist*.
- **Front-camera Color Flash Gels**: *Clear, Amber, Ice Blue, Rose, Mint, Red*.
- **Double Exposure (`2X EXP`)** with live ghost overlay for framing shot 2.
- **Vintage LED Date Stamps** & **Film Borders** (*Gallery White, Dark Frame, Inst Square, Instant Classic, 35mm Sprocket, Half-Frame, Slide Mount*).
- **Save Original + Styled Pair** option to preserve a clean unstyled copy alongside every film shot.

### Non-Destructive Photo Lab & Gallery
- Import **any photo** from your device gallery or open any OddShot capture.
- Non-destructive `EditRecipe` adjustments: film style, profile, 3D LUT + intensity, exposure, HDR highlight recovery, contrast, saturation, temperature, tint, grain, halation, fade, vignette, sharpen, light leak, lens FX, rotate 90°, horizon straighten, aspect ratio crop, border, and date stamp.
- **Hold-to-compare Original vs Edited**, copy/paste recipe, save named presets, and export high-res JPEGs to `DCIM/OddShot`.
- **100% Private & On-Device** — zero ads, zero tracking, zero cloud uploads.

## Build Requirements
- Android Studio Ladybug+ (or Gradle 8.8+ / JDK 17–21)
- Android SDK Platform 35 (`minSdk 26`, `targetSdk 35`)

```bash
gradle testDebugUnitTest assembleDebug
```
