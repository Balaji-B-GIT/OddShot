package com.oddshot.camera.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.FilmCamera
import com.oddshot.camera.model.SurfaceFinish
import com.oddshot.camera.ui.theme.LcdLabelStyle
import com.oddshot.camera.ui.theme.LcdValueStyle
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.isLightSurface
import com.oddshot.camera.ui.theme.lighten
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-screen physical 3D molded camera shell matching the active CameraBodySkin's exact
 * colors AND surface finish (MATTE / LEATHER / ANODIZED / GLOSS), complete with top-plate
 * bevel seam, machined corner screws, and dynamic accelerometer specular light sweep.
 */
@Composable
fun CameraBodyChassis(
    skin: CameraBodySkin,
    tiltX: Float,
    tiltY: Float,
    topPlateHeightDp: Dp = 66.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bodyColor = Color(skin.bodyColor)
    val topPlate = Color(skin.topPlateColor)
    val gripColor = Color(skin.gripColor)
    val isLight = bodyColor.isLightSurface()

    // Precompute deterministic subtle texture seeds once so Canvas redraws stay silky 60fps
    val leatherDots = remember {
        val rng = Random(42)
        List(260) {
            Triple(rng.nextFloat(), rng.nextFloat(), 0.7f + rng.nextFloat() * 1.1f)
        }
    }
    val matteDots = remember {
        val rng = Random(77)
        List(180) {
            Offset(rng.nextFloat(), rng.nextFloat())
        }
    }

    val localDensity = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(localDensity).toFloat()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to topPlate.lighten(0.14f),
                    0.12f to topPlate,
                    0.14f to bodyColor.lighten(0.05f),
                    0.75f to bodyColor,
                    1f to bodyColor.darken(0.24f)
                )
            )
    ) {
        // Physical finish texture, molded bevels, top plate seam, corner screws & tilt sheen
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val plateY = (statusBarTopPx + (topPlateHeightDp + 16.dp).toPx()).coerceIn(58.dp.toPx(), h * 0.24f)

            // Machined top plate fascia base gradient (drawn BEFORE finish grain so top plate gets real texture!)
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(topPlate.lighten(0.16f), topPlate, topPlate.darken(0.10f))
                ),
                topLeft = Offset.Zero,
                size = Size(w, plateY)
            )

            // Bottom subtle ergonomic grip fascia panel
            val gripTop = h * 0.74f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(gripColor.copy(alpha = 0.0f), gripColor.copy(alpha = 0.55f), gripColor.copy(alpha = 0.78f))
                ),
                topLeft = Offset(0f, gripTop),
                size = Size(w, h - gripTop)
            )

            // Surface finish procedural craft across ENTIRE camera chassis
            when (skin.finish) {
                SurfaceFinish.LEATHER -> {
                    val dotColor = if (isLight) Color.Black.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.036f)
                    val hiColor = if (isLight) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.18f)
                    leatherDots.forEach { (fx, fy, rad) ->
                        val cx = fx * w
                        val cy = plateY + fy * (h - plateY)
                        drawCircle(dotColor, radius = rad * density * 1.4f, center = Offset(cx, cy))
                        drawCircle(hiColor, radius = rad * density * 0.9f, center = Offset(cx + 1.5f, cy + 1.5f))
                    }
                    // Classic stitched horizontal seam near bottom grip
                    val stitchY = h - 18.dp.toPx()
                    var sx = 24.dp.toPx()
                    while (sx < w - 24.dp.toPx()) {
                        drawLine(
                            color = (if (isLight) Color.Black else Color.White).copy(alpha = 0.12f),
                            start = Offset(sx, stitchY),
                            end = Offset(sx + 6.dp.toPx(), stitchY),
                            strokeWidth = 1.6f
                        )
                        sx += 11.dp.toPx()
                    }
                }
                SurfaceFinish.ANODIZED -> {
                    // Whisper-fine horizontal brushed aluminum grain lines across top plate & body
                    val lineCol = if (isLight) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.028f)
                    val darkCol = Color.Black.copy(alpha = 0.032f)
                    var y = 0f
                    var i = 0
                    while (y < h) {
                        drawLine(if (i % 2 == 0) lineCol else darkCol, Offset(0f, y), Offset(w, y), strokeWidth = 1.1f)
                        y += 3.5.dp.toPx()
                        i++
                    }
                }
                SurfaceFinish.GLOSS -> {
                    val shift = tiltX * w * 0.18f
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent),
                            start = Offset(w * 0.1f + shift, 0f),
                            end = Offset(w * 0.65f + shift, h * 0.85f)
                        ),
                        start = Offset(w * 0.08f + shift, 0f),
                        end = Offset(w * 0.68f + shift, h * 0.85f),
                        strokeWidth = 42.dp.toPx()
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.07f),
                        start = Offset(w * 0.25f + shift, 0f),
                        end = Offset(w * 0.82f + shift, h * 0.78f),
                        strokeWidth = 10.dp.toPx()
                    )
                }
                SurfaceFinish.MATTE -> {
                    val mCol = if (isLight) Color.Black.copy(alpha = 0.028f) else Color.White.copy(alpha = 0.024f)
                    matteDots.forEach { p ->
                        drawCircle(mCol, radius = 0.9.dp.toPx(), center = Offset(p.x * w, p.y * h))
                    }
                }
            }

            // Crisp physical bevel seam separating top plate & main body shell
            drawLine(
                color = Color.Black.copy(alpha = if (isLight) 0.20f else 0.55f),
                start = Offset(0f, plateY),
                end = Offset(w, plateY),
                strokeWidth = 2.2.dp.toPx()
            )
            drawLine(
                color = Color.White.copy(alpha = if (isLight) 0.55f else 0.18f),
                start = Offset(0f, plateY + 1.8.dp.toPx()),
                end = Offset(w, plateY + 1.8.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )

            // Subtle outer chassis edge bevel frame
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isLight) 0.55f else 0.22f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.38f)
                    )
                ),
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                cornerRadius = CornerRadius(12.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )

            // Four tiny machined corner hardware screws
            val screwR = 3.6.dp.toPx()
            val screwPositions = listOf(
                Offset(12.dp.toPx(), plateY + 14.dp.toPx()),
                Offset(w - 12.dp.toPx(), plateY + 14.dp.toPx()),
                Offset(12.dp.toPx(), h - 18.dp.toPx()),
                Offset(w - 12.dp.toPx(), h - 18.dp.toPx())
            )
            val screwBase = if (isLight) Color(0xFF8C8880) else Color(0xFF56555E)
            screwPositions.forEachIndexed { idx, c ->
                drawCircle(Color.Black.copy(alpha = 0.32f), radius = screwR + 0.8f, center = c + Offset(0f, 0.8f))
                drawCircle(
                    brush = Brush.linearGradient(
                        listOf(screwBase.lighten(0.35f), screwBase.darken(0.35f)),
                        start = c - Offset(screwR, screwR),
                        end = c + Offset(screwR, screwR)
                    ),
                    radius = screwR,
                    center = c
                )
                val angle = (idx * 0.7f + 0.45f)
                val dx = cos(angle) * screwR * 0.65f
                val dy = sin(angle) * screwR * 0.65f
                drawLine(
                    color = Color.Black.copy(alpha = 0.55f),
                    start = Offset(c.x - dx, c.y - dy),
                    end = Offset(c.x + dx, c.y + dy),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Dynamic tilt specular light sweep gliding across the whole camera body
            val specAlpha = when (skin.finish) {
                SurfaceFinish.GLOSS -> 0.16f
                SurfaceFinish.ANODIZED -> 0.12f
                SurfaceFinish.MATTE -> 0.08f
                SurfaceFinish.LEATHER -> 0.07f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = specAlpha), Color.Transparent),
                    center = Offset(w * (0.5f + tiltX * 0.38f), h * (0.28f + tiltY * 0.25f)),
                    radius = maxOf(w, h) * 0.72f
                ),
                radius = maxOf(w, h) * 0.72f,
                center = Offset(w * (0.5f + tiltX * 0.38f), h * (0.28f + tiltY * 0.25f))
            )
        }

        content()
    }
}

