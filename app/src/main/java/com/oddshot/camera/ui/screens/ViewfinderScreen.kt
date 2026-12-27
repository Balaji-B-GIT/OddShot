package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.data.SettingsRepository
import com.oddshot.camera.engine.*
import com.oddshot.camera.model.*
import com.oddshot.camera.ui.components.*
import com.oddshot.camera.ui.theme.contrastInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

@Composable
fun ViewfinderScreen(
    skin: CameraBodySkin,
    prefs: AppPreferences,
    luts: List<LutMetadata>,
    tiltSensor: TiltSensorEngine,
    hasCameraPermission: Boolean,
    hasAudioPermission: Boolean,
    cameraController: Camera2Controller,
    mediaRepository: MediaRepository,
    settings: SettingsRepository,
    soundEngine: SoundEngine,
    hapticsEngine: HapticsEngine,
    externalShutterTrigger: Int,
    onRequestPermissions: () -> Unit,
    onOpenCustomizer: () -> Unit,
    onOpenShelf: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenPhotoLab: (Uri?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tiltState by tiltSensor.state.collectAsState()

    val topPuckInk = Color(skin.topPlateColor).contrastInk()
    val accent = Color(skin.accentColor)
    val dialColor = Color(skin.dialColor)

    val lenses by cameraController.lenses.collectAsState()
    val currentLens by cameraController.currentLens.collectAsState()
    val controls by cameraController.controls.collectAsState()
    val liveIso by cameraController.liveIso.collectAsState()
    val liveShutterNs by cameraController.liveShutterNs.collectAsState()
    val feedAspectRatio by cameraController.previewAspectRatio.collectAsState()
    val isRecording by cameraController.isRecording.collectAsState()
    val cameraError by cameraController.cameraError.collectAsState()

    val activeCamera = remember(prefs.activeCameraId) { FilmCameraCatalog.byId(prefs.activeCameraId) }
    val activeProfile = remember(activeCamera, prefs.activeProfileId) {
        activeCamera.profiles.firstOrNull { it.id == prefs.activeProfileId } ?: activeCamera.profiles.firstOrNull()
    }
    val activeLensAttachment = remember(prefs.activeLensId) { LensAttachmentCatalog.byId(prefs.activeLensId) }

    var captureMode by remember { mutableStateOf(CaptureMode.PHOTO) }
    var selectedManualParam by remember { mutableStateOf("SHUTTER") } // "EV" | "SHUTTER" | "ISO" | "WB"
    var showFocusRing by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var timerJob by remember { mutableStateOf<Job?>(null) }
    var flashOverlayAlpha by remember { mutableFloatStateOf(0f) }
    var screenGelFlashVisible by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var histogram by remember { mutableStateOf(HistogramData()) }
    var currentLeakSeed by remember { mutableIntStateOf(0) }
    var firstFrameBmp by remember { mutableStateOf<Bitmap?>(null) }

    // Floating transient dial HUD pill (disappears cleanly so viewfinder stays pure!)
    var dialHudText by remember { mutableStateOf("") }
    var dialHudSub by remember { mutableStateOf("") }
    var dialHudAccent by remember { mutableStateOf(accent) }
    var dialHudTrigger by remember { mutableIntStateOf(0) }
    var dialHudVisible by remember { mutableStateOf(false) }

    fun showDialHud(title: String, subtitle: String, color: Color = accent) {
        dialHudText = title
        dialHudSub = subtitle
        dialHudAccent = color
        dialHudVisible = true
        dialHudTrigger++
    }

    LaunchedEffect(dialHudTrigger) {
        if (dialHudVisible) {
            delay(1300)
            dialHudVisible = false
        }
    }

    // Last shot thumbnail + instant review toast
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var lastSavedUri by remember { mutableStateOf<Uri?>(null) }
    var reviewToastVisible by remember { mutableStateOf(false) }
    var reviewTrigger by remember { mutableIntStateOf(0) }

    // Load active 3D LUT bitmap atlas off main thread
    var activeLut by remember { mutableStateOf<CubeLut3D?>(null) }
    var activeLutBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(prefs.activeLutId, luts) {
        val id = prefs.activeLutId
        if (id == null) {
            activeLut = null
            activeLutBitmap = null
        } else {
            val meta = luts.firstOrNull { it.id == id }
            val loaded = withContext(Dispatchers.IO) { meta?.let { LutParser.loadFromMetadata(it) } }
            val packed = withContext(Dispatchers.Default) { loaded?.let { LutParser.packToStripBitmap(it) } }
            activeLut = loaded
            activeLutBitmap = packed
        }
    }

    LaunchedEffect(activeCamera.id) {
        if (!isRecording) {
            if (activeCamera.isVideoCamera) captureMode = CaptureMode.VIDEO
            else if (captureMode == CaptureMode.VIDEO) captureMode = CaptureMode.PHOTO
        }
    }

    // Keep SettingsSheet's Pro/Manual toggle in sync with the physical A ↔ M puck
    LaunchedEffect(prefs.proModeEnabled) {
        val wantManual = prefs.proModeEnabled
        if (wantManual != controls.isManualMode) {
            if (wantManual) {
                // Let auto exposure settle so manual starts from what is on screen
                cameraController.isReady.first { it }
                delay(800)
            }
            val nextMode = if (wantManual) ExposureMode.MANUAL else ExposureMode.AUTO
            cameraController.updateControls {
                it.copy(
                    exposureMode = nextMode,
                    iso = if (wantManual) cameraController.liveIso.value else it.iso,
                    shutterSpeedNs = if (wantManual) cameraController.liveShutterNs.value else it.shutterSpeedNs,
                    isFocusManual = if (nextMode == ExposureMode.AUTO) false else it.isFocusManual,
                    isWbAuto = if (nextMode == ExposureMode.AUTO) true else it.isWbAuto,
                    aeAfLocked = if (nextMode == ExposureMode.AUTO) false else it.aeAfLocked
                )
            }
            if (nextMode == ExposureMode.AUTO) showFocusRing = false
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (true) {
                delay(1000)
                recordingSeconds++
            }
        }
    }

    LaunchedEffect(reviewTrigger) {
        if (reviewToastVisible) {
            delay(3400)
            reviewToastVisible = false
        }
    }

    val effectiveBorder = if (prefs.borderOverride) prefs.borderStyle else activeCamera.defaultBorder
    val effectiveDateFmt = if (prefs.dateStampOverride) prefs.dateStampFormat
    else if (activeCamera.defaultDateStamp) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF

    val isManualActive = controls.isManualMode

    val uniforms = remember(
        activeCamera, activeProfile, prefs, activeLensAttachment, activeLut,
        controls.evCompensation, firstFrameBmp, captureMode, currentLeakSeed, isManualActive
    ) {
        val gpuSize = activeLut?.let { LutParser.gpuLutSize(it).toFloat() } ?: 0f
        FilmShaderUniforms.fromCamera(
            camera = activeCamera,
            profile = activeProfile,
            filmIntensity = prefs.filmIntensity,
            lensType = activeLensAttachment.type,
            lutSize = gpuSize,
            lutIntensity = prefs.lutIntensity,
            hdrAmount = prefs.hdrLevel.amount,
            showZebras = prefs.showZebras && isManualActive,
            zebraThreshold = prefs.zebraThreshold,
            showPeaking = prefs.showFocusPeaking && controls.isFocusManual,
            peakingColor = prefs.peakingColor,
            doubleExpAlpha = if (captureMode == CaptureMode.DOUBLE_EXP && firstFrameBmp != null) 0.48f else 0f,
            doubleExpAspect = firstFrameBmp?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: prefs.aspectRatio.previewRatio,
            // In Auto the sensor already applies EV (AE compensation)
            evBias = if (isManualActive) controls.evCompensation else 0f,
            removeGrain = prefs.removeGrain,
            dust = if (prefs.dustScratchesEnabled) 0.42f else 0f,
            leakSeed = currentLeakSeed,
            flashGelHex = if (prefs.activeFlashGel != FlashGel.NONE) prefs.activeFlashGel.colorHex else 0L,
            aspect = prefs.aspectRatio.previewRatio
        )
    }

    val orderedPhotoCameras = remember(prefs.cameraOrder, prefs.hiddenCameraIds) {
        val byId = FilmCameraCatalog.PHOTO_CAMERAS.associateBy { it.id }
        val ordered = prefs.cameraOrder.mapNotNull { byId[it] } +
            FilmCameraCatalog.PHOTO_CAMERAS.filter { it.id !in prefs.cameraOrder }
        ordered.filter { !prefs.hiddenCameraIds.contains(it.id) }.ifEmpty { listOf(FilmCameraCatalog.PHOTO_CAMERAS.first()) }
    }

    fun stepFilmStock(step: Int) {
        if (isRecording) return
        val list = orderedPhotoCameras
        val idx = list.indexOfFirst { it.id == prefs.activeCameraId }.let { if (it < 0) 0 else it }
        val next = list[((idx + step) % list.size + list.size) % list.size]
        settings.updatePreferences {
            it.copy(
                activeCameraId = next.id,
                activeProfileId = next.profiles.firstOrNull()?.id ?: "",
                borderOverride = false,
                dateStampOverride = false
            )
        }
        showDialHud(next.name, next.vibeLabel, Color(next.accentHex))
        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.78f)
        hapticsEngine.dialTick()
    }

    fun scrubParam(param: String, step: Int) {
        when (param) {
            "EV" -> {
                cameraController.updateControls { c ->
                    val next = (c.evCompensation + step * 0.25f).coerceIn(-3f, 3f)
                    showDialHud("EV ${String.format("%+.2f", next)}", "Exposure", accent)
                    c.copy(evCompensation = next)
                }
            }
            "SHUTTER" -> {
                val speedsNs = listOf(
                    250_000L, 500_000L, 1_000_000L, 2_000_000L, 4_000_000L,
                    8_000_000L, 16_666_666L, 33_333_333L, 66_666_666L, 125_000_000L, 250_000_000L
                )
                cameraController.updateControls { c ->
                    val idx = speedsNs.indexOfFirst { it >= c.shutterSpeedNs }.takeIf { it >= 0 } ?: 5
                    val nextSs = speedsNs[(idx + step).coerceIn(0, speedsNs.lastIndex)]
                    val nextMode = if (c.exposureMode == ExposureMode.MANUAL) ExposureMode.MANUAL else ExposureMode.SHUTTER_PRIORITY
                    val label = ManualControlsState(shutterSpeedNs = nextSs, exposureMode = ExposureMode.MANUAL).formatShutter()
                    showDialHud(label, "Shutter Speed", accent)
                    c.copy(exposureMode = nextMode, shutterSpeedNs = nextSs)
                }
            }
            "ISO" -> {
                val stops = listOf(50, 100, 200, 400, 800, 1600, 3200)
                cameraController.updateControls { c ->
                    val idx = stops.indexOfFirst { it >= c.iso }.takeIf { it >= 0 } ?: 1
                    val nextIso = stops[(idx + step).coerceIn(0, stops.lastIndex)]
                    val nextMode = if (c.exposureMode == ExposureMode.MANUAL) ExposureMode.MANUAL else ExposureMode.ISO_PRIORITY
                    showDialHud("ISO $nextIso", "Sensitivity", accent)
                    c.copy(exposureMode = nextMode, iso = nextIso)
                }
            }
            "WB" -> {
                cameraController.updateControls { c ->
                    val nextK = (c.whiteBalanceKelvin + step * 200).coerceIn(2500, 8500)
                    showDialHud("${nextK}K", "White Balance", accent)
                    c.copy(isWbAuto = false, whiteBalanceKelvin = nextK)
                }
            }
            "GRAIN" -> {
                val cur = settings.preferences.value.filmIntensity
                val next = (cur + step * 0.08f).coerceIn(0f, 1.5f)
                settings.updatePreferences { it.copy(filmIntensity = next) }
                showDialHud("${(next * 100).toInt()}%", "Film Strength", accent)
            }
            "ZOOM" -> {
                cameraController.updateControls { c ->
                    val nextZ = (c.zoomRatio + step * 0.15f).coerceIn(c.minZoom, c.maxZoom)
                    showDialHud(String.format("%.1f×", nextZ), "Digital Zoom", accent)
                    c.copy(zoomRatio = nextZ)
                }
            }
        }
        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.65f)
        hapticsEngine.dialTick()
    }

    fun scrubActionDial(step: Int) {
        val param = if (!isManualActive) "EV" else selectedManualParam
        scrubParam(param, step)
    }

    fun scrubShutterWheel(step: Int) {
        val assigned = settings.preferences.value.shutterWheelAssignment
        val param = when (assigned) {
            DialAssignment.STYLE -> { stepFilmStock(step); return }
            DialAssignment.EV -> "EV"
            DialAssignment.SHUTTER -> "SHUTTER"
            DialAssignment.ISO -> "ISO"
            DialAssignment.WHITE_BALANCE -> "WB"
            DialAssignment.GRAIN -> "GRAIN"
            DialAssignment.ZOOM -> "ZOOM"
        }
        scrubParam(param, step)
    }

    fun cyclePhysicalLens(step: Int) {
        if (isRecording || lenses.isEmpty()) return
        val idx = lenses.indexOfFirst { it.id == currentLens?.id }.coerceAtLeast(0)
        val next = lenses[(idx + step + lenses.size) % lenses.size]
        cameraController.switchLens(next)
        showDialHud(if (next.isFront) "Front" else "${next.label} Lens", "${next.focalEquivMm}mm eq", Color.White)
        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.78f)
        hapticsEngine.dialTick()
    }

    fun executeShutter() {
        if (timerJob?.isActive == true) {
            timerJob?.cancel()
            timerJob = null
            countdown = 0
            isCapturing = false
            Toast.makeText(context, "Timer cancelled", Toast.LENGTH_SHORT).show()
            return
        }

        if (!hasCameraPermission) {
            onRequestPermissions()
            return
        }

        if (captureMode == CaptureMode.VIDEO) {
            if (isRecording) {
                soundEngine.play(SoundEngine.SoundKey.VIDEO_BEEP, 0.8f, 0.85f)
                hapticsEngine.shutterSnap()
                cameraController.stopVideoRecording(activeCamera.code) { savedUri ->
                    Toast.makeText(
                        context,
                        if (savedUri != null) "Clip saved to OddShot Roll!" else "Clip too short / failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                soundEngine.play(SoundEngine.SoundKey.VIDEO_BEEP, 0.8f, 1.1f)
                hapticsEngine.shutterSnap()
                cameraController.setVideoExposureLock(prefs.videoExposureLock)
                cameraController.startVideoRecording(activeCamera.videoFps, recordAudio = hasAudioPermission) { started ->
                    if (!started) Toast.makeText(context, "Unable to start recording", Toast.LENGTH_SHORT).show()
                }
            }
            return
        }

        if (isCapturing) return
        isCapturing = true
        val timerSec = prefs.selfTimer.seconds

        timerJob = scope.launch {
            if (timerSec > 0) {
                for (i in timerSec downTo 1) {
                    countdown = i
                    soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f, if (i == 1) 1.35f else 1.0f)
                    hapticsEngine.dialTick()
                    delay(1000)
                }
                countdown = 0
            }

            soundEngine.playShutter(activeCamera.soundType)
            hapticsEngine.shutterSnap()

            if (currentLens?.isFront == true && prefs.flashMode == FlashMode.ON) {
                screenGelFlashVisible = true
                delay(120)
            }
            flashOverlayAlpha = 0.86f

            val wantRaw = prefs.processingMode == ProcessingMode.RAW_PLUS_JPG && (currentLens?.supportsRaw == true)
            val shotSeed = if (prefs.randomLightLeak) Random.nextInt(1, 1000) else currentLeakSeed
            if (prefs.randomLightLeak) currentLeakSeed = shotSeed

            cameraController.capturePhoto(saveRawDng = wantRaw) { bundle ->
                flashOverlayAlpha = 0f
                screenGelFlashVisible = false
                if (bundle == null) {
                    isCapturing = false
                    Toast.makeText(context, "Capture failed", Toast.LENGTH_SHORT).show()
                    return@capturePhoto
                }

                if ((captureMode == CaptureMode.DOUBLE_EXP || captureMode == CaptureMode.HALF_FRAME) && firstFrameBmp == null) {
                    firstFrameBmp = bundle.bitmap
                    isCapturing = false
                    soundEngine.play(SoundEngine.SoundKey.FILM_WIND, 0.75f)
                    val label = if (captureMode == CaptureMode.HALF_FRAME) "Half-Frame 1/2" else "Double Exp 1/2"
                    showDialHud(label, "Snap shot 2!", accent)
                    return@capturePhoto
                }

                val prevFrame = firstFrameBmp
                firstFrameBmp = null
                val frameNum = settings.nextRollFrameNumber()

                scope.launch(Dispatchers.Default) {
                    var savedUri: Uri? = null
                    var thumb: Bitmap? = null
                    var filterFailed = false
                    try {
                        val origUri = if (prefs.saveOriginalPair) {
                            mediaRepository.saveJpeg(
                                bitmap = prevFrame ?: bundle.bitmap,
                                tag = "ODDSHOT_ORIG",
                                quality = prefs.jpegQuality,
                                iso = bundle.iso,
                                shutterNs = bundle.shutterNs,
                                cameraLabel = "ORIGINAL"
                            )
                        } else null

                        val recipe = EditRecipe(
                            filmCameraId = activeCamera.id,
                            profileId = activeProfile?.id ?: "",
                            lutId = prefs.activeLutId,
                            exposure = if (isManualActive) controls.evCompensation * 0.25f else 0f,
                            lutIntensity = prefs.lutIntensity,
                            filmIntensity = prefs.filmIntensity,
                            hdrRecovery = prefs.hdrLevel.amount,
                            leakSeed = shotSeed,
                            dustScratches = if (prefs.dustScratchesEnabled) 0.42f else 0f,
                            removeGrain = prefs.removeGrain,
                            flashGelColor = if (prefs.activeFlashGel != FlashGel.NONE) prefs.activeFlashGel.colorHex else 0L,
                            borderStyle = if (captureMode == CaptureMode.HALF_FRAME) BorderStyle.NONE else effectiveBorder,
                            dateStampFormat = effectiveDateFmt,
                            lensType = activeLensAttachment.type,
                            cropRatio = if (captureMode == CaptureMode.HALF_FRAME) null else prefs.aspectRatio,
                            frameNumber = frameNum
                        )

                        val processed = when {
                            captureMode == CaptureMode.HALF_FRAME && prevFrame != null -> {
                                val left = ImageProcessor.processBitmap(prevFrame, recipe, activeLut, maxOutputEdge = 1600)
                                val right = ImageProcessor.processBitmap(bundle.bitmap, recipe, activeLut, maxOutputEdge = 1600)
                                val diptych = ImageProcessor.stitchHalfFrameDiptych(left, right, effectiveBorder)
                                left.recycle()
                                right.recycle()
                                diptych
                            }
                            captureMode == CaptureMode.DOUBLE_EXP && prevFrame != null -> {
                                ImageProcessor.processBitmap(prevFrame, recipe, activeLut, doubleExposureSecond = bundle.bitmap, maxOutputEdge = 2400)
                            }
                            else -> {
                                ImageProcessor.processBitmap(bundle.bitmap, recipe, activeLut, maxOutputEdge = 2400)
                            }
                        }

                        savedUri = mediaRepository.saveJpeg(
                            bitmap = processed,
                            tag = "ODDSHOT_${activeCamera.code.replace(" ", "")}",
                            quality = prefs.jpegQuality,
                            iso = bundle.iso,
                            shutterNs = bundle.shutterNs,
                            cameraLabel = activeCamera.code
                        )

                        savedUri?.let { uri ->
                            settings.saveRecipeForMedia(uri.toString(), recipe)
                            // Two-shot modes only keep frame 1 as the original, so it cannot rebuild them
                            if (origUri != null && prevFrame == null) {
                                settings.saveOriginalPairUri(uri.toString(), origUri.toString())
                            }
                        }

                        val thumbScale = 200f / maxOf(processed.width, processed.height).coerceAtLeast(1)
                        thumb = Bitmap.createScaledBitmap(
                            processed,
                            (processed.width * thumbScale).toInt().coerceAtLeast(1),
                            (processed.height * thumbScale).toInt().coerceAtLeast(1),
                            true
                        )
                        processed.recycle()
                    } catch (t: Throwable) {
                        // Includes OutOfMemoryError. Never lose the shot over a filter.
                        Log.e("OddShot", "Processing failed", t)
                        if (savedUri == null) {
                            filterFailed = true
                            savedUri = listOfNotNull(prevFrame, bundle.bitmap).map { frame ->
                                runCatching {
                                    mediaRepository.saveJpeg(
                                        bitmap = frame,
                                        quality = prefs.jpegQuality,
                                        iso = bundle.iso,
                                        shutterNs = bundle.shutterNs,
                                        cameraLabel = "ORIGINAL"
                                    )
                                }.getOrNull()
                            }.lastOrNull()
                        }
                    }
                    bundle.bitmap.recycle()

                    withContext(Dispatchers.Main) {
                        val problem = when {
                            savedUri == null -> "Couldn't save photo. Check free storage."
                            filterFailed -> "Filter failed, saved without it"
                            else -> null
                        }
                        problem?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                        lastThumb = thumb
                        lastSavedUri = savedUri
                        reviewToastVisible = savedUri != null && thumb != null
                        reviewTrigger++
                        isCapturing = false
                    }
                }
            }
        }
    }

    LaunchedEffect(externalShutterTrigger) {
        if (externalShutterTrigger > 0) executeShutter()
    }

    // === 1:1 (NOT BORING) CAMERA RESPONSIVE BODY SHELL ===
    NotBoringBodyShell(
        skin = skin,
        tiltX = tiltState.x,
        tiltY = tiltState.y
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .displayCutoutPadding()
                .navigationBarsPadding()
        ) {
            val safeW = maxWidth
            val safeH = maxHeight

            // Exact measured iOS (Not Boring) Camera 1287/1328 ratios scaled responsively
            // across 16:9, 19.5:9, 20:9, 21:9 & compact 360dp Android displays.
            val sidePad = (safeW * 0.062f).coerceIn(18.dp, 26.dp)
            val deckGap = (safeH * 0.014f).coerceIn(8.dp, 14.dp)
            val topDeckH = (safeH * 0.165f).coerceIn(106.dp, 148.dp)
            val bottomDeckH = (safeH * 0.178f).coerceIn(114.dp, 154.dp)
            val sideColW = (safeW * 0.160f).coerceIn(52.dp, 66.dp)
            val roundBtnSize = minOf(sideColW, (topDeckH - 12.dp) * 0.5f).coerceIn(46.dp, 62.dp)
            val drumHorizontalH = (topDeckH * 0.72f).coerceIn(76.dp, 108.dp)
            val drumMaxW = (safeW - sidePad * 2 - sideColW * 2 - 28.dp).coerceAtLeast(96.dp)
            val drumHorizontalW = minOf(drumMaxW, drumHorizontalH * 1.44f)
            val shutterDiameter = minOf(bottomDeckH * 0.98f, safeW * 0.39f).coerceIn(104.dp, 150.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = sidePad, vertical = (safeH * 0.012f).coerceIn(6.dp, 12.dp)),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // =========================================================================
                // TOP DECK (Exact 1:1 match to screenshots 1287 & 1328!)
                // [Sliders / Mode(A↔M)]   [PURPLE HORIZONTAL DRUM]   [VERTICAL FLASH SWITCH]
                // =========================================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topDeckH),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Left stacked circular 3D pucks: Settings (top) + Mode A/M/S/I (bottom)
                    Column(
                        modifier = Modifier
                            .width(sideColW)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        NotBoringRoundPuck(
                            skin = skin,
                            size = roundBtnSize,
                            tiltX = tiltState.x,
                            tiltY = tiltState.y,
                            onClick = {
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.70f)
                                hapticsEngine.toggleClick()
                                onOpenSettings()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Settings",
                                tint = topPuckInk,
                                modifier = Modifier.size((roundBtnSize * 0.44f).coerceIn(18.dp, 24.dp))
                            )
                        }

                        NotBoringRoundPuck(
                            skin = skin,
                            size = roundBtnSize,
                            tiltX = tiltState.x,
                            tiltY = tiltState.y,
                            onClick = {
                                val nextMode = if (isManualActive) ExposureMode.AUTO else ExposureMode.MANUAL
                                cameraController.updateControls {
                                    it.copy(
                                        exposureMode = nextMode,
                                        isFocusManual = if (nextMode == ExposureMode.AUTO) false else it.isFocusManual,
                                        isWbAuto = if (nextMode == ExposureMode.AUTO) true else it.isWbAuto,
                                        aeAfLocked = if (nextMode == ExposureMode.AUTO) false else it.aeAfLocked
                                    )
                                }
                                settings.updatePreferences { it.copy(proModeEnabled = nextMode != ExposureMode.AUTO) }
                                if (nextMode == ExposureMode.AUTO) showFocusRing = false
                                showDialHud(
                                    if (nextMode == ExposureMode.AUTO) "Auto Mode" else "Manual Mode",
                                    if (nextMode == ExposureMode.AUTO) "Point & Shoot" else "Tap bottom strip or drag ring",
                                    accent
                                )
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.80f, if (nextMode == ExposureMode.AUTO) 0.92f else 1.08f)
                                hapticsEngine.toggleClick()
                            }
                        ) {
                            Text(
                                text = controls.exposureMode.shortLabel,
                                fontSize = (roundBtnSize.value * 0.40f).coerceIn(16f, 22f).sp,
                                fontWeight = FontWeight.Black,
                                color = if (isManualActive) accent else topPuckInk,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // Center chunky purple/dial-colored horizontal 3D ribbed drum cylinder (aspect ~1.36–1.44!)
                    HorizontalRibbedDrumDial(
                        dialColor = dialColor,
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onStep = { step -> stepFilmStock(step) },
                        onTap = {
                            if (!isRecording) {
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.72f)
                                hapticsEngine.toggleClick()
                                onOpenShelf()
                            }
                        },
                        modifier = Modifier
                            .width(drumHorizontalW)
                            .height(drumHorizontalH)
                    )

                    // Right tall vertical physical Flash Toggle Switch (glowing red-orange ON / dark OFF!)
                    VerticalFlashToggle(
                        flashMode = prefs.flashMode,
                        skin = skin,
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onToggle = {
                            val vals = listOf(FlashMode.OFF, FlashMode.ON, FlashMode.AUTO, FlashMode.TORCH)
                            val curFlash = settings.preferences.value.flashMode
                            val next = vals[(vals.indexOf(curFlash) + 1) % vals.size]
                            settings.updatePreferences { it.copy(flashMode = next) }
                            cameraController.setFlashMode(next)
                            showDialHud(
                                "Flash ${next.label}",
                                if (next == FlashMode.OFF) "Disabled" else "Ready",
                                if (next == FlashMode.OFF) Color.White else Color(0xFFFF5A36)
                            )
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.78f, if (next == FlashMode.OFF) 0.9f else 1.1f)
                            hapticsEngine.toggleClick()
                        },
                        modifier = Modifier
                            .width(sideColW)
                            .fillMaxHeight()
                    )
                }

                Spacer(Modifier.height(deckGap))

                // =========================================================================
                // INSET VIEWFINDER (Exact 1:1 clean rounded inset frame matching 1287 & 1328!)
                // =========================================================================
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.85f), Color.White.copy(alpha = 0.08f))
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasCameraPermission) {
                        val isSpecialRatio = captureMode == CaptureMode.HALF_FRAME || prefs.aspectRatio != AspectRatio.RATIO_4_3
                        val targetPreviewRatio = if (captureMode == CaptureMode.HALF_FRAME) 0.68f else prefs.aspectRatio.previewRatio
                        Box(
                            modifier = (if (isSpecialRatio) {
                                Modifier.aspectRatio(targetPreviewRatio, matchHeightConstraintsFirst = true)
                            } else {
                                Modifier.fillMaxSize()
                            }).clip(RoundedCornerShape(if (isSpecialRatio) 4.dp else 14.dp))
                        ) {
                            GlCameraPreview(
                                uniforms = uniforms,
                                lutBitmap = activeLutBitmap,
                                doubleExposureBitmap = if (captureMode == CaptureMode.DOUBLE_EXP) firstFrameBmp else null,
                                sampleHistogram = prefs.showHistogram && isManualActive,
                                feedAspectRatio = feedAspectRatio,
                                accentColor = accent,
                                onSurfaceTextureReady = { st: SurfaceTexture ->
                                    cameraController.attachPreviewTexture(st)
                                },
                                onSurfaceTextureDestroyed = {
                                    cameraController.detachPreviewTexture()
                                },
                                onResumeCamera = {
                                    cameraController.reopenIfNeeded()
                                },
                                onTapFocus = { nx, ny ->
                                    cameraController.tapToFocusAndMeter(nx, ny)
                                    hapticsEngine.focusLock()
                                },
                                onPinchZoom = { zoomDelta ->
                                    cameraController.updateControls { c ->
                                        c.copy(zoomRatio = (c.zoomRatio * zoomDelta).coerceIn(c.minZoom, c.maxZoom))
                                    }
                                },
                                onDoubleTapFlip = {
                                    if (!isRecording) {
                                        cameraController.flipFrontBack()
                                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.8f)
                                        hapticsEngine.toggleClick()
                                    }
                                },
                                onHistogramUpdate = { h -> histogram = h },
                                modifier = Modifier.fillMaxSize()
                            )

                            // Signature crisp subtle 3×3 viewfinder grid (matches 1287 & 1328!)
                            CompositionGridOverlay(gridType = prefs.gridType)

                            if (prefs.showHorizonLevel && isManualActive) {
                                HorizonLevelOverlay(
                                    rollDegrees = tiltState.rollDegrees,
                                    pitchDegrees = tiltState.pitchDegrees,
                                    accentColor = accent,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }

                            DateStampPreview(
                                format = effectiveDateFmt,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = if (isManualActive) 64.dp else 0.dp)
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(Icons.Rounded.CameraAlt, null, tint = accent, modifier = Modifier.size(44.dp))
                            Text("Camera Access", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                "OddShot processes every photo 100% privately on your device.",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .clickable(onClick = onRequestPermissions)
                                    .padding(horizontal = 24.dp, vertical = 12.dp)
                            ) {
                                Text("Enable Camera", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }

                    // Subtle error banner
                    cameraError?.let { err ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xDDFF3B30))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(err, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White)
                        }
                    }

                    // Camcorder HUD only when user chose a camcorder from the Shelf
                    if (captureMode == CaptureMode.VIDEO) {
                        CamcorderHudOverlay(
                            cameraCode = activeCamera.code,
                            videoFps = activeCamera.videoFps,
                            isRecording = isRecording,
                            elapsedSeconds = recordingSeconds,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                        if (!isRecording) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = if (prefs.showHistogram && isManualActive) 104.dp else 44.dp, end = 10.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.64f))
                                    .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        val fallback = orderedPhotoCameras.firstOrNull() ?: FilmCameraCatalog.PHOTO_CAMERAS.first()
                                        settings.updatePreferences { it.copy(activeCameraId = fallback.id) }
                                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("← PHOTO", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black, color = accent)
                            }
                        }
                    }

                    // Live histogram in Manual mode only
                    if (prefs.showHistogram && isManualActive) {
                        LiveHistogramOverlay(
                            data = histogram,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, end = 10.dp)
                        )
                    }

                    // Minimal active-feature badges top-left
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, start = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (activeLensAttachment.type != LensType.NONE) MiniBadge(activeLensAttachment.code, Color(activeLensAttachment.accentHex))
                        if (activeLut != null) MiniBadge("LUT", accent)
                        if (captureMode == CaptureMode.DOUBLE_EXP) MiniBadge(if (firstFrameBmp == null) "2X 1/2" else "2X 2/2", Color(0xFFFFD166))
                        if (captureMode == CaptureMode.HALF_FRAME) MiniBadge(if (firstFrameBmp == null) "½ 1/2" else "½ 2/2", Color(0xFF60B5FF))
                    }

                    // Floating transient glass indicator pill when turning top Style or right Action drum
                    androidx.compose.animation.AnimatedVisibility(
                        visible = dialHudVisible && dialHudText.isNotEmpty() && !reviewToastVisible,
                        enter = fadeIn() + scaleIn(initialScale = 0.90f),
                        exit = fadeOut() + scaleOut(targetScale = 0.92f),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xCC0C0C10))
                                .border(0.9.dp, dialHudAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(dialHudText, fontSize = 13.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
                            if (dialHudSub.isNotEmpty()) {
                                Text(dialHudSub, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = dialHudAccent, maxLines = 1)
                            }
                        }
                    }

                    // Instant review toast after every capture (Edit / Share / Trash)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = reviewToastVisible && lastThumb != null,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .shadow(10.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xEB141418))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Image(
                                bitmap = lastThumb!!.asImageBitmap(),
                                contentDescription = "Saved photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Text(activeCamera.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            IconButton(
                                onClick = { lastSavedUri?.let { reviewToastVisible = false; onOpenPhotoLab(it) } },
                                modifier = Modifier.size(28.dp)
                            ) { Icon(Icons.Rounded.AutoFixHigh, "Edit", tint = accent, modifier = Modifier.size(16.dp)) }
                            IconButton(
                                onClick = {
                                    lastSavedUri?.let { u ->
                                        val i = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/jpeg"
                                            putExtra(Intent.EXTRA_STREAM, u)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(i, "Share Photo"))
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) { Icon(Icons.Rounded.Share, "Share", tint = Color.White, modifier = Modifier.size(15.dp)) }
                            IconButton(
                                onClick = {
                                    lastSavedUri?.let { u ->
                                        scope.launch {
                                            withContext(Dispatchers.IO) { mediaRepository.deleteMedia(u) }
                                            reviewToastVisible = false
                                            lastSavedUri = null
                                            lastThumb = null
                                            Toast.makeText(context, "Trashed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) { Icon(Icons.Rounded.DeleteOutline, "Trash", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp)) }
                        }
                    }

                    // Bottom-inside edge:
                    // - In Auto mode: whisper-quiet discreet Gallery thumbnail (left) + Customize palette dot (right)
                    //   so the 3-control bottom deck stays 100.0% PURE 1:1 (Not Boring) Camera!
                    // - In Manual mode: exact 1:1 minimalist telemetry strip from screenshot 1287!
                    if (isManualActive && !showFocusRing) {
                        Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                            // Subtle quick row for MF Focus Ring + aspect + timer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TinyGlassAction("MF") { showFocusRing = true; hapticsEngine.toggleClick() }
                                TinyGlassAction(prefs.aspectRatio.label) {
                                    val vals = AspectRatio.entries
                                    val next = vals[(vals.indexOf(prefs.aspectRatio) + 1) % vals.size]
                                    settings.updatePreferences { it.copy(aspectRatio = next) }
                                    hapticsEngine.toggleClick()
                                }
                                TinyGlassAction(if (prefs.selfTimer == SelfTimer.OFF) "TMR" else prefs.selfTimer.label) {
                                    val vals = SelfTimer.entries
                                    val next = vals[(vals.indexOf(prefs.selfTimer) + 1) % vals.size]
                                    settings.updatePreferences { it.copy(selfTimer = next) }
                                    hapticsEngine.toggleClick()
                                }
                                TinyGlassAction(if (controls.aeAfLocked) "LOCK" else "AE") {
                                    cameraController.updateControls { it.copy(aeAfLocked = !it.aeAfLocked) }
                                    hapticsEngine.focusLock()
                                }
                            }
                            ViewfinderManualReadoutBar(
                                evCompensation = controls.evCompensation,
                                shutterLabel = if (controls.isShutterManual) controls.formatShutter()
                                else ManualControlsState(shutterSpeedNs = liveShutterNs, exposureMode = ExposureMode.MANUAL).formatShutter(),
                                isoLabel = if (controls.isIsoManual) controls.iso.toString() else liveIso.toString(),
                                wbLabel = controls.formatWb(),
                                selectedParam = selectedManualParam,
                                accentColor = accent,
                                onSelectParam = { p ->
                                    selectedManualParam = p
                                    hapticsEngine.toggleClick()
                                    soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.55f)
                                },
                                modifier = Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                                        )
                                    )
                            )
                        }
                    } else if (!showFocusRing && hasCameraPermission) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Discreet 1-tap Gallery thumbnail inside viewfinder corner
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .border(1.dp, Color.White.copy(alpha = 0.32f), RoundedCornerShape(10.dp))
                                    .clickable { hapticsEngine.toggleClick(); onOpenGallery() },
                                contentAlignment = Alignment.Center
                            ) {
                                if (lastThumb != null) {
                                    Image(
                                        bitmap = lastThumb!!.asImageBitmap(),
                                        contentDescription = "Gallery",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.PhotoLibrary, "Gallery", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                                }
                            }

                            // Discreet 1-tap 3D Body Customizer button inside viewfinder corner
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.42f))
                                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                    .clickable {
                                        soundEngine.play(SoundEngine.SoundKey.MORPH_WHOOSH, 0.7f)
                                        hapticsEngine.toggleClick()
                                        onOpenCustomizer()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Palette, "Customize Body", tint = accent, modifier = Modifier.size(17.dp))
                            }
                        }
                    }

                    // Countdown digits
                    if (countdown > 0) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center)) {
                            Text(countdown.toString(), fontSize = 86.sp, fontWeight = FontWeight.Black, color = accent)
                            Text("Tap shutter to cancel", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                        }
                    }

                    // Pull-up Precision Focus Ring
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showFocusRing,
                        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                    ) {
                        PrecisionFocusRing(
                            skin = skin,
                            focusNormalized = controls.focusDistance,
                            isManualFocus = controls.isFocusManual,
                            focusLabel = controls.formatFocus(),
                            macroLabel = controls.minFocusLabel(),
                            peakingEnabled = prefs.showFocusPeaking,
                            onFocusChange = { d ->
                                cameraController.updateControls { it.copy(isFocusManual = true, focusDistance = d) }
                            },
                            onToggleManual = {
                                cameraController.updateControls { it.copy(isFocusManual = !it.isFocusManual) }
                                hapticsEngine.toggleClick()
                            },
                            onTogglePeaking = {
                                settings.updatePreferences { it.copy(showFocusPeaking = !it.showFocusPeaking) }
                                hapticsEngine.toggleClick()
                            },
                            onClose = { showFocusRing = false },
                            onTick = {
                                soundEngine.play(SoundEngine.SoundKey.FOCUS_TICK, 0.52f)
                                hapticsEngine.focusTick()
                            }
                        )
                    }

                    if (flashOverlayAlpha > 0f) {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = flashOverlayAlpha)))
                    }
                }

                Spacer(Modifier.height(deckGap))

                // =========================================================================
                // BOTTOM DECK (Exact 1:1 3-CONTROL silhouette matching screenshots 1287 & 1328!)
                // [VERTICAL LENS TOGGLE]    [MASSIVE WHITE + SHUTTER COIN]    [AMBER VERTICAL DIAL]
                // =========================================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(bottomDeckH),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: Vertical recessed Lens Selector pill (1×, 0.5×, 2×, Front)
                    VerticalLensToggle(
                        currentLabel = currentLens?.label ?: "1×",
                        isFront = currentLens?.isFront == true,
                        skin = skin,
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onCycleLens = { step -> cyclePhysicalLens(step) },
                        modifier = Modifier
                            .width(sideColW)
                            .fillMaxHeight(0.92f)
                    )

                    // Center: MASSIVE smooth ceramic/pearl 3D domed Shutter Coin with thin "+"
                    NotBoringShutterCoin(
                        skin = skin,
                        diameter = shutterDiameter,
                        isVideoMode = captureMode == CaptureMode.VIDEO,
                        isRecording = isRecording,
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onShutterClick = { executeShutter() },
                        onWheelStep = { step -> scrubShutterWheel(step) }
                    )

                    // Right: Glowing Amber vertical 3D ribbed cylinder Action Drum Dial
                    VerticalRibbedDrumDial(
                        dialColor = accent,
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onStep = { step -> scrubActionDial(step) },
                        modifier = Modifier
                            .width(sideColW)
                            .fillMaxHeight(0.94f)
                    )
                }
            }
        }

        if (screenGelFlashVisible) {
            Box(modifier = Modifier.fillMaxSize().background(Color(prefs.activeFlashGel.colorHex)))
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.58f))
            .border(0.8.dp, color.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black, color = color)
    }
}

@Composable
private fun TinyGlassAction(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(0.8.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
