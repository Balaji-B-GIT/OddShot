package com.oddshot.camera.model

import android.net.Uri
import com.oddshot.camera.util.ExifHelper
import org.json.JSONObject

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    DOUBLE_EXP("2X EXP"),
    HALF_FRAME("½ FRAME")
}

enum class ExposureMode(val shortLabel: String, val label: String) {
    AUTO("A", "Auto"),
    SHUTTER_PRIORITY("S", "Shutter Priority"),
    ISO_PRIORITY("I", "ISO Priority"),
    MANUAL("M", "Manual")
}

enum class ProcessingMode(val label: String, val subtitle: String) {
    SUPER_RAW("SuperRAW", "Natural filmic tones, subtle grain, zero AI sharpening"),
    BASIC("Basic", "WYSIWYG instant film capture matching live preview"),
    RAW_PLUS_JPG("RAW+JPG", "Saves DNG digital negative + styled JPEG")
}

enum class HdrLevel(val label: String, val amount: Float) {
    OFF("Off", 0f),
    LOW("Low", 0.25f),
    MEDIUM("Med", 0.50f),
    HIGH("High", 0.80f)
}

enum class AspectRatio(val label: String, val portraitRatio: Float, val landscapeRatio: Float) {
    RATIO_4_3("4:3", 3f / 4f, 4f / 3f),
    RATIO_3_2("3:2", 2f / 3f, 3f / 2f),
    RATIO_16_9("16:9", 9f / 16f, 16f / 9f),
    RATIO_1_1("1:1", 1f, 1f),
    RATIO_XPAN("XPAN", 65f / 24f, 65f / 24f); // Always wide panoramic frame in viewfinder

    /** Returns width/height crop ratio respecting image orientation (except XPAN which stays wide). */
    fun ratioForImage(width: Int, height: Int): Float = when {
        this == RATIO_XPAN -> landscapeRatio
        this == RATIO_1_1 -> 1f
        width >= height -> landscapeRatio
        else -> portraitRatio
    }

    /** Preview width/height ratio inside portrait viewfinder frame. */
    val previewRatio: Float
        get() = if (this == RATIO_XPAN) landscapeRatio else portraitRatio
}

enum class GridType(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    GOLDEN("Phi"),
    CENTER("Cross"),
    DIAGONAL("Diag")
}

enum class DateStampFormat(val label: String) {
    OFF("Off"),
    CLASSIC_YYMMDD("'YY MM DD"),
    DOT_DATE("YY.MM.DD"),
    US_SHORT("MM DD 'YY"),
    YEAR_FULL("YYYY MM DD");

    fun previewLabel(timestampMs: Long = System.currentTimeMillis()): String =
        if (this == OFF) "Off" else ExifHelper.formatDateStamp(this, timestampMs)
}

enum class DateStampSource(val label: String) {
    CAPTURE_TIME("Capture Date"),
    CURRENT_TIME("Today")
}

enum class FlashMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("LED")
}

enum class SelfTimer(val seconds: Int, val label: String) {
    OFF(0, "OFF"),
    THREE(3, "3s"),
    TEN(10, "10s")
}

enum class DialAssignment(val label: String) {
    STYLE("Style"),
    EV("EV"),
    SHUTTER("Shutter"),
    ISO("ISO"),
    WHITE_BALANCE("Kelvin"),
    GRAIN("Grain"),
    ZOOM("Zoom");

    /** Prevents Pro-only exposure/WB controls from activating while Pro mode is disabled. */
    fun effectiveFor(proEnabled: Boolean): DialAssignment = when {
        proEnabled -> this
        this == SHUTTER || this == ISO || this == WHITE_BALANCE -> EV
        else -> this
    }
}

enum class PeakingColor(val label: String, val r: Float, val g: Float, val b: Float, val hex: Long) {
    AMBER("Amber", 1f, 0.7f, 0.1f, 0xFFFFB31A),
    RED("Red", 1f, 0.2f, 0.2f, 0xFFFF3333),
    CYAN("Cyan", 0.1f, 0.95f, 1f, 0xFF1AF2FF),
    GREEN("Green", 0.2f, 1f, 0.4f, 0xFF33FF66)
}

