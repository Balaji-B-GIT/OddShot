package com.oddshot.camera.engine

import android.graphics.*
import com.oddshot.camera.model.*
import com.oddshot.camera.util.ExifHelper
import java.util.Random
import kotlin.math.*

/**
 * High-resolution offline image pipeline matching the real-time GLSL shader:
 * - FilmCamera stock & FilmColorProfile color science
 * - Optional 3D .cube LUT trilinear interpolation
 * - Non-destructive Photo Lab EditRecipe overrides
 * - Multi-scale organic film grain, halation, light leaks, vignette, CA, lens FX
 * - Double exposure screen blending
 * - Authentic vintage borders (Inst Square Polaroid, Instant Classic, 35mm Sprocket, Gallery White, Dark, Slide)
 * - Glowing amber/orange retro LED date stamp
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
        // Step 1: Rotate / straighten / crop
        var working = applyGeometry(source, recipe, maxOutputEdge)

        // Step 2: Double exposure blending if present
        if (doubleExposureSecond != null) {
            working = blendDoubleExposure(working, doubleExposureSecond)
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
        val grain = if (recipe.grain >= 0f) recipe.grain else (camera.grain + (profile?.grainDelta ?: 0f)).coerceIn(0f, 0.65f) * filmMix
        val halation = if (recipe.halation >= 0f) recipe.halation else camera.halation * filmMix
        val vignette = if (recipe.vignette >= 0f) recipe.vignette else camera.vignette * filmMix
        val lightLeak = if (recipe.lightLeak > 0f) recipe.lightLeak else camera.lightLeakStrength * filmMix
        val hdr = recipe.hdrRecovery.coerceIn(0f, 1f)

        val shadowR = (camera.shadowR + (profile?.shadowTintR ?: 0f)) * filmMix
        val shadowG = (camera.shadowG + (profile?.shadowTintG ?: 0f)) * filmMix
        val shadowB = (camera.shadowB + (profile?.shadowTintB ?: 0f)) * filmMix
        val highR = (camera.highlightR + (profile?.highlightTintR ?: 0f)) * filmMix
        val highG = (camera.highlightG + (profile?.highlightTintG ?: 0f)) * filmMix
        val highB = (camera.highlightB + (profile?.highlightTintB ?: 0f)) * filmMix

        val expMult = 2.0.pow(exposure.toDouble()).toFloat()
        val rGain = (1f + temperature * 0.24f + tint * 0.06f) * (1f + (camera.redScale - 1f) * filmMix) * expMult
        val gGain = (1f - tint * 0.14f) * (1f + (camera.greenScale - 1f) * filmMix) * expMult
        val bGain = (1f - temperature * 0.26f + tint * 0.06f) * (1f + (camera.blueScale - 1f) * filmMix) * expMult

        val w = working.width
        val h = working.height
        val pixels = IntArray(w * h)
        working.getPixels(pixels, 0, w, 0, 0, w, h)

        // Optional Fisheye warp on pixel buffer
        val outPixels = if (recipe.lensType == LensType.FISHEYE) {
            applyFisheye(pixels, w, h)
        } else {
            pixels
        }

        val lutMix = if (lut != null) recipe.lutIntensity.coerceIn(0f, 1f) else 0f
        val lutOut = FloatArray(3)
        val rng = Random(dateStampMs xor 0x5A17L)
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val maxRad = sqrt(halfW * halfW + halfH * halfH).coerceAtLeast(1f)
        val isMono = camera.isMonochrome || saturation <= 0.02f
        val ndCut = if (recipe.lensType == LensType.ND_FILTER) 0.78f else 1.0f
        val caStrength = camera.chromaticAberration * filmMix

        // Process pixels in-place (fast, zero GC allocations per pixel)
        for (y in 0 until h) {
            val rowOff = y * w
            val ny = (y - halfH) / halfH
            val scanFactor = if (camera.scanlines > 0.01f) {
                val s = (sin(y * 1.45) * 0.5 + 0.5).toFloat()
                1f - camera.scanlines * 0.18f * s
            } else 1f

            for (x in 0 until w) {
                val idx = rowOff + x
                val px = outPixels[idx]

                var r = ((px shr 16) and 0xFF) / 255f
                var g = ((px shr 8) and 0xFF) / 255f
                var b = (px and 0xFF) / 255f

                // Fast radial chromatic aberration on edges
                if (caStrength > 0.05f && (x and 1) == 0) {
                    val nx = (x - halfW) / halfW
                    val shift = (nx * caStrength * 4.5f).toInt()
                    val rx = (x + shift).coerceIn(0, w - 1)
                    val bx = (x - shift).coerceIn(0, w - 1)
                    r = ((outPixels[rowOff + rx] shr 16) and 0xFF) / 255f
                    b = (outPixels[rowOff + bx] and 0xFF) / 255f
                }

                r *= rGain * ndCut
                g *= gGain * ndCut
                b *= bGain * ndCut

                // Gentle HDR highlight recovery + shadow lift
                if (hdr > 0.01f) {
                    val l0 = 0.299f * r + 0.587f * g + 0.114f * b
                    val lift = (1f - (l0 / 0.45f).coerceIn(0f, 1f)) * 0.14f * hdr
                    val pull = ((l0 - 0.62f) / 0.5f).coerceIn(0f, 1f) * 0.16f * hdr
                    r += lift - pull
                    g += lift - pull
                    b += lift - pull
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

                // Filmic contrast + gentle S-curve
                r = ((r - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                g = ((g - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                b = ((b - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)

                r = r * 0.72f + (r * r * (3f - 2f * r)) * 0.28f
                g = g * 0.72f + (g * g * (3f - 2f * g)) * 0.28f
                b = b * 0.72f + (b * b * (3f - 2f * b)) * 0.28f

                // Split toning
                val sW = (1f - (lum / 0.55f).coerceIn(0f, 1f))
                val hW = ((lum - 0.45f) / 0.55f).coerceIn(0f, 1f)
                r += shadowR * sW + highR * hW
                g += shadowG * sW + highG * hW
                b += shadowB * sW + highB * hW

                // Lifted blacks (film fade)
                if (fade > 0.001f) {
                    r = r * (1f - fade) + fade * 0.88f
                    g = g * (1f - fade) + fade * 0.84f
                    b = b * (1f - fade) + fade * 0.80f
                }

                // 3D LUT trilinear grading
                if (lut != null && lutMix > 0.001f) {
                    lut.sample(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f), lutOut)
                    r = r + (lutOut[0] - r) * lutMix
                    g = g + (lutOut[1] - g) * lutMix
                    b = b + (lutOut[2] - b) * lutMix
                }

                // Organic multi-tone grain (stronger in midtones)
                if (grain > 0.005f) {
                    val midMask = 1f - abs(lum - 0.5f) * 1.15f
                    val noise = (rng.nextFloat() - 0.5f) * grain * 0.48f * midMask.coerceIn(0.35f, 1.0f)
                    r += noise
                    g += noise
                    b += noise
                }

                // Scanlines
                if (scanFactor < 1f) {
                    r *= scanFactor; g *= scanFactor; b *= scanFactor
                }

                // Vignette
                if (vignette > 0.005f) {
                    val dx = x - halfW
                    val dy = y - halfH
                    val distN = sqrt(dx * dx + dy * dy) / maxRad
                    val vig = (1f - ((distN - 0.34f) / 0.72f).coerceIn(0f, 1f))
                    val mult = (1f - vignette * 0.72f) + vig * (vignette * 0.72f)
                    r *= mult; g *= mult; b *= mult
                }

                val ir = (r.coerceIn(0f, 1f) * 255f).toInt()
                val ig = (g.coerceIn(0f, 1f) * 255f).toInt()
                val ib = (b.coerceIn(0f, 1f) * 255f).toInt()
                outPixels[idx] = (0xFF shl 24) or (ir shl 16) or (ig shl 8) or ib
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(outPixels, 0, w, 0, 0, w, h)
        if (working !== source && working !== result) working.recycle()

        val canvas = Canvas(result)

        // Halation / soft focus / Pro-Mist glow pass
        val effectiveGlow = (halation * 0.55f + camera.bloom * filmMix * 0.4f +
            if (recipe.lensType == LensType.SOFT_FOCUS) 0.45f else 0f).coerceIn(0f, 0.9f)
        if (effectiveGlow > 0.05f) {
            drawGlowOverlay(canvas, result, effectiveGlow, halation > 0.08f)
        }

        // Prism tri-split refraction pass
        if (recipe.lensType == LensType.PRISM) {
            drawPrismOverlay(canvas, result)
        }

        // Starburst highlight sparkle pass
        if (recipe.lensType == LensType.STARBURST) {
            drawStarburstOverlay(canvas, result)
        }

        // Light leak organic screen gradient
        if (lightLeak > 0.02f) {
            drawLightLeak(canvas, w, h, lightLeak, camera.lightLeakHue)
        }

        // Optional simple sharpen via overlay high-contrast blend note (subtle crispness)
        if (recipe.sharpen > 0.05f || camera.sharpen > 0.05f) {
            // Subtle crisp luminance edge boost
            val s = (recipe.sharpen + camera.sharpen * filmMix).coerceIn(0f, 0.5f)
            if (s > 0.08f) applySubtleSharpen(result, s)
        }

        // Authentic glowing orange retro LED date stamp (inside the photo edge)
        if (recipe.dateStampFormat != DateStampFormat.OFF) {
            drawVintageDateStamp(canvas, w, h, ExifHelper.formatDateStamp(recipe.dateStampFormat, dateStampMs))
        }

        // Film / Instant border compositing
        return if (recipe.borderStyle != BorderStyle.NONE) {
            val framed = applyBorderFrame(result, recipe.borderStyle, camera.name)
            result.recycle()
            framed
        } else {
            result
        }
    }

    private fun applyGeometry(source: Bitmap, recipe: EditRecipe, maxEdge: Int): Bitmap {
        val totalTurns = ((recipe.quarterTurns % 4) + 4) % 4
        val hasRotation = totalTurns != 0 || abs(recipe.rotationDegrees) > 0.05f
        val matrix = Matrix()
        val scaleForMax = min(1f, maxEdge.toFloat() / max(source.width, source.height).toFloat())
        if (scaleForMax < 0.999f) {
            matrix.postScale(scaleForMax, scaleForMax)
        }
        val totalAngle = totalTurns * 90f + recipe.rotationDegrees
        if (hasRotation) {
            matrix.postRotate(totalAngle)
        }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)

        val ratio = recipe.cropRatio ?: return rotated
        val targetRatio = ratio.ratio
        val w = rotated.width
        val h = rotated.height
        val curRatio = w.toFloat() / h.toFloat()
        val (cw, ch) = if (curRatio > targetRatio) {
            (h * targetRatio).toInt().coerceIn(1, w) to h
        } else {
            w to (w / targetRatio).toInt().coerceIn(1, h)
        }
        if (cw == w && ch == h) return rotated
        val cropped = Bitmap.createBitmap(rotated, (w - cw) / 2, (h - ch) / 2, cw, ch)
        if (rotated !== source) rotated.recycle()
        return cropped
    }

    private fun blendDoubleExposure(first: Bitmap, second: Bitmap): Bitmap {
        val w = first.width
        val h = first.height
        val out = first.copy(Bitmap.Config.ARGB_8888, true)
        val scaledSecond = Bitmap.createScaledBitmap(second, w, h, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            alpha = 205
        }
        canvas.drawBitmap(scaledSecond, 0f, 0f, paint)
        if (scaledSecond !== second) scaledSecond.recycle()
        return out
    }

    private fun applyFisheye(src: IntArray, w: Int, h: Int): IntArray {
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
                    val nr = r.pow(1.42f) * 1.03f
                    val scale = if (r > 0.0001f) nr / r else 1f
                    val sx = (cx + dx * scale * maxR).toInt().coerceIn(0, w - 1)
                    val sy = (cy + dy * scale * maxR).toInt().coerceIn(0, h - 1)
                    dst[y * w + x] = src[sy * w + sx]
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
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 72
            xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        }
        canvas.drawBitmap(bmp, w * 0.045f, h * 0.02f, paint)
        canvas.drawBitmap(bmp, -w * 0.038f, -h * 0.022f, paint)
    }

    private fun drawStarburstOverlay(canvas: Canvas, bmp: Bitmap) {
        val w = bmp.width
        val h = bmp.height
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = max(2f, w * 0.0022f)
            color = Color.argb(150, 255, 248, 224)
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
                    val len = w * 0.032f
                    canvas.drawLine(x - len, y - len, x + len, y + len, paint)
                    canvas.drawLine(x - len, y + len, x + len, y - len, paint)
                }
                x += step
            }
            y += step
        }
    }

    private fun drawLightLeak(canvas: Canvas, w: Int, h: Int, strength: Float, hue: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        val a = (strength * 175).toInt().coerceIn(0, 200)
        val c1 = if (hue > 0.5f) Color.argb(a, 255, 90, 180) else Color.argb(a, 255, 92, 24)
        val c2 = Color.argb((a * 0.55f).toInt(), 255, 195, 65)
        paint.shader = RadialGradient(
            w * 0.04f, h * 0.18f, max(w, h) * 0.72f,
            intArrayOf(c1, c2, Color.TRANSPARENT),
            floatArrayOf(0f, 0.35f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun applySubtleSharpen(bmp: Bitmap, strength: Float) {
        val w = bmp.width
        val h = bmp.height
        if (w * h > 4_000_000) return // Keep high-res processing snappy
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

    private fun applyBorderFrame(photo: Bitmap, style: BorderStyle, cameraLabel: String): Bitmap {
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

        // Subtle recessed inner lip shadow around instant/slide prints
        val lipPaint = Paint().apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(45, 0, 0, 0)
        }
        canvas.drawRect(left.toFloat(), top.toFloat(), (left + pw).toFloat(), (top + ph).toFloat(), lipPaint)

        // 35mm film sprocket holes along top and bottom rails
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
            // Orange film edge frame counter marking
            val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 240, 160, 48)
                textSize = railH * 0.20f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText("▶ 24A   ${chinText ?: "ODDSHOT"}", left.toFloat() + 12f, railH * 0.19f, edgePaint)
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
