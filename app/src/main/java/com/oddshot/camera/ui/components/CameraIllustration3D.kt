package com.oddshot.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.SurfaceFinish
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten
import kotlin.math.cos
import kotlin.math.sin

/**
 * Signature (Not Boring) Camera 3D rendered camera body illustration.
 * Responds dynamically to tiltX/tiltY sensor lighting and immediately updates
 * every camera part when customized.
 */
@Composable
fun CameraIllustration3D(
    skin: CameraBodySkin,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    rotationDegrees: Float = 0f,
    highlightPart: String? = null,
    modifier: Modifier = Modifier
) {
    val body = Color(skin.bodyColor)
    val topPlate = Color(skin.topPlateColor)
    val dial = Color(skin.dialColor)
    val shutter = Color(skin.shutterColor)
    val lensRing = Color(skin.lensRingColor)
    val grip = Color(skin.gripColor)
    val accent = Color(skin.accentColor)
    val specIntensity = when (skin.finish) {
        SurfaceFinish.GLOSS -> 0.42f
        SurfaceFinish.ANODIZED -> 0.28f
        SurfaceFinish.LEATHER -> 0.16f
        SurfaceFinish.MATTE -> 0.18f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.52f

        val camW = w * 0.84f
        val camH = camW * 0.62f
        val left = cx - camW * 0.5f
        val top = cy - camH * 0.5f
        val r = camH * 0.15f

        val lightCenter = Offset(
            x = cx + tiltX * camW * 0.38f,
            y = cy - camH * 0.28f + tiltY * camH * 0.32f
        )

        rotate(degrees = rotationDegrees, pivot = Offset(cx, cy)) {
            // Soft floating ambient drop shadow
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent),
                    center = Offset(cx + tiltX * 14f, top + camH + camH * 0.11f),
                    radius = camW * 0.48f
                ),
                topLeft = Offset(left + camW * 0.04f, top + camH + camH * 0.01f),
                size = Size(camW * 0.92f, camH * 0.22f)
            )

            // Raised shutter button dome on top-right edge
            val shutterCenterX = left + camW * 0.80f
            val shutterBaseY = top - camH * 0.02f
            drawRoundRect(
                color = shutter.darken(0.35f),
                topLeft = Offset(shutterCenterX - camW * 0.075f, shutterBaseY - camH * 0.09f),
                size = Size(camW * 0.15f, camH * 0.11f),
                cornerRadius = CornerRadius(camH * 0.03f)
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(shutter.lighten(0.28f), shutter, shutter.darken(0.22f)),
                    startY = shutterBaseY - camH * 0.11f,
                    endY = shutterBaseY
                ),
                topLeft = Offset(shutterCenterX - camW * 0.06f, shutterBaseY - camH * 0.115f),
                size = Size(camW * 0.12f, camH * 0.065f),
                cornerRadius = CornerRadius(camH * 0.025f)
            )

            // Knurled exposure dial on top plate
            val dialCenterX = left + camW * 0.62f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(dial.darken(0.45f), dial.lighten(0.2f), dial, dial.darken(0.4f)),
                    startX = dialCenterX - camW * 0.08f,
                    endX = dialCenterX + camW * 0.08f
                ),
                topLeft = Offset(dialCenterX - camW * 0.08f, shutterBaseY - camH * 0.085f),
                size = Size(camW * 0.16f, camH * 0.09f),
                cornerRadius = CornerRadius(camH * 0.02f)
            )
            // Knurling ridges on dial
            for (i in 1..6) {
                val kx = dialCenterX - camW * 0.08f + (camW * 0.16f / 7f) * i
                drawLine(
                    color = Color.Black.copy(alpha = 0.35f),
                    start = Offset(kx, shutterBaseY - camH * 0.08f),
                    end = Offset(kx, shutterBaseY - camH * 0.005f),
                    strokeWidth = 2f
                )
            }

            // Flash hot-shoe / viewfinder hump on top-left
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(topPlate.lighten(0.24f), topPlate.darken(0.18f)),
                    startY = top - camH * 0.07f,
                    endY = top + camH * 0.04f
                ),
                topLeft = Offset(left + camW * 0.11f, top - camH * 0.065f),
                size = Size(camW * 0.24f, camH * 0.085f),
                cornerRadius = CornerRadius(camH * 0.03f)
            )

            // Main 3D camera body shell
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(body.lighten(0.10f), body, body.darken(0.28f)),
                    startY = top,
                    endY = top + camH
                ),
                topLeft = Offset(left, top),
                size = Size(camW, camH),
                cornerRadius = CornerRadius(r)
            )

            // Textured grip panel on right side
            val gripW = camW * 0.23f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(grip.darken(0.22f), grip, grip.lighten(0.08f), grip.darken(0.32f)),
                    startX = left + camW - gripW,
                    endX = left + camW
                ),
                topLeft = Offset(left + camW - gripW, top + camH * 0.25f),
                size = Size(gripW, camH * 0.75f),
                cornerRadius = CornerRadius(r)
            )
            if (skin.finish == SurfaceFinish.LEATHER) {
                val stripeCount = 9
                val step = (camH * 0.58f) / stripeCount
                for (i in 0 until stripeCount) {
                    val sy = top + camH * 0.34f + i * step
                    drawLine(
                        color = Color.White.copy(alpha = 0.065f),
                        start = Offset(left + camW - gripW * 0.86f, sy),
                        end = Offset(left + camW - gripW * 0.18f, sy),
                        strokeWidth = 2.2f
                    )
                }
            }
            if (highlightPart == "GRIP") {
                drawRoundRect(
                    color = accent.copy(alpha = 0.8f),
                    topLeft = Offset(left + camW - gripW, top + camH * 0.25f),
                    size = Size(gripW, camH * 0.75f),
                    cornerRadius = CornerRadius(r),
                    style = Stroke(width = 3.5f)
                )
            }

            // Metallic top plate fascia
            val plateH = camH * 0.27f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(topPlate.lighten(0.22f), topPlate, topPlate.darken(0.18f)),
                    startY = top,
                    endY = top + plateH
                ),
                topLeft = Offset(left, top),
                size = Size(camW, plateH),
                cornerRadius = CornerRadius(r * 0.9f)
            )
            // Crisp anodized bevel seam line
            drawLine(
                color = Color.Black.copy(alpha = 0.45f),
                start = Offset(left + 4f, top + plateH),
                end = Offset(left + camW - 4f, top + plateH),
                strokeWidth = 3f
            )
            drawLine(
                color = Color.White.copy(alpha = 0.12f),
                start = Offset(left + 4f, top + plateH + 3f),
                end = Offset(left + camW - 4f, top + plateH + 3f),
                strokeWidth = 1.5f
            )

            if (skin.finish == SurfaceFinish.ANODIZED) {
                var by = top + 6f
                var row = 0
                while (by < top + camH - 6f) {
                    drawLine(
                        color = if (row % 2 == 0) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.035f),
                        start = Offset(left + 4f, by),
                        end = Offset(left + camW - 4f, by),
                        strokeWidth = 1.1f
                    )
                    by += 5f
                    row++
                }
            }
            if (skin.finish == SurfaceFinish.GLOSS) {
                val gShift = tiltX * camW * 0.16f
                drawLine(
                    brush = Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.24f), Color.Transparent),
                        start = Offset(left + camW * 0.15f + gShift, top),
                        end = Offset(left + camW * 0.52f + gShift, top + camH)
                    ),
                    start = Offset(left + camW * 0.12f + gShift, top + 6f),
                    end = Offset(left + camW * 0.55f + gShift, top + camH - 6f),
                    strokeWidth = camW * 0.09f
                )
            }

            // Dynamic tilt specular light sheen across entire camera body
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = specIntensity), Color.Transparent),
                    center = lightCenter,
                    radius = camW * 0.62f
                ),
                topLeft = Offset(left, top),
                size = Size(camW, camH),
                cornerRadius = CornerRadius(r)
            )

            // Four subtle corner rivets matching live camera chassis
            val sr = camH * 0.022f
            val rivets = listOf(
                Offset(left + camW * 0.045f, top + plateH + camH * 0.06f),
                Offset(left + camW * 0.955f, top + plateH + camH * 0.06f),
                Offset(left + camW * 0.045f, top + camH * 0.92f),
                Offset(left + camW * 0.955f, top + camH * 0.92f)
            )
            rivets.forEach { pt ->
                drawCircle(Color.Black.copy(alpha = 0.45f), sr + 1f, pt + Offset(0f, 1f))
                drawCircle(Color(0xFF7D7B84), sr, pt)
            }

            // Subtle anodized rim highlight
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(left + 1.5f, top + 1.5f),
                size = Size(camW - 3f, camH - 3f),
                cornerRadius = CornerRadius(r),
                style = Stroke(width = 2f)
            )

            // Optical Viewfinder glass window (top-left)
            val vfW = camW * 0.15f
            val vfH = plateH * 0.56f
            val vfX = left + camW * 0.08f
            val vfY = top + plateH * 0.22f
            drawRoundRect(
                color = Color(0xFF0A0D14),
                topLeft = Offset(vfX, vfY),
                size = Size(vfW, vfH),
                cornerRadius = CornerRadius(vfH * 0.25f)
            )
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF60B5FF).copy(alpha = 0.45f), Color.Transparent, Color(0xFFC084FC).copy(alpha = 0.35f)),
                    start = Offset(vfX + tiltX * 14f, vfY),
                    end = Offset(vfX + vfW, vfY + vfH)
                ),
                topLeft = Offset(vfX + 3f, vfY + 3f),
                size = Size(vfW - 6f, vfH - 6f),
                cornerRadius = CornerRadius(vfH * 0.20f)
            )

            // Flash bulb strip beside viewfinder
            val flX = vfX + vfW + camW * 0.04f
            val flW = camW * 0.09f
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFF6F2E8), Color(0xFFC8C2B4), Color(0xFFEEE8D8))
                ),
                topLeft = Offset(flX, vfY + vfH * 0.12f),
                size = Size(flW, vfH * 0.76f),
                cornerRadius = CornerRadius(vfH * 0.18f)
            )

            // Signature red/accent tally LED dot
            drawCircle(
                color = accent,
                radius = camH * 0.025f,
                center = Offset(left + camW * 0.90f, top + plateH * 0.5f)
            )
            drawCircle(
                color = accent.copy(alpha = 0.35f),
                radius = camH * 0.052f,
                center = Offset(left + camW * 0.90f, top + plateH * 0.5f)
            )

            // Multi-layered 3D Lens Assembly
            val lensCenter = Offset(left + camW * 0.47f, top + camH * 0.56f)
            val lensOuterR = camH * 0.41f

            // Cast lens barrel shadow shifted by tilt
            drawCircle(
                color = Color.Black.copy(alpha = 0.48f),
                radius = lensOuterR * 1.07f,
                center = Offset(lensCenter.x - tiltX * 12f + 6f, lensCenter.y - tiltY * 10f + 10f)
            )

            // Outer metallic barrel ring with angular brushed sheen
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        lensRing.lighten(0.32f),
                        lensRing.darken(0.32f),
                        lensRing.lighten(0.18f),
                        lensRing.darken(0.42f),
                        lensRing.lighten(0.32f)
                    ),
                    center = lensCenter
                ),
                radius = lensOuterR,
                center = lensCenter
            )

            // Focus ring knurled teeth around perimeter
            val teeth = 36
            for (i in 0 until teeth) {
                val a = (Math.PI * 2.0 / teeth) * i + tiltX * 0.15
                val p1 = Offset(
                    lensCenter.x + cos(a).toFloat() * lensOuterR * 0.90f,
                    lensCenter.y + sin(a).toFloat() * lensOuterR * 0.90f
                )
                val p2 = Offset(
                    lensCenter.x + cos(a).toFloat() * lensOuterR * 0.98f,
                    lensCenter.y + sin(a).toFloat() * lensOuterR * 0.98f
                )
                drawLine(Color.Black.copy(alpha = 0.28f), p1, p2, strokeWidth = 2f)
            }

            // Inner stepped matte barrel
            drawCircle(
                color = Color(0xFF101014),
                radius = lensOuterR * 0.85f,
                center = lensCenter
            )

            // Signature accent pinstripe ring around front element
            drawCircle(
                color = accent,
                radius = lensOuterR * 0.78f,
                center = lensCenter,
                style = Stroke(width = camH * 0.018f)
            )

            // Recessed optical dark glass chamber
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF162133),
                        Color(0xFF0A0D14),
                        Color(0xFF030407)
                    ),
                    center = Offset(lensCenter.x + tiltX * 14f, lensCenter.y + tiltY * 14f),
                    radius = lensOuterR * 0.76f
                ),
                radius = lensOuterR * 0.74f,
                center = lensCenter
            )

            // Aperture iris blades silhouette
            drawCircle(
                color = Color(0xFF1A1B22),
                radius = lensOuterR * 0.44f,
                center = lensCenter,
                style = Stroke(width = lensOuterR * 0.18f)
            )

            // Anti-reflective teal/magenta optical lens coatings (reacts dynamically to tilt)
            val reflOffset = Offset(lensCenter.x + tiltX * 18f, lensCenter.y + tiltY * 14f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF3CE3D6).copy(alpha = 0.34f),
                        Color(0xFF9F6BFF).copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = Offset(reflOffset.x - lensOuterR * 0.20f, reflOffset.y - lensOuterR * 0.22f),
                    radius = lensOuterR * 0.50f
                ),
                radius = lensOuterR * 0.68f,
                center = lensCenter
            )

            // Crisp specular window catchlights
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = lensOuterR * 0.09f,
                center = Offset(lensCenter.x - lensOuterR * 0.24f + tiltX * 10f, lensCenter.y - lensOuterR * 0.26f + tiltY * 8f)
            )
            drawCircle(
                color = Color(0xFFD6B4FF).copy(alpha = 0.55f),
                radius = lensOuterR * 0.055f,
                center = Offset(lensCenter.x + lensOuterR * 0.19f - tiltX * 8f, lensCenter.y + lensOuterR * 0.20f - tiltY * 6f)
            )

            // Tiny lens release button & OddShot badge
            drawCircle(
                color = dial,
                radius = camH * 0.042f,
                center = Offset(left + camW * 0.14f, top + camH * 0.52f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = camH * 0.042f,
                center = Offset(left + camW * 0.14f, top + camH * 0.52f),
                style = Stroke(width = 2f)
            )
        }
    }
}