/**
 * Chunky raised anodized 3D push-button puck (used on top plate & bottom deck).
 */
@Composable
fun HardwareRoundPuck(
    skin: CameraBodySkin,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    highlightColor: Color? = null,
    isActive: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 560f),
        label = "puckScale"
    )
    val plateColor = Color(skin.topPlateColor)
    val base = when {
        isActive && highlightColor != null -> highlightColor
        isActive -> Color(skin.accentColor)
        else -> if (plateColor.isLightSurface()) plateColor.lighten(0.14f) else plateColor.lighten(0.14f)
    }
    val topRim = if (base.isLightSurface()) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.52f)
    val botRim = if (base.isLightSurface()) Color.Black.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .shadow(elevation = if (pressed) 1.dp else 5.dp, shape = CircleShape)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(base.lighten(0.22f), base, base.darken(0.20f))
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(listOf(topRim, botRim)),
                shape = CircleShape
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Authentic Leica/Contax-inspired circular recessed analog 35mm frame counter window.
 */
@Composable
fun AnalogFrameCounter(
    frameNumber: Int,
    skin: CameraBodySkin,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(skin.accentColor)
    val display = String.format("%02dA", frameNumber.coerceIn(1, 36))

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.85f), Color(0xFF17161B))
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.9f), Color.White.copy(alpha = 0.25f))
                ),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = "ODDSHOT",
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.86f),
            letterSpacing = 1.2.sp,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(10.dp)
                .background(Color.White.copy(alpha = 0.18f))
        )
        Text(
            text = display,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            color = accent,
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
    }
}