data class ManualControlsState(
    val exposureMode: ExposureMode = ExposureMode.AUTO,
    val evCompensation: Float = 0f,     // -3f .. +3f stops
    val iso: Int = 100,                 // 50 .. 3200
    val shutterSpeedNs: Long = 8_000_000L, // 1/125s
    val whiteBalanceKelvin: Int = 5500, // 2500 .. 8500
    val isWbAuto: Boolean = true,
    val focusDistance: Float = 0f,      // 0 = infinity, 1 = macro (normalized)
    val isFocusManual: Boolean = false,
    val aeAfLocked: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val minZoom: Float = 1.0f,
    val maxZoom: Float = 8.0f,
    val isoRangeMin: Int = 50,
    val isoRangeMax: Int = 3200,
    val minShutterNs: Long = 250_000L,  // 1/4000s
    val maxShutterNs: Long = 500_000_000L, // 1/2s
    val maxFocusDiopter: Float = 10f
) {
    val isManualMode: Boolean get() = exposureMode != ExposureMode.AUTO
    val isIsoManual: Boolean get() = exposureMode == ExposureMode.MANUAL || exposureMode == ExposureMode.ISO_PRIORITY
    val isShutterManual: Boolean get() = exposureMode == ExposureMode.MANUAL || exposureMode == ExposureMode.SHUTTER_PRIORITY

    fun formatShutter(): String {
        if (!isShutterManual && exposureMode == ExposureMode.AUTO) return "AUTO"
        val sec = shutterSpeedNs / 1_000_000_000.0
        return if (sec >= 0.95) {
            String.format(java.util.Locale.US, "%.1fs", sec)
        } else {
            val denom = (1.0 / sec).toInt().coerceAtLeast(1)
            "1/$denom"
        }
    }

    fun formatIso(): String = if (!isIsoManual && exposureMode == ExposureMode.AUTO) "AUTO" else iso.toString()

    fun formatWb(): String = if (isWbAuto) "AWB" else "${whiteBalanceKelvin}K"

    fun formatEv(): String = if (evCompensation == 0f) "0.0" else String.format(java.util.Locale.US, "%+.1f", evCompensation)

    fun formatFocus(): String {
        if (!isFocusManual) return "AF"
        if (focusDistance <= 0.04f) return "∞"
        val minFocusCm = (100f / maxFocusDiopter.coerceAtLeast(1f)).coerceIn(5f, 50f)
        val meters = (minFocusCm / 100f / focusDistance.coerceAtLeast(0.05f)).coerceIn(minFocusCm / 100f, 10f)
        return if (meters < 1.0f) "${(meters * 100).toInt()}cm" else String.format(java.util.Locale.US, "%.1fm", meters)
    }

    fun minFocusLabel(): String {
        val cm = (100f / maxFocusDiopter.coerceAtLeast(1f)).coerceIn(5f, 50f).toInt()
        return "MACRO ${cm}cm"
    }
}

data class CameraLensInfo(
    val id: String,
    val label: String,       // "0.5×", "1×", "2×", "3×", "FRONT"
    val focalEquivMm: Int,
    val isFront: Boolean,
    val supportsRaw: Boolean,
    val maxZoom: Float
)

data class HistogramData(
    val luminance: FloatArray = FloatArray(64),
    val red: FloatArray = FloatArray(64),
    val green: FloatArray = FloatArray(64),
    val blue: FloatArray = FloatArray(64),
    val clippedHighlightsPct: Float = 0f,
    val crushedShadowsPct: Float = 0f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistogramData) return false
        return clippedHighlightsPct == other.clippedHighlightsPct &&
            crushedShadowsPct == other.crushedShadowsPct &&
            luminance.contentEquals(other.luminance)
    }

    override fun hashCode(): Int {
        return luminance.contentHashCode() * 31 + clippedHighlightsPct.hashCode()
    }
}

/**
 * Non-destructive Photo Lab edit recipe stored locally per photo or preset.
 * Override values use `-1f` to inherit the active film stock default (so `0f` genuinely disables an effect).
 */
