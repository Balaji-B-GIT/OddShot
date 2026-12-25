package com.oddshot.camera.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.ui.theme.LcdLabelStyle
import com.oddshot.camera.ui.theme.LcdValueStyle
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Recessed dark OLED LCD telemetry strip displaying live ISO, Shutter, EV, WB, Focus, and Mode/Stock.
 */
@Composable
fun OledLcdStrip(
    skin: CameraBodySkin,
    isoLabel: String,
    shutterLabel: String,
    evLabel: String,
    wbLabel: String,
    focusLabel: String,
    modeShort: String,
    cameraCode: String,
    isManual: Boolean,
    onIsoTap: () -> Unit,
    onShutterTap: () -> Unit,
    onEvTap: () -> Unit,
    onWbTap: () -> Unit,
    onFocusTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = Color(skin.lcdBgColor)
    val ink = Color(skin.lcdTextColor)
    val accent = Color(skin.accentColor)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(bg.darken(0.35f), bg, bg.lighten(0.06f))
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.85f), Color.White.copy(alpha = 0.14f))
                ),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LcdCell("ISO", isoLabel, ink, isManual, onIsoTap, Modifier.weight(1f))
        LcdDivider(ink)
        LcdCell("SS", shutterLabel, ink, isManual, onShutterTap, Modifier.weight(1.05f))
        LcdDivider(ink)
        LcdCell("EV", evLabel, if (evLabel != "0.0") accent else ink, false, onEvTap, Modifier.weight(0.85f))
        LcdDivider(ink)
        LcdCell("WB", wbLabel, ink, !wbLabel.equals("AWB", true), onWbTap, Modifier.weight(1.05f))
        LcdDivider(ink)
        LcdCell("FOC", focusLabel, if (focusLabel != "AF") accent else ink, false, onFocusTap, Modifier.weight(0.85f))
        LcdDivider(ink)
        Column(
            modifier = Modifier.weight(1.05f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = modeShort,
                style = LcdLabelStyle,
                color = if (isManual) accent else ink.copy(alpha = 0.58f),
                maxLines = 1
            )
            Text(
                text = cameraCode.take(6),
                style = LcdValueStyle.copy(fontSize = 10.sp),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun LcdCell(
    label: String,
    value: String,
    color: Color,
    highlightDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = LcdLabelStyle, color = color.copy(alpha = 0.55f), maxLines = 1)
            if (highlightDot) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
        Text(value, style = LcdValueStyle, color = color, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

@Composable
private fun LcdDivider(ink: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(20.dp)
            .background(ink.copy(alpha = 0.14f))
    )
}

/**
 * Iconic (Not Boring) Camera top ribbed physical dial wheel.
 * Uses rememberUpdatedState so reassigning the dial immediately takes effect without stale closures.
 */
@Composable
fun TactileDialStrip(
    dialColor: Color,
    accentColor: Color,
    label: String,
    valueLabel: String,
    onStep: (Int) -> Unit,
    onTapLabel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val curOnStep by rememberUpdatedState(onStep)
    var scrollPhase by remember { mutableFloatStateOf(0f) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val stepThresholdPx = 28f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        dialColor.darken(0.55f),
                        dialColor.darken(0.18f),
                        dialColor.lighten(0.14f),
                        dialColor.darken(0.18f),
                        dialColor.darken(0.55f)
                    )
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f), Color.Black.copy(alpha = 0.65f))
                ),
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount ->
                        scrollPhase += dragAmount
                        dragAccum += dragAmount
                        val steps = (dragAccum / stepThresholdPx).toInt()
                        if (steps != 0) {
                            dragAccum -= steps * stepThresholdPx
                            curOnStep(-steps)
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacing = 14.dp.toPx()
            val offset = ((scrollPhase % spacing) + spacing) % spacing
            var x = offset - spacing
            while (x < size.width + spacing) {
                val distFromCenter = kotlin.math.abs(x - size.width * 0.5f) / (size.width * 0.5f)
                val alpha = (1f - distFromCenter * 0.68f).coerceIn(0.1f, 0.9f)
                drawLine(
                    color = Color.Black.copy(alpha = 0.48f * alpha),
                    start = Offset(x, 4f),
                    end = Offset(x, size.height - 4f),
                    strokeWidth = 2.4f
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.24f * alpha),
                    start = Offset(x + 2.4f, 5f),
                    end = Offset(x + 2.4f, size.height - 5f),
                    strokeWidth = 1.4f
                )
                x += spacing
            }
            val cx = size.width * 0.5f
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(cx - 2f, 0f),
                size = Size(4f, 10f),
                cornerRadius = CornerRadius(2f)
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .border(0.8.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(8.dp))
                .clickable(onClick = onTapLabel)
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                letterSpacing = 0.8.sp,
                maxLines = 1
            )
            Text(
                text = valueLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * 3D domed shutter plunger surrounded by a rotatable outer Shutter/EV Wheel.
 * Fixed dp specular center and rememberUpdatedState wheel callback!
 */
@Composable
fun ShutterButtonWithWheel(
    skin: CameraBodySkin,
    isVideoMode: Boolean,
    isRecording: Boolean,
    wheelValueLabel: String,
    tiltX: Float,
    tiltY: Float,
    onShutterClick: () -> Unit,
    onWheelStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val curWheelStep by rememberUpdatedState(onWheelStep)
    val density = LocalDensity.current
    val plungerPx = with(density) { 68.dp.toPx() }

    val shutterColor = if (isVideoMode) Color(0xFFFF3B30) else Color(skin.shutterColor)
    val ringColor = Color(skin.lensRingColor)
    val accentColor = Color(skin.accentColor)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 550f),
        label = "shutterScale"
    )
    var wheelAngle by remember { mutableFloatStateOf(0f) }
    var lastAngle by remember { mutableFloatStateOf(0f) }
    var angleAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier.size(104.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            lastAngle = Math.toDegrees(atan2((start.y - cy).toDouble(), (start.x - cx).toDouble())).toFloat()
                        },
                        onDrag = { change, _ ->
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val a = Math.toDegrees(atan2((change.position.y - cy).toDouble(), (change.position.x - cx).toDouble())).toFloat()
                            var delta = a - lastAngle
                            if (delta > 180f) delta -= 360f
                            if (delta < -180f) delta += 360f
                            lastAngle = a
                            wheelAngle += delta
                            angleAccum += delta
                            val stepDeg = 18f
                            val steps = (angleAccum / stepDeg).toInt()
                            if (steps != 0) {
                                angleAccum -= steps * stepDeg
                                curWheelStep(steps)
                            }
                        }
                    )
                }
        ) {
            val r = size.minDimension * 0.48f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = Color.Black.copy(alpha = 0.55f),
                radius = r + 3f,
                center = center + Offset(0f, 3f)
            )
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        ringColor.lighten(0.28f),
                        ringColor.darken(0.35f),
                        ringColor.lighten(0.18f),
                        ringColor.darken(0.42f),
                        ringColor.lighten(0.28f)
                    ),
                    center = center
                ),
                radius = r,
                center = center
            )
            val notches = 24
            for (i in 0 until notches) {
                val deg = (360f / notches) * i + wheelAngle
                val rad = Math.toRadians(deg.toDouble())
                val p1 = Offset(center.x + cos(rad).toFloat() * (r * 0.80f), center.y + sin(rad).toFloat() * (r * 0.80f))
                val p2 = Offset(center.x + cos(rad).toFloat() * (r * 0.96f), center.y + sin(rad).toFloat() * (r * 0.96f))
                drawLine(
                    color = if (i == 0) accentColor else Color.Black.copy(alpha = 0.42f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (i == 0) 4.5f else 2.2f
                )
            }
            drawCircle(
                color = Color(0xFF0A0A0D),
                radius = r * 0.77f,
                center = center
            )
        }

        Box(
            modifier = Modifier
                .size(68.dp)
                .scale(buttonScale)
                .shadow(elevation = if (pressed) 2.dp else 10.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            shutterColor.lighten(0.32f),
                            shutterColor,
                            shutterColor.darken(0.34f)
                        ),
                        center = Offset(
                            x = plungerPx * (0.45f + tiltX * 0.25f),
                            y = plungerPx * (0.35f + tiltY * 0.22f)
                        ),
                        radius = plungerPx * 0.78f
                    )
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.45f))
                    ),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onShutterClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isVideoMode && isRecording) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.White)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                )
                if (isVideoMode) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.92f))
                    )
                }
            }
        }

        if (wheelValueLabel.isNotEmpty() && !isRecording) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-6).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xE60B0B0F))
                    .border(0.8.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = wheelValueLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    color = accentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TactilePillButton(
    text: String,
    active: Boolean,
    skin: CameraBodySkin,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "pillScale"
    )
    val bg = if (active) Color(skin.accentColor) else Color(skin.topPlateColor).lighten(0.06f)
    val fg = if (active) bg.contrastInk() else Color(skin.textColor).copy(alpha = 0.92f)

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(listOf(bg.lighten(0.16f), bg, bg.darken(0.18f)))
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (active) 0.45f else 0.22f),
                        Color.Black.copy(alpha = 0.45f)
                    )
                ),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = fg,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Tactile horizontal slider with aligned 14dp thumb/track hitbox and fresh closures.
 */
