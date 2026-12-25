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
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xF21D1B22), Color(0xFA0E0D12))
                )
            )
            .border(
                width = 1.8.dp,
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.72f), Color.White.copy(alpha = 0.14f))
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TactilePillButton(
                    text = if (isManualFocus) "MF ON" else "AF",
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
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.18f))
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                Text(
                    text = focusLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = accent
                )
            }
            Text(
                text = "DONE",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White.copy(alpha = 0.80f),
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
                .height(60.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF0A0A0D), Color(0xFF201E26), Color(0xFF0A0A0D))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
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
                    val tickH = if (isMajor) 26.dp.toPx() else 13.dp.toPx()
                    val alpha = (1f - dist * 0.72f).coerceIn(0.12f, 1f)
                    drawLine(
                        color = if (isMajor) accent.copy(alpha = 0.92f * alpha) else Color.White.copy(alpha = 0.42f * alpha),
                        start = Offset(x, curveY + (h - tickH) * 0.42f),
                        end = Offset(x, curveY + (h + tickH) * 0.42f),
                        strokeWidth = if (isMajor) 3f else 1.6f,
                        cap = StrokeCap.Round
                    )
                }
                drawLine(
                    color = Color.White,
                    start = Offset(cx, 0f),
                    end = Offset(cx, h * 0.70f),
                    strokeWidth = 3.4f,
                    cap = StrokeCap.Round
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("∞ FAR", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.55f))
                Text("DRAG RING", fontFamily = FontFamily.Monospace, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = accent.copy(alpha = 0.85f))
                Text(macroLabel, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.55f))
            }
        }
    }
}
