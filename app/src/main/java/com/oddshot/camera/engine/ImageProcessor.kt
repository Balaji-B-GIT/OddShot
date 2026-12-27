package com.oddshot.camera.engine

import android.graphics.*
import com.oddshot.camera.model.*
import com.oddshot.camera.util.ExifHelper
import java.util.Random
import kotlin.math.*

/**
 * High-resolution offline image pipeline matching FilmShaderEngine GLSL order 1:1:
 * - Orientation-aware cropping & corner-free straighten zoom
 * - True Half-Frame diptych stitching & aspect-matched double-exposure screen blend
 * - Immutable row-copy chromatic aberration (zero zipper/bleed artifacts)
 * - Bilinear circular fisheye, safe prism overlay, soft starburst flares
 * - Film stock + profile + 3D .cube LUT + dust/scratches + randomized light leaks + rolling frame counter
 * - Shareable visual colorway card generator for (Not Boring) Camera-style skin sharing
 */
object ImageProcessor {

    fun processBitmap(
        source: Bitmap,
        recipe: EditRecipe,
        lut: CubeLut3D? = null,
        doubleExposureSecond: Bitmap? = null,
        dateStampMs: Long = System.currentTimeMillis(),
        maxOutputEdge: Int = 2400
    ): Bitmap {
        // Step 1: Rotate / straighten (auto-zoom to hide corners) / orientation-aware crop
        var working = applyGeometry(source, recipe, maxOutputEdge)

        // Step 2: Double exposure blending if present (center-crop second shot to match first!)
        if (doubleExposureSecond != null) {
            val blended = blendDoubleExposure(working, doubleExposureSecond)
            if (working !== source) working.recycle()
            working = blended
        }

        val camera = FilmCameraCatalog.byId(recipe.filmCameraId)
        val profile = camera.profiles.firstOrNull { it.id == recipe.profileId }
            ?: camera.profiles.firstOrNull()

        val filmMix = recipe.filmIntensity.coerceIn(0f, 1f)
        val exposure = camera.exposure * filmMix + recipe.exposure
        val contrast = 1f + ((camera.contrast + (profile?.contrastDelta ?: 0f)) - 1f) * filmMix + recipe.contrast * 0.55f
        val baseSat = (camera.saturation + (profile?.saturationDelta ?: 0f)).coerceIn(0f, 1.8f)
        val saturation = (1f + (baseSat - 1f) * filmMix + recipe.saturation * 0.8f).coerceIn(0f, 2f)
        val temperature = (camera.temperature + (profile?.tempDelta ?: 0f)) * filmMix + recipe.temperature * 0.45f
        val tint = (camera.tint + (profile?.tintDelta ?: 0f)) * filmMix + recipe.tint * 0.45f
        val fade = ((camera.fade + (profile?.fadeDelta ?: 0f)) * filmMix + recipe.fade).coerceIn(0f, 0.45f)
        val grain = when {
            recipe.removeGrain -> 0f
            recipe.grain >= 0f -> recipe.grain
            else -> (camera.grain + (profile?.grainDelta ?: 0f)).coerceIn(0f, 0.65f) * filmMix
        }
        val halation = if (recipe.halation >= 0f) recipe.halation else camera.halation * filmMix
        val vignette = if (recipe.vignette >= 0f) recipe.vignette else camera.vignette * filmMix
        // -1f inherits film stock default; 0f genuinely turns light leak OFF
        val lightLeak = if (recipe.lightLeak >= 0f) recipe.lightLeak else camera.lightLeakStrength * filmMix
        val hdr = recipe.hdrRecovery.coerceIn(0f, 1f)

        val shadowR = (camera.shadowR + (profile?.shadowTintR ?: 0f)) * filmMix
        val shadowG = (camera.shadowG + (profile?.shadowTintG ?: 0f)) * filmMix
        val shadowB = (camera.shadowB + (profile?.shadowTintB ?: 0f)) * filmMix
        val highR = (camera.highlightR + (profile?.highlightTintR ?: 0f)) * filmMix
        val highG = (camera.highlightG + (profile?.highlightTintG ?: 0f)) * filmMix
        val highB = (camera.highlightB + (profile?.highlightTintB ?: 0f)) * filmMix

        val expMult = 2.0.pow(exposure.toDouble()).toFloat()
        val rGain = (1f + temperature * 0.22f + tint * 0.06f) * (1f + (camera.redScale - 1f) * filmMix) * expMult
        val gGain = (1f - tint * 0.14f) * (1f + (camera.greenScale - 1f) * filmMix) * expMult
        val bGain = (1f - temperature * 0.24f + tint * 0.06f) * (1f + (camera.blueScale - 1f) * filmMix) * expMult

        val gelActive = recipe.flashGelColor != 0L && (recipe.flashGelColor and 0x00FFFFFFL) != 0x00FFFFFFL
        val gelR = if (gelActive) ((recipe.flashGelColor shr 16) and 0xFF) / 255f else 1f
        val gelG = if (gelActive) ((recipe.flashGelColor shr 8) and 0xFF) / 255f else 1f
        val gelB = if (gelActive) (recipe.flashGelColor and 0xFF) / 255f else 1f
        val gelMix = if (gelActive) 0.14f else 0f

        val w = working.width
        val h = working.height
        val srcPixels = IntArray(w * h)
        working.getPixels(srcPixels, 0, w, 0, 0, w, h)
        if (working !== source) working.recycle()

        // Optional bilinear circular Fisheye warp
        val basePixels = if (recipe.lensType == LensType.FISHEYE) {
            applyFisheyeBilinear(srcPixels, w, h)
        } else {
            srcPixels
        }

        val outPixels = IntArray(w * h)
        val lutMix = if (lut != null) recipe.lutIntensity.coerceIn(0f, 1f) else 0f
        val lutOut = FloatArray(3)
        val rng = Random(dateStampMs xor 0x5A17L xor recipe.leakSeed.toLong())
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val maxRad = sqrt(halfW * halfW + halfH * halfH).coerceAtLeast(1f)
        val isMono = saturation <= 0.02f
        val isNd = recipe.lensType == LensType.ND_FILTER
        val caStrength = camera.chromaticAberration * filmMix
        // "Original" must not add the film S-curve or lose a level to float truncation
        val isOriginal = camera.id == FilmCameraCatalog.ORIGINAL_ID
        val sCurve = if (isOriginal) 0f else 0.28f * filmMix
        val roundBias = if (isOriginal) 0.5f else 0f

        // Process into separate outPixels array (prevents in-place CA scanline corruption!)
        for (y in 0 until h) {
            val rowOff = y * w
            val scanFactor = if (camera.isVideoCamera && camera.scanlines > 0.01f) {
                val s = (sin(y * 0.78539816) * 0.5 + 0.5).toFloat()
                1f - camera.scanlines * 0.12f * filmMix * s
            } else 1f

            for (x in 0 until w) {
                val idx = rowOff + x
                val px = basePixels[idx]

                val rawR = ((px shr 16) and 0xFF) / 255f
                val rawG = ((px shr 8) and 0xFF) / 255f
                val rawB = (px and 0xFF) / 255f

                var r = rawR
                var g = rawG
                var b = rawB

                // Clean symmetric radial chromatic aberration reading from immutable basePixels
                if (caStrength > 0.04f) {
                    val nx = (x - halfW) / halfW
                    val shift = (nx * caStrength * 4.5f).roundToInt()
                    if (shift != 0) {
                        val rx = (x + shift).coerceIn(0, w - 1)
                        val bx = (x - shift).coerceIn(0, w - 1)
                        r = ((basePixels[rowOff + rx] shr 16) and 0xFF) / 255f
                        b = (basePixels[rowOff + bx] and 0xFF) / 255f
                    }
                }

                r *= rGain
                g *= gGain
                b *= bGain

                // ND filter 3-stop optical cut + gentle gamma curve (matches GLSL uLensMode == 4)
                if (isNd) {
                    r *= 0.72f
                    g *= 0.72f
                    b *= 0.72f
                    val pr = r.coerceAtLeast(0.0001f).pow(1.12f)
                    val pg = g.coerceAtLeast(0.0001f).pow(1.12f)
                    val pb = b.coerceAtLeast(0.0001f).pow(1.12f)
                    r += (pr - r) * 0.65f
                    g += (pg - g) * 0.65f
                    b += (pb - b) * 0.65f
                }

                // Gentle HDR highlight recovery + shadow lift
                if (hdr > 0.01f) {
                    val l0 = 0.299f * r + 0.587f * g + 0.114f * b
                    val lift = (1f - (l0 / 0.45f).coerceIn(0f, 1f)) * 0.14f * hdr
                    val pull = ((l0 - 0.62f) / 0.5f).coerceIn(0f, 1f) * 0.16f * hdr
                    r += lift - pull
                    g += lift - pull
                    b += lift - pull
                }

                // Flash gel subtle color tint
                if (gelMix > 0f) {
                    r = r * (1f - gelMix) + r * gelR * gelMix
                    g = g * (1f - gelMix) + g * gelG * gelMix
                    b = b * (1f - gelMix) + b * gelB * gelMix
                }

                // Saturation / Monochrome
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                if (isMono) {
                    r = lum; g = lum; b = lum
                } else {
                    r = lum + (r - lum) * saturation
                    g = lum + (g - lum) * saturation
                    b = lum + (b - lum) * saturation
                }

                // Filmic contrast + gentle S-curve (scaled by filmMix so 0% leaves contrast untouched)
                r = ((r - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                g = ((g - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                b = ((b - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                r = r * (1f - sCurve) + (r * r * (3f - 2f * r)) * sCurve
                g = g * (1f - sCurve) + (g * g * (3f - 2f * g)) * sCurve
                b = b * (1f - sCurve) + (b * b * (3f - 2f * b)) * sCurve

                // Split toning using post-contrast luminance (matches GLSL shader)
                val postLum = 0.299f * r + 0.587f * g + 0.114f * b
                val sW = (1f - (postLum / 0.55f).coerceIn(0f, 1f))
                val hW = ((postLum - 0.45f) / 0.55f).coerceIn(0f, 1f)
                r += shadowR * sW + highR * hW
                g += shadowG * sW + highG * hW
                b += shadowB * sW + highB * hW

                // Lifted blacks (film fade)
                if (fade > 0.001f) {
                    r = r * (1f - fade) + fade * 0.88f
                    g = g * (1f - fade) + fade * 0.84f
                    b = b * (1f - fade) + fade * 0.80f
                }

                // Organic triangular silver-halide grain (matches GLSL grain formula)
                if (grain > 0.005f) {
                    val midMask = 1f - abs(postLum - 0.5f) * 1.15f
                    val noise = (rng.nextFloat() + rng.nextFloat() - 1f) * grain * 0.14f * midMask.coerceIn(0.32f, 1.0f)
                    r += noise
                    g += noise
                    b += noise
                }

                // Scanlines
                if (scanFactor < 1f) {
                    r *= scanFactor; g *= scanFactor; b *= scanFactor
                }

                // Film stock defaults are already scaled by filmMix; keep user overrides, EV, HDR & gel active at 0%
                r = r.coerceIn(0f, 1f)
                g = g.coerceIn(0f, 1f)
                b = b.coerceIn(0f, 1f)

                // 3D LUT trilinear grading (same order as GLSL)
                if (lut != null && lutMix > 0.001f) {
                    lut.sample(r, g, b, lutOut)
                    r = r + (lutOut[0] - r) * lutMix
                    g = g + (lutOut[1] - g) * lutMix
                    b = b + (lutOut[2] - b) * lutMix
                }

                // Vignette (outer optical falloff last — matches GLSL!)
                if (vignette > 0.005f) {
                    val dx = x - halfW
                    val dy = y - halfH
                    val distN = sqrt(dx * dx + dy * dy) / maxRad
                    val vig = (1f - ((distN - 0.34f) / 0.72f).coerceIn(0f, 1f))
                    val mult = (1f - vignette * 0.72f) + vig * (vignette * 0.72f)
                    r *= mult; g *= mult; b *= mult
                }

                val ir = (r.coerceIn(0f, 1f) * 255f + roundBias).toInt()
                val ig = (g.coerceIn(0f, 1f) * 255f + roundBias).toInt()
                val ib = (b.coerceIn(0f, 1f) * 255f + roundBias).toInt()
                outPixels[idx] = (0xFF shl 24) or (ir shl 16) or (ig shl 8) or ib
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        val canvas = Canvas(result)

        // Halation / soft focus / Pro-Mist glow pass
        val effectiveGlow = (halation * 0.55f + camera.bloom * filmMix * 0.4f +
            if (recipe.lensType == LensType.SOFT_FOCUS) 0.45f else 0f).coerceIn(0f, 0.9f)
        if (effectiveGlow > 0.05f) {
            drawGlowOverlay(canvas, result, effectiveGlow, halation > 0.08f)
        }

        // Safe Prism tri-split refraction pass (uses immutable snapshot copy!)
        if (recipe.lensType == LensType.PRISM) {
            drawPrismOverlay(canvas, result)
        }

        // Soft glowing Starburst flares
        if (recipe.lensType == LensType.STARBURST) {
            drawStarburstOverlay(canvas, result)
        }

        // Randomized organic corner light leaks
        if (lightLeak > 0.02f) {
            drawLightLeak(canvas, w, h, lightLeak, camera.lightLeakHue, recipe.leakSeed)
        }

        // Analog dust specks & hairline scratches
        if (recipe.dustScratches > 0.02f) {
            drawDustAndScratches(canvas, w, h, recipe.dustScratches, rng)
        }

        // Optional sharpen (capped safely for performance)
        val sharpAmt = (recipe.sharpen + camera.sharpen * filmMix).coerceIn(0f, 0.5f)
        if (sharpAmt > 0.08f) {
            applySubtleSharpen(result, sharpAmt)
        }

        // Authentic glowing orange retro LED date stamp
        if (recipe.dateStampFormat != DateStampFormat.OFF) {
            drawVintageDateStamp(canvas, w, h, ExifHelper.formatDateStamp(recipe.dateStampFormat, dateStampMs))
        }

        // Film / Instant border compositing with rolling frame counter
        return if (recipe.borderStyle != BorderStyle.NONE) {
            val framed = applyBorderFrame(result, recipe.borderStyle, camera.name, recipe.frameNumber)
            result.recycle()
            framed
        } else {
            result
        }
    }

    /**
     * Dazz Cam-inspired True Half-Frame Diptych: stitches two vertical exposures side-by-side
     * inside a classic dark film frame with subtle frame gap and rolling counter.
     */
    fun stitchHalfFrameDiptych(left: Bitmap, right: Bitmap, borderStyle: BorderStyle = BorderStyle.HALF_FRAME_BORDER): Bitmap {
        val targetH = max(left.height, right.height).coerceIn(800, 2000)
        val targetW = (targetH * 0.68f).toInt()
        val gap = (targetW * 0.045f).toInt().coerceAtLeast(10)
        val pad = (targetW * 0.06f).toInt().coerceAtLeast(16)
        val bg = if (borderStyle == BorderStyle.MINIMAL_WHITE || borderStyle == BorderStyle.POLAROID_SQUARE || borderStyle == BorderStyle.POLAROID_WIDE) {
            Color.rgb(246, 243, 236)
        } else {
            Color.rgb(14, 13, 12)
        }
        val outW = targetW * 2 + gap + pad * 2
        val outH = targetH + pad * 2
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)

        val leftCrop = centerCropTo(left, targetW, targetH)
        val rightCrop = centerCropTo(right, targetW, targetH)
        canvas.drawBitmap(leftCrop, pad.toFloat(), pad.toFloat(), null)
        canvas.drawBitmap(rightCrop, (pad + targetW + gap).toFloat(), pad.toFloat(), null)
        if (leftCrop !== left) leftCrop.recycle()
        if (rightCrop !== right) rightCrop.recycle()
        return out
    }

    /**
     * Renders a crisp shareable colorway visual DNA card for sharing custom OddShot skins.
     */
    fun renderSkinShareCard(skin: CameraBodySkin): Bitmap {
        val w = 1080
        val h = 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(10, 10, 14))

        val bodyP = Paint(Paint.ANTI_ALIAS_FLAG)
        val accentInt = (skin.accentColor or 0xFF000000L).toInt()

        // Title
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = 36f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.2f
        }
        canvas.drawText("ODDSHOT COLORWAY", 64f, 92f, titleP)

        val nameP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(skin.name.uppercase(), 64f, 174f, nameP)

        val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 255, 255)
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        canvas.drawText("${skin.finish.label.uppercase()} EDITION", 64f, 222f, subP)

        // Swatch DNA bar
        val swatches = listOf(
            "BODY" to skin.bodyColor,
            "PLATE" to skin.topPlateColor,
            "DIAL" to skin.dialColor,
            "SHUTTER" to skin.shutterColor,
            "RING" to skin.lensRingColor,
            "GRIP" to skin.gripColor,
            "ACCENT" to skin.accentColor
        )
        val swW = (w - 128f - 6 * 14f) / swatches.size
        swatches.forEachIndexed { idx, (label, hex) ->
            val x = 64f + idx * (swW + 14f)
            bodyP.color = (hex or 0xFF000000L).toInt()
            canvas.drawRoundRect(x, 290f, x + swW, 470f, 18f, 18f, bodyP)
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.argb(70, 255, 255, 255)
            }
            canvas.drawRoundRect(x, 290f, x + swW, 470f, 18f, 18f, outline)
            val lblP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 255, 255, 255)
                textSize = 19f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText(label, x + swW * 0.5f, 506f, lblP)
        }

        // Share code snippet
        val codeBoxP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 23, 30) }
        canvas.drawRoundRect(64f, 556f, w - 64f, 650f, 18f, 18f, codeBoxP)
        val code = skin.toShareCode()
        val codeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(code.take(46) + if (code.length > 46) "…" else "", 92f, 612f, codeP)
        return bmp
    }

