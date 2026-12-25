package com.oddshot.camera.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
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
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.CustomizablePart
import com.oddshot.camera.model.SurfaceFinish
import com.oddshot.camera.ui.components.CameraIllustration3D
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.ui.theme.contrastInk
import com.oddshot.camera.ui.theme.darken
import com.oddshot.camera.ui.theme.lighten

/**
 * Full (Not Boring) Camera-inspired 3D customization studio.
 * Animates in with a bouncy spring morph showing the centered live 3D camera illustration,
 * part tabs, swatch color picker, finish selector, preset cards, and shareable colorway codes.
 */
@Composable
fun CustomizerScreen(
    skin: CameraBodySkin,
    savedSkins: List<CameraBodySkin>,
    tiltX: Float,
    tiltY: Float,
    onSkinChange: (CameraBodySkin) -> Unit,
    onSaveCustomSkin: (CameraBodySkin) -> Unit,
    onDone: () -> Unit,
    onTick: () -> Unit
) {
    val context = LocalContext.current
    var activePart by remember { mutableStateOf(CustomizablePart.BODY) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { entered = true }

    val modelScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 340f),
        label = "morphScale"
    )
    val modelRot by animateFloatAsState(
        targetValue = if (entered) tiltX * 6f else -14f,
        animationSpec = spring(dampingRatio = 0.60f, stiffness = 280f),
        label = "morphRot"
    )

    val accent = Color(skin.accentColor)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0E))
    ) {
        // Subtle workshop grid
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 32.dp.toPx()
            val c = Color.White.copy(alpha = 0.035f)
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
                    colors = listOf(accent.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.28f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.5f, size.height * 0.28f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CUSTOMIZE",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = 2.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val code = skin.toShareCode()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OddShot Colorway", code))
                            Toast.makeText(context, "Colorway code copied!", Toast.LENGTH_SHORT).show()
                            onTick()
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Share Code", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { showImportDialog = true; onTick() },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.Download, "Import Code", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            onSkinChange(CameraBodySkin.PRESETS.first())
                            onTick()
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                    ) {
                        Icon(Icons.Rounded.Refresh, "Reset", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    TactilePillButton(
                        text = "DONE",
                        active = true,
                        skin = skin,
                        onClick = {
                            onSaveCustomSkin(skin)
                            onDone()
                        },
                        height = 34.dp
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
                        tiltX = tiltX,
                        tiltY = tiltY,
                        rotationDegrees = modelRot,
                        highlightPart = activePart.name,
                        modifier = Modifier
                            .size(width = 300.dp, height = 216.dp)
                            .scale(modelScale)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${skin.name.uppercase()} • ${skin.finish.label.uppercase()}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        letterSpacing = 1.6.sp
                    )
                }
            }

            // Bottom customization sheet
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .background(Color(0xFF14131A))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                // Studio colorway presets strip
                Text(
                    text = "COLORWAY PRESETS",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.50f),
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(8.dp))
                val allPresets = remember(savedSkins) { CameraBodySkin.PRESETS + savedSkins.distinctBy { it.id } }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allPresets) { preset ->
                        val isSel = preset.id == skin.id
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
                                .padding(horizontal = 10.dp, vertical = 8.dp),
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
                                color = Color(preset.textColor)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Segmented part tabs
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CustomizablePart.entries) { part ->
                        TactilePillButton(
                            text = part.label.uppercase(),
                            active = activePart == part,
                            skin = skin,
                            onClick = {
                                activePart = part
                                onTick()
                            },
                            height = 30.dp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Color swatch grid OR Finish selector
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
                                        onSkinChange(skin.copy(id = "custom_${fin.name}", name = "Custom", finish = fin))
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
                        val rows = CameraBodySkin.SWATCH_PALETTE.chunked(7)
                        rows.forEach { rowColors ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                rowColors.forEach { hex ->
                                    val sel = hex == currentPartColor
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(hex))
                                            .border(
                                                width = if (sel) 3.dp else 1.dp,
                                                color = if (sel) Color.White else Color.White.copy(alpha = 0.2f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val updated = skin.withColor(activePart, hex).copy(
                                                    id = "custom_skin",
                                                    name = "Custom"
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
