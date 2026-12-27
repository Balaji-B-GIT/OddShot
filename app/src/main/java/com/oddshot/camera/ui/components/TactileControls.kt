package com.oddshot.camera.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraFront
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.FlashMode
import com.oddshot.camera.model.SurfaceFinish
import com.oddshot.camera.ui.theme.LcdLabelStyle
import com.oddshot.camera.ui.theme.LcdValueStyle
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.isLightSurface
import com.oddshot.camera.ui.theme.lighten
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Helper: compute rich saturated groove/edge color instead of muddy pure-black shadows.
 * - Cool/purple dials shift grooves toward deep royal indigo (#190081).
 * - Warm/amber/orange dials shift grooves toward saturated burnt orange (#E85200).
 * - Other hues blend gracefully toward a darkened saturated tint of the dial itself.
 */
private fun drumGrooveColor(base: Color): Color {
    val isCoolPurple = base.blue > base.green * 1.4f && base.blue > 0.45f
    val isWarmAmber = base.red > 0.72f && base.green > 0.35f && base.blue < 0.35f
    return when {
        isCoolPurple -> lerp(base.darken(0.42f), Color(0xFF190081), 0.72f)
        isWarmAmber -> lerp(base.darken(0.18f), Color(0xFFE85200), 0.72f)
        else -> base.darken(0.42f)
    }
}

private fun drumEdgeColor(base: Color): Color {
    val isCoolPurple = base.blue > base.green * 1.4f && base.blue > 0.45f
    val isWarmAmber = base.red > 0.72f && base.green > 0.35f && base.blue < 0.35f
    return when {
        isCoolPurple -> lerp(base.darken(0.55f), Color(0xFF120066), 0.70f)
        isWarmAmber -> lerp(base.darken(0.24f), Color(0xFFD94800), 0.75f)
        else -> base.darken(0.52f)
    }
}

/**
 * 1:1 (Not Boring) Camera seamless soft-touch molded 3D body shell.
 * Clean, sculptural matte/leather/anodized/gloss surface with zero clutter,
 * no harsh horizontal seams, and tilt-reactive ambient specular lighting.
 */
@Composable
fun NotBoringBodyShell(
    skin: CameraBodySkin,
    tiltX: Float,
    tiltY: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bodyColor = Color(skin.bodyColor)
    val isLight = bodyColor.isLightSurface()

    val leatherDots = remember {
        val rng = Random(42)
        List(220) { Triple(rng.nextFloat(), rng.nextFloat(), 0.65f + rng.nextFloat() * 0.9f) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to bodyColor.lighten(if (isLight) 0.08f else 0.04f),
                    0.5f to bodyColor,
                    1f to bodyColor.darken(if (isLight) 0.08f else 0.14f)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            when (skin.finish) {
                SurfaceFinish.LEATHER -> {
                    val cDark = if (isLight) Color.Black.copy(alpha = 0.036f) else Color.White.copy(alpha = 0.025f)
                    leatherDots.forEach { (fx, fy, rad) ->
                        drawCircle(cDark, radius = rad * density * 1.15f, center = Offset(fx * w, fy * h))
                    }
                }
                SurfaceFinish.ANODIZED -> {
                    val lineCol = Color.White.copy(alpha = if (isLight) 0.055f else 0.018f)
                    var y = 0f
                    while (y < h) {
                        drawLine(lineCol, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                        y += 4.dp.toPx()
                    }
                }
                SurfaceFinish.GLOSS -> {
                    val shift = tiltX * w * 0.16f
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.11f), Color.Transparent),
                            start = Offset(w * 0.1f + shift, 0f),
                            end = Offset(w * 0.7f + shift, h * 0.9f)
                        ),
                        start = Offset(w * 0.08f + shift, 0f),
                        end = Offset(w * 0.72f + shift, h * 0.9f),
                        strokeWidth = 48.dp.toPx()
                    )
                }
                SurfaceFinish.MATTE -> Unit
            }

            // Soft SceneKit-style dynamic directional light sweep responding to phone tilt
            val lx = w * (0.48f + tiltX * 0.34f)
            val ly = h * (0.24f + tiltY * 0.24f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = if (isLight) 0.18f else 0.07f), Color.Transparent),
                    center = Offset(lx, ly),
                    radius = maxOf(w, h) * 0.68f
                ),
                radius = maxOf(w, h) * 0.68f,
                center = Offset(lx, ly)
            )
        }
        content()
    }
}