data class EditRecipe(
    val filmCameraId: String = "super_raw",
    val profileId: String = "",
    val lutId: String? = null,
    val lutIntensity: Float = 1.0f,
    val filmIntensity: Float = 1.0f,
    val exposure: Float = 0f,          // -2 .. +2
    val hdrRecovery: Float = 0f,       // 0 .. 1 highlight recovery / shadow lift
    val contrast: Float = 0f,          // -1 .. +1
    val saturation: Float = 0f,        // -1 .. +1
    val temperature: Float = 0f,       // -1 .. +1
    val tint: Float = 0f,              // -1 .. +1
    val grain: Float = -1f,            // -1 = film default, 0 = off, 0..0.65 override
    val halation: Float = -1f,         // -1 = film default, 0 = off
    val fade: Float = 0f,              // 0 .. 0.4
    val vignette: Float = -1f,         // -1 = film default, 0 = off
    val sharpen: Float = 0f,           // 0 .. 0.6
    val lightLeak: Float = -1f,        // -1 = film default, 0 = off, 0..0.8 override
    val leakSeed: Int = 0,             // deterministic random corner/angle variation
    val dustScratches: Float = 0f,     // 0 .. 1 analog dust & hairlines
    val removeGrain: Boolean = false,  // Dazz OFM clean mode
    val flashGelColor: Long = 0L,      // 0 = none, ARGB tint for gel fill
    val rotationDegrees: Float = 0f,   // -25 .. +25 straighten
    val quarterTurns: Int = 0,
    val borderStyle: BorderStyle = BorderStyle.NONE,
    val dateStampFormat: DateStampFormat = DateStampFormat.OFF,
    val lensType: LensType = LensType.NONE,
    val cropRatio: AspectRatio? = null,
    val frameNumber: Int = 1
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("filmCameraId", filmCameraId)
        put("profileId", profileId)
        put("lutId", lutId ?: "")
        put("lutIntensity", lutIntensity.toDouble())
        put("filmIntensity", filmIntensity.toDouble())
        put("exposure", exposure.toDouble())
        put("hdrRecovery", hdrRecovery.toDouble())
        put("contrast", contrast.toDouble())
        put("saturation", saturation.toDouble())
        put("temperature", temperature.toDouble())
        put("tint", tint.toDouble())
        put("grain", grain.toDouble())
        put("halation", halation.toDouble())
        put("fade", fade.toDouble())
        put("vignette", vignette.toDouble())
        put("sharpen", sharpen.toDouble())
        put("lightLeak", lightLeak.toDouble())
        put("leakSeed", leakSeed)
        put("dustScratches", dustScratches.toDouble())
        put("removeGrain", removeGrain)
        put("flashGelColor", flashGelColor)
        put("rotationDegrees", rotationDegrees.toDouble())
        put("quarterTurns", quarterTurns)
        put("borderStyle", borderStyle.name)
        put("dateStampFormat", dateStampFormat.name)
        put("lensType", lensType.name)
        put("cropRatio", cropRatio?.name ?: "")
        put("frameNumber", frameNumber)
    }

    companion object {
        fun fromJson(json: JSONObject): EditRecipe = EditRecipe(
            filmCameraId = json.optString("filmCameraId", "super_raw"),
            profileId = json.optString("profileId", ""),
            lutId = json.optString("lutId", "").ifEmpty { null },
            lutIntensity = json.optDouble("lutIntensity", 1.0).toFloat(),
            filmIntensity = json.optDouble("filmIntensity", 1.0).toFloat(),
            exposure = json.optDouble("exposure", 0.0).toFloat(),
            hdrRecovery = json.optDouble("hdrRecovery", 0.0).toFloat(),
            contrast = json.optDouble("contrast", 0.0).toFloat(),
            saturation = json.optDouble("saturation", 0.0).toFloat(),
            temperature = json.optDouble("temperature", 0.0).toFloat(),
            tint = json.optDouble("tint", 0.0).toFloat(),
            grain = json.optDouble("grain", -1.0).toFloat(),
            halation = json.optDouble("halation", -1.0).toFloat(),
            fade = json.optDouble("fade", 0.0).toFloat(),
            vignette = json.optDouble("vignette", -1.0).toFloat(),
            sharpen = json.optDouble("sharpen", 0.0).toFloat(),
            lightLeak = json.optDouble("lightLeak", -1.0).toFloat(),
            leakSeed = json.optInt("leakSeed", 0),
            dustScratches = json.optDouble("dustScratches", 0.0).toFloat(),
            removeGrain = json.optBoolean("removeGrain", false),
            flashGelColor = json.optLong("flashGelColor", 0L),
            rotationDegrees = json.optDouble("rotationDegrees", 0.0).toFloat(),
            quarterTurns = json.optInt("quarterTurns", 0),
            borderStyle = runCatching { BorderStyle.valueOf(json.optString("borderStyle")) }
                .getOrDefault(BorderStyle.NONE),
            dateStampFormat = runCatching { DateStampFormat.valueOf(json.optString("dateStampFormat")) }
                .getOrDefault(DateStampFormat.OFF),
            lensType = runCatching { LensType.valueOf(json.optString("lensType")) }
                .getOrDefault(LensType.NONE),
            cropRatio = json.optString("cropRatio", "").takeIf { it.isNotEmpty() }?.let {
                runCatching { AspectRatio.valueOf(it) }.getOrNull()
            },
            frameNumber = json.optInt("frameNumber", 1)
        )
    }
}

