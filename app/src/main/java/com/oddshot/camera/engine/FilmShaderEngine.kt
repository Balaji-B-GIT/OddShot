package com.oddshot.camera.engine

import com.oddshot.camera.model.FilmCamera
import com.oddshot.camera.model.FilmColorProfile
import com.oddshot.camera.model.LensType
import com.oddshot.camera.model.PeakingColor

/**
 * Parameters uploaded as uniforms to the real-time OpenGL ES 2.0 fragment shader.
 */
data class FilmShaderUniforms(
    val exposure: Float = 0f,
    val contrast: Float = 1.0f,
    val saturation: Float = 1.0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val fade: Float = 0f,
    val shadowR: Float = 0f,
    val shadowG: Float = 0f,
    val shadowB: Float = 0f,
    val highlightR: Float = 0f,
    val highlightG: Float = 0f,
    val highlightB: Float = 0f,
    val redScale: Float = 1.0f,
    val greenScale: Float = 1.0f,
    val blueScale: Float = 1.0f,
    val grain: Float = 0.12f,
    val halation: Float = 0.10f,
    val bloom: Float = 0.08f,
    val vignette: Float = 0.20f,
    val chromaticAberration: Float = 0f,
    val lightLeak: Float = 0f,
    val lightLeakHue: Float = 0.06f,
    val leakSeed: Float = 0f,
    val dust: Float = 0f,
    val scanlines: Float = 0f,
    val gateWeave: Float = 0f,
    val filmIntensity: Float = 1.0f,
    val lutIntensity: Float = 0f,
    val lutSize: Float = 0f,
    val lensMode: Int = 0,
    val showZebras: Boolean = false,
    val zebraThreshold: Float = 0.92f,
    val showPeaking: Boolean = false,
    val peakingR: Float = 1f,
    val peakingG: Float = 0.7f,
    val peakingB: Float = 0.1f,
    val doubleExpAlpha: Float = 0f,
    val doubleExpAspect: Float = 0.75f,
    val flashGelR: Float = 1f,
    val flashGelG: Float = 1f,
    val flashGelB: Float = 1f,
    val flashGelStrength: Float = 0f,
    val hdrAmount: Float = 0f,
    val aspect: Float = 0.75f
) {
    companion object {
        fun fromCamera(
            camera: FilmCamera,
            profile: FilmColorProfile?,
            filmIntensity: Float = 1.0f,
            lensType: LensType = LensType.NONE,
            lutSize: Float = 0f,
            lutIntensity: Float = 0f,
            hdrAmount: Float = 0f,
            showZebras: Boolean = false,
            zebraThreshold: Float = 0.92f,
            showPeaking: Boolean = false,
            peakingColor: PeakingColor = PeakingColor.AMBER,
            doubleExpAlpha: Float = 0f,
            doubleExpAspect: Float = 0.75f,
            evBias: Float = 0f,
            removeGrain: Boolean = false,
            dust: Float = 0f,
            leakSeed: Int = 0,
            flashGelHex: Long = 0L,
            aspect: Float = 0.75f
        ): FilmShaderUniforms {
            val mix = filmIntensity.coerceIn(0f, 1f)
            val p = profile
            val baseGrain = if (removeGrain) 0f else (camera.grain + (p?.grainDelta ?: 0f)).coerceIn(0f, 0.65f)
            val gelActive = flashGelHex != 0L && (flashGelHex and 0x00FFFFFFL) != 0x00FFFFFFL
            val gelR = if (gelActive) ((flashGelHex shr 16) and 0xFF) / 255f else 1f
            val gelG = if (gelActive) ((flashGelHex shr 8) and 0xFF) / 255f else 1f
            val gelB = if (gelActive) (flashGelHex and 0xFF) / 255f else 1f
            return FilmShaderUniforms(
                exposure = camera.exposure * mix + evBias * 0.25f,
                contrast = (1f + ((camera.contrast + (p?.contrastDelta ?: 0f)) - 1f) * mix).coerceIn(0.6f, 1.7f),
                saturation = (1f + ((camera.saturation + (p?.saturationDelta ?: 0f)).coerceIn(0f, 1.8f) - 1f) * mix).coerceIn(0f, 2f),
                temperature = ((camera.temperature + (p?.tempDelta ?: 0f)) * mix).coerceIn(-0.6f, 0.6f),
                tint = ((camera.tint + (p?.tintDelta ?: 0f)) * mix).coerceIn(-0.6f, 0.6f),
                fade = ((camera.fade + (p?.fadeDelta ?: 0f)) * mix).coerceIn(0f, 0.45f),
                shadowR = (camera.shadowR + (p?.shadowTintR ?: 0f)) * mix,
                shadowG = (camera.shadowG + (p?.shadowTintG ?: 0f)) * mix,
                shadowB = (camera.shadowB + (p?.shadowTintB ?: 0f)) * mix,
                highlightR = (camera.highlightR + (p?.highlightTintR ?: 0f)) * mix,
                highlightG = (camera.highlightG + (p?.highlightTintG ?: 0f)) * mix,
                highlightB = (camera.highlightB + (p?.highlightTintB ?: 0f)) * mix,
                redScale = 1f + (camera.redScale - 1f) * mix,
                greenScale = 1f + (camera.greenScale - 1f) * mix,
                blueScale = 1f + (camera.blueScale - 1f) * mix,
                grain = baseGrain * mix,
                halation = camera.halation * mix,
                bloom = camera.bloom * mix,
                vignette = camera.vignette * mix,
                chromaticAberration = camera.chromaticAberration * mix,
                lightLeak = camera.lightLeakStrength * mix,
                lightLeakHue = camera.lightLeakHue,
                leakSeed = kotlin.math.abs(leakSeed).toFloat(),
                dust = dust.coerceIn(0f, 1f),
                scanlines = if (camera.isVideoCamera) camera.scanlines * mix else 0f,
                gateWeave = if (camera.isVideoCamera) camera.gateWeave * mix else 0f,
                filmIntensity = mix,
                lutIntensity = if (lutSize > 1f) lutIntensity.coerceIn(0f, 1f) else 0f,
                lutSize = lutSize,
                lensMode = lensType.modeCode,
                showZebras = showZebras,
                zebraThreshold = zebraThreshold,
                showPeaking = showPeaking,
                peakingR = peakingColor.r,
                peakingG = peakingColor.g,
                peakingB = peakingColor.b,
                doubleExpAlpha = doubleExpAlpha,
                doubleExpAspect = doubleExpAspect.coerceIn(0.3f, 3.0f),
                flashGelR = gelR,
                flashGelG = gelG,
                flashGelB = gelB,
                flashGelStrength = if (gelActive) 0.14f else 0f,
                hdrAmount = hdrAmount,
                aspect = aspect.coerceIn(0.3f, 3.0f)
            )
        }
    }
}

