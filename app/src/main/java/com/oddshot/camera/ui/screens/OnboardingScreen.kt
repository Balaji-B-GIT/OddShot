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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.ui.components.CameraIllustration3D
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten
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
 * Signature (Not Boring) Camera onboarding splash:
 * Dark architectural grid + slowly drifting glowing particles + shadowed 3D camera body +
 * springy colorway picker + prominent "BUILD" button.
 */
@Composable
fun OnboardingScreen(
    selectedSkin: CameraBodySkin,
    tiltSensor: com.oddshot.camera.engine.TiltSensorEngine,
    onSelectSkin: (CameraBodySkin) -> Unit,
    onBuildClick: () -> Unit
) {
    val tilt by tiltSensor.state.collectAsState()
    val tiltX = tilt.x
    val tiltY = tilt.y
    val particles = remember {
        val rng = Random(1337)
        List(38) {
            DriftParticle(
                xFrac = rng.nextFloat(),
                startY = rng.nextFloat(),
                speed = 0.04f + rng.nextFloat() * 0.08f,
                radius = 1.6f + rng.nextFloat() * 3.2f,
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
        initialValue = -6f,
        targetValue = 6f,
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
        targetValue = if (btnPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 480f),
        label = "buildBtnScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07070A))
    ) {
        // Dark architectural grid + ambient glowing particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val step = 36.dp.toPx()
            val gridCol = Color.White.copy(alpha = 0.045f)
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
            // Radial atmospheric glow behind camera
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.19f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.42f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.5f, h * 0.42f)
            )
            // Slowly rising glowing particles
            particles.forEach { p ->
                val py = ((p.startY - time * p.speed * 0.45f) % 1f + 1f) % 1f
                val px = p.xFrac + sin(time * 0.6f + p.phase) * 0.02f
                val twinkle = 0.25f + 0.75f * ((sin(time * 1.8f + p.phase) + 1f) * 0.5f)
                drawCircle(
                    color = accent.copy(alpha = 0.55f * twinkle * (1f - kotlin.math.abs(py - 0.5f) * 1.4f).coerceIn(0f, 1f)),
                    radius = p.radius * density,
                    center = Offset(px * w, py * h)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "ODDSHOT",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = accent,
                letterSpacing = 5.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Make Photography\nFeel Real Again.",
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFFF6F4EE),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tactile 3D body • 28+ film filters • Auto or Pro flip",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.62f),
                textAlign = TextAlign.Center
            )

            // Centerpiece floating 3D Camera Illustration
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CameraIllustration3D(
                    skin = selectedSkin,
                    tiltX = tiltX,
                    tiltY = tiltY,
                    rotationDegrees = tiltX * 4f,
                    modifier = Modifier
                        .size(width = 300.dp, height = 220.dp)
                        .offset(y = floatOffset.dp)
                )
            }

            // Colorway picker carousel
            Text(
                text = "CHOOSE YOUR BODY",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.52f),
                letterSpacing = 1.6.sp
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(CameraBodySkin.PRESETS) { preset ->
                    val isSel = preset.id == selectedSkin.id
                    val cardInteraction = remember { MutableInteractionSource() }
                    val cardPressed by cardInteraction.collectIsPressedAsState()
                    val cardScale by animateFloatAsState(
                        targetValue = when {
                            cardPressed -> 0.90f
                            isSel -> 1.04f
                            else -> 0.96f
                        },
                        animationSpec = spring(dampingRatio = 0.48f, stiffness = 500f),
                        label = "cardScale"
                    )
                    Column(
                        modifier = Modifier
                            .scale(cardScale)
                            .width(96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(preset.bodyColor).darken(0.1f))
                            .border(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) Color(preset.accentColor) else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = null,
                                onClick = { onSelectSkin(preset) }
                            )
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(preset.topPlateColor)))
                            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(preset.dialColor)))
                            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(preset.shutterColor)))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = preset.name,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(preset.bodyColor).darken(0.1f).contrastInk(),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Prominent tactile Build button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .scale(btnScale)
                    .shadow(16.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(accent.lighten(0.22f), accent, accent.darken(0.16f))
                        )
                    )
                    .border(
                        width = 1.4.dp,
                        color = Color.White.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable(interactionSource = btnInteraction, indication = null, onClick = onBuildClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "BUILD MY CAMERA",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = accent.contrastInk(),
                    letterSpacing = 1.8.sp
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
