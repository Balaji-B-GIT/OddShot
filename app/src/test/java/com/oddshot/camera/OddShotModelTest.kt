package com.oddshot.camera

import com.oddshot.camera.model.*
import com.oddshot.camera.util.ExifHelper
import org.junit.Assert.*
import org.junit.Test

class OddShotModelTest {

    @Test
    fun cameraCatalogContains30PhotoFirstCamerasWithVibeLabels() {
        val all = FilmCameraCatalog.ALL
        assertEquals(30, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(28, FilmCameraCatalog.PHOTO_CAMERAS.size)
        assertEquals(2, FilmCameraCatalog.VIDEO_CAMERAS.size)
        // Photo cameras must come first so OddShot stays photo-first
        assertTrue(all.take(28).none { it.isVideoCamera })
        assertTrue(all.all { it.vibeLabel.isNotBlank() })
        assertTrue(all.any { it.isVideoCamera })
        assertTrue(all.any { it.isMonochrome })
        assertTrue(all.any { it.defaultBorder == BorderStyle.POLAROID_SQUARE })
        assertTrue(all.any { it.defaultBorder == BorderStyle.FILM_35MM })
        // Simple Auto mode must be the default for normal users
        assertFalse(AppPreferences().proModeEnabled)
    }

    @Test
    fun fragmentShaderUsesHighPrecisionAndNoHarshScratchLines() {
        val frag = com.oddshot.camera.engine.FilmShaderEngine.FRAGMENT_SHADER_OES
        assertTrue(frag.contains("precision highp float;"))
        assertTrue(frag.contains("gl_FragCoord.xy"))
        assertTrue(frag.contains("grainHash("))
        assertFalse(frag.contains("scratchX < 0.0018"))
        assertFalse(frag.contains("smoothstep(1.03, 0.94"))
        assertFalse(frag.contains("smoothstep(0.92, 0.24"))
        assertFalse(frag.contains("smoothstep(0.85, 0.0"))
        assertFalse(frag.contains("smoothstep(0.75, 0.0"))
        assertFalse(frag.contains("smoothstep(0.32, 0.05"))
        val stillCam = FilmCameraCatalog.byId("cpm35")
        val u = com.oddshot.camera.engine.FilmShaderUniforms.fromCamera(stillCam, null)
        assertEquals(0f, u.scanlines, 0.0001f)
        assertEquals(0f, u.gateWeave, 0.0001f)
    }

    @Test
    fun editRecipeJsonRoundTripIncludesNewFieldsAndZeroLeakSentinel() {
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
            lightLeak = 0.0f, // Explicitly disabled — must round-trip as 0f, NOT -1f!
            leakSeed = 7,
            dustScratches = 0.45f,
            removeGrain = true,
            flashGelColor = 0xFFFFB347L,
            rotationDegrees = -3.5f,
            quarterTurns = 1,
            borderStyle = BorderStyle.POLAROID_WIDE,
            dateStampFormat = DateStampFormat.CLASSIC_YYMMDD,
            lensType = LensType.PRISM,
            cropRatio = AspectRatio.RATIO_3_2,
            frameNumber = 19
        )
        val restored = EditRecipe.fromJson(original.toJson())
        assertEquals(original, restored)
        assertEquals(0.0f, restored.lightLeak, 0.0001f)
        assertEquals(19, restored.frameNumber)
        assertTrue(restored.removeGrain)
    }

    @Test
    fun exposurePriorityModesWorkProperly() {
        val auto = ManualControlsState(exposureMode = ExposureMode.AUTO)
        assertFalse(auto.isManualMode)
        assertFalse(auto.isIsoManual)
        assertFalse(auto.isShutterManual)

        val shutterP = ManualControlsState(
            exposureMode = ExposureMode.SHUTTER_PRIORITY,
            shutterSpeedNs = 4_000_000L
        )
        assertTrue(shutterP.isManualMode)
        assertTrue(shutterP.isShutterManual)
        assertFalse(shutterP.isIsoManual)
        assertEquals("1/250", shutterP.formatShutter())

        val isoP = ManualControlsState(
            exposureMode = ExposureMode.ISO_PRIORITY,
            iso = 800
        )
        assertTrue(isoP.isManualMode)
        assertTrue(isoP.isIsoManual)
        assertFalse(isoP.isShutterManual)
        assertEquals("800", isoP.formatIso())

        val manual = ManualControlsState(
            exposureMode = ExposureMode.MANUAL,
            iso = 400,
            shutterSpeedNs = 4_000_000L,
            isWbAuto = false,
            whiteBalanceKelvin = 5200,
            evCompensation = 0.5f,
            isFocusManual = true,
            focusDistance = 0.0f
        )
        assertEquals("400", manual.formatIso())
        assertEquals("1/250", manual.formatShutter())
        assertEquals("5200K", manual.formatWb())
        assertEquals("+0.5", manual.formatEv())
        assertEquals("∞", manual.formatFocus())
    }

    @Test
    fun aspectRatioRespectsOrientationAndXpanIsWide() {
        assertEquals(4f / 3f, AspectRatio.RATIO_4_3.ratioForImage(4000, 3000), 0.001f)
        assertEquals(3f / 4f, AspectRatio.RATIO_4_3.ratioForImage(3000, 4000), 0.001f)
        assertEquals(1f, AspectRatio.RATIO_1_1.ratioForImage(4000, 3000), 0.001f)
        // XPAN must always be wide panoramic (never vertical 24/65 strip!)
        assertTrue(AspectRatio.RATIO_XPAN.previewRatio > 2.5f)
        assertTrue(AspectRatio.RATIO_XPAN.ratioForImage(3000, 4000) > 2.5f)
        assertTrue(AspectRatio.RATIO_XPAN.ratioForImage(4000, 3000) > 2.5f)
    }

    @Test
    fun exifHelperFormatsFractionsAndParsesDates() {
        assertEquals("1/250", ExifHelper.formatExposureFraction(1.0 / 250.0))
        assertEquals("10/10", ExifHelper.formatExposureFraction(1.0))
        assertEquals("0/1", ExifHelper.formatExposureFraction(0.0))
        assertNotNull(ExifHelper.parseExifDateMs("2026:12:25 08:30:00"))
        assertNull(ExifHelper.parseExifDateMs("not-a-date"))
        assertEquals(90, ExifHelper.rotationDegreesFromExif(androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(270, ExifHelper.rotationDegreesFromExif(androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270))
    }

    @Test
    fun skinCustomizerUpdatesPartsAndRejectsBadShareCode() {
        val base = CameraBodySkin.PRESETS.first()
        val updated = base.withColor(CustomizablePart.SHUTTER, 0xFF00FFAA)
            .withColor(CustomizablePart.DIALS, 0xFF112233)
        assertEquals(0xFF00FFAA, updated.shutterColor)
        assertEquals(0xFF112233, updated.dialColor)
        assertEquals(base.bodyColor, updated.bodyColor)
        assertNull(CameraBodySkin.fromShareCode("ODDSHOT:!!!invalid-base64!!!"))
    }
}
