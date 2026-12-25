package com.oddshot.camera

import com.oddshot.camera.model.*
import org.junit.Assert.*
import org.junit.Test

class OddShotModelTest {

    @Test
    fun cameraCatalogContains18DistinctCamerasIncludingVideo() {
        val all = FilmCameraCatalog.ALL
        assertEquals(18, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.any { it.isVideoCamera })
        assertTrue(all.any { it.isMonochrome })
        assertTrue(all.any { it.defaultBorder == BorderStyle.POLAROID_SQUARE })
        assertTrue(all.any { it.defaultBorder == BorderStyle.FILM_35MM })
    }

    @Test
    fun editRecipeJsonRoundTrip() {
        val original = EditRecipe(
            filmCameraId = "fxn_r",
            profileId = "fxn2",
            lutId = "lut_123",
            lutIntensity = 0.72f,
            filmIntensity = 0.85f,
            exposure = 0.4f,
            hdrRecovery = 0.5f,
            contrast = 0.15f,
            saturation = -0.1f,
            temperature = 0.2f,
            tint = -0.05f,
            grain = 0.22f,
            halation = 0.18f,
            fade = 0.08f,
            vignette = 0.30f,
            sharpen = 0.12f,
            lightLeak = 0.15f,
            rotationDegrees = -3.5f,
            quarterTurns = 1,
            borderStyle = BorderStyle.POLAROID_WIDE,
            dateStampFormat = DateStampFormat.CLASSIC_YYMMDD,
            lensType = LensType.PRISM,
            cropRatio = AspectRatio.RATIO_3_2
        )
        val restored = EditRecipe.fromJson(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun manualControlsFormattingIsAccurate() {
        val mc = ManualControlsState(
            isManualMode = true,
            isIsoAuto = false,
            iso = 400,
            isShutterAuto = false,
            shutterSpeedNs = 4_000_000L, // 1/250
            isWbAuto = false,
            whiteBalanceKelvin = 5200,
            evCompensation = 0.5f,
            isFocusManual = true,
            focusDistance = 0.0f
        )
        assertEquals("400", mc.formatIso())
        assertEquals("1/250", mc.formatShutter())
        assertEquals("5200K", mc.formatWb())
        assertEquals("+0.5", mc.formatEv())
        assertEquals("∞", mc.formatFocus())
    }

    @Test
    fun skinCustomizerUpdatesPartsProperly() {
        val base = CameraBodySkin.PRESETS.first()
        val updated = base.withColor(CustomizablePart.SHUTTER, 0xFF00FFAA)
            .withColor(CustomizablePart.DIALS, 0xFF112233)
        assertEquals(0xFF00FFAA, updated.shutterColor)
        assertEquals(0xFF112233, updated.dialColor)
        assertEquals(base.bodyColor, updated.bodyColor)
    }
}