@Composable
fun TactileSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    label: String,
    valueText: String,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onTick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val curValueChange by rememberUpdatedState(onValueChange)
    val curTick by rememberUpdatedState(onTick)
    val density = LocalDensity.current
    val padPx = with(density) { 14.dp.toPx() }

    val norm = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f))
        .coerceIn(0f, 1f)
    var lastBucket by remember { mutableIntStateOf((norm * 20).roundToInt()) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label.uppercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.68f),
                letterSpacing = 0.8.sp,
                maxLines = 1
            )
            Text(
                text = valueText,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = accentColor,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF101014))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                .pointerInput(valueRange) {
                    detectTapGestures { pos ->
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((pos.x - padPx) / usable).coerceIn(0f, 1f)
                        val mapped = valueRange.start + frac * (valueRange.endInclusive - valueRange.start)
                        curValueChange(mapped)
                        curTick()
                    }
                }
                .pointerInput(valueRange) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((change.position.x - padPx) / usable).coerceIn(0f, 1f)
                        val bucket = (frac * 20).roundToInt()
                        if (bucket != lastBucket) {
                            lastBucket = bucket
                            curTick()
                        }
                        val mapped = valueRange.start + frac * (valueRange.endInclusive - valueRange.start)
                        curValueChange(mapped)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                val cy = size.height * 0.5f

                for (i in 0..20) {
                    val tx = padPx + usable * (i / 20f)
                    val tickH = if (i % 5 == 0) 11.dp.toPx() else 6.dp.toPx()
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 5 == 0) 0.28f else 0.12f),
                        start = Offset(tx, cy - tickH * 0.5f),
                        end = Offset(tx, cy + tickH * 0.5f),
                        strokeWidth = 1.6f
                    )
                }

                val tx = padPx + usable * norm
                val originX = if (valueRange.start < 0f && valueRange.endInclusive > 0f) {
                    padPx + usable * (-valueRange.start / (valueRange.endInclusive - valueRange.start))
                } else padPx
                drawLine(
                    color = accentColor,
                    start = Offset(originX, cy),
                    end = Offset(tx, cy),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(tx - 6.dp.toPx(), 5.dp.toPx()),
                    size = Size(12.dp.toPx(), size.height - 10.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
                drawLine(
                    color = accentColor,
                    start = Offset(tx, 9.dp.toPx()),
                    end = Offset(tx, size.height - 9.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