/**
 * 1:1 (Not Boring) Camera soft sculpted circular push-button (top-left Settings & Mode pucks).
 */
@Composable
fun NotBoringRoundPuck(
    skin: CameraBodySkin,
    size: Dp,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    isHighlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.89f else 1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 560f),
        label = "nbPuckScale"
    )
    val base = if (isHighlighted) Color(skin.accentColor) else Color(skin.topPlateColor)
    val isLightBase = base.isLightSurface()

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension * 0.46f
            val c = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
            // Soft dark recessed socket halo
            drawCircle(
                color = Color.Black.copy(alpha = if (isLightBase) 0.18f else 0.50f),
                radius = r * 1.09f,
                center = c + Offset(0f, 1.2.dp.toPx())
            )
            // Cast directional drop shadow shifting with tilt
            val shOff = Offset(
                x = (1.5f - tiltX * 4f).dp.toPx(),
                y = (if (pressed) 1f else 4f - tiltY * 2.5f).dp.toPx()
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.50f), Color.Transparent),
                    center = c + shOff,
                    radius = r * 1.14f
                ),
                radius = r * 1.14f,
                center = c + shOff
            )
            // Sculpted matte dome (size-relative highlight center for all DPIs)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(base.lighten(0.18f), base, base.darken(0.24f)),
                    center = Offset(
                        x = c.x - r * 0.26f + tiltX * r * 0.22f,
                        y = c.y - r * 0.36f + tiltY * r * 0.18f
                    ),
                    radius = r * 1.55f
                ),
                radius = r,
                center = c
            )
            // Soft top specular rim edge
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isLightBase) 0.72f else 0.26f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.30f)
                    )
                ),
                radius = r - 0.8.dp.toPx(),
                center = c,
                style = Stroke(width = 1.4.dp.toPx())
            )
        }
        content()
    }
}

/**
 * 1:1 (Not Boring) Camera signature TOP-CENTER horizontal 3D cylindrical ribbed drum dial!
 * Chunky ~10-rib barrel with rich indigo grooves wrapping around cylinder curvature.
 * Swipe left/right to scrub through all 28 Dazz Cam film filters; tap to open the full Shelf!
 */