    private fun centerCropTo(src: Bitmap, tw: Int, th: Int): Bitmap {
        val scale = max(tw.toFloat() / src.width, th.toFloat() / src.height)
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val dx = (tw - src.width * scale) * 0.5f
        val dy = (th - src.height * scale) * 0.5f
        val m = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun applyGeometry(source: Bitmap, recipe: EditRecipe, maxEdge: Int): Bitmap {
        val totalTurns = ((recipe.quarterTurns % 4) + 4) % 4
        val straightenDeg = recipe.rotationDegrees.coerceIn(-45f, 45f)
        val matrix = Matrix()
        val scaleForMax = min(1f, maxEdge.toFloat() / max(source.width, source.height).toFloat())
        if (scaleForMax < 0.999f) matrix.postScale(scaleForMax, scaleForMax)
        if (totalTurns != 0) matrix.postRotate(totalTurns * 90f)

        val base = if (scaleForMax < 0.999f || totalTurns != 0) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else source

        // Apply straighten rotation with automatic inscribed zoom so NO black triangles appear!
        val straightened = if (abs(straightenDeg) > 0.1f) {
            val bw = base.width.toFloat()
            val bh = base.height.toFloat()
            val rad = Math.toRadians(abs(straightenDeg).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val zoom = max(
                (bw * cosA + bh * sinA) / bw,
                (bw * sinA + bh * cosA) / bh
            )
            val m2 = Matrix().apply {
                postTranslate(-bw * 0.5f, -bh * 0.5f)
                postRotate(straightenDeg)
                postScale(zoom, zoom)
                postTranslate(bw * 0.5f, bh * 0.5f)
            }
            val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
            Canvas(out).drawBitmap(base, m2, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            if (base !== source) base.recycle()
            out
        } else base

        val ratio = recipe.cropRatio ?: return straightened
        val targetRatio = ratio.ratioForImage(straightened.width, straightened.height)
        val w = straightened.width
        val h = straightened.height
        val curRatio = w.toFloat() / h.toFloat()
        val (cw, ch) = if (curRatio > targetRatio) {
            (h * targetRatio).toInt().coerceIn(1, w) to h
        } else {
            w to (w / targetRatio).toInt().coerceIn(1, h)
        }
        if (cw == w && ch == h) return straightened
        val cropped = Bitmap.createBitmap(straightened, (w - cw) / 2, (h - ch) / 2, cw, ch)
        if (straightened !== source) straightened.recycle()
        return cropped
    }

    private fun blendDoubleExposure(first: Bitmap, second: Bitmap): Bitmap {
        val w = first.width
        val h = first.height
        val out = first.copy(Bitmap.Config.ARGB_8888, true)
        val croppedSecond = centerCropTo(second, w, h)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            alpha = 205
        }
        canvas.drawBitmap(croppedSecond, 0f, 0f, paint)
        croppedSecond.recycle()
        return out
    }

    private fun applyFisheyeBilinear(src: IntArray, w: Int, h: Int): IntArray {
        val dst = IntArray(src.size)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = min(cx, cy)
        for (y in 0 until h) {
            val dy = (y - cy) / maxR
            for (x in 0 until w) {
                val dx = (x - cx) / maxR
                val r = sqrt(dx * dx + dy * dy)
                if (r > 1.02f) {
                    dst[y * w + x] = Color.BLACK
                } else {
                    val nr = max(r, 0.0001f).pow(1.42f) * 1.03f
                    val scale = if (r > 0.0001f) nr / r else 1f
                    val fx = (cx + dx * scale * maxR).coerceIn(0f, (w - 1).toFloat())
                    val fy = (cy + dy * scale * maxR).coerceIn(0f, (h - 1).toFloat())
                    val x0 = fx.toInt()
                    val y0 = fy.toInt()
                    val x1 = (x0 + 1).coerceAtMost(w - 1)
                    val y1 = (y0 + 1).coerceAtMost(h - 1)
                    val tx = fx - x0
                    val ty = fy - y0
                    val p00 = src[y0 * w + x0]
                    val p10 = src[y0 * w + x1]
                    val p01 = src[y1 * w + x0]
                    val p11 = src[y1 * w + x1]
                    fun lerpCh(shift: Int): Int {
                        val c00 = (p00 shr shift) and 0xFF
                        val c10 = (p10 shr shift) and 0xFF
                        val c01 = (p01 shr shift) and 0xFF
                        val c11 = (p11 shr shift) and 0xFF
                        val top = c00 + (c10 - c00) * tx
                        val bot = c01 + (c11 - c01) * tx
                        return (top + (bot - top) * ty).toInt().coerceIn(0, 255)
                    }
                    dst[y * w + x] = (0xFF shl 24) or (lerpCh(16) shl 16) or (lerpCh(8) shl 8) or lerpCh(0)
                }
            }
        }
        return dst
    }

    private fun drawGlowOverlay(canvas: Canvas, bmp: Bitmap, strength: Float, warmHalation: Boolean) {
        val smallW = (bmp.width / 8).coerceAtLeast(32)
        val smallH = (bmp.height / 8).coerceAtLeast(32)
        val tiny = Bitmap.createScaledBitmap(bmp, smallW, smallH, true)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            alpha = (strength * 95).toInt().coerceIn(0, 120)
            if (warmHalation) {
                colorFilter = PorterDuffColorFilter(Color.rgb(255, 165, 120), PorterDuff.Mode.MULTIPLY)
            }
        }
        canvas.drawBitmap(tiny, null, Rect(0, 0, bmp.width, bmp.height), paint)
        tiny.recycle()
    }

    private fun drawPrismOverlay(canvas: Canvas, bmp: Bitmap) {
        // Safe copy prevents self-blitting corruption in Skia!
        val snapshot = bmp.copy(Bitmap.Config.ARGB_8888, false)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 72
            xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        }
        canvas.drawBitmap(snapshot, w * 0.045f, h * 0.02f, paint)
        canvas.drawBitmap(snapshot, -w * 0.038f, -h * 0.022f, paint)
        snapshot.recycle()
    }

