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
            evBias: Float = 0f,
            removeGrain: Boolean = false,
            dust: Float = 0f,
            leakSeed: Int = 0,
            flashGelHex: Long = 0L,
            aspect: Float = 0.75f
        ): FilmShaderUniforms {
            val p = profile
            val gr = if (removeGrain) 0f else (camera.grain + (p?.grainDelta ?: 0f)).coerceIn(0f, 0.65f)
            val gelActive = flashGelHex != 0L && (flashGelHex and 0x00FFFFFFL) != 0x00FFFFFFL
            val gelR = if (gelActive) ((flashGelHex shr 16) and 0xFF) / 255f else 1f
            val gelG = if (gelActive) ((flashGelHex shr 8) and 0xFF) / 255f else 1f
            val gelB = if (gelActive) (flashGelHex and 0xFF) / 255f else 1f
            return FilmShaderUniforms(
                exposure = camera.exposure + evBias * 0.25f,
                contrast = (camera.contrast + (p?.contrastDelta ?: 0f)).coerceIn(0.6f, 1.7f),
                saturation = (camera.saturation + (p?.saturationDelta ?: 0f)).coerceIn(0f, 1.8f),
                temperature = (camera.temperature + (p?.tempDelta ?: 0f)).coerceIn(-0.6f, 0.6f),
                tint = (camera.tint + (p?.tintDelta ?: 0f)).coerceIn(-0.6f, 0.6f),
                fade = (camera.fade + (p?.fadeDelta ?: 0f)).coerceIn(0f, 0.38f),
                shadowR = camera.shadowR + (p?.shadowTintR ?: 0f),
                shadowG = camera.shadowG + (p?.shadowTintG ?: 0f),
                shadowB = camera.shadowB + (p?.shadowTintB ?: 0f),
                highlightR = camera.highlightR + (p?.highlightTintR ?: 0f),
                highlightG = camera.highlightG + (p?.highlightTintG ?: 0f),
                highlightB = camera.highlightB + (p?.highlightTintB ?: 0f),
                redScale = camera.redScale,
                greenScale = camera.greenScale,
                blueScale = camera.blueScale,
                grain = gr,
                halation = camera.halation,
                bloom = camera.bloom,
                vignette = camera.vignette,
                chromaticAberration = camera.chromaticAberration,
                lightLeak = camera.lightLeakStrength,
                lightLeakHue = camera.lightLeakHue,
                leakSeed = (leakSeed % 17).toFloat(),
                dust = dust.coerceIn(0f, 1f),
                scanlines = camera.scanlines,
                gateWeave = camera.gateWeave,
                filmIntensity = filmIntensity.coerceIn(0f, 1f),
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
        uniform mat4 uTexMatrix;
        uniform vec2 uScale;
        varying vec2 vTexCoord;
        varying vec2 vScreenUv;
        void main() {
            gl_Position = aPosition;
            vScreenUv = aTexCoord.xy;
            vec2 centered = (aTexCoord.xy - 0.5) * uScale + 0.5;
            vTexCoord = (uTexMatrix * vec4(centered, 0.0, 1.0)).xy;
        }
    """

    /**
     * Real-time GLSL ES 2.0 film emulation shader — matches ImageProcessor grading order 1:1.
     */
    const val FRAGMENT_SHADER_OES = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;

        uniform samplerExternalOES uTexture;
        uniform sampler2D uLutTexture;
        uniform sampler2D uDoubleExpTex;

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
        uniform vec3 uFlashGel;
        uniform float uFlashGelStrength;
        uniform float uHdrAmount;
        uniform float uAspect;

        varying vec2 vTexCoord;
        varying vec2 vScreenUv;

        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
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
            // Aspect-corrected circular barrel distortion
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
            vec2 uv = vTexCoord;

            // Optional 8mm/VHS gate weave micro-motion
            if (uGateWeave > 0.001) {
                float wx = (sin(uTime * 19.0) * 0.5 + sin(uTime * 47.0) * 0.5) * 0.0028 * uGateWeave;
                float wy = (cos(uTime * 23.0) * 0.5 + sin(uTime * 31.0) * 0.5) * 0.0036 * uGateWeave;
                uv += vec2(wx, wy);
            }

            // Aspect-corrected circular Fisheye mask
            float fisheyeMask = 1.0;
            if (uLensMode == 1) {
                vec2 d = screenUv * 2.0 - 1.0;
                d.x *= min(uAspect, 1.0);
                d.y /= max(uAspect, 1.0);
                float rad = length(d);
                fisheyeMask = smoothstep(1.03, 0.94, rad);
                vec2 delta = (distortFisheye(screenUv) - screenUv);
                uv = clamp(uv + delta * 0.72, 0.001, 0.999);
            }

            // Chromatic aberration
            vec2 dir = screenUv - 0.5;
            float dist = length(dir);
            vec3 rawCol;
            if (uChromaticAberration > 0.001) {
                vec2 shift = dir * uChromaticAberration * 0.012 * dist;
                float rC = texture2D(uTexture, clamp(uv + shift, 0.001, 0.999)).r;
                float gC = texture2D(uTexture, clamp(uv, 0.001, 0.999)).g;
                float bC = texture2D(uTexture, clamp(uv - shift, 0.001, 0.999)).b;
                rawCol = vec3(rC, gC, bC);
            } else {
                rawCol = texture2D(uTexture, clamp(uv, 0.001, 0.999)).rgb;
            }

            // Prism tri-split refraction lens
            if (uLensMode == 3) {
                vec2 off1 = vec2(0.032, 0.014);
                vec2 off2 = vec2(-0.028, -0.018);
                vec3 p1 = texture2D(uTexture, clamp(uv + off1, 0.001, 0.999)).rgb;
                vec3 p2 = texture2D(uTexture, clamp(uv + off2, 0.001, 0.999)).rgb;
                rawCol = mix(rawCol, (rawCol * 0.54 + p1 * 0.25 + p2 * 0.21), 0.78);
            }

            // Pro-Mist / soft bloom / halation neighborhood sample
            vec3 bloomSum = vec3(0.0);
            float effectiveBloom = uBloom + (uLensMode == 5 ? 0.28 : 0.0);
            if (effectiveBloom > 0.01 || uHalation > 0.01 || uLensMode == 2) {
                vec2 o = uTexelSize * 3.5;
                vec3 s1 = texture2D(uTexture, clamp(uv + vec2(o.x, o.y), 0.001, 0.999)).rgb;
                vec3 s2 = texture2D(uTexture, clamp(uv + vec2(-o.x, o.y), 0.001, 0.999)).rgb;
                vec3 s3 = texture2D(uTexture, clamp(uv + vec2(o.x, -o.y), 0.001, 0.999)).rgb;
                vec3 s4 = texture2D(uTexture, clamp(uv + vec2(-o.x, -o.y), 0.001, 0.999)).rgb;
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
                vec3 sx = texture2D(uTexture, clamp(uv + vec2(st.x, st.y), 0.001, 0.999)).rgb
                        + texture2D(uTexture, clamp(uv - vec2(st.x, st.y), 0.001, 0.999)).rgb
                        + texture2D(uTexture, clamp(uv + vec2(st.x, -st.y), 0.001, 0.999)).rgb
                        + texture2D(uTexture, clamp(uv + vec2(-st.x, st.y), 0.001, 0.999)).rgb;
                sx *= 0.25;
                float flareMask = smoothstep(0.68, 0.98, luma(sx));
                col += sx * flareMask * 0.55;
            }

            // Double Exposure ghost overlay (flip Y because Android Bitmap origin is top-left)
            if (uDoubleExpAlpha > 0.001) {
                vec2 ghostUv = vec2(screenUv.x, 1.0 - screenUv.y);
                vec3 prev = texture2D(uDoubleExpTex, clamp(ghostUv, 0.0, 1.0)).rgb;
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

            // Filmic S-curve contrast
            graded = clamp((graded - 0.5) * uContrast + 0.5, 0.0, 1.0);
            vec3 sCurve = graded * graded * (3.0 - 2.0 * graded);
            graded = mix(graded, sCurve, 0.28);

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
                vec2 corner1 = vec2(fract(uLeakSeed * 0.37) > 0.5 ? 0.96 : 0.04, 0.14 + fract(uLeakSeed * 0.23) * 0.65);
                vec2 corner2 = vec2(1.0 - corner1.x, 1.0 - corner1.y);
                float leakGrad = smoothstep(0.85, 0.0, length(screenUv - corner1));
                float leakGrad2 = smoothstep(0.75, 0.0, length(screenUv - corner2)) * 0.42;
                vec3 warm = vec3(1.0, 0.34, 0.08);
                vec3 amber = vec3(1.0, 0.68, 0.16);
                vec3 magenta = vec3(1.0, 0.28, 0.64);
                float hNorm = clamp(uLightLeakHue, 0.0, 1.0);
                vec3 leakCol = hNorm < 0.5
                    ? mix(warm, amber, hNorm * 2.0)
                    : mix(amber, magenta, (hNorm - 0.5) * 2.0);
                graded = 1.0 - (1.0 - clamp(graded, 0.0, 1.0)) * (1.0 - leakCol * (leakGrad + leakGrad2) * uLightLeak * 0.72);
            }

            // Animated organic film grain
            if (uGrain > 0.005) {
                float n1 = hash12(screenUv * 420.0 + vec2(fract(uTime * 13.7), fract(uTime * 7.3)) * 100.0);
                float n2 = hash12(screenUv * 210.0 + vec2(fract(uTime * 5.1), fract(uTime * 11.9)) * 77.0);
                float gNoise = (n1 * 0.65 + n2 * 0.35 - 0.5) * uGrain * 0.55;
                graded += gNoise;
            }

            // Subtle analog dust specks & fine film hairlines
            if (uDust > 0.01) {
                float tick = floor(uTime * 3.0);
                float dustCell = hash12(floor(screenUv * 120.0) + vec2(tick, tick * 0.37));
                if (dustCell > 0.9965) {
                    graded = mix(graded, vec3(0.95, 0.92, 0.86), uDust * 0.55);
                }
                float scratchX = abs(screenUv.x - fract(sin(tick * 12.9898) * 43758.5453));
                if (scratchX < 0.0018 && hash12(vec2(tick, 9.1)) > 0.55) {
                    graded = mix(graded, vec3(0.92, 0.88, 0.82), uDust * 0.25);
                }
            }

            // CRT / VHS scanlines
            if (uScanlines > 0.01) {
                float scan = sin(screenUv.y * 540.0 + uTime * 8.0) * 0.5 + 0.5;
                graded *= (1.0 - uScanlines * 0.20 * scan);
            }

            // Blend film simulation intensity
            col = mix(rawCol, clamp(graded, 0.0, 1.0), uFilmIntensity);

            // Apply 3D LUT (same order as ImageProcessor)
            col = applyLut(col);

            // Vignette (outer optical falloff last)
            if (uVignette > 0.005) {
                float vig = smoothstep(0.92, 0.24, dist * (0.95 + uVignette * 0.55));
                col *= mix(1.0 - uVignette * 0.85, 1.0, vig);
            }

            // Fisheye circular optical border
            col *= fisheyeMask;

            // Sobel Focus Peaking overlay (viewfinder-only)
            if (uShowPeaking == 1) {
                vec2 px = uTexelSize * 1.4;
                float lTL = luma(texture2D(uTexture, clamp(uv + vec2(-px.x, -px.y), 0.001, 0.999)).rgb);
                float lT  = luma(texture2D(uTexture, clamp(uv + vec2( 0.0,  -px.y), 0.001, 0.999)).rgb);
                float lTR = luma(texture2D(uTexture, clamp(uv + vec2( px.x, -px.y), 0.001, 0.999)).rgb);
                float lL  = luma(texture2D(uTexture, clamp(uv + vec2(-px.x,  0.0),  0.001, 0.999)).rgb);
                float lR  = luma(texture2D(uTexture, clamp(uv + vec2( px.x,  0.0),  0.001, 0.999)).rgb);
                float lBL = luma(texture2D(uTexture, clamp(uv + vec2(-px.x,  px.y), 0.001, 0.999)).rgb);
                float lB  = luma(texture2D(uTexture, clamp(uv + vec2( 0.0,   px.y), 0.001, 0.999)).rgb);
                float lBR = luma(texture2D(uTexture, clamp(uv + vec2( px.x,  px.y), 0.001, 0.999)).rgb);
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
                float stripe = step(0.5, fract((gl_FragCoord.x + gl_FragCoord.y) * 0.08 + uTime * 2.0));
                col = mix(col, vec3(1.0, 0.25, 0.15), stripe * 0.65);
            }

            gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        }
    """
}