@Composable
fun HorizontalRibbedDrumDial(
    dialColor: Color,
    tiltX: Float,
    tiltY: Float,
    onStep: (Int) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curOnStep by rememberUpdatedState(onStep)
    val curOnTap by rememberUpdatedState(onTap)
    val density = LocalDensity.current
    val stepThresholdPx = remember(density) { with(density) { 12.dp.toPx() } }

    var phaseRad by remember { mutableFloatStateOf(0f) }
    var dragAccumPx by remember { mutableFloatStateOf(0f) }
    val animPhase by animateFloatAsState(
        targetValue = phaseRad,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "hDrumPhase"
    )
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f),
        label = "hDrumScale"
    )

    val grooveBase = remember(dialColor) { drumGrooveColor(dialColor) }
    val edgeBase = remember(dialColor) { drumEdgeColor(dialColor) }

    Box(
        modifier = modifier
            .scale(pressScale)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { curOnTap() }
                )
            }
            .pointerInput(stepThresholdPx) {
                detectHorizontalDragGestures(
                    onDragStart = { pressed = true; dragAccumPx = 0f },
                    onDragEnd = { pressed = false; dragAccumPx = 0f },
                    onDragCancel = { pressed = false; dragAccumPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        phaseRad += dragAmount * (0.018f / density.density.coerceAtLeast(1f) * 2.2f)
                        dragAccumPx += dragAmount
                        val steps = (dragAccumPx / stepThresholdPx).toInt()
                        if (steps != 0) {
                            dragAccumPx -= steps * stepThresholdPx
                            curOnStep(-steps)
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cornerR = 14.dp.toPx()

            // Subtle recessed dark bezel pocket around drum cylinder
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.52f),
                topLeft = Offset(-3.dp.toPx(), 2.dp.toPx()),
                size = Size(w + 6.dp.toPx(), h + 2.dp.toPx()),
                cornerRadius = CornerRadius(cornerR + 3.dp.toPx())
            )

            // Soft ambient colored bounce glow onto dark shell around the dial
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(dialColor.copy(alpha = 0.34f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = maxOf(w, h) * 0.68f
                ),
                topLeft = Offset(-12.dp.toPx(), -6.dp.toPx()),
                size = Size(w + 24.dp.toPx(), h + 14.dp.toPx()),
                cornerRadius = CornerRadius(cornerR + 10.dp.toPx())
            )

            // Curved cylindrical silhouette base (arched gently across the top like real 3D cylinder!)
            val clipPath = Path().apply {
                moveTo(0f, h)
                lineTo(0f, h * 0.14f)
                quadraticTo(w * 0.5f, -h * 0.05f, w, h * 0.14f)
                lineTo(w, h)
                close()
            }
            val prevClip = drawContext.canvas
            prevClip.save()
            prevClip.clipPath(clipPath)

            // Cylindrical horizontal base shading with saturated indigo/colored edge wrap
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to edgeBase,
                    0.15f to grooveBase,
                    (0.46f + tiltX * 0.08f).coerceIn(0.28f, 0.68f) to dialColor.lighten(0.18f),
                    0.85f to grooveBase,
                    1f to edgeBase
                ),
                size = Size(w, h)
            )

            // Perspective-foreshortened chunky vertical ribs (10 ribs matching real 1287/1328!)
            val ribCount = 10
            val ribSpacing = (PI / ribCount).toFloat()
            val normPhase = ((animPhase % ribSpacing) + ribSpacing) % ribSpacing
            for (i in 0..ribCount) {
                val theta = -PI.toFloat() * 0.5f + normPhase + i * ribSpacing
                if (theta < -PI * 0.49 || theta > PI * 0.49) continue
                val sinT = sin(theta)
                val cosT = cos(theta).coerceAtLeast(0.08f)
                val cx = w * 0.5f + sinT * w * 0.51f
                val ribW = (w / ribCount) * 0.78f * cosT
                val grooveAlpha = (0.76f - 0.18f * cosT).coerceIn(0.45f, 0.88f)

                // Deep indigo/colored recessed channel groove
                drawRect(
                    color = grooveBase.copy(alpha = grooveAlpha),
                    topLeft = Offset(cx - ribW * 0.64f, 0f),
                    size = Size(ribW * 1.28f, h)
                )
                // Sculpted convex raised ridge
                val ridgeColor = dialColor.lighten((0.18f * cosT).coerceIn(0f, 0.24f))
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            grooveBase.lighten(0.10f),
                            ridgeColor,
                            ridgeColor.lighten(0.14f * cosT),
                            grooveBase
                        ),
                        startX = cx - ribW * 0.44f,
                        endX = cx + ribW * 0.44f
                    ),
                    topLeft = Offset(cx - ribW * 0.44f, h * 0.03f),
                    size = Size(ribW * 0.88f, h * 0.94f),
                    cornerRadius = CornerRadius(ribW * 0.36f)
                )
            }

            // Glossy crown highlight & soft colored underside contact shadow (tilt-reactive!)
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = (0.24f + tiltY * 0.08f).coerceIn(0.10f, 0.34f)),
                    0.26f to Color.White.copy(alpha = 0.04f),
                    0.74f to Color.Transparent,
                    1f to edgeBase.copy(alpha = 0.58f)
                ),
                size = Size(w, h)
            )
            prevClip.restore()
        }
    }
}

/**
 * 1:1 (Not Boring) Camera signature BOTTOM-RIGHT vertical 3D cylindrical ribbed drum dial!
 * Glowing amber crown (#FFB200/#FEBA03) with saturated burnt-orange (#E85200) grooves & edges.
 */
