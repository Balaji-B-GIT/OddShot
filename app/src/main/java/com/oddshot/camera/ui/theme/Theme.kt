package com.oddshot.camera.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.CameraBodySkin

val LocalCameraSkin = staticCompositionLocalOf { CameraBodySkin.PRESETS.first() }

fun Long.toComposeColor(): Color = Color((this.toULong() and 0xFFFFFFFFUL) or 0xFF000000UL)

fun Color.lighten(amount: Float): Color = Color(
    red = (red + (1f - red) * amount).coerceIn(0f, 1f),
    green = (green + (1f - green) * amount).coerceIn(0f, 1f),
    blue = (blue + (1f - blue) * amount).coerceIn(0f, 1f),
    alpha = alpha
)

fun Color.darken(amount: Float): Color = Color(
    red = (red * (1f - amount)).coerceIn(0f, 1f),
    green = (green * (1f - amount)).coerceIn(0f, 1f),
    blue = (blue * (1f - amount)).coerceIn(0f, 1f),
    alpha = alpha
)

fun Color.contrastInk(): Color {
    val l = luminance()
    val darkContrast = (l + 0.05f) / (Color(0xFF141317).luminance() + 0.05f)
    val lightContrast = (Color(0xFFF6F4EF).luminance() + 0.05f) / (l + 0.05f)
    return if (darkContrast >= lightContrast) Color(0xFF141317) else Color(0xFFF6F4EF)
}

fun Color.isLightSurface(): Boolean = luminance() > 0.36f

fun isLightColor(argb: Long): Boolean = Color(argb).isLightSurface()

val OddShotMono = FontFamily.Monospace

val LcdLabelStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 8.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.6.sp
)

val LcdValueStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.2.sp,
    fontFeatureSettings = "tnum"
)

private val OddShotTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 32.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.8).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun OddShotTheme(
    skin: CameraBodySkin,
    content: @Composable () -> Unit
) {
    // Keep Material3 dark surface/onSurface high-contrast so dialogs, text fields,
    // and sheets stay crisp even when light body skins (Retro Cream / Titanium) are active.
    val scheme = darkColorScheme(
        primary = Color(skin.accentColor),
        onPrimary = Color(skin.accentColor).contrastInk(),
        secondary = Color(skin.dialColor),
        background = Color(0xFF09090C),
        surface = Color(0xFF16151D),
        onSurface = Color(0xFFF6F4EF),
        surfaceVariant = Color(0xFF23222C),
        onSurfaceVariant = Color(0xFFC8C5BF)
    )

    CompositionLocalProvider(LocalCameraSkin provides skin) {
        MaterialTheme(
            colorScheme = scheme,
            typography = OddShotTypography,
            content = content
        )
    }
}