object FilmShaderEngine {

    const val VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec4 aTexCoord;
        uniform vec2 uScale;
        varying vec2 vCenteredUv;
        varying vec2 vScreenUv;
        void main() {
            gl_Position = aPosition;
            vScreenUv = aTexCoord.xy;
            vCenteredUv = (aTexCoord.xy - 0.5) * uScale + 0.5;
        }
    """

    /**
     * Real-time GLSL ES 2.0 film emulation shader:
     * - Conditional highp float precision + wrapped coordinate hash noise (zero lines/banding even on mediump!).
     * - Strict GLSL ES 1.00 smoothstep(low, high, x) ordering everywhere (no UB on Mali/PowerVR/Exynos).
     * - Applies optical distortion (fisheye, CA, prism, gate weave) in screen-aligned space BEFORE uTexMatrix.
     */
    const val FRAGMENT_SHADER_OES = """
        #extension GL_OES_EGL_image_external : require
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif

        uniform samplerExternalOES uTexture;
        uniform sampler2D uLutTexture;
        uniform sampler2D uDoubleExpTex;

        uniform mat4 uTexMatrix;
        uniform vec2 uTexelSize;
        uniform float uTime;
        uniform float uExposure;
        uniform float uContrast;
        uniform float uSaturation;
        uniform float uTemperature;
        uniform float uTint;
        uniform float uFade;
        uniform vec3 uShadowTint;
        uniform vec3 uHighlightTint;
        uniform vec3 uChannelScale;
        uniform float uGrain;
        uniform float uHalation;
        uniform float uBloom;
        uniform float uVignette;
        uniform float uChromaticAberration;
        uniform float uLightLeak;
        uniform float uLightLeakHue;
        uniform float uLeakSeed;
        uniform float uDust;
        uniform float uScanlines;
        uniform float uGateWeave;
        uniform float uFilmIntensity;
        uniform float uLutSize;
        uniform float uLutIntensity;
        uniform int uLensMode;
        uniform int uShowZebras;
        uniform float uZebraThreshold;
        uniform int uShowPeaking;
        uniform vec3 uPeakingColor;
        uniform float uDoubleExpAlpha;
        uniform float uDoubleExpAspect;
        uniform vec3 uFlashGel;
        uniform float uFlashGelStrength;
        uniform float uHdrAmount;
        uniform float uAspect;

