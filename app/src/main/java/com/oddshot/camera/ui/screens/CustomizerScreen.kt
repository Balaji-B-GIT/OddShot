package com.oddshot.camera.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.oddshot.camera.engine.ImageProcessor
import com.oddshot.camera.engine.TiltSensorEngine
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.CustomizablePart
import com.oddshot.camera.model.SurfaceFinish
import com.oddshot.camera.ui.components.CameraIllustration3D
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CustomizerScreen(
    skin: CameraBodySkin,
    savedSkins: List<CameraBodySkin>,
    tiltSensor: TiltSensorEngine,
    onSkinChange: (CameraBodySkin) -> Unit,
    onSaveCustomSkin: (CameraBodySkin) -> Unit,
    onDeleteCustomSkin: (String) -> Unit,
    onDone: () -> Unit,
    onTick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tilt by tiltSensor.state.collectAsState()
    var activePart by remember { mutableStateOf(CustomizablePart.BODY) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showSaveNameDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var saveNameText by remember { mutableStateOf(if (skin.name == "Custom") "" else skin.name) }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { entered = true }

    val modelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 340f),
        label = "morphScale"
    )
    val modelRot by animateFloatAsState(
        targetValue = if (entered) tilt.x * 6f else -14f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = 280f),
        label = "morphRot"
    )

    val accent = Color(skin.accentColor)
    val isBuiltInPreset = CameraBodySkin.PRESETS.any { it.id == skin.id }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(skin.topPlateColor).darken(0.24f),
                        Color(skin.bodyColor).darken(0.36f),
                        Color(0xFF0E0D12)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 32.dp.toPx()
            val c = Color.White.copy(alpha = 0.04f)
            var x = 0f
            while (x < size.width) {
                drawLine(c, Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(c, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.width * 0.72f
                ),
                radius = size.width * 0.72f,
                center = Offset(size.width * 0.5f, size.height * 0.28f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CUSTOMIZE",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = 1.6.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Share visual colorway card PNG via FileProvider
                    IconButton(
                        onClick = {
                            scope.launch {
                                val cardUri = withContext(Dispatchers.Default) {
                                    val bmp = ImageProcessor.renderSkinShareCard(skin)
                                    val file = File(context.cacheDir, "oddshot_colorway.png")
                                    file.outputStream().use { out ->
                                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    }
                                    bmp.recycle()
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                }
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, cardUri)
                                    putExtra(Intent.EXTRA_TEXT, "My OddShot Camera colorway:\n${skin.toShareCode()}")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Share Colorway Card"))
                            }
                            onTick()
                        },
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.Share, "Share Card", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OddShot Colorway", skin.toShareCode()))
                            Toast.makeText(context, "Colorway code copied!", Toast.LENGTH_SHORT).show()
                            onTick()
                        },
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Copy Code", tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                    IconButton(
                        onClick = { showImportDialog = true; onTick() },
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.Download, "Import Code", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { onSkinChange(CameraBodySkin.PRESETS.first()); onTick() },
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.Refresh, "Reset", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    TactilePillButton(
                        text = "DONE",
                        active = true,
                        skin = skin,
                        onClick = {
                            if (!isBuiltInPreset) onSaveCustomSkin(skin)
                            onDone()
                        },
                        height = 32.dp
                    )
                }
            }

            // Live 3D Camera preview stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CameraIllustration3D(
                        skin = skin,
                        tiltX = tilt.x,
                        tiltY = tilt.y,
                        rotationDegrees = modelRot,
                        highlightPart = activePart.name,
                        modifier = Modifier
                            .fillMaxHeight(0.84f)
                            .aspectRatio(1.4f)
                            .scale(modelScale)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${skin.name.uppercase()} • ${skin.finish.label.uppercase()}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            letterSpacing = 1.4.sp
                        )
                        if (!isBuiltInPreset) {
                            Text(
                                text = "SAVE AS…",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable { showSaveNameDialog = true; onTick() }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Bottom scrollable customization sheet (safe on compact screens)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.52f)
                    .heightIn(max = 390.dp)
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(Color(0xFF14131A))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "COLORWAY PRESETS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.50f),
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(8.dp))
                val allPresets = remember(savedSkins) { CameraBodySkin.PRESETS + savedSkins }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allPresets, key = { it.id }) { preset ->
                        val isSel = preset.id == skin.id
                        val isCustom = CameraBodySkin.PRESETS.none { it.id == preset.id }
                        Box {
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(preset.bodyColor))
                                    .border(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) Color(preset.accentColor) else Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onSkinChange(preset)
                                        onTick()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(preset.dialColor)))
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(preset.shutterColor)))
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(preset.accentColor)))
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    preset.name,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(preset.bodyColor).contrastInk()
                                )
                            }
                            if (isCustom) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xDDFF3B30))
                                        .clickable {
                                            onDeleteCustomSkin(preset.id)
                                            if (isSel) onSkinChange(CameraBodySkin.PRESETS.first())
                                            onTick()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Close, "Delete", tint = Color.White, modifier = Modifier.size(10.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CustomizablePart.entries) { part ->
                        TactilePillButton(
                            text = part.label.uppercase(),
                            active = activePart == part,
                            skin = skin,
                            onClick = { activePart = part; onTick() },
                            height = 30.dp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (activePart == CustomizablePart.FINISH) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SurfaceFinish.entries.forEach { fin ->
                            val isSel = skin.finish == fin
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isSel) Brush.verticalGradient(listOf(accent.lighten(0.14f), accent.darken(0.12f)))
                                        else Brush.verticalGradient(listOf(Color(0xFF23222B), Color(0xFF1A1920)))
                                    )
                                    .border(
                                        width = if (isSel) 1.5.dp else 1.dp,
                                        color = if (isSel) Color.White.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        val nextId = if (isBuiltInPreset) "custom_${System.currentTimeMillis()}" else skin.id
                                        onSkinChange(skin.copy(id = nextId, name = if (isBuiltInPreset) "Custom" else skin.name, finish = fin))
                                        onTick()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = fin.label.uppercase(),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isSel) accent.contrastInk() else Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                } else {
                    val currentPartColor = skin.colorFor(activePart)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CameraBodySkin.SWATCH_PALETTE.chunked(7).forEach { rowColors ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                rowColors.forEach { hex ->
                                    val sel = hex == currentPartColor
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (sel) 3.dp else 1.dp,
                                                color = if (sel) Color.White else Color.White.copy(alpha = 0.2f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val nextId = if (isBuiltInPreset) "custom_${System.currentTimeMillis()}" else skin.id
                                                val nextName = if (isBuiltInPreset) "Custom" else skin.name
                                                val updated = skin.withColor(activePart, hex).copy(
                                                    id = nextId,
                                                    name = nextName
                                                )
                                                onSkinChange(updated)
                                                onTick()
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showSaveNameDialog) {
        AlertDialog(
            onDismissRequest = { showSaveNameDialog = false },
            containerColor = Color(0xFF1A1922),
            titleContentColor = Color.White,
            title = { Text("Name Custom Colorway", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = saveNameText,
                    onValueChange = { saveNameText = it },
                    placeholder = { Text("e.g. Sunset Leica") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val named = skin.copy(
                        id = "custom_${System.currentTimeMillis()}",
                        name = saveNameText.trim().ifBlank { "Custom" }.take(20)
                    )
                    onSkinChange(named)
                    onSaveCustomSkin(named)
                    Toast.makeText(context, "Saved ${named.name}!", Toast.LENGTH_SHORT).show()
                    showSaveNameDialog = false
                }) {
                    Text("SAVE", color = accent, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveNameDialog = false }) {
                    Text("CANCEL", color = Color.White.copy(alpha = 0.65f))
                }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = Color(0xFF1A1922),
            titleContentColor = Color.White,
            title = { Text("Import Colorway Code", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    placeholder = { Text("Paste ODDSHOT:... code", fontSize = 12.sp) },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = CameraBodySkin.fromShareCode(importText)
                    if (parsed != null) {
                        onSkinChange(parsed)
                        onSaveCustomSkin(parsed)
                        Toast.makeText(context, "Loaded ${parsed.name}!", Toast.LENGTH_SHORT).show()
                        showImportDialog = false
                        importText = ""
                    } else {
                        Toast.makeText(context, "Invalid colorway code", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("IMPORT", color = accent, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("CANCEL", color = Color.White.copy(alpha = 0.65f))
                }
            }
        )
    }
}