data class NamedPreset(
    val id: String,
    val name: String,
    val recipe: EditRecipe
)

data class PhotoItem(
    val uri: Uri,
    val displayName: String,
    val dateTakenMs: Long,
    val isVideo: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "image/jpeg",
    val isFavorite: Boolean = false,
    val hasRaw: Boolean = false,
    val rawUri: Uri? = null,
    val filmCameraCode: String? = null
)

data class AppPreferences(
    val onboardingCompleted: Boolean = false,
    val saveOriginalPair: Boolean = false,
    val processingMode: ProcessingMode = ProcessingMode.SUPER_RAW,
    val hdrLevel: HdrLevel = HdrLevel.LOW,
    val jpegQuality: Int = 94,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val volumeKeyShutter: Boolean = true,
    val stabilizationEnabled: Boolean = true,
    val gridType: GridType = GridType.THIRDS,
    val showHorizonLevel: Boolean = true,
    val showHistogram: Boolean = false,
    val showZebras: Boolean = false,
    val showFocusPeaking: Boolean = true,
    val peakingColor: PeakingColor = PeakingColor.AMBER,
    val zebraThreshold: Float = 0.92f,
    val dateStampFormat: DateStampFormat = DateStampFormat.OFF,
    val dateStampOverride: Boolean = false,
    val dateStampSource: DateStampSource = DateStampSource.CAPTURE_TIME,
    val borderStyle: BorderStyle = BorderStyle.NONE,
    val borderOverride: Boolean = false,
    val dustScratchesEnabled: Boolean = false,
    val randomLightLeak: Boolean = false,
    val removeGrain: Boolean = false,
    val mirrorFrontCamera: Boolean = true,
    val primaryDialAssignment: DialAssignment = DialAssignment.STYLE,
    val shutterWheelAssignment: DialAssignment = DialAssignment.EV,
    val favoriteCameraIds: Set<String> = setOf("super_raw", "cpm35", "fxn_r", "portra_400", "gold_200", "ccd_r", "inst_sq"),
    val hiddenCameraIds: Set<String> = emptySet(),
    val cameraOrder: List<String> = emptyList(),
    val activeCameraId: String = "cpm35",
    val activeProfileId: String = "",
    val activeLensId: String = "none",
    val activeFlashGel: FlashGel = FlashGel.NONE,
    val activeLutId: String? = null,
    val lutIntensity: Float = 1.0f,
    val filmIntensity: Float = 1.0f,
    val aspectRatio: AspectRatio = AspectRatio.RATIO_4_3,
    val flashMode: FlashMode = FlashMode.OFF,
    val selfTimer: SelfTimer = SelfTimer.OFF,
    val rollFrameCounter: Int = 1,
    val proModeEnabled: Boolean = false
)