@Composable
fun VerticalRibbedDrumDial(
    dialColor: Color,
    tiltX: Float,
    tiltY: Float,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val curOnStep by rememberUpdatedState(onStep)
    val density = LocalDensity.current
    val stepThresholdPx = remember(density) { with(density) { 10.dp.toPx() } }

    var phaseRad by remember { mutableFloatStateOf(0f) }
    var dragAccumPx by remember { mutableFloatStateOf(0f) }
    val animPhase by animateFloatAsState(
        targetValue = phaseRad,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f),
        label = "vDrumPhase"
    )
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f),
        label = "vDrumScale"
    )

    val grooveBase = remember(dialColor) { drumGrooveColor(dialColor) }
    val edgeBase = remember(dialColor) { drumEdgeColor(dialColor) }

    Box(
        modifier = modifier
            .scale(pressScale)
            .pointerInput(stepThresholdPx) {
                detectVerticalDragGestures(
                    onDragStart = { pressed = true; dragAccumPx = 0f },
                    onDragEnd = { pressed = false; dragAccumPx = 0f },
                    onDragCancel = { pressed = false; dragAccumPx = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        phaseRad += dragAmount * (0.022f / density.density.coerceAtLeast(1f) * 2.2f)
                        dragAccumPx += dragAmount
                        val steps = (dragAccumPx / stepThresholdPx).toInt()
                        if (steps != 0) {
                            dragAccumPx -= steps * stepThresholdPx
                            curOnStep(-steps)
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cr = 12.dp.toPx()

            // Warm amber ambient bounce glow on surrounding matte shell (exact 1287/1328!)
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(dialColor.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = maxOf(w, h) * 0.76f
                ),
                topLeft = Offset(-14.dp.toPx(), -10.dp.toPx()),
                size = Size(w + 28.dp.toPx(), h + 20.dp.toPx()),
                cornerRadius = CornerRadius(cr + 12.dp.toPx())
            )

            // Recessed shadow slot
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.54f),
                topLeft = Offset(-2.dp.toPx(), 1.dp.toPx()),
                size = Size(w + 4.dp.toPx(), h + 3.dp.toPx()),
                cornerRadius = CornerRadius(cr + 2.dp.toPx())
            )

            val clipPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f, top = 0f, right = w, bottom = h,
                        cornerRadius = CornerRadius(cr, cr)
                    )
                )
            }
            val cv = drawContext.canvas
            cv.save()
            cv.clipPath(clipPath)

            // Cylindrical vertical wraparound shading with rich burnt-orange ends
            drawRect(
                brush = Brush.verticalGradient(
                    0f to edgeBase,
                    0.18f to grooveBase,
                    (0.45f + tiltY * 0.08f).coerceIn(0.28f, 0.65f) to dialColor.lighten(0.22f),
                    0.82f to grooveBase,
                    1f to edgeBase
                ),
                size = Size(w, h)
            )

            // Perspective-foreshortened sculpted horizontal ribs wrapping top-to-bottom!
            val ribCount = 10
            val ribSpacing = (PI / ribCount).toFloat()
            val normPhase = ((animPhase % ribSpacing) + ribSpacing) % ribSpacing
            for (i in 0..ribCount) {
                val theta = -PI.toFloat() * 0.5f + normPhase + i * ribSpacing
                if (theta < -PI * 0.49 || theta > PI * 0.49) continue
                val sinT = sin(theta)
                val cosT = cos(theta).coerceAtLeast(0.08f)
                val cy = h * 0.5f + sinT * h * 0.51f
                val ribH = (h / ribCount) * 0.78f * cosT

                // Saturated burnt-orange / colored shadowed groove (never muddy black!)
                drawRect(
                    color = grooveBase.copy(alpha = (0.70f - 0.16f * cosT).coerceIn(0.42f, 0.80f)),
                    topLeft = Offset(0f, cy - ribH * 0.62f),
                    size = Size(w, ribH * 1.24f)
                )
                // Raised glossy horizontal ridge
                val ridge = dialColor.lighten((0.24f * cosT).coerceIn(0f, 0.28f))
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            grooveBase.lighten(0.18f),
                            ridge.lighten(0.10f * cosT),
                            ridge,
                            grooveBase
                        ),
                        startY = cy - ribH * 0.44f,
                        endY = cy + ribH * 0.44f
                    ),
                    topLeft = Offset(w * 0.04f, cy - ribH * 0.44f),
                    size = Size(w * 0.92f, ribH * 0.88f),
                    cornerRadius = CornerRadius(ribH * 0.36f)
                )
            }

            // Left/right bevel sheen matching tilt (saturated edge wrap instead of black!)
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White.copy(alpha = (0.28f - tiltX * 0.08f).coerceIn(0.14f, 0.38f)),
                    0.32f to Color.Transparent,
                    0.74f to Color.Transparent,
                    1f to edgeBase.copy(alpha = 0.62f)
                ),
                size = Size(w, h)
            )
            cv.restore()
        }
    }
}

/**
 * 1:1 (Not Boring) Camera TOP-RIGHT tall vertical physical Flash Toggle Switch!
 * Exact match to 1287 (OFF: dark cavity, knob UP) & 1328 (ON: glowing red-orange, ⚡ icon, knob DOWN).
 * Uses rememberUpdatedState + dp thresholds + capped knob height so icon never clips on 16:9 phones!
 */