/**
 * Hero (Not Boring) Camera 3D curved horizontal Style Drum Dial!
 * Drag anywhere left/right to physically spin through Dazz Cam film stocks with
 * perspective neighbor previews, knurled drum ribs, color dot, and friendly vibe label.
 * Tap the center card to open the full Filters Shelf!
 */
@Composable
fun StyleFilmDrumDial(
    skin: CameraBodySkin,
    cameras: List<FilmCamera>,
    activeCamera: FilmCamera,
    onStep: (Int) -> Unit,
    onOpenShelf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curOnStep by rememberUpdatedState(onStep)
    val dialColor = Color(skin.dialColor)
    val dialInk = dialColor.contrastInk()
    var scrollPhase by remember { mutableFloatStateOf(0f) }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val stepThresholdPx = 56f

    val idx = cameras.indexOfFirst { it.id == activeCamera.id }.coerceAtLeast(0)
    val prevCam = if (cameras.size > 1) cameras[(idx - 1 + cameras.size) % cameras.size] else activeCamera
    val nextCam = if (cameras.size > 1) cameras[(idx + 1) % cameras.size] else activeCamera

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .shadow(elevation = 6.dp, shape = RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        dialColor.darken(0.45f),
                        dialColor.darken(0.14f),
                        dialColor.lighten(0.16f),
                        dialColor.darken(0.14f),
                        dialColor.darken(0.45f)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.48f), Color.Black.copy(alpha = 0.55f))
                ),
                shape = RoundedCornerShape(18.dp)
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
        // Tactile ribbed cylinder knurling + top/bottom cylinder curvature sheen
        Canvas(modifier = Modifier.matchParentSize()) {
            val spacing = 13.dp.toPx()
            val offset = ((scrollPhase % spacing) + spacing) % spacing
            var x = offset - spacing
            while (x < size.width + spacing) {
                val dist = kotlin.math.abs(x - size.width * 0.5f) / (size.width * 0.5f)
                val alpha = (1f - dist * 0.55f).coerceIn(0.15f, 0.85f)
                drawLine(
                    color = Color.Black.copy(alpha = 0.24f * alpha),
                    start = Offset(x, 3.dp.toPx()),
                    end = Offset(x, size.height - 3.dp.toPx()),
                    strokeWidth = 1.6.dp.toPx()
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.20f * alpha),
                    start = Offset(x + 1.8.dp.toPx(), 4.dp.toPx()),
                    end = Offset(x + 1.8.dp.toPx(), size.height - 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
                x += spacing
            }

            // Glossy horizontal cylindrical highlight along upper third
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.22f),
                    0.35f to Color.Transparent,
                    0.75f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.28f)
                )
            )
            // Center notch arrow pointer
            val cx = size.width * 0.5f
            drawRoundRect(
                color = Color(activeCamera.accentHex),
                topLeft = Offset(cx - 2.5.dp.toPx(), 0f),
                size = Size(5.dp.toPx(), 7.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left peeking film neighbor
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier
                    .weight(0.75f)
                    .alpha(0.68f)
                    .clickable { curOnStep(-1) }
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = "‹ ${prevCam.name}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = dialInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = prevCam.code,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = dialInk.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }

            // Active centered 3D film window pill — tap to open full Shelf!
            Row(
                modifier = Modifier
                    .weight(1.35f)
                    .shadow(4.dp, RoundedCornerShape(13.dp))
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xF015141A), Color(0xF80B0A0F))
                        )
                    )
                    .border(
                        width = 1.4.dp,
                        color = Color(activeCamera.accentHex).copy(alpha = 0.85f),
                        shape = RoundedCornerShape(13.dp)
                    )
                    .clickable(onClick = onOpenShelf)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(activeCamera.accentHex))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                )
                Spacer(Modifier.width(7.dp))
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = activeCamera.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (activeCamera.isVideoCamera) "VIDEO • SWIPE FOR PHOTO" else activeCamera.vibeLabel,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(activeCamera.accentHex),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right peeking film neighbor
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .weight(0.75f)
                    .alpha(0.68f)
                    .clickable { curOnStep(1) }
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = "${nextCam.name} ›",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = dialInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nextCam.code,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = dialInk.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Signature (Not Boring) Camera physical A ↔ M mechanical toggle lever switch!
 * Auto mode keeps shooting playful & clutter-free; flipping to M smoothly slides open Pro controls.
 */
