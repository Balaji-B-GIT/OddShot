package com.oddshot.camera.ui.screens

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Non-destructive (Not Boring) Camera Photo Lab + Dazz Cam Gallery Import.
 * Features: film stocks, color profiles, 3D LUTs, exposure/HDR/tone/color/grain/halation/fade/vignette/sharpen/light-leak,
 * crop/rotate/straighten, borders, vintage date stamps, copy/paste recipe, named presets, before/after hold.
 */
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

    var recipe by remember(sourceUri) {
        mutableStateOf(
            sourceUri?.let { settings.loadRecipeForMedia(it.toString()) }
                ?: EditRecipe(filmCameraId = settings.preferences.value.activeCameraId)
        )
    }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewSource by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var comparingOriginal by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Film/LUT, 1=Light/Color, 2=Texture/FX, 3=Crop/Frame
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }

    // Load source image safely off main thread
    LaunchedEffect(sourceUri) {
        if (sourceUri != null) {
            withContext(Dispatchers.IO) {
                val full = mediaRepository.decodeBitmap(sourceUri, maxEdge = 2200)
                val thumb = full?.let { bmp ->
                    val maxEdge = 760
                    val ratio = maxEdge.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1)
                    if (ratio < 1f) {
                        Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true)
                    } else bmp
                }
                withContext(Dispatchers.Main) {
                    originalBitmap = full
                    previewSource = thumb
                }
            }
        }
    }

    // Re-render live preview debounced off main thread
    LaunchedEffect(previewSource, recipe, luts) {
        val src = previewSource ?: return@LaunchedEffect
        delay(60)
        val rendered = withContext(Dispatchers.Default) {
            val lutMeta = recipe.lutId?.let { id -> luts.firstOrNull { it.id == id } }
            val lut = lutMeta?.let { LutParser.loadFromMetadata(it) }
            ImageProcessor.processBitmap(
                source = src,
                recipe = recipe,
                lut = lut,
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
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                }
                Text(
                    "PHOTO LAB",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = 1.6.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onPickFromGallery(); onTick() },
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, "Import", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        settings.copyRecipe(recipe)
                        Toast.makeText(context, "Recipe copied!", Toast.LENGTH_SHORT).show()
                        onTick()
                    },
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Copy", tint = Color.White, modifier = Modifier.size(16.dp))
                }
                if (copiedRecipe != null) {
                    IconButton(
                        onClick = {
                            recipe = copiedRecipe!!
                            Toast.makeText(context, "Recipe pasted!", Toast.LENGTH_SHORT).show()
                            onTick()
                        },
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f))
                    ) {
                        Icon(Icons.Rounded.ContentPaste, "Paste", tint = accent, modifier = Modifier.size(16.dp))
                    }
                }
                TactilePillButton(
                    text = if (isExporting) "SAVING" else "EXPORT",
                    active = originalBitmap != null && !isExporting,
                    skin = skin,
                    onClick = {
                        val full = originalBitmap ?: return@TactilePillButton
                        isExporting = true
                        scope.launch {
                            val outUri = withContext(Dispatchers.Default) {
                                val lutMeta = recipe.lutId?.let { id -> luts.firstOrNull { it.id == id } }
                                val lut = lutMeta?.let { LutParser.loadFromMetadata(it) }
                                val finalBmp = ImageProcessor.processBitmap(
                                    source = full,
                                    recipe = recipe,
                                    lut = lut,
                                    maxOutputEdge = 2400
                                )
                                val saved = mediaRepository.saveJpeg(
                                    bitmap = finalBmp,
                                    tag = "ODDSHOT_LAB",
                                    quality = 95,
                                    cameraLabel = FilmCameraCatalog.byId(recipe.filmCameraId).code
                                )
                                if (saved != null) {
                                    settings.saveRecipeForMedia(saved.toString(), recipe)
                                }
                                finalBmp.recycle()
                                saved
                            }
                            isExporting = false
                            if (outUri != null) {
                                Toast.makeText(context, "Exported to DCIM/OddShot!", Toast.LENGTH_SHORT).show()
                                onExported(outUri)
                            } else {
                                Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    height = 34.dp
                )
            }
        }

        // Preview canvas (hold to compare Original)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 6.dp)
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

        // Bottom non-destructive control deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(0xFF14131B))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("STYLES", "LIGHT", "FX", "CROP").forEachIndexed { idx, title ->
                    TactilePillButton(
                        text = title,
                        active = activeTab == idx,
                        skin = skin,
                        onClick = { activeTab = idx; onTick() },
                        height = 30.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        // Saved presets row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PRESETS", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            Text(
                                "+ SAVE AS PRESET",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                modifier = Modifier.clickable { showSavePresetDialog = true; onTick() }
                            )
                        }
                        if (presets.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(presets) { p ->
                                    TactilePillButton(
                                        text = p.name.uppercase(),
                                        active = false,
                                        skin = skin,
                                        onClick = { recipe = p.recipe; onTick() },
                                        height = 28.dp
                                    )
                                }
                            }
                        }

                        // Film stock selector
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(FilmCameraCatalog.ALL.filter { !it.isVideoCamera }) { cam ->
                                val sel = recipe.filmCameraId == cam.id
                                Column(
                                    modifier = Modifier
                                        .width(74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) Color(cam.accentHex).copy(alpha = 0.22f) else Color(0xFF1D1C24))
                                        .border(if (sel) 1.5.dp else 1.dp, if (sel) Color(cam.accentHex) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                        .clickable {
                                            recipe = recipe.copy(
                                                filmCameraId = cam.id,
                                                profileId = cam.profiles.firstOrNull()?.id ?: ""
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
                                        onClick = { recipe = recipe.copy(profileId = prof.id); onTick() },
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
                            onValueChange = { recipe = recipe.copy(filmIntensity = it) },
                            onTick = onTick
                        )

                        // LUT quick strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("3D .CUBE LUT", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            Text(
                                "+ IMPORT",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = accent,
                                modifier = Modifier.clickable { onImportLutClick(); onTick() }
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                TactilePillButton(
                                    text = "NONE",
                                    active = recipe.lutId == null,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(lutId = null); onTick() },
                                    height = 28.dp
                                )
                            }
                            items(luts) { lut ->
                                TactilePillButton(
                                    text = lut.name.take(12).uppercase(),
                                    active = recipe.lutId == lut.id,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(lutId = lut.id); onTick() },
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
                            valueText = String.format("%+.2f EV", recipe.exposure),
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(exposure = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.hdrRecovery,
                            valueRange = 0f..1f,
                            label = "HDR Highlight Recovery",
                            valueText = "${(recipe.hdrRecovery * 100).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(hdrRecovery = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.contrast,
                            valueRange = -1f..1f,
                            label = "Contrast",
                            valueText = "${(recipe.contrast * 100).toInt()}",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(contrast = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.saturation,
                            valueRange = -1f..1f,
                            label = "Saturation",
                            valueText = "${(recipe.saturation * 100).toInt()}",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(saturation = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.temperature,
                            valueRange = -1f..1f,
                            label = "Temperature (Warm / Cool)",
                            valueText = "${(recipe.temperature * 100).toInt()}",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(temperature = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.tint,
                            valueRange = -1f..1f,
                            label = "Tint (Green / Magenta)",
                            valueText = "${(recipe.tint * 100).toInt()}",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(tint = it) },
                            onTick = onTick
                        )
                    }

                    2 -> {
                        val grainVal = if (recipe.grain >= 0f) recipe.grain else FilmCameraCatalog.byId(recipe.filmCameraId).grain
                        TactileSlider(
                            value = grainVal,
                            valueRange = 0f..0.65f,
                            label = "Natural Film Grain",
                            valueText = "${(grainVal * 150).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(grain = it) },
                            onTick = onTick
                        )
                        val halVal = if (recipe.halation >= 0f) recipe.halation else FilmCameraCatalog.byId(recipe.filmCameraId).halation
                        TactileSlider(
                            value = halVal,
                            valueRange = 0f..0.8f,
                            label = "Halation Bloom",
                            valueText = "${(halVal * 125).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(halation = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.fade,
                            valueRange = 0f..0.38f,
                            label = "Lifted Blacks (Fade)",
                            valueText = "${(recipe.fade * 260).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(fade = it) },
                            onTick = onTick
                        )
                        val vigVal = if (recipe.vignette >= 0f) recipe.vignette else FilmCameraCatalog.byId(recipe.filmCameraId).vignette
                        TactileSlider(
                            value = vigVal,
                            valueRange = 0f..0.85f,
                            label = "Vignette",
                            valueText = "${(vigVal * 115).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(vignette = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.lightLeak,
                            valueRange = 0f..0.8f,
                            label = "Light Leak",
                            valueText = "${(recipe.lightLeak * 125).toInt()}%",
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(lightLeak = it) },
                            onTick = onTick
                        )
                        TactileSlider(
                            value = recipe.sharpen,
                            valueRange = 0f..0.6f,
                            label = "Sharpen",
                            valueText = "${(recipe.sharpen * 165).toInt()}%",
                            accentColor = accent,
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
                                    onClick = { recipe = recipe.copy(lensType = lens.type); onTick() },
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
                                onClick = { recipe = recipe.copy(quarterTurns = (recipe.quarterTurns + 1) % 4); onTick() },
                                height = 28.dp
                            )
                        }
                        TactileSlider(
                            value = recipe.rotationDegrees,
                            valueRange = -25f..25f,
                            label = "Horizon Straighten",
                            valueText = String.format("%+.1f°", recipe.rotationDegrees),
                            accentColor = accent,
                            onValueChange = { recipe = recipe.copy(rotationDegrees = it) },
                            onTick = onTick
                        )
                        Text("CROP ASPECT RATIO", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                TactilePillButton(
                                    text = "ORIGINAL",
                                    active = recipe.cropRatio == null,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(cropRatio = null); onTick() },
                                    height = 28.dp
                                )
                            }
                            items(AspectRatio.entries) { ar ->
                                TactilePillButton(
                                    text = ar.label,
                                    active = recipe.cropRatio == ar,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(cropRatio = ar); onTick() },
                                    height = 28.dp
                                )
                            }
                        }
                        Text("FRAME BORDER", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(BorderStyle.entries) { bs ->
                                TactilePillButton(
                                    text = bs.label.uppercase(),
                                    active = recipe.borderStyle == bs,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(borderStyle = bs); onTick() },
                                    height = 28.dp
                                )
                            }
                        }
                        Text("LED DATE STAMP", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(DateStampFormat.entries) { fmt ->
                                TactilePillButton(
                                    text = fmt.label,
                                    active = recipe.dateStampFormat == fmt,
                                    skin = skin,
                                    onClick = { recipe = recipe.copy(dateStampFormat = fmt); onTick() },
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