@Composable
fun VerticalFlashToggle(
    flashMode: FlashMode,
    skin: CameraBodySkin,
    tiltX: Float,
    tiltY: Float,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curOnToggle by rememberUpdatedState(onToggle)
    val curIsActive by rememberUpdatedState(flashMode != FlashMode.OFF)
    val isActive = flashMode != FlashMode.OFF
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { 12.dp.toPx() } }

    val targetGlow = when (flashMode) {
        FlashMode.OFF -> Color(0xFF0A0A0D)
        FlashMode.AUTO -> Color(0xFFFF9F0A)
        FlashMode.ON -> Color(0xFFFF3D0B)
        FlashMode.TORCH -> Color(0xFFFFD026)
    }
    val glowColor by animateColorAsState(targetValue = targetGlow, label = "flashGlow")
    val knobPos by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.46f, stiffness = 420f),
        label = "flashKnob"
    )
    val knobColor = Color(skin.topPlateColor)

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { curOnToggle() }
            }
            .pointerInput(dragThresholdPx) {
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onDragEnd = { accum = 0f },
                    onDragCancel = { accum = 0f },
                    onVerticalDrag = { change, drag ->
                        change.consume()
                        accum += drag
                        if (accum > dragThresholdPx && !curIsActive) {
                            accum = 0f
                            curOnToggle()
                        } else if (accum < -dragThresholdPx && curIsActive) {
                            accum = 0f
                            curOnToggle()
                        }
                    }
                )
            }
    ) {
        val w = maxWidth
        val h = maxHeight
        val pad = 3.dp
        // Cap knob height to 44% so the exposed cavity ALWAYS cleanly frames the lightning icon on 16:9 phones!
        val knobSize = (w - pad * 2).coerceAtMost(h * 0.44f)
        val travelY = (h - knobSize - pad * 2).coerceAtLeast(0.dp)
        val knobOffsetY = pad + travelY * knobPos
        val upperCavityH = (h - knobSize - pad).coerceAtLeast(0.dp)

        // Deep stadium recessed track well
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        if (isActive) listOf(glowColor.lighten(0.08f), glowColor, glowColor.darken(0.18f))
                        else listOf(Color(0xFF060608), Color(0xFF0E0E12), Color(0xFF17171C))
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (isActive) 0.22f else 0.72f),
                            Color.White.copy(alpha = if (isActive) 0.30f else 0.12f)
                        )
                    ),
                    shape = RoundedCornerShape(50)
                )
        ) {
            if (isActive) {
                val icon = when (flashMode) {
                    FlashMode.AUTO -> Icons.Rounded.FlashAuto
                    FlashMode.TORCH -> Icons.Rounded.FlashlightOn
                    else -> Icons.Rounded.Bolt
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(upperCavityH),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Flash ${flashMode.label}",
                        tint = Color.White,
                        modifier = Modifier.size((upperCavityH * 0.56f).coerceIn(18.dp, 28.dp))
                    )
                }
            }
        }

        // Raised matte 3D round sliding knob with size-relative radial gradient
        Canvas(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = knobOffsetY)
                .size(knobSize)
                .shadow(elevation = 6.dp, shape = CircleShape)
        ) {
            val r = size.minDimension * 0.5f
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(knobColor.lighten(0.22f), knobColor, knobColor.darken(0.26f)),
                    center = Offset(
                        x = size.width * 0.34f + tiltX * r * 0.28f,
                        y = size.height * 0.24f + tiltY * r * 0.24f
                    ),
                    radius = size.minDimension * 0.95f
                ),
                radius = r,
                center = c
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.45f))
                ),
                radius = r - 0.6.dp.toPx(),
                center = c,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}

/**
 * 1:1 (Not Boring) Camera BOTTOM-LEFT tall vertical Lens Selector Toggle Pill!
 * Exact match to 1287 (5× DOWN, dot above) & 1328 (1× UP, dot below).
 * Shows dot ONLY in the exposed cavity away from the active knob; size-relative shading & dp thresholds.
 */
