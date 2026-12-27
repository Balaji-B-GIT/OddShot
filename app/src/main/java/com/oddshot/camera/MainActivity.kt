package com.oddshot.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.oddshot.camera.engine.LutParser
import com.oddshot.camera.engine.SoundEngine
import com.oddshot.camera.ui.screens.*
import com.oddshot.camera.ui.theme.OddShotTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class OverlayScreen {
    NONE,
    CUSTOMIZER,
    GALLERY,
    PHOTO_LAB
}

class MainActivity : ComponentActivity() {

    private var shutterTrigger by mutableIntStateOf(0)
    private var isViewfinderActive = true
    private lateinit var app: OddShotApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as OddShotApp

        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }

        // Apply launcher shortcut action if launched directly into a mode
        val shortcutAction = intent?.action
        if (shortcutAction == "com.oddshot.camera.ACTION_QUICK_VIDEO") {
            app.settings.updatePreferences { it.copy(activeCameraId = "vhs_c", onboardingCompleted = true) }
        } else if (shortcutAction == "com.oddshot.camera.ACTION_QUICK_PHOTO") {
            app.settings.updatePreferences { it.copy(onboardingCompleted = true) }
        }

        setContent {
            val scope = rememberCoroutineScope()
            val prefs by app.settings.preferences.collectAsState()
            val skin by app.settings.activeSkin.collectAsState()
            val savedSkins by app.settings.savedSkins.collectAsState()
            val luts by app.settings.luts.collectAsState()
            val presets by app.settings.presets.collectAsState()

            var hasCameraPerm by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                )
            }
            var hasAudioPerm by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                )
            }

            var activeOverlay by remember {
                mutableStateOf(
                    if (shortcutAction == "com.oddshot.camera.ACTION_OPEN_LAB") OverlayScreen.PHOTO_LAB
                    else OverlayScreen.NONE
                )
            }
            var showShelf by remember { mutableStateOf(false) }
            var showSettings by remember { mutableStateOf(false) }
            var labSourceUri by remember { mutableStateOf<Uri?>(null) }

            // Keep volume-key shutter strictly scoped to the live viewfinder & sync nav bar ink!
            SideEffect {
                isViewfinderActive = prefs.onboardingCompleted &&
                    activeOverlay == OverlayScreen.NONE && !showShelf && !showSettings
                val lightNav = prefs.onboardingCompleted &&
                    activeOverlay == OverlayScreen.NONE && !showShelf && !showSettings &&
                    com.oddshot.camera.ui.theme.isLightColor(skin.bodyColor)
                WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = lightNav
            }

            // Proper Android system Back button navigation
            BackHandler(enabled = showShelf || showSettings || activeOverlay != OverlayScreen.NONE) {
                when {
                    showShelf -> showShelf = false
                    showSettings -> showSettings = false
                    activeOverlay != OverlayScreen.NONE -> activeOverlay = OverlayScreen.NONE
                }
            }

            val permLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { map ->
                hasCameraPerm = map[Manifest.permission.CAMERA] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                hasAudioPerm = map[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (hasCameraPerm) app.cameraController.reopenIfNeeded()
            }

            val requestAllPerms: () -> Unit = {
                val list = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                        list.add(Manifest.permission.READ_MEDIA_IMAGES)
                        list.add(Manifest.permission.READ_MEDIA_VIDEO)
                        list.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                        list.add(Manifest.permission.READ_MEDIA_IMAGES)
                        list.add(Manifest.permission.READ_MEDIA_VIDEO)
                    }
                    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> {
                        list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                }
                permLauncher.launch(list.toTypedArray())
            }

            val lutPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) {
                    val name = queryDisplayName(uri) ?: "Custom.cube"
                    // Parse multi-MB .cube file strictly off the UI thread
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            LutParser.importToStorage(this@MainActivity, uri, name)
                        }
                        res.onSuccess { meta ->
                            app.settings.addLut(meta)
                            app.settings.updatePreferences { it.copy(activeLutId = meta.id) }
                            Toast.makeText(this@MainActivity, "Imported LUT: ${meta.name}", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(this@MainActivity, "LUT import failed: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }

            val photoPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent()
            ) { uri: Uri? ->
                if (uri != null) {
                    labSourceUri = uri
                    activeOverlay = OverlayScreen.PHOTO_LAB
                }
            }

            LaunchedEffect(
                prefs.soundEnabled,
                prefs.hapticsEnabled,
                prefs.mirrorFrontCamera,
                prefs.jpegQuality,
                prefs.stabilizationEnabled,
                prefs.flashMode
            ) {
                app.soundEngine.enabled = prefs.soundEnabled
                app.hapticsEngine.enabled = prefs.hapticsEnabled
                app.cameraController.setMirrorFront(prefs.mirrorFrontCamera)
                app.cameraController.setJpegQuality(prefs.jpegQuality)
                app.cameraController.setStabilizationEnabled(prefs.stabilizationEnabled)
                app.cameraController.setFlashMode(prefs.flashMode)
            }

            OddShotTheme(skin = skin) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!prefs.onboardingCompleted) {
                        OnboardingScreen(
                            selectedSkin = skin,
                            tiltSensor = app.tiltSensor,
                            onSelectSkin = { chosen ->
                                app.settings.setActiveSkin(chosen)
                                app.soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.7f)
                                app.hapticsEngine.dialTick()
                            },
                            onBuildClick = {
                                app.soundEngine.play(SoundEngine.SoundKey.MORPH_WHOOSH, 0.85f)
                                app.hapticsEngine.shutterSnap()
                                app.settings.updatePreferences { it.copy(onboardingCompleted = true) }
                                if (!hasCameraPerm) requestAllPerms()
                            }
                        )
                    } else {
                        ViewfinderScreen(
                            skin = skin,
                            prefs = prefs,
                            luts = luts,
                            tiltSensor = app.tiltSensor,
                            hasCameraPermission = hasCameraPerm,
                            hasAudioPermission = hasAudioPerm,
                            cameraController = app.cameraController,
                            mediaRepository = app.mediaRepository,
                            settings = app.settings,
                            soundEngine = app.soundEngine,
                            hapticsEngine = app.hapticsEngine,
                            externalShutterTrigger = shutterTrigger,
                            onRequestPermissions = requestAllPerms,
                            onOpenCustomizer = { activeOverlay = OverlayScreen.CUSTOMIZER },
                            onOpenShelf = { showShelf = true },
                            onOpenSettings = { showSettings = true },
                            onOpenGallery = { activeOverlay = OverlayScreen.GALLERY },
                            onOpenPhotoLab = { uri ->
                                labSourceUri = uri
                                activeOverlay = OverlayScreen.PHOTO_LAB
                            }
                        )

                        // Film & Optics Shelf bottom drawer
                        AnimatedVisibility(
                            visible = showShelf,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.52f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { showShelf = false }
                                    ),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})) {
                                    CameraShelfSheet(
                                        skin = skin,
                                        prefs = prefs,
                                        luts = luts,
                                        onSelectCamera = { cam ->
                                            app.settings.updatePreferences {
                                                it.copy(
                                                    activeCameraId = cam.id,
                                                    activeProfileId = cam.profiles.firstOrNull()?.id ?: "",
                                                    aspectRatio = cam.defaultAspectRatio,
                                                    borderOverride = false,
                                                    dateStampOverride = false
                                                )
                                            }
                                            app.soundEngine.play(SoundEngine.SoundKey.FILM_WIND, 0.72f)
                                        },
                                        onSelectProfile = { pid ->
                                            app.settings.updatePreferences { it.copy(activeProfileId = pid) }
                                        },
                                        onToggleFavorite = { cid ->
                                            app.settings.updatePreferences {
                                                val s = it.favoriteCameraIds.toMutableSet()
                                                if (!s.add(cid)) s.remove(cid)
                                                it.copy(favoriteCameraIds = s)
                                            }
                                        },
                                        onToggleHidden = { cid ->
                                            app.settings.updatePreferences {
                                                val s = it.hiddenCameraIds.toMutableSet()
                                                if (s.contains(cid)) {
                                                    s.remove(cid)
                                                } else if (com.oddshot.camera.model.FilmCameraCatalog.ALL.size - s.size > 1) {
                                                    s.add(cid)
                                                }
                                                it.copy(hiddenCameraIds = s)
                                            }
                                        },
                                        onMoveCamera = { cid, delta ->
                                            app.settings.updatePreferences { p ->
                                                val ids = com.oddshot.camera.model.FilmCameraCatalog.ALL.map { it.id }
                                                val ordered = (p.cameraOrder.filter { it in ids } + ids.filter { it !in p.cameraOrder }).toMutableList()
                                                val idx = ordered.indexOf(cid)
                                                val nextIdx = (idx + delta).coerceIn(0, ordered.lastIndex)
                                                if (idx >= 0 && nextIdx != idx) {
                                                    ordered.removeAt(idx)
                                                    ordered.add(nextIdx, cid)
                                                }
                                                p.copy(cameraOrder = ordered)
                                            }
                                        },
                                        onSelectLens = { lens ->
                                            app.settings.updatePreferences { it.copy(activeLensId = lens.id) }
                                        },
                                        onSelectFlashGel = { gel ->
                                            app.settings.updatePreferences { it.copy(activeFlashGel = gel) }
                                        },
                                        onSelectLut = { id ->
                                            app.settings.updatePreferences { it.copy(activeLutId = id) }
                                        },
                                        onDeleteLut = { id ->
                                            app.settings.removeLut(id)
                                        },
                                        onImportLutClick = {
                                            lutPicker.launch(arrayOf("*/*"))
                                        },
                                        onLutIntensityChange = { v ->
                                            app.settings.updatePreferences { it.copy(lutIntensity = v) }
                                        },
                                        onFilmIntensityChange = { v ->
                                            app.settings.updatePreferences { it.copy(filmIntensity = v) }
                                        },
                                        onSelectBorder = { bs ->
                                            app.settings.updatePreferences { it.copy(borderStyle = bs, borderOverride = true) }
                                        },
                                        onSelectDateStamp = { fmt ->
                                            app.settings.updatePreferences { it.copy(dateStampFormat = fmt, dateStampOverride = true) }
                                        },
                                        onToggleDust = { v ->
                                            app.settings.updatePreferences { it.copy(dustScratchesEnabled = v) }
                                        },
                                        onToggleRandomLeak = { v ->
                                            app.settings.updatePreferences { it.copy(randomLightLeak = v) }
                                        },
                                        onToggleRemoveGrain = { v ->
                                            app.settings.updatePreferences { it.copy(removeGrain = v) }
                                        },
                                        onClose = { showShelf = false },
                                        onTick = {
                                            app.soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.5f)
                                            app.hapticsEngine.dialTick()
                                        }
                                    )
                                }
                            }
                        }

                        // Settings Sheet
                        AnimatedVisibility(
                            visible = showSettings,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { showSettings = false }
                                    ),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})) {
                                    SettingsSheet(
                                        skin = skin,
                                        prefs = prefs,
                                        onUpdatePrefs = { app.settings.updatePreferences(it) },
                                        onResetAll = {
                                            app.settings.resetAllPreferences()
                                            Toast.makeText(this@MainActivity, "Settings reset to defaults", Toast.LENGTH_SHORT).show()
                                        },
                                        onOpenCustomizer = { activeOverlay = OverlayScreen.CUSTOMIZER },
                                        onOpenShelf = { showShelf = true },
                                        onOpenGallery = { activeOverlay = OverlayScreen.GALLERY },
                                        onOpenPhotoLab = {
                                            labSourceUri = null
                                            activeOverlay = OverlayScreen.PHOTO_LAB
                                        },
                                        onClose = { showSettings = false },
                                        onTick = {
                                            app.soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.5f)
                                            app.hapticsEngine.dialTick()
                                        }
                                    )
                                }
                            }
                        }

                        // 3D Camera Customizer
                        AnimatedVisibility(
                            visible = activeOverlay == OverlayScreen.CUSTOMIZER,
                            enter = scaleIn(initialScale = 0.88f, animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f)) + fadeIn(),
                            exit = scaleOut(targetScale = 0.88f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f)) + fadeOut()
                        ) {
                            CustomizerScreen(
                                skin = skin,
                                savedSkins = savedSkins,
                                tiltSensor = app.tiltSensor,
                                onSkinChange = { app.settings.setActiveSkin(it) },
                                onSaveCustomSkin = { app.settings.saveCustomSkin(it) },
                                onDeleteCustomSkin = { app.settings.deleteCustomSkin(it) },
                                onDone = {
                                    app.soundEngine.play(SoundEngine.SoundKey.MORPH_WHOOSH, 0.75f)
                                    app.hapticsEngine.toggleClick()
                                    activeOverlay = OverlayScreen.NONE
                                },
                                onTick = {
                                    app.soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.55f)
                                    app.hapticsEngine.dialTick()
                                }
                            )
                        }

                        // Gallery Roll
                        AnimatedVisibility(
                            visible = activeOverlay == OverlayScreen.GALLERY,
                            enter = slideInVertically(initialOffsetY = { it / 4 }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it / 4 }) + fadeOut()
                        ) {
                            GalleryScreen(
                                skin = skin,
                                mediaRepository = app.mediaRepository,
                                settings = app.settings,
                                onEditInLab = { uri ->
                                    labSourceUri = uri
                                    activeOverlay = OverlayScreen.PHOTO_LAB
                                },
                                onImportToLab = { photoPicker.launch("image/*") },
                                onClose = { activeOverlay = OverlayScreen.NONE },
                                onTick = {
                                    app.soundEngine.play(SoundEngine.SoundKey.DIAL_TICK, 0.5f)
                                    app.hapticsEngine.dialTick()
                                }
                            )
                        }

                        // Non-Destructive Photo Lab
                        AnimatedVisibility(
                            visible = activeOverlay == OverlayScreen.PHOTO_LAB,
                            enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut()
                        ) {
                            PhotoLabScreen(
                                sourceUri = labSourceUri,
                                skin = skin,
                                settings = app.settings,
                                mediaRepository = app.mediaRepository,
                                luts = luts,
                                presets = presets,
                                onPickFromGallery = { photoPicker.launch("image/*") },
                                onImportLutClick = { lutPicker.launch(arrayOf("*/*")) },
                                onExported = { newUri -> labSourceUri = newUri },
                                onClose = { activeOverlay = OverlayScreen.NONE },
                                onTick = {
                                    app.soundEngine.play(SoundEngine.SoundKey.FOCUS_TICK, 0.45f)
                                    app.hapticsEngine.focusTick()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        app.tiltSensor.start()
        app.cameraController.startThread()
    }

    override fun onPause() {
        super.onPause()
        app.tiltSensor.stop()
        app.cameraController.closeCamera()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val prefs = app.settings.preferences.value
        if (prefs.volumeKeyShutter && isViewfinderActive &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            // Holding the key repeats the event; take one shot per press
            if ((event?.repeatCount ?: 0) == 0) shutterTrigger++
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