@Composable
fun MechanicalProSwitch(
    isProMode: Boolean,
    skin: CameraBodySkin,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(skin.accentColor)
    val trackColor by animateColorAsState(
        targetValue = if (isProMode) accent.darken(0.28f) else Color(0xFF141318),
        label = "proTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (isProMode) 24.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.48f, stiffness = 460f),
        label = "proThumb"
    )
    val labelInk = Color(skin.bodyColor).contrastInk()

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            )
    ) {
        Box(
            modifier = Modifier
                .width(58.dp)
                .height(34.dp)
                .shadow(4.dp, RoundedCornerShape(17.dp))
                .clip(RoundedCornerShape(17.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(trackColor.darken(0.35f), trackColor, trackColor.lighten(0.10f))
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.8f), Color.White.copy(alpha = 0.25f))
                    ),
                    shape = RoundedCornerShape(17.dp)
                )
                .padding(3.dp)
        ) {
            // Engraved A and M indicators inside recessed groove
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "A",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = if (!isProMode) 0.1f else 0.7f)
                )
                Text(
                    text = "M",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White.copy(alpha = if (isProMode) 0.1f else 0.6f)
                )
            }

            // Sliding domed anodized lever cap
            val capColor = if (isProMode) accent else Color(skin.topPlateColor).lighten(0.28f)
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(28.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(capColor.lighten(0.35f), capColor, capColor.darken(0.24f)),
                            center = Offset(22f, 16f),
                            radius = 52f
                        )
                    )
                    .border(
                        width = 1.2.dp,
                        color = Color.White.copy(alpha = 0.60f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isProMode) "M" else "A",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = capColor.contrastInk()
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (isProMode) "PRO ON" else "AUTO",
            fontFamily = FontFamily.Monospace,
            fontSize = 8.sp,
            fontWeight = FontWeight.Black,
            color = if (isProMode) accent else labelInk.copy(alpha = 0.78f),
            letterSpacing = 0.5.sp,
            maxLines = 1
        )
    }
}

/**
 * Playful slightly-tilted physical Polaroid instant print preview card for the Gallery button.
 */
@Composable
fun PolaroidGalleryPuck(
    thumb: Bitmap?,
    tiltX: Float,
    freshPulse: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var bounce by remember { mutableStateOf(false) }
    LaunchedEffect(freshPulse) {
        if (freshPulse > 0) {
            bounce = true
            kotlinx.coroutines.delay(220)
            bounce = false
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (bounce) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 420f),
        label = "polaroidBounce"
    )
    val rot = -4.0f + tiltX * 3.5f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .scale(scale)
            .rotate(rot)
            .width(42.dp)
            .height(48.dp)
            .shadow(6.dp, RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFF7F4EC))
            .border(0.8.dp, Color.Black.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF1A1920)),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = "Gallery",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Rounded.PhotoLibrary,
                    contentDescription = "Gallery",
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Recessed dark OLED LCD telemetry strip (shown cleanly when the user flips A → M Pro mode).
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
        LcdCell("ISO", isoLabel, ink, isIsoManual, onIsoTap, Modifier.weight(1f))
        LcdDivider(ink)
        LcdCell("SS", shutterLabel, ink, isShutterManual, onShutterTap, Modifier.weight(1.05f))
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
 * Giant coin-sized 3D domed shutter plunger surrounded by a rotatable knurled Shutter/EV Wheel.
 */