        varying vec2 vCenteredUv;
        varying vec2 vScreenUv;

        // Isotropic per-pixel hash noise safe on both highp and mediump GPUs (zero diagonal lines!)
        float grainHash(vec2 p, float seed) {
            vec2 q = fract(p * vec2(0.1031, 0.1030) + seed * 0.1731);
            q += dot(q, q.yx + 33.33);
            return fract((q.x + q.y) * q.x);
        }

        vec2 toSensorUv(vec2 centeredUv) {
            return clamp((uTexMatrix * vec4(centeredUv, 0.0, 1.0)).xy, 0.001, 0.999);
        }

        vec3 applyLut(vec3 col) {
            float n = uLutSize;
            if (n < 2.0 || uLutIntensity <= 0.001) return col;
            vec3 c = clamp(col, 0.0, 1.0);
            float blueColor = c.b * (n - 1.0);
            float slice0 = floor(blueColor);
            float slice1 = min(slice0 + 1.0, n - 1.0);
            float f = blueColor - slice0;

            float invW = 1.0 / (n * n);
            float invH = 1.0 / n;
            vec2 uv0 = vec2((slice0 * n + c.r * (n - 1.0) + 0.5) * invW, (c.g * (n - 1.0) + 0.5) * invH);
            vec2 uv1 = vec2((slice1 * n + c.r * (n - 1.0) + 0.5) * invW, (c.g * (n - 1.0) + 0.5) * invH);

            vec3 l0 = texture2D(uLutTexture, uv0).rgb;
            vec3 l1 = texture2D(uLutTexture, uv1).rgb;
            return mix(col, mix(l0, l1, f), uLutIntensity);
        }

        float luma(vec3 c) {
            return dot(c, vec3(0.299, 0.587, 0.114));
        }

        vec2 distortFisheye(vec2 uv) {
            vec2 p = uv * 2.0 - 1.0;
            p.x *= min(uAspect, 1.0);
            p.y /= max(uAspect, 1.0);
            float r = max(length(p), 0.0001);
            float theta = atan(p.y, p.x);
            float nr = pow(r, 1.38) * 1.05;
            vec2 np = vec2(cos(theta), sin(theta)) * nr;
            np.x /= min(uAspect, 1.0);
            np.y *= max(uAspect, 1.0);
            return np * 0.5 + 0.5;
        }

