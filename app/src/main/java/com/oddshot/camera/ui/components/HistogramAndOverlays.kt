package com.oddshot.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodyStyle
import com.oddshot.camera.model.DateStampFormat
import com.oddshot.camera.model.GridType
import com.oddshot.camera.model.HistogramData
import com.oddshot.camera.util.ExifHelper
import kotlin.math.abs

/**
 * Translucent real-time RGB & luminance histogram overlay with clipping warnings.
 */
@Composable
fun LiveHistogramOverlay(
    data: HistogramData,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(126.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
            .padding(6.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
        ) {
            val w = size.width
            val h = size.height
            val bins = data.luminance.size
            if (bins < 2) return@Canvas

            fun drawCurve(arr: FloatArray, color: Color, fill: Boolean) {
                val path = Path()
                path.moveTo(0f, h)
                for (i in arr.indices) {
                    val x = (i.toFloat() / (bins - 1)) * w
                    val y = h - arr[i].coerceIn(0f, 1f) * h
                    path.lineTo(x, y)
                }
                if (fill) {
                    path.lineTo(w, h)
                    path.close()
                    drawPath(path, color.copy(alpha = 0.24f))
                } else {
                    drawPath(path, color.copy(alpha = 0.72f), style = Stroke(width = 1.4f))
                }
            }

            drawCurve(data.red, Color(0xFFFF5555), false)
            drawCurve(data.green, Color(0xFF50FA7B), false)
            drawCurve(data.blue, Color(0xFF66B2FF), false)
            drawCurve(data.luminance, Color.White, true)
        }
        Spacer(Modifier.height(2.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "S:${data.crushedShadowsPct.toInt()}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                color = if (data.crushedShadowsPct > 12f) Color(0xFF66B2FF) else Color.White.copy(alpha = 0.5f)
            )
            Text(
                text = "H:${data.clippedHighlightsPct.toInt()}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                color = if (data.clippedHighlightsPct > 6f) Color(0xFFFF5555) else Color.White.copy(alpha = 0.5f)
            )
        }
    }
}

/**
 * Composition grid guides overlaid inside the viewfinder frame.
 */
@Composable
fun CompositionGridOverlay(
    gridType: GridType,
    modifier: Modifier = Modifier
) {
    if (gridType == GridType.OFF) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val lineColor = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()

        when (gridType) {
            GridType.THIRDS -> {
                drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
                drawLine(lineColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
                drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
                drawLine(lineColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
            }
            GridType.GOLDEN -> {
                val g = 0.382f
                val g2 = 0.618f
                drawLine(lineColor, Offset(w * g, 0f), Offset(w * g, h), stroke)
                drawLine(lineColor, Offset(w * g2, 0f), Offset(w * g2, h), stroke)
                drawLine(lineColor, Offset(0f, h * g), Offset(w, h * g), stroke)
                drawLine(lineColor, Offset(0f, h * g2), Offset(w, h * g2), stroke)
            }
            GridType.CENTER -> {
                drawLine(lineColor, Offset(w * 0.5f, h * 0.42f), Offset(w * 0.5f, h * 0.58f), stroke * 1.4f)
                drawLine(lineColor, Offset(w * 0.42f, h * 0.5f), Offset(w * 0.58f, h * 0.5f), stroke * 1.4f)
            }
            GridType.DIAGONAL -> {
                drawLine(lineColor, Offset(0f, 0f), Offset(w, h), stroke)
                drawLine(lineColor, Offset(w, 0f), Offset(0f, h), stroke)
            }
            GridType.OFF -> Unit
        }
    }
}

/**
 * Live horizon spirit level indicator snapping to emerald/accent when perfectly level.
 */
@Composable
fun HorizonLevelOverlay(
    rollDegrees: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val isLevel = abs(rollDegrees) < 1.2f
    val color = if (isLevel) Color(0xFF34D399) else Color.White.copy(alpha = 0.65f)
    Canvas(modifier = modifier.size(width = 132.dp, height = 24.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        // Fixed outer guide ticks
        drawLine(color.copy(alpha = 0.45f), Offset(6f, cy), Offset(28f, cy), 2f)
        drawLine(color.copy(alpha = 0.45f), Offset(size.width - 28f, cy), Offset(size.width - 6f, cy), 2f)
        // Rotating inner horizon bar
        rotate(degrees = -rollDegrees, pivot = Offset(cx, cy)) {
            drawLine(
                color = if (isLevel) color else accentColor.copy(alpha = 0.9f),
                start = Offset(cx - 28f, cy),
                end = Offset(cx + 28f, cy),
                strokeWidth = if (isLevel) 3.4f else 2.2f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = if (isLevel) color else Color.White,
                radius = if (isLevel) 3.8f else 2.5f,
                center = Offset(cx, cy)
            )
        }
    }
}

/**
 * Glowing retro LED orange date stamp preview in the bottom-right corner of the viewfinder.
 */
@Composable
fun DateStampPreview(
    format: DateStampFormat,
    modifier: Modifier = Modifier
) {
    if (format == DateStampFormat.OFF) return
    val text = ExifHelper.formatDateStamp(format)
    Box(modifier = modifier.padding(14.dp)) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFFFF9E36),
            letterSpacing = 1.4.sp
        )
    }
}