@Composable
fun VerticalLensToggle(
    currentLabel: String,
    isFront: Boolean,
    skin: CameraBodySkin,
    tiltX: Float,
    tiltY: Float,
    onCycleLens: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val curOnCycle by rememberUpdatedState(onCycleLens)
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { 12.dp.toPx() } }

    // Match 1287/1328 ordering: 1× / Front at TOP (0f), 0.5× in MIDDLE (0.5f) or telephoto/5× at BOTTOM (1f)
    val isUltraWide = !isFront && currentLabel.startsWith("0.5")
    val isOneX = !isFront && currentLabel.startsWith("1")
    val targetPos = when {
        isFront -> 0f
        isOneX -> 0f
        isUltraWide -> 0.52f
        else -> 1f
    }
    val knobPos by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 420f),
        label = "lensKnob"
    )
    val knobColor = Color(skin.topPlateColor)
    val knobInk = knobColor.contrastInk()
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val labelSp = (13f / fontScale.coerceAtMost(1.35f)).coerceIn(9.5f, 13f).sp

    BoxWithConstraints(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { curOnCycle(1) }
            }
            .pointerInput(dragThresholdPx) {
                var accum = 0f
                detectVerticalDragGestures(
                    onDragStart = { accum = 0f },
                    onDragEnd = { accum = 0f },
                    onDragCancel = { accum = 0f },
                    onVerticalDrag = { change, drag ->
                        change.consume()
                        accum += drag
                        if (accum > dragThresholdPx) { accum = 0f; curOnCycle(-1) }
                        else if (accum < -dragThresholdPx) { accum = 0f; curOnCycle(1) }
                    }
                )
            }
    ) {
        val w = maxWidth
        val h = maxHeight
        val pad = 3.dp
        val knobSize = (w - pad * 2).coerceAtMost(h * 0.46f)
        val travelY = (h - knobSize - pad * 2).coerceAtLeast(0.dp)
        val knobOffsetY = pad + travelY * knobPos

        // Deep stadium recessed track well with single exposed opposite dot (exact 1287/1328!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF060608), Color(0xFF0F0F13), Color(0xFF17171C))
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.78f), Color.White.copy(alpha = 0.14f))
                    ),
                    shape = RoundedCornerShape(50)
                )
        ) {
            if (targetPos > 0.35f) {
                // Knob is down/mid -> show exposed dot centered in upper cavity
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = (h * 0.16f).coerceIn(12.dp, 22.dp))
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.65f))
                )
            }
            if (targetPos < 0.65f) {
                // Knob is up/mid -> show exposed dot centered in lower cavity
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = (h * 0.16f).coerceIn(12.dp, 22.dp))
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.65f))
                )
            }
        }

        // Raised matte 3D round lens knob with size-relative radial highlight + bold crisp zoom label
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = knobOffsetY)
                .size(knobSize)
                .shadow(elevation = 6.dp, shape = CircleShape)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.5f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(knobColor.lighten(0.24f), knobColor, knobColor.darken(0.28f)),
                        center = Offset(
                            x = size.width * 0.34f + tiltX * r * 0.28f,
                            y = size.height * 0.24f + tiltY * r * 0.24f
                        ),
                        radius = size.minDimension * 0.95f
                    ),
                    radius = r,
                    center = c
                )
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.45f))
                    ),
                    radius = r - 0.6.dp.toPx(),
                    center = c,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            if (isFront) {
                Icon(
                    imageVector = Icons.Rounded.CameraFront,
                    contentDescription = "Front Camera",
                    tint = knobInk,
                    modifier = Modifier.size((knobSize * 0.42f).coerceIn(16.dp, 22.dp))
                )
            } else {
                Text(
                    text = currentLabel,
                    fontSize = labelSp,
                    fontWeight = FontWeight.Black,
                    color = knobInk,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 1:1 (Not Boring) Camera iconic massive smooth ceramic/pearl domed SHUTTER COIN button
 * with soft silver-gray centered `+` crosshair (exact match to 1287 & 1328!).
 * Uses a single unified awaitEachGesture so center taps NEVER drop to jitter and outer-ring
 * drags spin smoothly without angle jumps!
 */
@Composable
fun NotBoringShutterCoin(
    skin: CameraBodySkin,
    diameter: Dp,
    isVideoMode: Boolean,
    isRecording: Boolean,
    tiltX: Float,
    tiltY: Float,
    onShutterClick: () -> Unit,
    onWheelStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val curWheelStep by rememberUpdatedState(onWheelStep)
    val curShutter by rememberUpdatedState(onShutterClick)
    val base = if (isVideoMode) Color(0xFFFF3226) else Color(skin.shutterColor)
    val ink = if (isVideoMode) Color.White else base.contrastInk().copy(alpha = 0.40f)
    val isLight = base.isLightSurface()

    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.40f, stiffness = 560f),
        label = "coinScale"
    )
    val density = LocalDensity.current
    val slopPx = remember(density) { with(density) { 8.dp.toPx() } }

    Box(
        modifier = modifier
            .size(diameter)
            .scale(scale)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val downDx = down.position.x - cx
                    val downDy = down.position.y - cy
                    val isOuterRing = (downDx * downDx + downDy * downDy) > (cx * 0.55f) * (cx * 0.55f)

                    var lastAngle = Math.toDegrees(atan2(downDy.toDouble(), downDx.toDouble())).toFloat()
                    var angleAccum = 0f
                    var totalMoveSq = 0f
                    var prevPos = down.position
                    var dragged = false

                    pressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragged) {
                                    curShutter()
                                }
                                change.consume()
                                break
                            }
                            if (change.positionChanged()) {
                                val stepDx = change.position.x - prevPos.x
                                val stepDy = change.position.y - prevPos.y
                                prevPos = change.position
                                totalMoveSq += stepDx * stepDx + stepDy * stepDy

                                val dx = change.position.x - cx
                                val dy = change.position.y - cy
                                val curAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

                                if (isOuterRing && totalMoveSq > slopPx * slopPx) {
                                    dragged = true
                                    var delta = curAngle - lastAngle
                                    if (delta > 180f) delta -= 360f
                                    if (delta < -180f) delta += 360f
                                    angleAccum += delta
                                    val stepDeg = 18f
                                    val steps = (angleAccum / stepDeg).toInt()
                                    if (steps != 0) {
                                        angleAccum -= steps * stepDeg
                                        curWheelStep(steps)
                                    }
                                    change.consume()
                                }
                                lastAngle = curAngle
                            }
                        }
                    } finally {
                        pressed = false
                        angleAccum = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.46f
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            val dPx = size.minDimension

            // Deep recessed seat shadow under shutter coin
            drawCircle(
                color = Color.Black.copy(alpha = 0.58f),
                radius = r * 1.07f,
                center = c + Offset(0f, (if (pressed) 1.5f else 5f).dp.toPx())
            )
            // Soft outer halo shadow shifting with tilt
            val shOff = Offset((-tiltX * 5f).dp.toPx(), (6f - tiltY * 3f).dp.toPx())
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                    center = c + shOff,
                    radius = r * 1.15f
                ),
                radius = r * 1.15f,
                center = c + shOff
            )

            // Massive smooth pearly domed 3D sphere shader
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        base.lighten(if (isLight) 0.45f else 0.30f),
                        base,
                        base.darken(if (isLight) 0.14f else 0.24f),
                        base.darken(if (isLight) 0.28f else 0.40f)
                    ),
                    center = Offset(
                        x = c.x - dPx * 0.10f + tiltX * dPx * 0.12f,
                        y = c.y - dPx * 0.16f + tiltY * dPx * 0.10f
                    ),
                    radius = r * 1.48f
                ),
                radius = r,
                center = c
            )

            // Ultra-subtle specular dome rim
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isLight) 0.90f else 0.42f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.24f)
                    )
                ),
                radius = r - 1.dp.toPx(),
                center = c,
                style = Stroke(width = 1.6.dp.toPx())
            )

            if (isVideoMode && isRecording) {
                val sq = r * 0.50f
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(c.x - sq * 0.5f, c.y - sq * 0.5f),
                    size = Size(sq, sq),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
            } else if (isVideoMode) {
                drawCircle(color = Color.White, radius = r * 0.22f, center = c)
            } else {
                // Iconic ultra-clean thin soft silver centered "+" crosshair (exact match to 1287 & 1328!)
                val arm = r * 0.28f
                val strokeW = 1.5.dp.toPx()
                drawLine(ink, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                drawLine(ink, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = strokeW, cap = StrokeCap.Round)
            }
        }
    }
}

