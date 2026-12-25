package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The flagship OddShot Viewfinder screen:
 * Combines (Not Boring) Camera's 3D tactile skeuomorphic body, dynamic tilt specular lighting,
 * top purple/accent ribbed dial, recessed OLED LCD bar, pull-up Precision Focus Ring, rotatable
 * Shutter/EV wheel, and instant photo review toast with Dazz Cam's 18 vintage cameras, lenses,
 * color flash gels, double-exposure layering, camcorder recording, timestamps, and borders.
 */
@Composable
fun ViewfinderScreen(
    skin: CameraBodySkin,
    prefs: AppPreferences,
    luts: List<LutMetadata>,
    tiltState: TiltState,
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

    val bodyColor = Color(skin.bodyColor)
    val topPlateColor = Color(skin.topPlateColor)
    val dialColor = Color(skin.dialColor)
    val accent = Color(skin.accentColor)

    val lenses by cameraController.lenses.collectAsState()
    val currentLens by cameraController.currentLens.collectAsState()
    val controls by cameraController.controls.collectAsState()
    val liveIso by cameraController.liveIso.collectAsState()
    val liveShutterNs by cameraController.liveShutterNs.collectAsState()
    val isRecording by cameraController.isRecording.collectAsState()

    val activeCamera = remember(prefs.activeCameraId) { FilmCameraCatalog.byId(prefs.activeCameraId) }
    val activeProfile = remember(activeCamera, prefs.activeProfileId) {
        activeCamera.profiles.firstOrNull { it.id == prefs.activeProfileId } ?: activeCamera.profiles.firstOrNull()
    }
    val activeLensAttachment = remember(prefs.activeLensId) { LensAttachmentCatalog.byId(prefs.activeLensId) }

    var captureMode by remember { mutableStateOf(CaptureMode.PHOTO) }
    var showFocusRing by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var flashOverlayAlpha by remember { mutableFloatStateOf(0f) }
    var screenGelFlashVisible by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var histogram by remember { mutableStateOf(HistogramData()) }

    // Double exposure buffer
    var firstExposureBmp by remember { mutableStateOf<Bitmap?>(null) }

    // Last shot thumbnail + 1-second instant photo review toast
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var lastSavedUri by remember { mutableStateOf<Uri?>(null) }
    var reviewToastVisible by remember { mutableStateOf(false) }
    var reviewTrigger by remember { mutableIntStateOf(0) }

    // Load active 3D LUT bitmap atlas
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

    // Switch mode automatically if user picks a video camcorder
    LaunchedEffect(activeCamera.id) {
        if (activeCamera.isVideoCamera) captureMode = CaptureMode.VIDEO
        else if (captureMode == CaptureMode.VIDEO && !isRecording) captureMode = CaptureMode.PHOTO
    }

    // Video recording timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (true) {
                delay(1000)
                recordingSeconds++
            }
        }
    }

    // Instant Photo Review auto-hide
    LaunchedEffect(reviewTrigger) {
        if (reviewToastVisible) {
            delay(3600)
            reviewToastVisible = false
        }
    }

    // Build real-time GLSL shader uniforms
    val uniforms = remember(
        activeCamera, activeProfile, prefs, activeLensAttachment, activeLut,
        controls.evCompensation, firstExposureBmp
    ) {
        FilmShaderUniforms.fromCamera(
            camera = activeCamera,
            profile = activeProfile,
            filmIntensity = prefs.filmIntensity,
            lensType = activeLensAttachment.type,
            lutSize = activeLut?.size?.toFloat() ?: 0f,
            lutIntensity = prefs.lutIntensity,
            hdrAmount = prefs.hdrLevel.amount,
            showZebras = prefs.showZebras,
            zebraThreshold = prefs.zebraThreshold,
            showPeaking = prefs.showFocusPeaking && controls.isFocusManual,
            peakingColor = prefs.peakingColor,
            doubleExpAlpha = if (captureMode == CaptureMode.DOUBLE_EXP && firstExposureBmp != null) 0.48f else 0f,
            evBias = controls.evCompensation
        )
    }

    // Helper: adjust an assignable dial target
    fun applyDialStep(assignment: DialAssignment, step: Int) {
        when (assignment) {
            DialAssignment.STYLE -> {
                val visible = FilmCameraCatalog.ALL.filter { !prefs.hiddenCameraIds.contains(it.id) }
                if (visible.isNotEmpty()) {
                    val idx = visible.indexOfFirst { it.id == prefs.activeCameraId }.coerceAtLeast(0)
                    val next = visible[((idx + step) % visible.size + visible.size) % visible.size]
                    settings.updatePreferences {
                        it.copy(
                            activeCameraId = next.id,
                            activeProfileId = next.profiles.firstOrNull()?.id ?: ""
                        )
                    }
                    soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.72f)
                    hapticsEngine.dialTick()
                }
            }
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
                    c.copy(isManualMode = true, isIsoAuto = false, iso = nextIso)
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
                    c.copy(isManualMode = true, isShutterAuto = false, shutterSpeedNs = nextSs)
                }
                soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.65f)
                hapticsEngine.dialTick()
            }
            DialAssignment.WHITE_BALANCE -> {
                cameraController.updateControls { c ->
                    c.copy(
                        isManualMode = true,
                        isWbAuto = false,
                        whiteBalanceKelvin = (c.whiteBalanceKelvin + step * 250).coerceIn(2500, 8500)
                    )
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

    // Core capture execution
    fun executeShutter() {
        if (!hasCameraPermission) {
            onRequestPermissions()
            return
        }
        if (captureMode == CaptureMode.VIDEO) {
            if (isRecording) {
                soundEngine.play(SoundEngine.SoundKey.VIDEO_BEEP, 0.8f, 0.85f)
                hapticsEngine.shutterSnap()
                cameraController.stopVideoRecording(activeCamera.code) { savedUri ->
                    scope.launch(Dispatchers.Main) {
                        if (savedUri != null) {
                            Toast.makeText(context, "Video saved to OddShot Roll!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } else {
                if (!hasAudioPermission) {
                    onRequestPermissions()
                    return
                }
                soundEngine.play(SoundEngine.SoundKey.VIDEO_BEEP, 0.8f, 1.1f)
                hapticsEngine.shutterSnap()
                cameraController.setVideoExposureLock(prefs.videoExposureLock)
                cameraController.startVideoRecording(activeCamera.videoFps) { started ->
                    if (!started) {
                        scope.launch(Dispatchers.Main) {
                            Toast.makeText(context, "Unable to start recording", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            return
        }

        if (isCapturing) return
        val timerSec = prefs.selfTimer.seconds

        scope.launch {
            if (timerSec > 0) {
                for (i in timerSec downTo 1) {
                    countdown = i
                    soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f, if (i == 1) 1.35f else 1.0f)
                    hapticsEngine.dialTick()
                    delay(1000)
                }
                countdown = 0
            }

            isCapturing = true
            soundEngine.playShutter(activeCamera.soundType)
            hapticsEngine.shutterSnap()

            // Screen color-gel flash for front selfie camera
            if (currentLens?.isFront == true && prefs.flashMode == FlashMode.ON) {
                screenGelFlashVisible = true
                delay(140)
            }
            flashOverlayAlpha = 0.82f

            val wantRaw = prefs.processingMode == ProcessingMode.RAW_PLUS_JPG
            cameraController.capturePhoto(saveRawDng = wantRaw) { bundle ->
                flashOverlayAlpha = 0f
                screenGelFlashVisible = false
                if (bundle == null) {
                    isCapturing = false
                    scope.launch(Dispatchers.Main) {
                        Toast.makeText(context, "Capture failed", Toast.LENGTH_SHORT).show()
                    }
                    return@capturePhoto
                }

                // Double exposure shot 1? Store ghost buffer and wait for shot 2!
                if (captureMode == CaptureMode.DOUBLE_EXP && firstExposureBmp == null) {
                    firstExposureBmp = bundle.bitmap
                    isCapturing = false
                    soundEngine.play(SoundEngine.SoundKey.FILM_WIND, 0.75f)
                    scope.launch(Dispatchers.Main) {
                        Toast.makeText(context, "Frame 1/2 captured! Frame your second shot.", Toast.LENGTH_SHORT).show()
                    }
                    return@capturePhoto
                }

                val secondOverlay = if (captureMode == CaptureMode.DOUBLE_EXP) firstExposureBmp else null
                firstExposureBmp = null

                scope.launch(Dispatchers.Default) {
                    val useBorder = if (prefs.borderStyle != BorderStyle.NONE) prefs.borderStyle else activeCamera.defaultBorder
                    val useDate = if (prefs.dateStampFormat != DateStampFormat.OFF) prefs.dateStampFormat
                    else if (activeCamera.defaultDateStamp) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF

                    // Save original unstyled copy if requested (Dazz Cam favorite!)
                    val origUri = if (prefs.saveOriginalPair) {
                        mediaRepository.saveJpeg(
                            bitmap = secondOverlay ?: bundle.bitmap,
                            tag = "ODDSHOT_ORIG",
                            quality = 94,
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
                        filmIntensity = if (prefs.processingMode == ProcessingMode.BASIC) prefs.filmIntensity else prefs.filmIntensity.coerceAtLeast(0.85f),
                        hdrRecovery = prefs.hdrLevel.amount,
                        borderStyle = useBorder,
                        dateStampFormat = useDate,
                        lensType = activeLensAttachment.type,
                        cropRatio = prefs.aspectRatio
                    )

                    val processed = ImageProcessor.processBitmap(
                        source = secondOverlay ?: bundle.bitmap,
                        recipe = recipe,
                        lut = activeLut,
                        doubleExposureSecond = if (secondOverlay != null) bundle.bitmap else null,
                        maxOutputEdge = 2400
                    )

                    val savedUri = mediaRepository.saveJpeg(
                        bitmap = processed,
                        tag = "ODDSHOT_${activeCamera.code.replace(" ", "")}",
                        quality = 95,
                        iso = bundle.iso,
                        shutterNs = bundle.shutterNs,
                        cameraLabel = activeCamera.code
                    )

                    if (savedUri != null) {
                        settings.saveRecipeForMedia(savedUri.toString(), recipe)
                        if (origUri != null) {
                            settings.saveOriginalPairUri(savedUri.toString(), origUri.toString())
                        }
                    }

                    val thumbScale = 180f / maxOf(processed.width, processed.height).coerceAtLeast(1)
                    val thumb = Bitmap.createScaledBitmap(
                        processed,
                        (processed.width * thumbScale).toInt().coerceAtLeast(1),
                        (processed.height * thumbScale).toInt().coerceAtLeast(1),
                        true
                    )

                    if (secondOverlay != null && secondOverlay !== bundle.bitmap) secondOverlay.recycle()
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

    // Respond to hardware volume-key shutter
    LaunchedEffect(externalShutterTrigger) {
        if (externalShutterTrigger > 0) executeShutter()
    }

    // Full skeuomorphic 3D camera body shell
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(topPlateColor.lighten(0.06f), bodyColor, bodyColor.darken(0.28f))
                )
            )
    ) {
        // Dynamic tilt specular light sweep across entire camera body
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.085f), Color.Transparent),
                        center = Offset(
                            x = 540f + tiltState.x * 420f,
                            y = 380f + tiltState.y * 360f
                        ),
                        radius = 900f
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
            // === TOP PLATE: Ribbed physical dial + Quick action buttons ===
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Customize 3D Body Morph Trigger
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
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.Palette, "Customize Body", tint = accent, modifier = Modifier.size(19.dp))
                    }

                    // Signature (Not Boring) Camera top ribbed physical dial wheel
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

                    // Settings Trigger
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
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.Tune, "Settings", tint = Color(skin.textColor), modifier = Modifier.size(19.dp))
                    }
                }

                // Recessed dark OLED LCD telemetry strip
                OledLcdStrip(
                    skin = skin,
                    isoLabel = if (controls.isManualMode && !controls.isIsoAuto) controls.iso.toString() else liveIso.toString(),
                    shutterLabel = if (controls.isManualMode && !controls.isShutterAuto) controls.formatShutter()
                    else ManualControlsState(shutterSpeedNs = liveShutterNs, isManualMode = true).formatShutter(),
                    evLabel = controls.formatEv(),
                    wbLabel = controls.formatWb(),
                    focusLabel = controls.formatFocus(),
                    cameraCode = activeCamera.code,
                    isManual = controls.isManualMode,
                    onIsoTap = {
                        cameraController.updateControls { it.copy(isManualMode = !it.isManualMode, isIsoAuto = false) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                        hapticsEngine.toggleClick()
                    },
                    onShutterTap = {
                        settings.updatePreferences { it.copy(primaryDialAssignment = DialAssignment.SHUTTER) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                        hapticsEngine.toggleClick()
                    },
                    onEvTap = {
                        cameraController.updateControls { it.copy(evCompensation = 0f) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                        hapticsEngine.toggleClick()
                    },
                    onWbTap = {
                        settings.updatePreferences { it.copy(primaryDialAssignment = DialAssignment.WHITE_BALANCE) }
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                        hapticsEngine.toggleClick()
                    },
                    onFocusTap = {
                        showFocusRing = !showFocusRing
                        soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                        hapticsEngine.toggleClick()
                    }
                )
            }

            Spacer(Modifier.height(8.dp))

            // === VIEWFINDER WINDOW (Recessed Optical Glass Bezel) ===
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black)
                    .border(
                        width = 2.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.9f), Color.White.copy(alpha = 0.22f))
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    GlCameraPreview(
                        uniforms = uniforms,
                        lutBitmap = activeLutBitmap,
                        doubleExposureBitmap = firstExposureBmp,
                        sampleHistogram = prefs.showHistogram,
                        accentColor = accent,
                        onSurfaceTextureReady = { st: SurfaceTexture ->
                            cameraController.attachPreviewTexture(st)
                        },
                        onSurfaceTextureDestroyed = {
                            cameraController.detachPreviewTexture()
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
                            cameraController.flipFrontBack()
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.8f)
                            hapticsEngine.toggleClick()
                        },
                        onHistogramUpdate = { h -> histogram = h },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(prefs.aspectRatio.ratio, matchHeightConstraintsFirst = false)
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Rounded.CameraAlt, null, tint = accent, modifier = Modifier.size(48.dp))
                        Text("Camera Access Required", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("OddShot processes everything 100% locally on your device.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                        TactilePillButton(
                            text = "ENABLE CAMERA",
                            active = true,
                            skin = skin,
                            onClick = onRequestPermissions,
                            height = 40.dp
                        )
                    }
                }

                // Composition Grid
                CompositionGridOverlay(gridType = prefs.gridType)

                // Spirit Horizon Level
                if (prefs.showHorizonLevel) {
                    HorizonLevelOverlay(
                        rollDegrees = tiltState.rollDegrees,
                        accentColor = accent,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Camcorder HUD overlay in video mode
                if (captureMode == CaptureMode.VIDEO) {
                    CamcorderHudOverlay(
                        cameraCode = activeCamera.code,
                        isRecording = isRecording,
                        elapsedSeconds = recordingSeconds,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                // Live Histogram Overlay
                if (prefs.showHistogram) {
                    LiveHistogramOverlay(
                        data = histogram,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, end = 10.dp)
                    )
                }

                // Active Lens / LUT / Double Exposure status chips top-left
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = if (captureMode == CaptureMode.VIDEO) 42.dp else 10.dp, start = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (activeLensAttachment.type != LensType.NONE) {
                        StatusChip(activeLensAttachment.code, Color(activeLensAttachment.accentHex))
                    }
                    if (activeLut != null) {
                        StatusChip("LUT", accent)
                    }
                    if (prefs.processingMode == ProcessingMode.RAW_PLUS_JPG) {
                        StatusChip("DNG", Color(0xFF34D399))
                    }
                    if (captureMode == CaptureMode.DOUBLE_EXP) {
                        StatusChip(if (firstExposureBmp == null) "2X 1/2" else "2X 2/2", Color(0xFFFFD166))
                    }
                }

                // Date stamp live preview
                val previewDateFmt = if (prefs.dateStampFormat != DateStampFormat.OFF) prefs.dateStampFormat
                else if (activeCamera.defaultDateStamp) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF
                DateStampPreview(
                    format = previewDateFmt,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )

                // Optical focal length zoom selector pills (0.5x / 1x / 2x)
                if (lenses.isNotEmpty()) {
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
                                    color = if (sel) Color(0xFF141317) else Color.White
                                )
                            }
                        }
                    }
                }

                // Self-timer countdown badge
                if (countdown > 0) {
                    Text(
                        text = countdown.toString(),
                        fontSize = 86.sp,
                        fontWeight = FontWeight.Black,
                        color = accent,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Pull-up Precision Focus Ring arc
                androidx.compose.animation.AnimatedVisibility(
                    visible = showFocusRing,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                ) {
                    PrecisionFocusRing(
                        skin = skin,
                        focusNormalized = controls.focusDistance,
                        isManualFocus = controls.isFocusManual,
                        focusLabel = controls.formatFocus(),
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

                // Instant 1-second Photo Review toast
                androidx.compose.animation.AnimatedVisibility(
                    visible = reviewToastVisible && lastThumb != null,
                    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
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
                            onClick = {
                                lastSavedUri?.let { u ->
                                    reviewToastVisible = false
                                    onOpenPhotoLab(u)
                                }
                            },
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
                                    mediaRepository.deleteMedia(u)
                                    reviewToastVisible = false
                                    Toast.makeText(context, "Trashed", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, "Trash", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Mechanical shutter blackout flash
                if (flashOverlayAlpha > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = flashOverlayAlpha))
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // === BOTTOM CONTROL DECK ===
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Quick hardware utility strip: Flash / Timer / Aspect / Mode / Flip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TactilePillButton(
                        text = "⚡ ${prefs.flashMode.label}",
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
                        height = 28.dp
                    )
                    TactilePillButton(
                        text = "⏱ ${prefs.selfTimer.label}",
                        active = prefs.selfTimer != SelfTimer.OFF,
                        skin = skin,
                        onClick = {
                            val vals = SelfTimer.entries
                            val next = vals[(vals.indexOf(prefs.selfTimer) + 1) % vals.size]
                            settings.updatePreferences { it.copy(selfTimer = next) }
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp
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
                        height = 28.dp
                    )
                    TactilePillButton(
                        text = if (showFocusRing) "MF ON" else "FOCUS",
                        active = showFocusRing || controls.isFocusManual,
                        skin = skin,
                        onClick = {
                            showFocusRing = !showFocusRing
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp
                    )
                    TactilePillButton(
                        text = "⇄ FLIP",
                        active = currentLens?.isFront == true,
                        skin = skin,
                        onClick = {
                            cameraController.flipFrontBack()
                            soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                            hapticsEngine.toggleClick()
                        },
                        height = 28.dp
                    )
                }

                // Capture Mode Selector: PHOTO / VIDEO / 2X EXP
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
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.Black else FontWeight.SemiBold,
                            color = if (active) accent else Color(skin.textColor).copy(alpha = 0.45f),
                            letterSpacing = 1.2.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (!isRecording) {
                                        captureMode = mode
                                        if (mode != CaptureMode.DOUBLE_EXP) firstExposureBmp = null
                                        soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f)
                                        hapticsEngine.dialTick()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }

                // Main Hardware Deck: Film Shelf | Gallery | Shutter + Wheel | Lab | Flip/Import
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Dazz Cam Film & Lens Shelf Button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(width = 72.dp, height = 74.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(topPlateColor.lighten(0.08f))
                            .border(1.2.dp, Color(activeCamera.accentHex).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .clickable {
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.75f)
                                hapticsEngine.toggleClick()
                                onOpenShelf()
                            }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        FilmCameraGlyph(
                            style = activeCamera.bodyStyle,
                            bodyColor = Color(activeCamera.bodyHex),
                            accentColor = Color(activeCamera.accentHex),
                            modifier = Modifier.size(width = 44.dp, height = 30.dp)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            activeCamera.code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(skin.textColor),
                            maxLines = 1
                        )
                    }

                    // Gallery Roll Thumbnail Button
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF14131A))
                            .border(1.4.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                            .clickable {
                                hapticsEngine.toggleClick()
                                onOpenGallery()
                            },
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
                            Icon(Icons.Rounded.PhotoLibrary, "Gallery", tint = Color.White.copy(alpha = 0.75f))
                        }
                    }

                    // Crown Jewel: 3D Domed Shutter Button + Rotatable Outer EV/Control Wheel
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

                    // Photo Lab / Gallery Import Button
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(topPlateColor.lighten(0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                            .clickable {
                                hapticsEngine.toggleClick()
                                onOpenPhotoLab(lastSavedUri)
                            },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, "Photo Lab", tint = accent, modifier = Modifier.size(20.dp))
                        Text("LAB", fontFamily = FontFamily.Monospace, fontSize = 8.sp, fontWeight = FontWeight.Black, color = Color(skin.textColor))
                    }

                    // Quick AE/AF Lock / Manual Toggle
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .size(width = 72.dp, height = 74.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (controls.isManualMode) accent.copy(alpha = 0.22f) else topPlateColor.lighten(0.08f))
                            .border(1.dp, if (controls.isManualMode) accent else Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .clickable {
                                cameraController.updateControls { it.copy(isManualMode = !it.isManualMode) }
                                soundEngine.play(SoundEngine.SoundKey.TOGGLE_CLICK, 0.7f)
                                hapticsEngine.toggleClick()
                            },
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            if (controls.isManualMode) "M" else "A",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            color = if (controls.isManualMode) accent else Color(skin.textColor)
                        )
                        Text(
                            if (controls.isManualMode) "MANUAL" else "AUTO",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(skin.textColor).copy(alpha = 0.7f),
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }

        // Front-camera color gel screen flash overlay
        if (screenGelFlashVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(prefs.activeFlashGel.colorHex))
            )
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
