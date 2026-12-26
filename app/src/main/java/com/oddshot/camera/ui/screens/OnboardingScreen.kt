package com.oddshot.camera.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.engine.TiltSensorEngine
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.ui.components.CameraIllustration3D
import com.oddshot.camera.ui.theme.contrastInk
import kotlin.math.sin
import kotlin.random.Random

private data class DriftParticle(
    val xFrac: Float,
    val startY: Float,
    val speed: Float,
    val radius: Float,
    val phase: Float
)

/**
 * 1:1 (Not Boring) Camera onboarding matching reference screenshots 1281 & 1282:
 * Dark architectural grid + slowly drifting glowing particles + clean bold headline
 * ("Let's build a camera") + orange checkmark feature highlights + floating 3D camera +
 * springy colorway pills + signature pure-white rounded pill "Build" button.
 */
@Composable
fun OnboardingScreen(
    selectedSkin: CameraBodySkin,
    tiltSensor: TiltSensorEngine,
    onSelectSkin: (CameraBodySkin) -> Unit,
    onBuildClick: () -> Unit
) {
    val tilt by tiltSensor.state.collectAsState()
    val particles = remember {
        val rng = Random(1337)
        List(36) {
            DriftParticle(
                xFrac = rng.nextFloat(),
                startY = rng.nextFloat(),
                speed = 0.035f + rng.nextFloat() * 0.065f,
                radius = 1.4f + rng.nextFloat() * 2.6f,
                phase = rng.nextFloat() * 6.28f
            )
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "onboarding")
    val time by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 100_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particleTime"
    )
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )

    val accent = Color(selectedSkin.accentColor)
    val btnInteraction = remember { MutableInteractionSource() }
    val btnPressed by btnInteraction.collectIsPressedAsState()
    val btnScale by animateFloatAsState(
        targetValue = if (btnPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 480f),
        label = "buildBtnScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060608))
    ) {
        // Dark workbench architectural grid + drifting ambient dust particles (exact 1281/1282!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val step = 34.dp.toPx()
            val gridCol = Color.White.copy(alpha = 0.055f)
            var x = 0f
            while (x < w) {
                drawLine(gridCol, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < h) {
                drawLine(gridCol, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.42f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.5f, h * 0.42f)
            )
            // Fade bottom smoothly into pure black like 1282
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.35f to Color.Transparent,
                    0.75f to Color.Black.copy(alpha = 0.65f),
                    1f to Color.Black.copy(alpha = 0.94f)
                )
            )
            particles.forEach { p ->
                val py = ((p.startY - time * p.speed * 0.42f) % 1f + 1f) % 1f
                val px = p.xFrac + sin(time * 0.5f + p.phase) * 0.018f
                val twinkle = 0.2f + 0.8f * ((sin(time * 1.6f + p.phase) + 1f) * 0.5f)
                drawCircle(
                    color = accent.copy(alpha = 0.52f * twinkle * (1f - kotlin.math.abs(py - 0.45f) * 1.3f).coerceIn(0f, 1f)),
                    radius = p.radius * density,
                    center = Offset(px * w, py * h)
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .navigationBarsPadding()
        ) {
            val minH = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minH)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = "Let's build\na camera",
                        fontSize = 36.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        letterSpacing = (-0.8).sp
                    )
                }

                // Centerpiece floating 3D Camera Illustration
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = (minH * 0.44f).coerceAtLeast(180.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    CameraIllustration3D(
                        skin = selectedSkin,
                        tiltX = tilt.x,
                        tiltY = tilt.y,
                        rotationDegrees = tilt.x * 5f - 8f,
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .aspectRatio(1.4f)
                            .offset(y = floatOffset.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Signature orange checkmark list (exact 1281 visual!)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "Tactile 3D dials & haptics",
                            "28+ Dazz film filters & LUTs",
                            "100% private & on-device"
                        ).forEach { label ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFFA600)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(13.dp))
                                }
                                Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }

                    // Springy colorway picker row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(CameraBodySkin.PRESETS, key = { it.id }) { preset ->
                        val isSel = preset.id == selectedSkin.id
                        val cardInteraction = remember { MutableInteractionSource() }
                        val cardPressed by cardInteraction.collectIsPressedAsState()
                        val cardScale by animateFloatAsState(
                            targetValue = when {
                                cardPressed -> 0.90f
                                isSel -> 1.04f
                                else -> 0.96f
                            },
                            animationSpec = spring(dampingRatio = 0.46f, stiffness = 500f),
                            label = "cardScale"
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .scale(cardScale)
                                .clip(RoundedCornerShape(50))
                                .background(Color(preset.bodyColor))
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) Color.White else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable(interactionSource = cardInteraction, indication = null) { onSelectSkin(preset) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(preset.dialColor)))
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(preset.accentColor)))
                            Text(
                                text = preset.name,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(preset.bodyColor).contrastInk(),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Signature pure white rounded pill "Build" button (exact 1282!)
                Box(
                    modifier = Modifier
                        .widthIn(min = 168.dp, max = 220.dp)
                        .height(54.dp)
                        .scale(btnScale)
                        .shadow(14.dp, RoundedCornerShape(50))
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable(interactionSource = btnInteraction, indication = null, onClick = onBuildClick),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Build",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0A0A0D)
                    )
                }
            }
        }
    }
}
}
