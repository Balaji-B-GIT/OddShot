package com.oddshot.camera.model

import android.net.Uri
import org.json.JSONObject

enum class CaptureMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    DOUBLE_EXP("2X EXP")
}

enum class ProcessingMode(val label: String, val subtitle: String) {
    SUPER_RAW("SuperRAW", "Natural filmic tones, zero AI smoothing"),
    BASIC("Basic", "WYSIWYG preview-matched instant capture"),
    RAW_PLUS_JPG("RAW + JPG", "Saves DNG digital negative + styled JPEG")
}

enum class HdrLevel(val label: String, val amount: Float) {
    OFF("Off", 0f),
    LOW("Low", 0.25f),
    MEDIUM("Med", 0.50f),
    HIGH("High", 0.80f)
}

enum class AspectRatio(val label: String, val ratio: Float) {
    RATIO_4_3("4:3", 3f / 4f),
    RATIO_3_2("3:2", 2f / 3f),
    RATIO_16_9("16:9", 9f / 16f),
    RATIO_1_1("1:1", 1f),
    RATIO_XPAN("XPAN", 24f / 65f)
}

enum class GridType(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    GOLDEN("Golden"),
    CENTER("Cross"),
    DIAGONAL("Diag")
}

enum class DateStampFormat(val label: String) {
    OFF("Off"),
    CLASSIC_YYMMDD("'26 12 25"),
    DOT_DATE("26.12.25"),
    US_SHORT("12 25 '26"),
    YEAR_FULL("2026 12 25")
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
    ZOOM("Zoom")
}

enum class PeakingColor(val label: String, val r: Float, val g: Float, val b: Float, val hex: Long) {
    AMBER("Amber", 1f, 0.7f, 0.1f, 0xFFFFB31A),
    RED("Red", 1f, 0.2f, 0.2f, 0xFFFF3333),
    CYAN("Cyan", 0.1f, 0.95f, 1f, 0xFF1AF2FF),
    GREEN("Green", 0.2f, 1f, 0.4f, 0xFF33FF66)
}

data class ManualControlsState(
    val isManualMode: Boolean = false,
    val evCompensation: Float = 0f,     // -3f .. +3f stops
    val iso: Int = 100,                 // 50 .. 3200 (0 = auto)
    val shutterSpeedNs: Long = 8_000_000L, // e.g., 1/125s
    val isShutterAuto: Boolean = true,
    val isIsoAuto: Boolean = true,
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
    fun formatShutter(): String {
        if (isShutterAuto && !isManualMode) return "AUTO"
        val sec = shutterSpeedNs / 1_000_000_000.0
        return if (sec >= 0.95) {
            String.format("%.1fs", sec)
        } else {
            val denom = (1.0 / sec).toInt().coerceAtLeast(1)
            "1/$denom"
        }
    }

    fun formatIso(): String = if (isIsoAuto && !isManualMode) "AUTO" else iso.toString()

    fun formatWb(): String = if (isWbAuto && !isManualMode) "AWB" else "${whiteBalanceKelvin}K"

    fun formatEv(): String = if (evCompensation == 0f) "0.0" else String.format("%+.1f", evCompensation)

    fun formatFocus(): String {
        if (!isFocusManual) return "AF"
        if (focusDistance <= 0.04f) return "∞"
        val meters = (0.08f / focusDistance.coerceAtLeast(0.05f)).coerceIn(0.08f, 10f)
        return if (meters < 1.0f) "${(meters * 100).toInt()}cm" else String.format("%.1fm", meters)
    }
}

data class CameraLensInfo(
    val id: String,
    val label: String,       // "0.5×", "1×", "2×", "3×", "SELFIE"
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
    val grain: Float = -1f,            // -1 = use film default, 0..1 override
    val halation: Float = -1f,         // -1 = use film default
    val fade: Float = 0f,              // 0 .. 0.4
    val vignette: Float = -1f,         // -1 = use film default
    val sharpen: Float = 0f,           // 0 .. 1
    val lightLeak: Float = 0f,         // 0 .. 1
    val rotationDegrees: Float = 0f,   // -45 .. +45 straighten + 90-deg turns
    val quarterTurns: Int = 0,
    val borderStyle: BorderStyle = BorderStyle.NONE,
    val dateStampFormat: DateStampFormat = DateStampFormat.OFF,
    val lensType: LensType = LensType.NONE,
    val cropRatio: AspectRatio? = null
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
        put("rotationDegrees", rotationDegrees.toDouble())
        put("quarterTurns", quarterTurns)
        put("borderStyle", borderStyle.name)
        put("dateStampFormat", dateStampFormat.name)
        put("lensType", lensType.name)
        put("cropRatio", cropRatio?.name ?: "")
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
            lightLeak = json.optDouble("lightLeak", 0.0).toFloat(),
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
            }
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
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val volumeKeyShutter: Boolean = true,
    val gridType: GridType = GridType.THIRDS,
    val showHorizonLevel: Boolean = true,
    val showHistogram: Boolean = false,
    val showZebras: Boolean = false,
    val showFocusPeaking: Boolean = true,
    val peakingColor: PeakingColor = PeakingColor.AMBER,
    val zebraThreshold: Float = 0.92f,
    val dateStampFormat: DateStampFormat = DateStampFormat.OFF,
    val borderStyle: BorderStyle = BorderStyle.NONE,
    val mirrorFrontCamera: Boolean = true,
    val primaryDialAssignment: DialAssignment = DialAssignment.STYLE,
    val shutterWheelAssignment: DialAssignment = DialAssignment.EV,
    val favoriteCameraIds: Set<String> = setOf("super_raw", "cpm35", "fxn_r", "ccd_r", "inst_sq"),
    val hiddenCameraIds: Set<String> = emptySet(),
    val activeCameraId: String = "super_raw",
    val activeProfileId: String = "",
    val activeLensId: String = "none",
    val activeFlashGel: FlashGel = FlashGel.NONE,
    val activeLutId: String? = null,
    val lutIntensity: Float = 1.0f,
    val filmIntensity: Float = 1.0f,
    val aspectRatio: AspectRatio = AspectRatio.RATIO_4_3,
    val flashMode: FlashMode = FlashMode.OFF,
    val selfTimer: SelfTimer = SelfTimer.OFF,
    val videoExposureLock: Boolean = false
)
