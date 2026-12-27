package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.data.MediaRepository
import com.oddshot.camera.data.SettingsRepository
import com.oddshot.camera.engine.ImageProcessor
import com.oddshot.camera.engine.LutParser
import com.oddshot.camera.model.*
import com.oddshot.camera.ui.components.FilmCameraGlyph
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.ui.components.TactileSlider
import com.oddshot.camera.util.ExifHelper
import com.oddshot.camera.util.MediaKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PhotoLabScreen(
    sourceUri: Uri?,
    skin: CameraBodySkin,
    settings: SettingsRepository,
    mediaRepository: MediaRepository,
    luts: List<LutMetadata>,
    presets: List<NamedPreset>,
    onPickFromGallery: () -> Unit,
    onImportLutClick: () -> Unit,
    onExported: (Uri) -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = Color(skin.accentColor)
    val copiedRecipe by settings.copiedRecipe.collectAsState()
    val prefs by settings.preferences.collectAsState()

    var recipe by remember(sourceUri) { mutableStateOf(LabSource.UNTOUCHED) }
    // The file actually being edited: the clean original when one exists
    var baseUri by remember(sourceUri) { mutableStateOf<Uri?>(null) }
    var undoStack by remember(sourceUri) { mutableStateOf<List<EditRecipe>>(emptyList()) }
    var redoStack by remember(sourceUri) { mutableStateOf<List<EditRecipe>>(emptyList()) }

    fun pushRecipe(next: EditRecipe, recordHistory: Boolean = true) {
        if (next == recipe) return
        if (recordHistory) {
            undoStack = (undoStack + recipe).takeLast(20)
            redoStack = emptyList()
        }
        recipe = next
    }

    fun snapshotUndo() {
        if (undoStack.lastOrNull() == recipe) return
        undoStack = (undoStack + recipe).takeLast(20)
        redoStack = emptyList()
    }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewSource by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var sourceDateMs by remember(sourceUri) { mutableLongStateOf(System.currentTimeMillis()) }
    var comparingOriginal by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var lastExportedUri by remember { mutableStateOf<Uri?>(null) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Styles, 1=Light, 2=FX, 3=Crop
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    // Cache parsed 3D LUT so dragging sliders NEVER re-parses the .cube file from disk!
    var cachedLut by remember { mutableStateOf<CubeLut3D?>(null) }
    LaunchedEffect(recipe.lutId, luts) {
        val id = recipe.lutId
        cachedLut = if (id == null) null else {
            val meta = luts.firstOrNull { it.id == id }
            withContext(Dispatchers.IO) { meta?.let { LutParser.loadFromMetadata(it) } }
        }
    }

    // Load source image + EXIF capture timestamp off main thread
    LaunchedEffect(sourceUri) {
        originalBitmap = null
        previewSource = null
        processedBitmap = null
        if (sourceUri != null) {
            withContext(Dispatchers.IO) {
                val key = sourceUri.toString()
                val loaded = LabSource.candidates(
                    uri = key,
                    savedRecipe = settings.loadRecipeForMedia(key),
                    originalUri = settings.getOriginalPairUri(key),
                    importRecipe = EditRecipe(filmCameraId = settings.preferences.value.activeCameraId)
                ).firstNotNullOfOrNull { candidate ->
                    val uri = Uri.parse(candidate.uri)
                    mediaRepository.decodeBitmap(uri, maxEdge = 2200)?.let { Triple(candidate, uri, it) }
                }
                val exif = ExifHelper.readExif(context, loaded?.second ?: sourceUri)
                val full = loaded?.third
                val thumb = full?.let { bmp ->
                    val maxEdge = 760
                    val ratio = maxEdge.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
                    if (ratio < 1f) {
                        Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true)
                    } else bmp
                }
                withContext(Dispatchers.Main) {
                    loaded?.let { recipe = it.first.recipe }
                    baseUri = loaded?.second
                    originalBitmap = full
                    previewSource = thumb
                    sourceDateMs = exif.dateTakenMs ?: System.currentTimeMillis()
                }
            }
        }
    }

    val effectiveStampMs = if (prefs.dateStampSource == DateStampSource.CAPTURE_TIME) sourceDateMs else System.currentTimeMillis()

    // Re-render live preview cleanly debounced off main thread
    LaunchedEffect(previewSource, recipe, cachedLut, effectiveStampMs) {
        val src = previewSource ?: return@LaunchedEffect
        delay(55)
        val rendered = withContext(Dispatchers.Default) {
            ImageProcessor.processBitmap(
                source = src,
                recipe = recipe,
                lut = cachedLut,
                dateStampMs = effectiveStampMs,
                maxOutputEdge = 760
            )
        }
        processedBitmap = rendered
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header bar with Undo / Redo / Import / Copy / Paste / Export
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text("LAB", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 1.4.sp)
                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        val prev = undoStack.last()
                        undoStack = undoStack.dropLast(1)
                        redoStack = redoStack + recipe
                        recipe = prev
                        onTick()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.25f), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        val next = redoStack.last()
                        redoStack = redoStack.dropLast(1)
                        undoStack = undoStack + recipe
                        recipe = next
                        onTick()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.25f), modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onPickFromGallery(); onTick() },
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, "Import", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        settings.copyRecipe(recipe)
                        Toast.makeText(context, "Recipe copied!", Toast.LENGTH_SHORT).show()
                        onTick()
                    },
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(14.dp))
                }
                if (copiedRecipe != null) {
                    IconButton(
                        onClick = { pushRecipe(copiedRecipe!!); Toast.makeText(context, "Recipe pasted!", Toast.LENGTH_SHORT).show(); onTick() },
                        modifier = Modifier.size(30.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f))
                    ) {
                        Icon(Icons.Rounded.ContentPaste, "Paste", tint = accent, modifier = Modifier.size(14.dp))
                    }
                }
                lastExportedUri?.let { expUri ->
                    IconButton(
                        onClick = {
                            val i = Intent(Intent.ACTION_SEND).apply {
                                type = "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, expUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(i, "Share Photo"))
                        },
                        modifier = Modifier.size(30.dp).clip(CircleShape).background(Color(0x3334D399))
                    ) {
                        Icon(Icons.Rounded.Share, "Share", tint = Color(0xFF34D399), modifier = Modifier.size(14.dp))
                    }
                }
                TactilePillButton(
                    text = if (isExporting) "SAVING" else "EXPORT",
                    active = originalBitmap != null && !isExporting,
                    skin = skin,
                    onClick = {
                        if (isExporting) return@TactilePillButton
                        val full = originalBitmap ?: return@TactilePillButton
                        isExporting = true
                        scope.launch {
                            val (outUri, errMsg) = withContext(Dispatchers.Default) {
                                var finalBmp: Bitmap? = null
                                try {
                                    finalBmp = ImageProcessor.processBitmap(
                                        source = full,
                                        recipe = recipe,
                                        lut = cachedLut,
                                        dateStampMs = effectiveStampMs,
                                        maxOutputEdge = 2400
                                    )
                                    val saved = mediaRepository.saveJpeg(
                                        bitmap = finalBmp,
                                        tag = "ODDSHOT_LAB",
                                        quality = prefs.jpegQuality,
                                        cameraLabel = FilmCameraCatalog.byId(recipe.filmCameraId).code
                                    )
                                    if (saved != null) {
                                        settings.saveRecipeForMedia(saved.toString(), recipe)
                                        // Re-editing the export starts from the same base. Temporary
                                        // picker URIs are skipped because they stop working later.
                                        baseUri?.let { MediaKey.canonical(it.toString()) }
                                            ?.takeIf { it.startsWith("content://media/external/") }
                                            ?.let { settings.saveOriginalPairUri(saved.toString(), it) }
                                        saved to null
                                    } else {
                                        null to "Export failed. Check free storage."
                                    }
                                } catch (t: Throwable) {
                                    android.util.Log.e("OddShot", "Photo Lab export failed", t)
                                    val detail = t.message?.take(60)?.takeIf { it.isNotBlank() }
                                    null to (detail?.let { "Export failed: $it" } ?: "Export failed. Try again.")
                                } finally {
                                    finalBmp?.recycle()
                                }
                            }
                            isExporting = false
                            if (outUri != null) {
                                lastExportedUri = outUri
                                Toast.makeText(context, "Exported to DCIM/OddShot!", Toast.LENGTH_SHORT).show()
                                onExported(outUri)
                            } else {
                                Toast.makeText(context, errMsg ?: "Export failed", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    height = 30.dp
                )
            }
        }

        // Preview canvas (hold to compare Original)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF131218))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            comparingOriginal = true
                            tryAwaitRelease()
                            comparingOriginal = false
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val shown = if (comparingOriginal) previewSource else (processedBitmap ?: previewSource)
            if (shown != null) {
                Image(
                    bitmap = shown.asImageBitmap(),
                    contentDescription = "Photo Lab preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (comparingOriginal) "ORIGINAL" else "HOLD TO COMPARE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (comparingOriginal) accent else Color.White.copy(alpha = 0.78f),
                        letterSpacing = 1.sp
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.PhotoFilter, null, tint = accent, modifier = Modifier.size(48.dp))
                    Text("Import any photo to grade with OddShot films & 3D LUTs", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                    TactilePillButton(
                        text = "IMPORT FROM GALLERY",
                        active = true,
                        skin = skin,
                        onClick = onPickFromGallery,
                        height = 38.dp
                    )
                }
            }
        }

        // Responsive bottom control deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.42f)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(0xFF14131B))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("STYLES", "LIGHT", "FX", "CROP").forEachIndexed { idx, title ->
                    TactilePillButton(
                        text = title,
                        active = activeTab == idx,
                        skin = skin,
                        onClick = { activeTab = idx; onTick() },
                        height = 28.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PRESETS", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    "RESET ALL",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFF6B6B),
                                    modifier = Modifier.clickable { pushRecipe(LabSource.UNTOUCHED); onTick() }
                                )
                                Text(
                                    "+ SAVE PRESET",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = accent,
                                    modifier = Modifier.clickable { showSavePresetDialog = true; onTick() }
                                )
                            }
                        }
                        if (presets.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(presets, key = { it.id }) { p ->
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF23222D))
                                            .clickable { pushRecipe(p.recipe); onTick() }
                                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(p.name.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        Icon(
                                            Icons.Rounded.Close,
                                            "Delete Preset",
                                            tint = Color.White.copy(alpha = 0.5f),
                                            modifier = Modifier.size(14.dp).clickable { settings.deletePreset(p.id); onTick() }
                                        )
                                    }
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(FilmCameraCatalog.ALL.filter { !it.isVideoCamera }) { cam ->
                                val sel = recipe.filmCameraId == cam.id
                                Column(
                                    modifier = Modifier
                                        .width(72.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) Color(cam.accentHex).copy(alpha = 0.22f) else Color(0xFF1D1C24))
                                        .border(if (sel) 1.5.dp else 1.dp, if (sel) Color(cam.accentHex) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .clickable {
                                            // Reset stock-specific manual overrides so new camera look applies cleanly
                                            pushRecipe(
                                                recipe.copy(
                                                    filmCameraId = cam.id,
                                                    profileId = cam.profiles.firstOrNull()?.id ?: "",
                                                    grain = -1f,
                                                    halation = -1f,
                                                    vignette = -1f,
                                                    lightLeak = -1f
                                                )
                                            )
                                            onTick()
                                        }
                                        .padding(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    FilmCameraGlyph(
                                        style = cam.bodyStyle,
                                        bodyColor = Color(cam.bodyHex),
                                        accentColor = Color(cam.accentHex),
                                        modifier = Modifier.size(width = 44.dp, height = 30.dp)
                                    )
                                    Text(cam.code, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
                                }
                            }
                        }

                        val curCam = FilmCameraCatalog.byId(recipe.filmCameraId)
                        if (curCam.profiles.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(curCam.profiles) { prof ->
                                    TactilePillButton(
                                        text = prof.label,
                                        active = recipe.profileId == prof.id,
                                        skin = skin,
                                        onClick = { pushRecipe(recipe.copy(profileId = prof.id)); onTick() },
                                        height = 26.dp
                                    )
                                }
                            }
                        }

                        TactileSlider(
                            value = recipe.filmIntensity,
                            label = "Style Intensity",
                            valueText = "${(recipe.filmIntensity * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(filmIntensity = it) },
                            onTick = onTick
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("3D .CUBE LUT", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            Text("+ IMPORT", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black, color = accent, modifier = Modifier.clickable { onImportLutClick(); onTick() })
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                TactilePillButton(text = "NONE", active = recipe.lutId == null, skin = skin, onClick = { pushRecipe(recipe.copy(lutId = null)); onTick() }, height = 28.dp)
                            }
                            items(luts, key = { it.id }) { lut ->
                                TactilePillButton(
                                    text = lut.name.take(12).uppercase(),
                                    active = recipe.lutId == lut.id,
                                    skin = skin,
                                    onClick = { pushRecipe(recipe.copy(lutId = lut.id)); onTick() },
                                    height = 28.dp
                                )
                            }
                        }
                        if (recipe.lutId != null) {
                            TactileSlider(
                                value = recipe.lutIntensity,
                                label = "LUT Intensity",
                                valueText = "${(recipe.lutIntensity * 100).toInt()}%",
                                accentColor = accent,
                                onGestureStart = ::snapshotUndo,
                                onValueChange = { recipe = recipe.copy(lutIntensity = it) },
                                onTick = onTick
                            )
                        }
                    }

                    1 -> {
                        TactileSlider(
                            value = recipe.exposure,
                            valueRange = -2f..2f,
                            label = "Exposure",
                            valueText = String.format(java.util.Locale.US, "%+.2f EV", recipe.exposure),
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(exposure = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.hdrRecovery,
                            valueRange = 0f..1f,
                            label = "HDR Highlight Recovery",
                            valueText = "${(recipe.hdrRecovery * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(hdrRecovery = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.contrast,
                            valueRange = -1f..1f,
                            label = "Contrast",
                            valueText = "${(recipe.contrast * 100).toInt()}",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(contrast = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.saturation,
                            valueRange = -1f..1f,
                            label = "Saturation",
                            valueText = "${(recipe.saturation * 100).toInt()}",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(saturation = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.temperature,
                            valueRange = -1f..1f,
                            label = "Temperature (Warm / Cool)",
                            valueText = "${(recipe.temperature * 100).toInt()}",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(temperature = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.tint,
                            valueRange = -1f..1f,
                            label = "Tint (Green / Magenta)",
                            valueText = "${(recipe.tint * 100).toInt()}",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(tint = it) },
                            onTick = onTick
                        )
                    }

                    2 -> {
                        val grainVal = if (recipe.removeGrain) 0f else if (recipe.grain >= 0f) recipe.grain else FilmCameraCatalog.byId(recipe.filmCameraId).grain
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TactilePillButton(
                                text = if (recipe.removeGrain) "GRAIN REMOVED" else "REMOVE GRAIN",
                                active = recipe.removeGrain,
                                skin = skin,
                                onClick = { pushRecipe(recipe.copy(removeGrain = !recipe.removeGrain)); onTick() },
                                height = 28.dp
                            )
                            TactilePillButton(
                                text = "SHUFFLE LEAK",
                                active = false,
                                skin = skin,
                                onClick = {
                                    val effLeak = if (recipe.lightLeak >= 0f) recipe.lightLeak else FilmCameraCatalog.byId(recipe.filmCameraId).lightLeakStrength
                                    pushRecipe(recipe.copy(leakSeed = recipe.leakSeed + 1, lightLeak = if (effLeak > 0f) effLeak else 0.35f))
                                    onTick()
                                },
                                height = 28.dp
                            )
                        }
                        TactileSlider(
                            value = grainVal,
                            valueRange = 0f..0.65f,
                            label = "Natural Film Grain",
                            valueText = "${((grainVal / 0.65f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(grain = it, removeGrain = false) },
                            onTick = onTick
                        )
                        val halVal = if (recipe.halation >= 0f) recipe.halation else FilmCameraCatalog.byId(recipe.filmCameraId).halation
                        TactileSlider(
                            value = halVal,
                            valueRange = 0f..0.8f,
                            label = "Halation Bloom",
                            valueText = "${((halVal / 0.8f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(halation = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.fade,
                            valueRange = 0f..0.38f,
                            label = "Lifted Blacks (Fade)",
                            valueText = "${((recipe.fade / 0.38f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(fade = it) },
                            onTick = onTick
                        )
                        val vigVal = if (recipe.vignette >= 0f) recipe.vignette else FilmCameraCatalog.byId(recipe.filmCameraId).vignette
                        TactileSlider(
                            value = vigVal,
                            valueRange = 0f..0.85f,
                            label = "Vignette",
                            valueText = "${((vigVal / 0.85f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(vignette = it) },
                            onTick = onTick
                        )
                        val leakVal = if (recipe.lightLeak >= 0f) recipe.lightLeak else FilmCameraCatalog.byId(recipe.filmCameraId).lightLeakStrength
                        TactileSlider(
                            value = leakVal,
                            valueRange = 0f..0.8f,
                            label = "Light Leak",
                            valueText = "${((leakVal / 0.8f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(lightLeak = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.dustScratches,
                            valueRange = 0f..1f,
                            label = "Dust & Specks",
                            valueText = "${(recipe.dustScratches * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(dustScratches = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.sharpen,
                            valueRange = 0f..0.6f,
                            label = "Sharpen",
                            valueText = "${((recipe.sharpen / 0.6f) * 100).toInt()}%",
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(sharpen = it) },
                            onTick = onTick
                        )
                        Text("OPTICAL LENS FX", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(LensAttachmentCatalog.ALL) { lens ->
                                TactilePillButton(
                                    text = lens.code,
                                    active = recipe.lensType == lens.type,
                                    skin = skin,
                                    onClick = { pushRecipe(recipe.copy(lensType = lens.type)); onTick() },
                                    height = 28.dp
                                )
                            }
                        }
                    }

                    3 -> {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("ROTATE & STRAIGHTEN", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            TactilePillButton(
                                text = "↻ ROTATE 90°",
                                active = false,
                                skin = skin,
                                onClick = { pushRecipe(recipe.copy(quarterTurns = (recipe.quarterTurns + 1) % 4)); onTick() },
                                height = 28.dp
                            )
                        }
                        TactileSlider(
                            value = recipe.rotationDegrees,
                            valueRange = -25f..25f,
                            label = "Horizon Straighten (Auto-Crop)",
                            valueText = String.format(java.util.Locale.US, "%+.1f°", recipe.rotationDegrees),
                            accentColor = accent,
                            onGestureStart = ::snapshotUndo,
                            onValueChange = { recipe = recipe.copy(rotationDegrees = it) },
                            onTick = onTick
                        )
                        Text("CROP ASPECT RATIO", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                TactilePillButton(text = "ORIGINAL", active = recipe.cropRatio == null, skin = skin, onClick = { pushRecipe(recipe.copy(cropRatio = null)); onTick() }, height = 28.dp)
                            }
                            items(AspectRatio.entries) { ar ->
                                TactilePillButton(text = ar.label, active = recipe.cropRatio == ar, skin = skin, onClick = { pushRecipe(recipe.copy(cropRatio = ar)); onTick() }, height = 28.dp)
                            }
                        }
                        Text("FRAME BORDER", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(BorderStyle.entries) { bs ->
                                TactilePillButton(text = bs.label.uppercase(), active = recipe.borderStyle == bs, skin = skin, onClick = { pushRecipe(recipe.copy(borderStyle = bs)); onTick() }, height = 28.dp)
                            }
                        }
                        Text("LED DATE STAMP (${prefs.dateStampSource.label.uppercase()})", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(DateStampFormat.entries) { fmt ->
                                TactilePillButton(
                                    text = fmt.previewLabel(effectiveStampMs),
                                    active = recipe.dateStampFormat == fmt,
                                    skin = skin,
                                    onClick = { pushRecipe(recipe.copy(dateStampFormat = fmt)); onTick() },
                                    height = 28.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = Color(0xFF1A1922),
            titleContentColor = Color.White,
            title = { Text("Save Film Preset", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    placeholder = { Text("e.g. Golden Street 400") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    settings.savePreset(presetName, recipe)
                    Toast.makeText(context, "Preset saved!", Toast.LENGTH_SHORT).show()
                    presetName = ""
                    showSavePresetDialog = false
                }) {
                    Text("SAVE", color = accent, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("CANCEL", color = Color.White.copy(alpha = 0.65f))
                }
            }
        )
    }
}