/**
 * Retro VHS / Super 8 camcorder HUD overlay during video mode.
 */
@Composable
fun CamcorderHudOverlay(
    cameraCode: String,
    isRecording: Boolean,
    elapsedSeconds: Int,
    modifier: Modifier = Modifier
) {
    val mins = elapsedSeconds / 60
    val secs = elapsedSeconds % 60
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isRecording) Color(0xFFFF3B30) else Color(0xFF34D399))
            )
            Text(
                text = if (isRecording) "REC %02d:%02d".format(mins, secs) else "STBY • $cameraCode",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 0.8.sp
            )
        }
        Text(
            text = "SP 24FPS",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.82f),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

/**
 * Custom geometric mini camera body icon for each Dazz-inspired camera in the shelf.
 */
@Composable
fun FilmCameraGlyph(
    style: CameraBodyStyle,
    bodyColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (style) {
            CameraBodyStyle.INSTANT_SQUARE, CameraBodyStyle.INSTANT_CLASSIC -> {
                drawRoundRect(bodyColor, Offset(w * 0.14f, h * 0.10f), Size(w * 0.72f, h * 0.80f), CornerRadius(w * 0.10f))
                // Iconic rainbow instant stripe
                drawRect(Color(0xFFFF4D4D), Offset(w * 0.44f, h * 0.62f), Size(w * 0.04f, h * 0.24f))
                drawRect(Color(0xFFFFC300), Offset(w * 0.48f, h * 0.62f), Size(w * 0.04f, h * 0.24f))
                drawRect(Color(0xFF34D399), Offset(w * 0.52f, h * 0.62f), Size(w * 0.04f, h * 0.24f))
                drawCircle(Color(0xFF101014), w * 0.19f, Offset(w * 0.50f, h * 0.44f))
                drawCircle(accentColor, w * 0.12f, Offset(w * 0.50f, h * 0.44f), style = Stroke(2f))
                drawRoundRect(Color(0xFFEDE8DC), Offset(w * 0.24f, h * 0.18f), Size(w * 0.24f, h * 0.12f), CornerRadius(4f))
            }
            CameraBodyStyle.MEDIUM_FORMAT -> {
                drawRoundRect(bodyColor, Offset(w * 0.20f, h * 0.12f), Size(w * 0.60f, h * 0.78f), CornerRadius(w * 0.08f))
                drawCircle(Color(0xFF0E0E12), w * 0.16f, Offset(w * 0.50f, h * 0.36f))
                drawCircle(Color(0xFF0E0E12), w * 0.19f, Offset(w * 0.50f, h * 0.68f))
                drawCircle(accentColor, w * 0.14f, Offset(w * 0.50f, h * 0.68f), style = Stroke(2f))
            }
            CameraBodyStyle.SUPER_8, CameraBodyStyle.VHS_CAMCORDER -> {
                drawRoundRect(bodyColor, Offset(w * 0.12f, h * 0.24f), Size(w * 0.62f, h * 0.46f), CornerRadius(w * 0.08f))
                drawRoundRect(accentColor, Offset(w * 0.70f, h * 0.32f), Size(w * 0.18f, h * 0.30f), CornerRadius(w * 0.04f))
                drawRoundRect(bodyColor, Offset(w * 0.28f, h * 0.66f), Size(w * 0.16f, h * 0.24f), CornerRadius(w * 0.04f))
                drawCircle(Color.Red, w * 0.055f, Offset(w * 0.26f, h * 0.38f))
            }
            else -> {
                // Classic rangefinder / SLR / compact / disposable silhouette
                drawRoundRect(bodyColor, Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.58f), CornerRadius(w * 0.12f))
                drawRoundRect(bodyColor.copy(alpha = 0.78f), Offset(w * 0.08f, h * 0.24f), Size(w * 0.84f, h * 0.18f), CornerRadius(w * 0.10f))
                drawRoundRect(accentColor, Offset(w * 0.68f, h * 0.16f), Size(w * 0.14f, h * 0.10f), CornerRadius(4f))
                drawCircle(Color(0xFF0E0E12), w * 0.22f, Offset(w * 0.48f, h * 0.56f))
                drawCircle(accentColor, w * 0.17f, Offset(w * 0.48f, h * 0.56f), style = Stroke(2.2f))
                drawCircle(Color(0xFF60B5FF).copy(alpha = 0.6f), w * 0.06f, Offset(w * 0.44f, h * 0.52f))
                drawRoundRect(Color(0xFF141820), Offset(w * 0.16f, h * 0.30f), Size(w * 0.16f, h * 0.10f), CornerRadius(3f))
            }
        }
    }
}
