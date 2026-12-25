package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.data.SettingsRepository
import com.oddshot.camera.engine.*
import com.oddshot.camera.model.*
import com.oddshot.camera.ui.components.*
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.isLightSurface
import com.oddshot.camera.ui.theme.lighten
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    val bodyColor = Color(skin.bodyColor)
    val topPlateColor = Color(skin.topPlateColor)
    val dialColor = Color(skin.dialColor)
    val accent = Color(skin.accentColor)
    val chromeBorder = if (bodyColor.isLightSurface()) Color.Black.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.16f)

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
    var showFocusRing by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var timerJob by remember { mutableStateOf<Job?>(null) }
    var flashOverlayAlpha by remember { mutableFloatStateOf(0f) }
    var screenGelFlashVisible by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var histogram by remember { mutableStateOf(HistogramData()) }
    var currentLeakSeed by remember { mutableIntStateOf(0) }

    // Buffers for 2X Double Exposure AND Half-Frame diptych
    var firstFrameBmp by remember { mutableStateOf<Bitmap?>(null) }

    // Last shot thumbnail + 1-second instant photo review toast
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var lastSavedUri by remember { mutableStateOf<Uri?>(null) }
    var reviewToastVisible by remember { mutableStateOf(false) }
    var reviewTrigger by remember { mutableIntStateOf(0) }

    // Load active 3D LUT bitmap atlas safely (recycling old atlas when replaced)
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
            delay(3600)
            reviewToastVisible = false
        }
    }

    val effectiveBorder = if (prefs.borderOverride) prefs.borderStyle else activeCamera.defaultBorder
    val effectiveDateFmt = if (prefs.dateStampOverride) prefs.dateStampFormat
    else if (activeCamera.defaultDateStamp) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF

    val uniforms = remember(
        activeCamera, activeProfile, prefs, activeLensAttachment, activeLut,
        controls.evCompensation, firstFrameBmp, captureMode, currentLeakSeed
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
            showZebras = prefs.showZebras,
            zebraThreshold = prefs.zebraThreshold,
            showPeaking = prefs.showFocusPeaking && controls.isFocusManual,
            peakingColor = prefs.peakingColor,
            doubleExpAlpha = if (captureMode == CaptureMode.DOUBLE_EXP && firstFrameBmp != null) 0.48f else 0f,
            evBias = controls.evCompensation,
            removeGrain = prefs.removeGrain,
            dust = if (prefs.dustScratchesEnabled) 0.45f else 0f,
            leakSeed = currentLeakSeed,
            flashGelHex = if (prefs.activeFlashGel != FlashGel.NONE) prefs.activeFlashGel.colorHex else 0L,
            aspect = prefs.aspectRatio.previewRatio
        )
    }

    val orderedVisibleCameras = remember(prefs.cameraOrder, prefs.hiddenCameraIds) {
        val byId = FilmCameraCatalog.ALL.associateBy { it.id }
        val ordered = prefs.cameraOrder.mapNotNull { byId[it] } +
            FilmCameraCatalog.ALL.filter { it.id !in prefs.cameraOrder }
        ordered.filter { !prefs.hiddenCameraIds.contains(it.id) }.ifEmpty { listOf(FilmCameraCatalog.ALL.first()) }
    }

    fun applyDialStep(assignment: DialAssignment, step: Int) {
        when (assignment) {
            DialAssignment.STYLE -> {
                if (isRecording) return
                val idx = orderedVisibleCameras.indexOfFirst { it.id == prefs.activeCameraId }.coerceAtLeast(0)
                val next = orderedVisibleCameras[((idx + step) % orderedVisibleCameras.size + orderedVisibleCameras.size) % orderedVisibleCameras.size]
                settings.updatePreferences {
                    it.copy(
                        activeCameraId = next.id,
                        activeProfileId = next.profiles.firstOrNull()?.id ?: "",
                        borderOverride = false,
                        dateStampOverride = false
                    )
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.72f)
                hapticsEngine.dialTick()
            }
            DialAssignment.EV -> {
                cameraController.updateControls { c ->
                    c.copy(exposureMode = ExposureMode.AUTO, evCompensation = (c.evCompensation + step * 0.25f).coerceIn(-3f, 3f))
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.65f)
                hapticsEngine.dialTick()
            }
            DialAssignment.ISO -> {
                val stops = listOf(50, 100, 200, 400, 800, 1600, 3200)
                cameraController.updateControls { c ->
                    val idx = stops.indexOfFirst { it >= c.iso }.takeIf { it >= 0 } ?: 1
                    val nextIso = stops[(idx + step).coerceIn(0, stops.lastIndex)]
                    val nextMode = if (c.exposureMode == ExposureMode.MANUAL) ExposureMode.MANUAL else ExposureMode.ISO_PRIORITY
                    c.copy(exposureMode = nextMode, iso = nextIso)
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.65f)
                hapticsEngine.dialTick()
            }
            DialAssignment.SHUTTER -> {
                val speedsNs = listOf(
                    250_000L, 500_000L, 1_000_000L, 2_000_000L, 4_000_000L,
                    8_000_000L, 16_666_666L, 33_333_333L, 66_666_666L, 125_000_000L, 250_000_000L
                )
                cameraController.updateControls { c ->
                    val idx = speedsNs.indexOfFirst { it >= c.shutterSpeedNs }.takeIf { it >= 0 } ?: 5
                    val nextSs = speedsNs[(idx + step).coerceIn(0, speedsNs.lastIndex)]
                    val nextMode = if (c.exposureMode == ExposureMode.MANUAL) ExposureMode.MANUAL else ExposureMode.SHUTTER_PRIORITY
                    c.copy(exposureMode = nextMode, shutterSpeedNs = nextSs)
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.65f)
                hapticsEngine.dialTick()
            }
            DialAssignment.WHITE_BALANCE -> {
                cameraController.updateControls { c ->
                    c.copy(isWbAuto = false, whiteBalanceKelvin = (c.whiteBalanceKelvin + step * 250).coerceIn(2500, 8500))
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.6f)
                hapticsEngine.dialTick()
            }
            DialAssignment.GRAIN -> {
                settings.updatePreferences {
                    it.copy(filmIntensity = (it.filmIntensity + step * 0.08f).coerceIn(0f, 1f))
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.55f)
                hapticsEngine.dialTick()
            }
            DialAssignment.ZOOM -> {
                cameraController.updateControls { c ->
                    c.copy(zoomRatio = (c.zoomRatio + step * 0.2f).coerceIn(c.minZoom, c.maxZoom))
                }
                hapticsEngine.focusTick()
            }
        }
    }

    fun dialValueLabel(assignment: DialAssignment): String = when (assignment) {
        DialAssignment.STYLE -> activeCamera.code
        DialAssignment.EV -> controls.formatEv()
        DialAssignment.ISO -> controls.formatIso()
        DialAssignment.SHUTTER -> controls.formatShutter()
        DialAssignment.WHITE_BALANCE -> controls.formatWb()
        DialAssignment.GRAIN -> "${(prefs.filmIntensity * 100).toInt()}%"
        DialAssignment.ZOOM -> String.format("%.1f×", controls.zoomRatio)
    }

    fun executeShutter() {
        // Cancel running self-timer on second shutter press!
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
                        if (savedUri != null) "Video saved to OddShot Roll!" else "Clip too short / failed",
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
            flashOverlayAlpha = 0.82f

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

                // Frame 1 of 2 for Double Exposure OR Half-Frame Diptych!
                if ((captureMode == CaptureMode.DOUBLE_EXP || captureMode == CaptureMode.HALF_FRAME) && firstFrameBmp == null) {
                    firstFrameBmp = bundle.bitmap
                    isCapturing = false
                    soundEngine.play(SoundEngine.SoundKey.FILM_WIND, 0.75f)
                    val label = if (captureMode == CaptureMode.HALF_FRAME) "Half-Frame 1/2" else "Double Exp 1/2"
                    Toast.makeText(context, "$label captured! Frame shot 2.", Toast.LENGTH_SHORT).show()
                    return@capturePhoto
                }

                val prevFrame = firstFrameBmp
                firstFrameBmp = null
                val frameNum = settings.nextRollFrameNumber()

                scope.launch(Dispatchers.Default) {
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
                        lutIntensity = prefs.lutIntensity,
                        filmIntensity = prefs.filmIntensity, // Respect user's slider 0..100%!
                        hdrRecovery = prefs.hdrLevel.amount,
                        leakSeed = shotSeed,
                        dustScratches = if (prefs.dustScratchesEnabled) 0.45f else 0f,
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

                    val savedUri = mediaRepository.saveJpeg(
                        bitmap = processed,
                        tag = "ODDSHOT_${activeCamera.code.replace(" ", "")}",
                        quality = prefs.jpegQuality,
                        iso = bundle.iso,
                        shutterNs = bundle.shutterNs,
                        cameraLabel = activeCamera.code
                    )

                    if (savedUri != null) {
                        settings.saveRecipeForMedia(savedUri.toString(), recipe)
                        if (origUri != null) settings.saveOriginalPairUri(savedUri.toString(), origUri.toString())
                    }

                    val thumbScale = 180f / maxOf(processed.width, processed.height).coerceAtLeast(1)
                    val thumb = Bitmap.createScaledBitmap(
                        processed,
                        (processed.width * thumbScale).toInt().coerceAtLeast(1),
                        (processed.height * thumbScale).toInt().coerceAtLeast(1),
                        true
                    )

                    if (prevFrame != null && prevFrame !== bundle.bitmap) prevFrame.recycle()
                    bundle.bitmap.recycle()
                    processed.recycle()

                    withContext(Dispatchers.Main) {
                        lastThumb = thumb
                        lastSavedUri = savedUri
                        reviewToastVisible = savedUri != null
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(topPlateColor.lighten(0.06f), bodyColor, bodyColor.darken(0.28f))
                )
            )
    ) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Responsive dynamic tilt specular light sweep
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.09f), Color.Transparent),
                        center = Offset(
                            x = wPx * (0.5f + tiltState.x * 0.38f),
                            y = hPx * (0.28f + tiltState.y * 0.25f)
                        ),
                        radius = maxOf(wPx, hPx) * 0.72f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // === TOP PLATE ===
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            soundEngine.play(SoundEngine.SoundKey.MORPH_WHOOSH, 0.7f)
                            hapticsEngine.toggleClick()
                            onOpenCustomizer()
                        },
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(topPlateColor.lighten(0.10f))
                            .border(1.dp, chromeBorder, RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.Palette, "Customize Body", tint = accent, modifier = Modifier.size(19.dp))
                    }

                    TactileDialStrip(
                        dialColor = dialColor,
                        accentColor = accent,
                        label = prefs.primaryDialAssignment.label,
                        valueLabel = dialValueLabel(prefs.primaryDialAssignment),
                        onStep = { step -> applyDialStep(prefs.primaryDialAssignment, step) },
                        onTapLabel = {
                            val list = DialAssignment.entries
                            val next = list[(list.indexOf(prefs.primaryDialAssignment) + 1) % list.size]
                            settings.updatePreferences { it.copy(primaryDialAssignment = next) }
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                            hapticsEngine.toggleClick()
                        },
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                            hapticsEngine.toggleClick()
                            onOpenSettings()
                        },
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(topPlateColor.lighten(0.10f))
                            .border(1.dp, chromeBorder, RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.Tune, "Settings", tint = Color(skin.textColor), modifier = Modifier.size(19.dp))
                    }
                }

                OledLcdStrip(
                    skin = skin,
                    isoLabel = if (controls.isIsoManual) controls.iso.toString() else liveIso.toString(),
                    shutterLabel = if (controls.isShutterManual) controls.formatShutter()
                    else ManualControlsState(shutterSpeedNs = liveShutterNs, exposureMode = ExposureMode.MANUAL).formatShutter(),
                    evLabel = controls.formatEv(),
                    wbLabel = controls.formatWb(),
                    focusLabel = controls.formatFocus(),
                    modeShort = controls.exposureMode.label.take(4).uppercase(),
                    cameraCode = activeCamera.code,
                    isManual = controls.isManualMode,
                    onIsoTap = {
                        settings.updatePreferences { it.copy(primaryDialAssignment = DialAssignment.ISO) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                    },
                    onShutterTap = {
                        settings.updatePreferences { it.copy(primaryDialAssignment = DialAssignment.SHUTTER) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                    },
                    onEvTap = {
                        cameraController.updateControls { it.copy(evCompensation = 0f, aeAfLocked = false) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                    },
                    onWbTap = {
                        if (!controls.isWbAuto) cameraController.updateControls { it.copy(isWbAuto = true) }
                        else settings.updatePreferences { it.copy(primaryDialAssignment = DialAssignment.WHITE_BALANCE) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                    },
                    onFocusTap = {
                        showFocusRing = !showFocusRing
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                    }
                )
            }

            Spacer(Modifier.height(8.dp))

            // === VIEWFINDER WINDOW (Overlays clipped cleanly inside preview frame!) ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black)
                    .border(
                        width = 2.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.9f), chromeBorder)
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    val targetPreviewRatio = if (captureMode == CaptureMode.HALF_FRAME) 0.68f else prefs.aspectRatio.previewRatio
                    Box(
                        modifier = Modifier
                            .aspectRatio(targetPreviewRatio, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        GlCameraPreview(
                            uniforms = uniforms,
                            lutBitmap = activeLutBitmap,
                            doubleExposureBitmap = if (captureMode == CaptureMode.DOUBLE_EXP) firstFrameBmp else null,
                            sampleHistogram = prefs.showHistogram,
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

                        // Guides clipped inside the ACTUAL active aspect frame!
                        CompositionGridOverlay(gridType = prefs.gridType)
                        if (prefs.showHorizonLevel) {
                            HorizonLevelOverlay(
                                rollDegrees = tiltState.rollDegrees,
                                pitchDegrees = tiltState.pitchDegrees,
                                accentColor = accent,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        DateStampPreview(
                            format = effectiveDateFmt,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Rounded.CameraAlt, null, tint = accent, modifier = Modifier.size(48.dp))
                        Text("Camera Access Required", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("OddShot processes everything 100% locally on your device.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                        TactilePillButton(text = "ENABLE CAMERA", active = true, skin = skin, onClick = onRequestPermissions, height = 40.dp)
                    }
                }

                // Live camera error banner if hardware reports an issue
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

                if (captureMode == CaptureMode.VIDEO) {
                    CamcorderHudOverlay(
                        cameraCode = activeCamera.code,
                        videoFps = activeCamera.videoFps,
                        isRecording = isRecording,
                        elapsedSeconds = recordingSeconds,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                if (prefs.showHistogram) {
                    LiveHistogramOverlay(
                        data = histogram,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, end = 10.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, start = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (activeLensAttachment.type != LensType.NONE) StatusChip(activeLensAttachment.code, Color(activeLensAttachment.accentHex))
                    if (activeLut != null) StatusChip("LUT", accent)
                    if (prefs.processingMode == ProcessingMode.RAW_PLUS_JPG && currentLens?.supportsRaw == true) StatusChip("DNG", Color(0xFF34D399))
                    if (controls.aeAfLocked) StatusChip("AE/AF LOCK", Color(0xFFFFD166))
                    if (captureMode == CaptureMode.DOUBLE_EXP) StatusChip(if (firstFrameBmp == null) "2X 1/2" else "2X 2/2", Color(0xFFFFD166))
                    if (captureMode == CaptureMode.HALF_FRAME) StatusChip(if (firstFrameBmp == null) "½ 1/2" else "½ 2/2", Color(0xFF60B5FF))
                }

                // Optical rear zoom selector pills (hidden when front camera is active)
                if (lenses.isNotEmpty() && currentLens?.isFront != true && !isRecording) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.56f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        lenses.filter { !it.isFront }.forEach { lens ->
                            val sel = currentLens?.id == lens.id
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) accent else Color.Transparent)
                                    .clickable {
                                        cameraController.switchLens(lens)
                                        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f)
                                        hapticsEngine.dialTick()
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = lens.label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (sel) accent.contrastInk() else Color.White
                                )
                            }
                        }
                    }
                }

                // Dedicated one-tap Flip Front/Back button
                if (lenses.any { it.isFront } && !isRecording) {
                    IconButton(
                        onClick = {
                            cameraController.flipFrontBack()
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.8f)
                            hapticsEngine.toggleClick()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 10.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    ) {
                        Icon(Icons.Rounded.Cameraswitch, "Flip Camera", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                if (countdown > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center)) {
                        Text(countdown.toString(), fontSize = 86.sp, fontWeight = FontWeight.Black, color = accent)
                        Text("TAP SHUTTER TO CANCEL", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.8f))
                    }
                }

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
                            soundEngine.play(SoundEngine.SoundKey.FOCUS_TICK, 0.5f)
                            hapticsEngine.focusTick()
                        }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = reviewToastVisible && lastThumb != null,
                    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xEE14131A))
                            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            bitmap = lastThumb!!.asImageBitmap(),
                            contentDescription = "Just captured",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Text("SAVED", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Black, color = accent)
                        IconButton(
                            onClick = { lastSavedUri?.let { reviewToastVisible = false; onOpenPhotoLab(it) } },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, "Lab", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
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
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Rounded.Share, "Share", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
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
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, "Trash", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (flashOverlayAlpha > 0f) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = flashOverlayAlpha)))
                }
            }

            Spacer(Modifier.height(10.dp))

            // === BOTTOM CONTROL DECK ===
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TactilePillButton(
                        text = "⚡${prefs.flashMode.label}",
                        active = prefs.flashMode != FlashMode.OFF,
                        skin = skin,
                        onClick = {
                            val vals = FlashMode.entries
                            val next = vals[(vals.indexOf(prefs.flashMode) + 1) % vals.size]
                            settings.updatePreferences { it.copy(flashMode = next) }
                            cameraController.setFlashMode(next)
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp,
                        modifier = Modifier.weight(1f)
                    )
                    TactilePillButton(
                        text = "⏱${prefs.selfTimer.label}",
                        active = prefs.selfTimer != SelfTimer.OFF,
                        skin = skin,
                        onClick = {
                            val vals = SelfTimer.entries
                            val next = vals[(vals.indexOf(prefs.selfTimer) + 1) % vals.size]
                            settings.updatePreferences { it.copy(selfTimer = next) }
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp,
                        modifier = Modifier.weight(0.95f)
                    )
                    TactilePillButton(
                        text = prefs.aspectRatio.label,
                        active = false,
                        skin = skin,
                        onClick = {
                            val vals = AspectRatio.entries
                            val next = vals[(vals.indexOf(prefs.aspectRatio) + 1) % vals.size]
                            settings.updatePreferences { it.copy(aspectRatio = next) }
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp,
                        modifier = Modifier.weight(0.95f)
                    )
                    TactilePillButton(
                        text = if (effectiveDateFmt != DateStampFormat.OFF) "DATE" else "NO DT",
                        active = effectiveDateFmt != DateStampFormat.OFF,
                        skin = skin,
                        onClick = {
                            val next = if (effectiveDateFmt == DateStampFormat.OFF) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF
                            settings.updatePreferences { it.copy(dateStampFormat = next, dateStampOverride = true) }
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp,
                        modifier = Modifier.weight(1f)
                    )
                    TactilePillButton(
                        text = if (controls.aeAfLocked) "AE🔒" else "AE🔓",
                        active = controls.aeAfLocked,
                        skin = skin,
                        onClick = {
                            cameraController.updateControls { it.copy(aeAfLocked = !it.aeAfLocked) }
                            hapticsEngine.focusLock()
                        },
                        height = 28.dp,
                        modifier = Modifier.weight(0.95f)
                    )
                }

                // Capture Mode Selector: PHOTO / VIDEO / 2X EXP / ½ FRAME
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CaptureMode.entries.forEach { mode ->
                        val active = captureMode == mode
                        Text(
                            text = mode.label,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                            color = if (active) accent else Color(skin.textColor).copy(alpha = 0.45f),
                            letterSpacing = 0.9.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (!isRecording) {
                                        captureMode = mode
                                        if (mode != CaptureMode.DOUBLE_EXP && mode != CaptureMode.HALF_FRAME) {
                                            firstFrameBmp?.recycle()
                                            firstFrameBmp = null
                                        }
                                        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f)
                                        hapticsEngine.dialTick()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Main Hardware Deck
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(width = 68.dp, height = 72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(topPlateColor.lighten(0.08f))
                            .border(1.2.dp, Color(activeCamera.accentHex).copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                            .clickable {
                                if (!isRecording) {
                                    soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.75f)
                                    hapticsEngine.toggleClick()
                                    onOpenShelf()
                                }
                            }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        FilmCameraGlyph(
                            style = activeCamera.bodyStyle,
                            bodyColor = Color(activeCamera.bodyHex),
                            accentColor = Color(activeCamera.accentHex),
                            modifier = Modifier.size(width = 42.dp, height = 28.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(activeCamera.code, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color(skin.textColor), maxLines = 1)
                    }

                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF14131A))
                            .border(1.4.dp, chromeBorder, RoundedCornerShape(14.dp))
                            .clickable { hapticsEngine.toggleClick(); onOpenGallery() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (lastThumb != null) {
                            Image(bitmap = lastThumb!!.asImageBitmap(), contentDescription = "Gallery", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Rounded.PhotoLibrary, "Gallery", tint = Color.White.copy(alpha = 0.75f))
                        }
                    }

                    ShutterButtonWithWheel(
                        skin = skin,
                        isVideoMode = captureMode == CaptureMode.VIDEO,
                        isRecording = isRecording,
                        wheelValueLabel = "${prefs.shutterWheelAssignment.label} ${dialValueLabel(prefs.shutterWheelAssignment)}",
                        tiltX = tiltState.x,
                        tiltY = tiltState.y,
                        onShutterClick = { executeShutter() },
                        onWheelStep = { step -> applyDialStep(prefs.shutterWheelAssignment, step) }
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(topPlateColor.lighten(0.08f))
                            .border(1.dp, chromeBorder, RoundedCornerShape(14.dp))
                            .clickable { hapticsEngine.toggleClick(); onOpenPhotoLab(lastSavedUri) },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, "Photo Lab", tint = accent, modifier = Modifier.size(19.dp))
                        Text("LAB", fontFamily = FontFamily.Monospace, fontSize = 8.sp, fontWeight = FontWeight.Black, color = Color(skin.textColor))
                    }

                    // Exposure Mode Cycle: A (Auto) -> S (Shutter Priority) -> I (ISO Priority) -> M (Manual)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(width = 68.dp, height = 72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (controls.isManualMode) accent.copy(alpha = 0.22f) else topPlateColor.lighten(0.08f))
                            .border(1.dp, if (controls.isManualMode) accent else chromeBorder, RoundedCornerShape(16.dp))
                            .clickable {
                                val modes = ExposureMode.entries
                                val next = modes[(modes.indexOf(controls.exposureMode) + 1) % modes.size]
                                cameraController.updateControls { it.copy(exposureMode = next) }
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                                hapticsEngine.toggleClick()
                            },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            controls.exposureMode.shortLabel,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = if (controls.isManualMode) accent else Color(skin.textColor)
                        )
                        Text(
                            controls.exposureMode.label.take(7).uppercase(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(skin.textColor).copy(alpha = 0.72f),
                            letterSpacing = 0.4.sp
                        )
                    }
                }
            }
        }

        if (screenGelFlashVisible) {
            Box(modifier = Modifier.fillMaxSize().background(Color(prefs.activeFlashGel.colorHex)))
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.8.dp, color.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            color = color
        )
    }
}