    private fun drawStarburstOverlay(canvas: Canvas, bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = max(2.2f, w * 0.0028f)
            color = Color.argb(120, 255, 248, 224)
            maskFilter = BlurMaskFilter(max(2f, w * 0.004f), BlurMaskFilter.Blur.NORMAL)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = max(1.2f, w * 0.0012f)
            color = Color.argb(175, 255, 252, 240)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        val step = max(24, w / 28)
        var y = step
        while (y < h - step) {
            var x = step
            while (x < w - step) {
                val p = bmp.getPixel(x, y)
                val lum = 0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)
                if (lum > 236f) {
                    val len = w * 0.036f
                    canvas.drawLine(x - len, y - len, x + len, y + len, linePaint)
                    canvas.drawLine(x - len, y + len, x + len, y - len, linePaint)
                    canvas.drawLine(x - len * 0.7f, y - len * 0.7f, x + len * 0.7f, y + len * 0.7f, corePaint)
                    canvas.drawLine(x - len * 0.7f, y + len * 0.7f, x + len * 0.7f, y - len * 0.7f, corePaint)
                }
                x += step
            }
            y += step
        }
    }

    private fun drawLightLeak(canvas: Canvas, w: Int, h: Int, strength: Float, hue: Float, seed: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        val ls = abs(seed).toFloat()
        fun fract(v: Float): Float = v - floor(v)
        val flipX = fract(ls * 0.37f) > 0.5f
        val cx1 = w * (if (flipX) 0.96f else 0.04f)
        val cy1 = h * (0.14f + fract(ls * 0.23f) * 0.65f)
        val cx2 = w - cx1
        val cy2 = h - cy1

        val hNorm = hue.coerceIn(0f, 1f)
        val (lr, lg, lb) = if (hNorm < 0.5f) {
            val t = hNorm * 2f
            Triple(1f, 0.34f + (0.68f - 0.34f) * t, 0.08f + (0.16f - 0.08f) * t)
        } else {
            val t = (hNorm - 0.5f) * 2f
            Triple(1f, 0.68f + (0.28f - 0.68f) * t, 0.16f + (0.64f - 0.16f) * t)
        }
        val a = (strength * 0.72f * 255f).toInt().coerceIn(0, 220)
        val c1 = Color.argb(a, (lr * 255).toInt(), (lg * 255).toInt(), (lb * 255).toInt())
        val c2 = Color.argb((a * 0.42f).toInt(), (lr * 255).toInt(), (lg * 255).toInt(), (lb * 255).toInt())

        paint.shader = RadialGradient(
            cx1, cy1, max(w, h) * 0.85f,
            intArrayOf(c1, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        paint.shader = RadialGradient(
            cx2, cy2, max(w, h) * 0.75f,
            intArrayOf(c2, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun drawDustAndScratches(canvas: Canvas, w: Int, h: Int, strength: Float, rng: Random) {
        val speckPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((strength * 0.42f * 255f).toInt().coerceIn(0, 140), 242, 235, 220)
        }
        val specks = (strength * 34).toInt().coerceIn(4, 48)
        for (i in 0 until specks) {
            val sx = rng.nextFloat() * w
            val sy = rng.nextFloat() * h
            val r = max(1f, min(w, h) * (0.0012f + rng.nextFloat() * 0.0024f))
            canvas.drawCircle(sx, sy, r, speckPaint)
        }
    }

    private fun applySubtleSharpen(bmp: Bitmap, strength: Float) {
        val w = bmp.width
        val h = bmp.height
        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        bmp.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)
        val k = strength * 0.35f
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = src[i]
                val l = src[i - 1]
                val r = src[i + 1]
                val u = src[i - w]
                val d = src[i + w]
                val cr = ((c shr 16) and 0xFF)
                val cg = ((c shr 8) and 0xFF)
                val cb = (c and 0xFF)
                val ar = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) * 0.25f
                val ag = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) * 0.25f
                val ab = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) * 0.25f
                val nr = (cr + (cr - ar) * k).toInt().coerceIn(0, 255)
                val ng = (cg + (cg - ag) * k).toInt().coerceIn(0, 255)
                val nb = (cb + (cb - ab) * k).toInt().coerceIn(0, 255)
                dst[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        bmp.setPixels(dst, 0, w, 0, 0, w, h)
    }

    private fun drawVintageDateStamp(canvas: Canvas, w: Int, h: Int, text: String) {
        if (text.isBlank()) return
        val textSize = (min(w, h) * 0.042f).coerceAtLeast(22f)
        val x = w - w * 0.06f
        val y = h - h * 0.055f

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.argb(175, 255, 72, 12)
            maskFilter = BlurMaskFilter(textSize * 0.26f, BlurMaskFilter.Blur.NORMAL)
            letterSpacing = 0.08f
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = Color.rgb(255, 168, 48)
            letterSpacing = 0.08f
        }
        canvas.drawText(text, x, y, glowPaint)
        canvas.drawText(text, x, y, corePaint)
    }

    private fun applyBorderFrame(photo: Bitmap, style: BorderStyle, cameraLabel: String, frameNumber: Int): Bitmap {
        val pw = photo.width
        val ph = photo.height
        val pad = (min(pw, ph) * 0.065f).toInt().coerceAtLeast(16)

        val (fw, fh, bg, left, top, drawSprockets, chinText) = when (style) {
            BorderStyle.MINIMAL_WHITE -> FrameSpec(pw + pad * 2, ph + pad * 2, Color.rgb(248, 246, 241), pad, pad, false, null)
            BorderStyle.BLACK_FRAME -> FrameSpec(pw + pad * 2, ph + pad * 2, Color.rgb(12, 12, 14), pad, pad, false, null)
            BorderStyle.POLAROID_SQUARE -> FrameSpec(pw + pad * 2, ph + pad + (pad * 3.8f).toInt(), Color.rgb(246, 243, 236), pad, pad, false, cameraLabel)
            BorderStyle.POLAROID_WIDE -> FrameSpec(pw + pad * 2, ph + pad + (pad * 3.4f).toInt(), Color.rgb(244, 240, 230), pad, pad, false, "ODDSHOT • $cameraLabel")
            BorderStyle.FILM_35MM -> {
                val rail = (ph * 0.14f).toInt().coerceAtLeast(36)
                FrameSpec(pw + pad, ph + rail * 2, Color.rgb(14, 13, 12), pad / 2, rail, true, "ODDSHOT 400")
            }
            BorderStyle.HALF_FRAME_BORDER -> FrameSpec(pw + pad * 2, ph + pad * 2, Color.rgb(20, 19, 18), pad, pad, false, null)
            BorderStyle.SLIDE_MOUNT -> {
                val m = (min(pw, ph) * 0.12f).toInt().coerceAtLeast(30)
                FrameSpec(pw + m * 2, ph + m * 2, Color.rgb(236, 232, 224), m, m, false, "SLIDE 35")
            }
            BorderStyle.NONE -> return photo
        }

        val out = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)
        canvas.drawBitmap(photo, left.toFloat(), top.toFloat(), null)

        val lipPaint = Paint().apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(45, 0, 0, 0)
        }
        canvas.drawRect(left.toFloat(), top.toFloat(), (left + pw).toFloat(), (top + ph).toFloat(), lipPaint)

        if (drawSprockets) {
            val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(242, 238, 230) }
            val railH = top
            val holeW = (railH * 0.42f)
            val holeH = (railH * 0.48f)
            val gap = (holeW * 1.65f)
            var x = gap * 0.5f
            while (x + holeW < fw) {
                canvas.drawRoundRect(x, railH * 0.26f, x + holeW, railH * 0.26f + holeH, 8f, 8f, holePaint)
                canvas.drawRoundRect(x, (top + ph) + railH * 0.26f, x + holeW, (top + ph) + railH * 0.26f + holeH, 8f, 8f, holePaint)
                x += gap
            }
            val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 240, 160, 48)
                textSize = railH * 0.20f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val fNum = ((frameNumber - 1).coerceAtLeast(0) % 36) + 1
            canvas.drawText("▶ %02dA   ${chinText ?: "ODDSHOT"}".format(java.util.Locale.US, fNum), left.toFloat() + 12f, railH * 0.19f, edgePaint)
        } else if (!chinText.isNullOrBlank()) {
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 48, 44, 38)
                textSize = (pad * 0.58f).coerceAtLeast(18f)
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                letterSpacing = 0.18f
            }
            val bottomY = top + ph + (fh - (top + ph)) * 0.58f
            canvas.drawText(chinText.uppercase(), fw * 0.5f, bottomY, labelPaint)
        }
        return out
    }

    private data class FrameSpec(
        val width: Int,
        val height: Int,
        val bgColor: Int,
        val left: Int,
        val top: Int,
        val sprockets: Boolean,
        val label: String?
    )
}