@Composable
fun ShutterButtonWithWheel(
    skin: CameraBodySkin,
    isVideoMode: Boolean,
    isRecording: Boolean,
    wheelValueLabel: String,
    showWheelLabel: Boolean,
    tiltX: Float,
    tiltY: Float,
    onShutterClick: () -> Unit,
    onWheelStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val curWheelStep by rememberUpdatedState(onWheelStep)
    val density = LocalDensity.current
    val plungerSize = 70.dp
    val plungerPx = with(density) { plungerSize.toPx() }

    val shutterColor = if (isVideoMode) Color(0xFFFF3B30) else Color(skin.shutterColor)
    val ringColor = Color(skin.lensRingColor)
    val accentColor = Color(skin.accentColor)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.89f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 560f),
        label = "shutterScale"
    )
    var wheelAngle by remember { mutableFloatStateOf(0f) }
    var lastAngle by remember { mutableFloatStateOf(0f) }
    var angleAccum by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier.size(102.dp),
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
            val r = size.minDimension * 0.485f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            // Cast collar shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.52f),
                radius = r + 3.5f,
                center = center + Offset(0f, 4.5f)
            )
            // Brushed machined metallic wheel collar
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        ringColor.lighten(0.32f),
                        ringColor.darken(0.32f),
                        ringColor.lighten(0.22f),
                        ringColor.darken(0.42f),
                        ringColor.lighten(0.32f)
                    ),
                    center = center
                ),
                radius = r,
                center = center
            )
            // Outer rim highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = r - 1f,
                center = center,
                style = Stroke(width = 1.5f)
            )
            val notches = 28
            for (i in 0 until notches) {
                val deg = (360f / notches) * i + wheelAngle
                val rad = Math.toRadians(deg.toDouble())
                val p1 = Offset(center.x + cos(rad).toFloat() * (r * 0.80f), center.y + sin(rad).toFloat() * (r * 0.80f))
                val p2 = Offset(center.x + cos(rad).toFloat() * (r * 0.96f), center.y + sin(rad).toFloat() * (r * 0.96f))
                drawLine(
                    color = if (i == 0) accentColor else Color.Black.copy(alpha = 0.42f),
                    start = p1,
                    end = p2,
                    strokeWidth = if (i == 0) 5f else 2.2f,
                    cap = StrokeCap.Round
                )
            }
            // Deep dark well around domed shutter plunger
            drawCircle(
                color = Color(0xFF0A0A0D),
                radius = r * 0.77f,
                center = center
            )
        }

        // Giant coin-sized domed shutter button
        Box(
            modifier = Modifier
                .size(plungerSize)
                .scale(buttonScale)
                .shadow(elevation = if (pressed) 2.dp else 12.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            shutterColor.lighten(0.36f),
                            shutterColor,
                            shutterColor.darken(0.30f)
                        ),
                        center = Offset(
                            x = plungerPx * (0.44f + tiltX * 0.22f),
                            y = plungerPx * (0.34f + tiltY * 0.20f)
                        ),
                        radius = plungerPx * 0.78f
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.65f), Color.Black.copy(alpha = 0.40f))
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
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                )
            } else {
                // Machined concentric shutter groove rings
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.Black.copy(alpha = 0.14f), CircleShape)
                )
                if (isVideoMode) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.94f))
                    )
                }
            }
        }

        if (showWheelLabel && wheelValueLabel.isNotEmpty() && !isRecording) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-8).dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xEE0B0B0F))
                    .border(0.9.dp, accentColor.copy(alpha = 0.72f), RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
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
    val bg = if (active) Color(skin.accentColor) else Color(skin.topPlateColor).lighten(0.08f)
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
                        Color.White.copy(alpha = if (active) 0.45f else 0.24f),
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