/**
 * 1:1 (Not Boring) Camera minimal Manual Telemetry Strip hugging the very bottom INSIDE the viewfinder
 * (exact match to screenshot 1287: 11 crisp white dots | [◆ 1/15] | ■4352 | 💧4536K).
 */
@Composable
fun ViewfinderManualReadoutBar(
    evCompensation: Float,
    shutterLabel: String,
    isoLabel: String,
    wbLabel: String,
    selectedParam: String, // "SHUTTER" | "ISO" | "WB" | "EV"
    accentColor: Color,
    onSelectParam: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 11 uniform crisp white EV exposure meter dots (left — exact 1287 visual!)
        val activeDot = ((evCompensation + 3f) / 6f * 10f).roundToInt().coerceIn(0, 10)
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(2.dp))
                .then(
                    if (selectedParam == "EV") Modifier.border(1.dp, Color.White, RoundedCornerShape(2.dp))
                    else Modifier
                )
                .clickable { onSelectParam("EV") }
                .padding(horizontal = 4.dp, vertical = 5.dp)
        ) {
            for (i in 0..10) {
                val isCur = i == activeDot
                Box(
                    modifier = Modifier
                        .size(if (isCur && selectedParam == "EV") 3.8.dp else 2.2.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCur && selectedParam == "EV" -> accentColor
                                isCur -> Color.White
                                else -> Color.White.copy(alpha = 0.85f)
                            }
                        )
                )
            }
        }

        // Sharp square-corner shutter readout box with rotated diamond marker [◆ 1/15]
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(1.dp))
                .then(
                    if (selectedParam == "SHUTTER") Modifier.border(1.2.dp, Color.White, RoundedCornerShape(1.dp))
                    else Modifier
                )
                .clickable { onSelectParam("SHUTTER") }
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .rotate(45f)
                    .background(if (selectedParam == "SHUTTER") accentColor else Color.White)
            )
            Text(
                text = shutterLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }

        // ISO readout with crisp square glyph (no "ISO" text prefix — exact 1287!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(1.dp))
                .then(
                    if (selectedParam == "ISO") Modifier.border(1.2.dp, Color.White, RoundedCornerShape(1.dp))
                    else Modifier
                )
                .clickable { onSelectParam("ISO") }
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(if (selectedParam == "ISO") accentColor else Color.White)
            )
            Text(
                text = isoLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }

        // WB readout with crisp droplet glyph (exact 1287!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(1.dp))
                .then(
                    if (selectedParam == "WB") Modifier.border(1.2.dp, Color.White, RoundedCornerShape(1.dp))
                    else Modifier
                )
                .clickable { onSelectParam("WB") }
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Icon(
                Icons.Rounded.WaterDrop,
                contentDescription = "WB",
                tint = if (selectedParam == "WB") accentColor else Color.White,
                modifier = Modifier.size(10.dp)
            )
            Text(
                text = wbLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

// === Shared tactile helper controls used across Shelf, Settings, Customizer, Photo Lab ===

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
    val bg = if (active) Color(skin.accentColor) else Color(skin.topPlateColor).lighten(0.08f)
    val fg = if (active) bg.contrastInk() else bg.contrastInk().copy(alpha = 0.92f)

    Box(
        modifier = modifier
            .height(height)
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(listOf(bg.lighten(0.14f), bg, bg.darken(0.18f)))
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (active) 0.45f else 0.22f),
                        Color.Black.copy(alpha = 0.42f)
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

@Composable
fun TactileSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    label: String,
    valueText: String,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onTick: () -> Unit = {},
    onGestureStart: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val curValueChange by rememberUpdatedState(onValueChange)
    val curTick by rememberUpdatedState(onTick)
    val curGestureStart by rememberUpdatedState(onGestureStart)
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
                        curGestureStart()
                        curValueChange(mapped)
                        curTick()
                    }
                }
                .pointerInput(valueRange) {
                    detectDragGestures(
                        onDragStart = { curGestureStart() }
                    ) { change, _ ->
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
    isIsoManual: Boolean = isManual,
    isShutterManual: Boolean = isManual,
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
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LcdCell("ISO", isoLabel, ink, isIsoManual, onIsoTap, Modifier.weight(1f))
        LcdCell("SS", shutterLabel, ink, isShutterManual, onShutterTap, Modifier.weight(1.05f))
        LcdCell("EV", evLabel, if (evLabel != "0.0") accent else ink, false, onEvTap, Modifier.weight(0.85f))
        LcdCell("WB", wbLabel, ink, !wbLabel.equals("AWB", true), onWbTap, Modifier.weight(1.05f))
        LcdCell("FOC", focusLabel, if (focusLabel != "AF") accent else ink, false, onFocusTap, Modifier.weight(0.85f))
        Column(modifier = Modifier.weight(1.05f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(modeShort, style = LcdLabelStyle, color = if (isManual) accent else ink.copy(alpha = 0.58f), maxLines = 1)
            Text(cameraCode.take(6), style = LcdValueStyle.copy(fontSize = 10.sp), color = accent, maxLines = 1)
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
                Box(modifier = Modifier.size(4.dp).clip(CircleShape).background(color))
            }
        }
        Text(value, style = LcdValueStyle, color = color, maxLines = 1, overflow = TextOverflow.Clip)
    }
}
