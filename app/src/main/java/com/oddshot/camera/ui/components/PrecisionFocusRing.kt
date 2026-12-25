package com.oddshot.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pull-up curved Precision Focus Ring arc with rememberUpdatedState so dragging NEVER snaps back,
 * dynamic hardware min-focus distance label, AF/MF toggle, and focus peaking toggle.
 */
@Composable
fun PrecisionFocusRing(
    skin: CameraBodySkin,
    focusNormalized: Float,
    isManualFocus: Boolean,
    focusLabel: String,
    macroLabel: String,
    peakingEnabled: Boolean,
    onFocusChange: (Float) -> Unit,
    onToggleManual: () -> Unit,
    onTogglePeaking: () -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curFocus by rememberUpdatedState(focusNormalized)
    val curOnFocusChange by rememberUpdatedState(onFocusChange)
    val curTick by rememberUpdatedState(onTick)

    val accent = Color(skin.accentColor)
    var lastDetent by remember { mutableIntStateOf((focusNormalized * 40).roundToInt()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xEE18171E), Color(0xF50E0D12))
                )
            )
            .border(1.2.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TactilePillButton(
                    text = if (isManualFocus) "MF LOCK" else "AUTO AF",
                    active = isManualFocus,
                    skin = skin,
                    onClick = onToggleManual,
                    height = 26.dp
                )
                TactilePillButton(
                    text = "PEAK",
                    active = peakingEnabled,
                    skin = skin,
                    onClick = onTogglePeaking,
                    height = 26.dp
                )
            }
            Text(
                text = focusLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = accent
            )
            Text(
                text = "DONE",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        val next = (curFocus + dragAmount / (size.width * 0.9f)).coerceIn(0f, 1f)
                        val detent = (next * 40).roundToInt()
                        if (detent != lastDetent) {
                            lastDetent = detent
                            curTick()
                        }
                        curOnFocusChange(next)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w * 0.5f
                val ticks = 40
                val spread = w * 1.15f
                for (i in 0..ticks) {
                    val frac = i.toFloat() / ticks
                    val x = cx + (frac - focusNormalized) * spread
                    if (x < -12f || x > w + 12f) continue
                    val dist = abs(x - cx) / (w * 0.5f)
                    val curveY = dist * dist * 16.dp.toPx()
                    val isMajor = i % 5 == 0
                    val tickH = if (isMajor) 24.dp.toPx() else 13.dp.toPx()
                    val alpha = (1f - dist * 0.75f).coerceIn(0.1f, 1f)
                    drawLine(
                        color = if (isMajor) Color.White.copy(alpha = 0.85f * alpha) else Color.White.copy(alpha = 0.35f * alpha),
                        start = Offset(x, curveY + (h - tickH) * 0.45f),
                        end = Offset(x, curveY + (h + tickH) * 0.45f),
                        strokeWidth = if (isMajor) 2.5f else 1.5f,
                        cap = StrokeCap.Round
                    )
                }
                drawLine(
                    color = accent,
                    start = Offset(cx, 0f),
                    end = Offset(cx, h * 0.72f),
                    strokeWidth = 3.2f,
                    cap = StrokeCap.Round
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("∞ FAR", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.48f))
                Text("DRAG TO PULL FOCUS", fontFamily = FontFamily.Monospace, fontSize = 8.sp, color = accent.copy(alpha = 0.75f))
                Text(macroLabel, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.48f))
            }
        }
    }
}