        void main() {
            vec2 screenUv = vScreenUv;
            vec2 sampleCenter = vCenteredUv;

            // Optional 8mm/VHS gate weave micro-motion in true screen-aligned space
            if (uGateWeave > 0.001) {
                float wx = (sin(uTime * 19.0) * 0.5 + sin(uTime * 47.0) * 0.5) * 0.0028 * uGateWeave;
                float wy = (cos(uTime * 23.0) * 0.5 + sin(uTime * 31.0) * 0.5) * 0.0036 * uGateWeave;
                sampleCenter += vec2(wx, wy);
            }

            // Aspect-corrected circular Fisheye mask + aligned barrel distortion
            float fisheyeMask = 1.0;
            if (uLensMode == 1) {
                vec2 d = screenUv * 2.0 - 1.0;
                d.x *= min(uAspect, 1.0);
                d.y /= max(uAspect, 1.0);
                float rad = length(d);
                fisheyeMask = 1.0 - smoothstep(0.94, 1.03, rad);
                vec2 delta = (distortFisheye(screenUv) - screenUv);
                sampleCenter += delta * 0.72;
            }

            // Chromatic aberration (screen-space radial shift transformed cleanly via uTexMatrix!)
            vec2 dir = screenUv - 0.5;
            float dist = length(dir);
            vec2 uv = toSensorUv(sampleCenter);
            vec3 rawCol;
            if (uChromaticAberration > 0.001) {
                vec2 shift = dir * uChromaticAberration * 0.011 * dist;
                float rC = texture2D(uTexture, toSensorUv(sampleCenter + shift)).r;
                float gC = texture2D(uTexture, uv).g;
                float bC = texture2D(uTexture, toSensorUv(sampleCenter - shift)).b;
                rawCol = vec3(rC, gC, bC);
            } else {
                rawCol = texture2D(uTexture, uv).rgb;
            }

            // Prism tri-split refraction lens (screen-aligned offsets!)
            if (uLensMode == 3) {
                vec3 p1 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(0.032, 0.014))).rgb;
                vec3 p2 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(-0.028, -0.018))).rgb;
                rawCol = mix(rawCol, (rawCol * 0.54 + p1 * 0.25 + p2 * 0.21), 0.78);
            }

            // Pro-Mist / soft bloom / halation neighborhood sample
            vec3 bloomSum = vec3(0.0);
            float effectiveBloom = uBloom + (uLensMode == 5 ? 0.28 : 0.0);
            if (effectiveBloom > 0.01 || uHalation > 0.01 || uLensMode == 2) {
                vec2 o = uTexelSize * 3.5;
                vec3 s1 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(o.x, o.y))).rgb;
                vec3 s2 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(-o.x, o.y))).rgb;
                vec3 s3 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(o.x, -o.y))).rgb;
                vec3 s4 = texture2D(uTexture, toSensorUv(sampleCenter + vec2(-o.x, -o.y))).rgb;
                bloomSum = (s1 + s2 + s3 + s4) * 0.25;
            }

            vec3 col = rawCol;

            // ND filter 3-stop optical cut simulation (safe pow base >= 0.0001)
            if (uLensMode == 4) {
                col *= 0.72;
                col = mix(col, pow(max(col, vec3(0.0001)), vec3(1.12)), 0.65);
            }

            // Starburst 4-point cross specular flare
            if (uLensMode == 2) {
                vec2 st = uTexelSize * 10.0;
                vec3 sx = texture2D(uTexture, toSensorUv(sampleCenter + vec2(st.x, st.y))).rgb
                        + texture2D(uTexture, toSensorUv(sampleCenter - vec2(st.x, st.y))).rgb
                        + texture2D(uTexture, toSensorUv(sampleCenter + vec2(st.x, -st.y))).rgb
                        + texture2D(uTexture, toSensorUv(sampleCenter + vec2(-st.x, st.y))).rgb;
                sx *= 0.25;
                float flareMask = smoothstep(0.68, 0.98, luma(sx));
                col += sx * flareMask * 0.55;
            }

            // Double Exposure ghost overlay with aspect center-crop (flip Y for Android Bitmap origin)
            if (uDoubleExpAlpha > 0.001) {
                float sxG = uAspect < uDoubleExpAspect ? (uAspect / uDoubleExpAspect) : 1.0;
                float syG = uAspect > uDoubleExpAspect ? (uDoubleExpAspect / uAspect) : 1.0;
                vec2 gUv = (vec2(screenUv.x, 1.0 - screenUv.y) - 0.5) * vec2(sxG, syG) + 0.5;
                vec3 prev = texture2D(uDoubleExpTex, clamp(gUv, 0.0, 1.0)).rgb;
                vec3 screenBlend = 1.0 - (1.0 - col) * (1.0 - prev);
                col = mix(col, screenBlend, uDoubleExpAlpha);
            }

            // Measure raw luminance BEFORE styling for accurate zebras
            float rawLuma = luma(rawCol);

            // Film grading pipeline
            vec3 graded = col;

            // Exposure
            graded *= exp2(uExposure);

            // Gentle HDR highlight recovery & shadow lift
            if (uHdrAmount > 0.01) {
                float lumH = luma(graded);
                float lift = (1.0 - smoothstep(0.0, 0.45, lumH)) * 0.14 * uHdrAmount;
                float pull = smoothstep(0.65, 1.15, lumH) * 0.16 * uHdrAmount;
                graded = graded + lift - pull;
            }

            // White balance (temperature & tint)
            graded.r *= (1.0 + uTemperature * 0.22 + uTint * 0.06);
            graded.g *= (1.0 - uTint * 0.14);
            graded.b *= (1.0 - uTemperature * 0.24 + uTint * 0.06);

            // Per-channel film scaling
            graded *= uChannelScale;

            // Optional color flash gel ambient preview tint
            if (uFlashGelStrength > 0.001) {
                graded = mix(graded, graded * uFlashGel, uFlashGelStrength);
            }

            // Saturation
            float gLum = luma(graded);
            graded = mix(vec3(gLum), graded, uSaturation);

            // Filmic S-curve contrast (scaled by film strength so 0% leaves contrast untouched)
            graded = clamp((graded - 0.5) * uContrast + 0.5, 0.0, 1.0);
            vec3 sCurve = graded * graded * (3.0 - 2.0 * graded);
            graded = mix(graded, sCurve, 0.28 * uFilmIntensity);

            // Split toning (using post-contrast luma for accuracy)
            float postLum = luma(graded);
            float sWeight = 1.0 - smoothstep(0.0, 0.55, postLum);
            float hWeight = smoothstep(0.45, 1.0, postLum);
            graded += uShadowTint * sWeight;
            graded += uHighlightTint * hWeight;

            // Faded blacks (film base lift)
            graded = graded * (1.0 - uFade) + vec3(uFade * 0.88, uFade * 0.84, uFade * 0.80);

            // Soft bloom & red/amber halation around bright highlights
            if (effectiveBloom > 0.01) {
                float bMask = smoothstep(0.48, 0.96, luma(bloomSum));
                graded += bloomSum * bMask * effectiveBloom * 0.55;
            }
            if (uHalation > 0.01) {
                float hMask = smoothstep(0.62, 1.0, luma(bloomSum));
                graded += vec3(1.0, 0.28, 0.08) * hMask * uHalation * 0.42;
            }

            // Organic corner light leak with clamped 3-stop hue palette + random seed position
            if (uLightLeak > 0.01) {
                float ls = abs(uLeakSeed);
                vec2 corner1 = vec2(fract(ls * 0.37) > 0.5 ? 0.96 : 0.04, 0.14 + fract(ls * 0.23) * 0.65);
                vec2 corner2 = vec2(1.0 - corner1.x, 1.0 - corner1.y);
                float leakGrad = 1.0 - smoothstep(0.0, 0.85, length(screenUv - corner1));
                float leakGrad2 = (1.0 - smoothstep(0.0, 0.75, length(screenUv - corner2))) * 0.42;
                vec3 warm = vec3(1.0, 0.34, 0.08);
                vec3 amber = vec3(1.0, 0.68, 0.16);
                vec3 magenta = vec3(1.0, 0.28, 0.64);
                float hNorm = clamp(uLightLeakHue, 0.0, 1.0);
                vec3 leakCol = hNorm < 0.5
                    ? mix(warm, amber, hNorm * 2.0)
                    : mix(amber, magenta, (hNorm - 0.5) * 2.0);
                graded = 1.0 - (1.0 - clamp(graded, 0.0, 1.0)) * (1.0 - leakCol * (leakGrad + leakGrad2) * uLightLeak * 0.72);
            }

            // Isotropic per-pixel silver-halide grain (wrapped coords -> zero diagonal/row/column lines!)
            if (uGrain > 0.005) {
                vec2 px = mod(gl_FragCoord.xy, 128.0);
                float seedA = mod(floor(uTime * 15.0) * 0.317, 17.0);
                float seedB = mod(floor(uTime * 15.0) * 0.619 + 5.13, 19.0);
                float nA = grainHash(px, seedA);
                float nB = grainHash(px + vec2(37.2, 19.8), seedB);
                float tri = (nA + nB - 1.0);
                float midMask = clamp(1.0 - abs(postLum - 0.5) * 1.15, 0.32, 1.0);
                graded += tri * uGrain * 0.14 * midMask;
            }

            // Subtle soft dust specks (no distracting vertical scratch lines on live viewfinder)
            if (uDust > 0.01) {
                float tick = mod(floor(uTime * 2.5), 41.0);
                vec2 cell = floor(screenUv * 96.0);
                float dustCell = grainHash(cell, tick);
                if (dustCell > 0.9972) {
                    vec2 local = fract(screenUv * 96.0) - 0.5;
                    float speck = 1.0 - smoothstep(0.05, 0.32, length(local));
                    graded = mix(graded, vec3(0.95, 0.92, 0.86), speck * uDust * 0.42);
                }
            }

            // Soft pixel-aligned CRT / VHS scanlines (camcorder presets only, zero moire)
            if (uScanlines > 0.01) {
                float scan = sin(mod(gl_FragCoord.y, 8.0) * 0.78539816 + uTime * 3.0) * 0.5 + 0.5;
                graded *= (1.0 - uScanlines * 0.12 * scan);
            }

            // Film stock parameters are already scaled by uFilmIntensity; keep user EV/HDR/gel/dust active at 0%
            col = clamp(graded, 0.0, 1.0);

            // Apply 3D LUT (same order as ImageProcessor)
            col = applyLut(col);

            // Vignette (aspect-corrected circular distance matching ImageProcessor!)
            if (uVignette > 0.005) {
                vec2 vd = dir * vec2(uAspect, 1.0);
                float maxR = length(vec2(0.5 * uAspect, 0.5));
                float distN = length(vd) / max(maxR, 0.001);
                float vig = 1.0 - smoothstep(0.34, 1.06, distN);
                col *= mix(1.0 - uVignette * 0.72, 1.0, vig);
            }

            // Fisheye circular optical border
            col *= fisheyeMask;

            // Sobel Focus Peaking overlay (viewfinder-only)
            if (uShowPeaking == 1) {
                vec2 px = uTexelSize * 1.4;
                float lTL = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2(-px.x, -px.y))).rgb);
                float lT  = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2( 0.0,  -px.y))).rgb);
                float lTR = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2( px.x, -px.y))).rgb);
                float lL  = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2(-px.x,  0.0))).rgb);
                float lR  = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2( px.x,  0.0))).rgb);
                float lBL = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2(-px.x,  px.y))).rgb);
                float lB  = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2( 0.0,   px.y))).rgb);
                float lBR = luma(texture2D(uTexture, toSensorUv(sampleCenter + vec2( px.x,  px.y))).rgb);
                float gx = -lTL - 2.0*lL - lBL + lTR + 2.0*lR + lBR;
                float gy = -lTL - 2.0*lT - lTR + lBL + 2.0*lB + lBR;
                float edge = sqrt(gx*gx + gy*gy);
                if (edge > 0.28) {
                    float amt = smoothstep(0.28, 0.56, edge);
                    col = mix(col, uPeakingColor, amt * 0.85);
                }
            }

            // Exposure Zebra Stripes warning overlay
            if (uShowZebras == 1 && rawLuma >= uZebraThreshold) {
                float stripe = step(0.5, fract((mod(gl_FragCoord.x + gl_FragCoord.y, 128.0)) * 0.08 + uTime * 2.0));
                col = mix(col, vec3(1.0, 0.25, 0.15), stripe * 0.65);
            }

            // Ultra-subtle isotropic 8-bit anti-banding dither (no diagonal waves!)
            col += (grainHash(mod(gl_FragCoord.xy, 64.0), 1.37) - 0.5) * (1.0 / 255.0);

            gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        }
    """
}
