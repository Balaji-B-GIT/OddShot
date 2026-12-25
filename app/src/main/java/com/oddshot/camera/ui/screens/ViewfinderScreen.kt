package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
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
    val accent = Color(skin.accentColor)
    val plateInk = topPlateColor.contrastInk()
    val bodyInk = bodyColor.contrastInk()
    val isLightBody = bodyColor.isLightSurface()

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

    var firstFrameBmp by remember { mutableStateOf<Bitmap?>(null) }

    // Last shot Polaroid thumbnail + slide-down instant print review card
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var lastSavedUri by remember { mutableStateOf<Uri?>(null) }
    var reviewToastVisible by remember { mutableStateOf(false) }
    var reviewTrigger by remember { mutableIntStateOf(0) }
    var freshShotPulse by remember { mutableIntStateOf(0) }

    // Load active 3D LUT bitmap atlas safely off the UI thread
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
            delay(3800)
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
            showZebras = prefs.showZebras && prefs.proModeEnabled,
            zebraThreshold = prefs.zebraThreshold,
            showPeaking = prefs.showFocusPeaking && controls.isFocusManual,
            peakingColor = prefs.peakingColor,
            doubleExpAlpha = if (captureMode == CaptureMode.DOUBLE_EXP && firstFrameBmp != null) 0.48f else 0f,
            doubleExpAspect = firstFrameBmp?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: prefs.aspectRatio.previewRatio,
            evBias = controls.evCompensation,
            removeGrain = prefs.removeGrain,
            dust = if (prefs.dustScratchesEnabled) 0.42f else 0f,
            leakSeed = currentLeakSeed,
            flashGelHex = if (prefs.activeFlashGel != FlashGel.NONE) prefs.activeFlashGel.colorHex else 0L,
            aspect = prefs.aspectRatio.previewRatio
        )
    }

    // Drum dial cycles ONLY photo stocks unless the user explicitly picked a camcorder from the Shelf!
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
        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.78f)
        hapticsEngine.dialTick()
    }

    fun applyDialStep(assignment: DialAssignment, step: Int) {
        when (assignment) {
            DialAssignment.STYLE -> stepFilmStock(step)
            DialAssignment.EV -> {
                cameraController.updateControls { c ->
                    c.copy(evCompensation = (c.evCompensation + step * 0.25f).coerceIn(-3f, 3f))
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
            flashOverlayAlpha = 0.84f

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
                    Toast.makeText(context, "$label snapped! Take shot 2.", Toast.LENGTH_SHORT).show()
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

                    val thumbScale = 200f / maxOf(processed.width, processed.height).coerceAtLeast(1)
                    val thumb = Bitmap.createScaledBitmap(
                        processed,
                        (processed.width * thumbScale).toInt().coerceAtLeast(1),
                        (processed.height * thumbScale).toInt().coerceAtLeast(1),
                        true
                    )

                    // Let GC reclaim prevFrame safely after GL thread releases its texture upload reference
                    bundle.bitmap.recycle()
                    processed.recycle()

                    withContext(Dispatchers.Main) {
                        lastThumb = thumb
                        lastSavedUri = savedUri
                        reviewToastVisible = savedUri != null
                        reviewTrigger++
                        freshShotPulse++
                        isCapturing = false
                    }
                }
            }
        }
    }

    LaunchedEffect(externalShutterTrigger) {
        if (externalShutterTrigger > 0) executeShutter()
    }

    // === FULL-SCREEN PHYSICAL 3D CAMERA SHELL ===
    CameraBodyChassis(
        skin = skin,
        tiltX = tiltState.x,
        tiltY = tiltState.y,
        topPlateHeightDp = 56.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // === TOP PLATE: Clean physical push-buttons + classic film frame window ===
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Customize 3D Body Button (morphs smoothly into Customizer!)
                    HardwareRoundPuck(
                        skin = skin,
                        size = 40.dp,
                        onClick = {
                            soundEngine.play(SoundEngine.SoundKey.MORPH_WHOOSH, 0.7f)
                            hapticsEngine.toggleClick()
                            onOpenCustomizer()
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Palette,
                            contentDescription = "Customize Body",
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Flash quick toggle
                    HardwareRoundPuck(
                        skin = skin,
                        size = 38.dp,
                        isActive = prefs.flashMode != FlashMode.OFF,
                        onClick = {
                            val vals = FlashMode.entries
                            val next = vals[(vals.indexOf(prefs.flashMode) + 1) % vals.size]
                            settings.updatePreferences { it.copy(flashMode = next) }
                            cameraController.setFlashMode(next)
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.68f)
                            hapticsEngine.toggleClick()
                        }
                    ) {
                        val icon = when (prefs.flashMode) {
                            FlashMode.OFF -> Icons.Rounded.FlashOff
                            FlashMode.AUTO -> Icons.Rounded.FlashAuto
                            FlashMode.ON -> Icons.Rounded.FlashOn
                            FlashMode.TORCH -> Icons.Rounded.FlashlightOn
                        }
                        Icon(
                            icon,
                            contentDescription = "Flash ${prefs.flashMode.label}",
                            tint = if (prefs.flashMode != FlashMode.OFF) accent.contrastInk() else plateInk.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Signature embossed top-plate badge + spinning 35mm frame counter window
                AnalogFrameCounter(
                    frameNumber = prefs.rollFrameCounter,
                    skin = skin,
                    onClick = {
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                        hapticsEngine.toggleClick()
                        onOpenShelf()
                    }
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Front/Back flip puck
                    if (lenses.any { it.isFront } && !isRecording) {
                        HardwareRoundPuck(
                            skin = skin,
                            size = 38.dp,
                            onClick = {
                                cameraController.flipFrontBack()
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.76f)
                                hapticsEngine.toggleClick()
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Cameraswitch,
                                contentDescription = "Flip Camera",
                                tint = plateInk.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Settings gear puck
                    HardwareRoundPuck(
                        skin = skin,
                        size = 40.dp,
                        onClick = {
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.68f)
                            hapticsEngine.toggleClick()
                            onOpenSettings()
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Settings",
                            tint = plateInk,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // === INSET RECESSED PHYSICAL VIEWFINDER GLASS ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .shadow(elevation = 10.dp, shape = RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF0A0A0D))
                    .border(
                        width = 4.5.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                if (isLightBody) Color(0xFF28262B) else Color.Black.copy(alpha = 0.92f),
                                if (isLightBody) Color(0xFF47434B) else topPlateColor.lighten(0.18f),
                                Color.Black.copy(alpha = 0.88f)
                            )
                        ),
                        shape = RoundedCornerShape(26.dp)
                    )
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasCameraPermission) {
                        val targetPreviewRatio = if (captureMode == CaptureMode.HALF_FRAME) 0.68f else prefs.aspectRatio.previewRatio
                        Box(
                            modifier = Modifier
                                .aspectRatio(targetPreviewRatio, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(6.dp))
                        ) {
                            GlCameraPreview(
                                uniforms = uniforms,
                                lutBitmap = activeLutBitmap,
                                doubleExposureBitmap = if (captureMode == CaptureMode.DOUBLE_EXP) firstFrameBmp else null,
                                sampleHistogram = prefs.showHistogram && prefs.proModeEnabled,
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

                            // Gentle viewfinder guides (only grid/level if enabled; date stamp glow)
                            CompositionGridOverlay(gridType = if (prefs.proModeEnabled) prefs.gridType else GridType.OFF)
                            if (prefs.showHorizonLevel && prefs.proModeEnabled) {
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
                            Text("Ready to Shoot!", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text(
                                "OddShot needs camera access.\nEverything stays 100% private on your phone.",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 12.sp
                            )
                            TactilePillButton(text = "ENABLE CAMERA", active = true, skin = skin, onClick = onRequestPermissions, height = 42.dp)
                        }
                    }

                    // Subtle physical curved glass corner reflection sheen
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawLine(
                            brush = Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                                start = Offset(0f, 0f),
                                end = Offset(size.width * 0.45f, size.height * 0.25f)
                            ),
                            start = Offset(12.dp.toPx(), 0f),
                            end = Offset(size.width * 0.45f, size.height * 0.12f),
                            strokeWidth = 6.dp.toPx()
                        )
                    }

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
                        if (!isRecording) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = if (prefs.showHistogram && prefs.proModeEnabled) 104.dp else 44.dp, end = 10.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.66f))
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

                    if (prefs.showHistogram && prefs.proModeEnabled) {
                        LiveHistogramOverlay(
                            data = histogram,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, end = 10.dp)
                        )
                    }

                    // Minimal contextual status pills (only shown when active!)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, start = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (activeLensAttachment.type != LensType.NONE) StatusChip(activeLensAttachment.code, Color(activeLensAttachment.accentHex))
                        if (activeLut != null) StatusChip("LUT", accent)
                        if (prefs.proModeEnabled && prefs.processingMode == ProcessingMode.RAW_PLUS_JPG && currentLens?.supportsRaw == true) StatusChip("DNG", Color(0xFF34D399))
                        if (controls.aeAfLocked) StatusChip("LOCK", Color(0xFFFFD166))
                        if (captureMode == CaptureMode.DOUBLE_EXP) StatusChip(if (firstFrameBmp == null) "2X • 1/2" else "2X • 2/2", Color(0xFFFFD166))
                        if (captureMode == CaptureMode.HALF_FRAME) StatusChip(if (firstFrameBmp == null) "½ • 1/2" else "½ • 2/2", Color(0xFF60B5FF))
                    }

                    // Clean optical zoom pill selector (rear lenses only)
                    if (lenses.isNotEmpty() && currentLens?.isFront != true && !isRecording && !showFocusRing) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black.copy(alpha = 0.54f))
                                .border(0.9.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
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
                                            soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.72f)
                                            hapticsEngine.dialTick()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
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

                    if (countdown > 0) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.align(Alignment.Center)) {
                            Text(countdown.toString(), fontSize = 86.sp, fontWeight = FontWeight.Black, color = accent)
                            Text("TAP SHUTTER TO CANCEL", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.85f))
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

                    // Playful mini Polaroid slide-down review card after every shot!
                    androidx.compose.animation.AnimatedVisibility(
                        visible = reviewToastVisible && lastThumb != null,
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .shadow(10.dp, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xF6F8F5EE))
                                .border(1.dp, Color.Black.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .rotate(-3f)
                                    .size(width = 36.dp, height = 42.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White)
                                    .border(0.6.dp, Color.Black.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
                                    .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 6.dp)
                            ) {
                                Image(
                                    bitmap = lastThumb!!.asImageBitmap(),
                                    contentDescription = "Just snapped",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Column {
                                Text("Snapped!", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(0xFF17161B))
                                Text(activeCamera.name, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF5E5A54))
                            }
                            IconButton(
                                onClick = { lastSavedUri?.let { reviewToastVisible = false; onOpenPhotoLab(it) } },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, "Edit", tint = Color(0xFF17161B), modifier = Modifier.size(16.dp))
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
                                Icon(Icons.Rounded.Share, "Share", tint = Color(0xFF17161B), modifier = Modifier.size(16.dp))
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
                                Icon(Icons.Rounded.DeleteOutline, "Trash", tint = Color(0xFFD93838), modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    if (flashOverlayAlpha > 0f) {
                        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = flashOverlayAlpha)))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // === EXPANDABLE PRO / MANUAL DECK (hidden by default until user flips A → M!) ===
            androidx.compose.animation.AnimatedVisibility(
                visible = prefs.proModeEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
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
                        isIsoManual = controls.isIsoManual,
                        isShutterManual = controls.isShutterManual,
                        onIsoTap = {
                            settings.updatePreferences { it.copy(shutterWheelAssignment = DialAssignment.ISO) }
                            val stops = listOf(50, 100, 200, 400, 800, 1600, 3200)
                            cameraController.updateControls { c ->
                                val nextIdx = (stops.indexOfFirst { it >= c.iso }.coerceAtLeast(0) + 1) % stops.size
                                c.copy(exposureMode = ExposureMode.ISO_PRIORITY, iso = stops[nextIdx])
                            }
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        },
                        onShutterTap = {
                            settings.updatePreferences { it.copy(shutterWheelAssignment = DialAssignment.SHUTTER) }
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        },
                        onEvTap = {
                            settings.updatePreferences { it.copy(shutterWheelAssignment = DialAssignment.EV) }
                            cameraController.updateControls { it.copy(evCompensation = 0f, aeAfLocked = false) }
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        },
                        onWbTap = {
                            if (!controls.isWbAuto) cameraController.updateControls { it.copy(isWbAuto = true) }
                            else settings.updatePreferences { it.copy(shutterWheelAssignment = DialAssignment.WHITE_BALANCE) }
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        },
                        onFocusTap = {
                            showFocusRing = !showFocusRing
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.65f)
                            hapticsEngine.toggleClick()
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TactilePillButton(
                            text = controls.exposureMode.shortLabel,
                            active = controls.isManualMode,
                            skin = skin,
                            onClick = {
                                val modes = ExposureMode.entries
                                val next = modes[(modes.indexOf(controls.exposureMode) + 1) % modes.size]
                                cameraController.updateControls { it.copy(exposureMode = next) }
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                                hapticsEngine.toggleClick()
                            },
                            height = 28.dp,
                            modifier = Modifier.weight(0.65f)
                        )
                        TactilePillButton(
                            text = if (prefs.selfTimer == SelfTimer.OFF) "TMR" else prefs.selfTimer.label,
                            active = prefs.selfTimer != SelfTimer.OFF,
                            skin = skin,
                            onClick = {
                                val vals = SelfTimer.entries
                                val next = vals[(vals.indexOf(prefs.selfTimer) + 1) % vals.size]
                                settings.updatePreferences { it.copy(selfTimer = next) }
                                hapticsEngine.toggleClick()
                            },
                            height = 28.dp,
                            modifier = Modifier.weight(0.85f)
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
                            modifier = Modifier.weight(0.9f)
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
                            modifier = Modifier.weight(0.95f)
                        )
                        TactilePillButton(
                            text = "MF",
                            active = showFocusRing,
                            skin = skin,
                            onClick = {
                                showFocusRing = !showFocusRing
                                hapticsEngine.toggleClick()
                            },
                            height = 28.dp,
                            modifier = Modifier.weight(0.65f)
                        )
                        TactilePillButton(
                            text = if (controls.aeAfLocked) "LOCK" else "AE",
                            active = controls.aeAfLocked,
                            skin = skin,
                            onClick = {
                                cameraController.updateControls { it.copy(aeAfLocked = !it.aeAfLocked) }
                                hapticsEngine.focusLock()
                            },
                            height = 28.dp,
                            modifier = Modifier.weight(0.80f)
                        )
                    }

                    // Photo-first creative shooting modes inside Pro Deck
                    if (!activeCamera.isVideoCamera) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(CaptureMode.PHOTO, CaptureMode.DOUBLE_EXP, CaptureMode.HALF_FRAME).forEach { mode ->
                                val active = captureMode == mode
                                Text(
                                    text = mode.label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                                    color = if (active) accent else bodyInk.copy(alpha = 0.55f),
                                    letterSpacing = 0.8.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (!isRecording) {
                                                captureMode = mode
                                                if (mode != CaptureMode.DOUBLE_EXP && mode != CaptureMode.HALF_FRAME) {
                                                    firstFrameBmp = null
                                                }
                                                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f)
                                                hapticsEngine.dialTick()
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // === HERO 3D CURVED FILM STYLE DRUM DIAL ===
            StyleFilmDrumDial(
                skin = skin,
                cameras = orderedPhotoCameras,
                activeCamera = activeCamera,
                onStep = { step -> stepFilmStock(step) },
                onOpenShelf = {
                    if (!isRecording) {
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.72f)
                        hapticsEngine.toggleClick()
                        onOpenShelf()
                    }
                }
            )

            Spacer(Modifier.height(10.dp))

            // === MAIN PHYSICAL HARDWARE DECK (sized for generous spacing even on 360dp phones) ===
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Big Physical A ↔ M Mechanical Flip Switch
                MechanicalProSwitch(
                    isProMode = prefs.proModeEnabled,
                    skin = skin,
                    onToggle = {
                        val next = !prefs.proModeEnabled
                        settings.updatePreferences { it.copy(proModeEnabled = next) }
                        if (!next) {
                            showFocusRing = false
                            cameraController.updateControls {
                                it.copy(
                                    exposureMode = ExposureMode.AUTO,
                                    isFocusManual = false,
                                    isWbAuto = true,
                                    aeAfLocked = false
                                )
                            }
                            if (captureMode == CaptureMode.DOUBLE_EXP || captureMode == CaptureMode.HALF_FRAME) {
                                firstFrameBmp = null
                                captureMode = CaptureMode.PHOTO
                            }
                        }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.85f, if (next) 1.08f else 0.92f)
                        hapticsEngine.toggleClick()
                    }
                )

                // Cute Slightly-Tilted Polaroid Print Gallery Button
                PolaroidGalleryPuck(
                    thumb = lastThumb,
                    tiltX = tiltState.x,
                    freshPulse = freshShotPulse,
                    onClick = {
                        hapticsEngine.toggleClick()
                        onOpenGallery()
                    }
                )

                // GIANT Coin-Sized 3D Domed Shutter Button + Knurled Collar
                ShutterButtonWithWheel(
                    skin = skin,
                    isVideoMode = captureMode == CaptureMode.VIDEO,
                    isRecording = isRecording,
                    wheelValueLabel = "${prefs.shutterWheelAssignment.label} ${dialValueLabel(prefs.shutterWheelAssignment)}",
                    showWheelLabel = prefs.proModeEnabled || controls.evCompensation != 0f,
                    tiltX = tiltState.x,
                    tiltY = tiltState.y,
                    onShutterClick = { executeShutter() },
                    onWheelStep = { step -> applyDialStep(prefs.shutterWheelAssignment, step) }
                )

                // Filters / Film Cameras Shelf Puck
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (!isRecording) {
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.72f)
                                hapticsEngine.toggleClick()
                                onOpenShelf()
                            }
                        }
                        .padding(vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(5.dp, RoundedCornerShape(14.dp))
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(topPlateColor.lighten(0.18f), topPlateColor, topPlateColor.darken(0.16f))
                                )
                            )
                            .border(1.4.dp, Color(activeCamera.accentHex).copy(alpha = 0.8f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        FilmCameraGlyph(
                            style = activeCamera.bodyStyle,
                            bodyColor = Color(activeCamera.bodyHex),
                            accentColor = Color(activeCamera.accentHex),
                            modifier = Modifier.size(width = 32.dp, height = 22.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "FILTERS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        color = bodyInk.copy(alpha = 0.80f),
                        letterSpacing = 0.4.sp,
                        maxLines = 1
                    )
                }

                // Quick Photo Lab Puck
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable {
                            hapticsEngine.toggleClick()
                            onOpenPhotoLab(lastSavedUri)
                        }
                ) {
                    HardwareRoundPuck(
                        skin = skin,
                        size = 40.dp,
                        onClick = {
                            hapticsEngine.toggleClick()
                            onOpenPhotoLab(lastSavedUri)
                        }
                    ) {
                        Icon(
                            Icons.Rounded.AutoFixHigh,
                            contentDescription = "Photo Lab",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "LAB",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        color = bodyInk.copy(alpha = 0.80f),
                        letterSpacing = 0.4.sp,
                        maxLines = 1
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
private fun StatusChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.9.dp, color.copy(alpha = 0.80f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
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
