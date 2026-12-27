package com.oddshot.camera.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oddshot.camera.model.*
import com.oddshot.camera.ui.components.FilmCameraGlyph
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.ui.components.TactileSlider

@Composable
fun CameraShelfSheet(
    skin: CameraBodySkin,
    prefs: AppPreferences,
    luts: List<LutMetadata>,
    onSelectCamera: (FilmCamera) -> Unit,
    onSelectProfile: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleHidden: (String) -> Unit,
    onMoveCamera: (String, Int) -> Unit,
    onSelectLens: (LensAttachment) -> Unit,
    onSelectFlashGel: (FlashGel) -> Unit,
    onSelectLut: (String?) -> Unit,
    onDeleteLut: (String) -> Unit,
    onImportLutClick: () -> Unit,
    onLutIntensityChange: (Float) -> Unit,
    onFilmIntensityChange: (Float) -> Unit,
    onSelectBorder: (BorderStyle) -> Unit,
    onSelectDateStamp: (DateStampFormat) -> Unit,
    onToggleDust: (Boolean) -> Unit,
    onToggleRandomLeak: (Boolean) -> Unit,
    onToggleRemoveGrain: (Boolean) -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit
) {
    val accent = Color(skin.accentColor)
    var activeTab by remember { mutableIntStateOf(0) } // 0=Cameras, 1=Lens/Gel, 2=3D LUTs, 3=Frame/FX
    var selectedCategory by remember { mutableStateOf<CameraCategory?>(null) }
    var favsOnly by remember { mutableStateOf(false) }
    var manageMode by remember { mutableStateOf(false) }

    val activeCamera = FilmCameraCatalog.byId(prefs.activeCameraId)
    val effectiveBorder = if (prefs.borderOverride) prefs.borderStyle else activeCamera.defaultBorder
    val effectiveDateFmt = if (prefs.dateStampOverride) prefs.dateStampFormat
    else if (activeCamera.defaultDateStamp) DateStampFormat.CLASSIC_YYMMDD else DateStampFormat.OFF
    val sheetBg = Color(skin.bodyColor).let {
        Color(
            red = (it.red * 0.24f + 0.06f).coerceIn(0f, 1f),
            green = (it.green * 0.24f + 0.06f).coerceIn(0f, 1f),
            blue = (it.blue * 0.24f + 0.08f).coerceIn(0f, 1f),
            alpha = 0.97f
        )
    }
    val orderedCatalog = remember(prefs.cameraOrder) {
        val byId = FilmCameraCatalog.PHOTO_CAMERAS.associateBy { it.id }
        val head = prefs.cameraOrder.mapNotNull { byId[it] }
        val rest = FilmCameraCatalog.PHOTO_CAMERAS.filter { it.id !in prefs.cameraOrder }
        head + rest
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.78f)
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(sheetBg)
            .border(1.2.dp, Color(skin.accentColor).copy(alpha = 0.24f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(42.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.25f))
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FILM LOOKS & OPTICS",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = 1.2.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (activeTab == 0) {
                    TactilePillButton(
                        text = if (manageMode) "DONE" else "SORT",
                        active = manageMode,
                        skin = skin,
                        onClick = { manageMode = !manageMode; onTick() },
                        height = 26.dp
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.78f))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("FILTERS", "LENS & GEL", "LUTS", "FRAMES").forEachIndexed { idx, label ->
                TactilePillButton(
                    text = label,
                    active = activeTab == idx,
                    skin = skin,
                    onClick = { activeTab = idx; onTick() },
                    height = 30.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when (activeTab) {
            0 -> {
                if (activeCamera.profiles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(0.9f)) {
                            Text(
                                text = "${activeCamera.code} PROFILE",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                activeCamera.inspiredBy,
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LazyRow(
                            modifier = Modifier.weight(1.3f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(activeCamera.profiles) { prof ->
                                val isCur = prefs.activeProfileId == prof.id ||
                                    (prefs.activeProfileId.isEmpty() && prof == activeCamera.profiles.first())
                                TactilePillButton(
                                    text = prof.label,
                                    active = isCur,
                                    skin = skin,
                                    onClick = { onSelectProfile(prof.id); onTick() },
                                    height = 26.dp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        TactilePillButton(
                            text = "★ FAVS",
                            active = favsOnly,
                            skin = skin,
                            onClick = { favsOnly = !favsOnly; selectedCategory = null; onTick() },
                            height = 26.dp
                        )
                    }
                    item {
                        TactilePillButton(
                            text = "ALL PHOTOS",
                            active = !favsOnly && selectedCategory == null,
                            skin = skin,
                            onClick = { favsOnly = false; selectedCategory = null; onTick() },
                            height = 26.dp
                        )
                    }
                    items(CameraCategory.entries.filter { it != CameraCategory.ALL && it != CameraCategory.VIDEO }) { cat ->
                        TactilePillButton(
                            text = cat.label.uppercase(),
                            active = !favsOnly && selectedCategory == cat,
                            skin = skin,
                            onClick = { favsOnly = false; selectedCategory = cat; onTick() },
                            height = 26.dp
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                val filtered = orderedCatalog.filter { cam ->
                    val visOk = manageMode || !prefs.hiddenCameraIds.contains(cam.id)
                    val favOk = !favsOnly || prefs.favoriteCameraIds.contains(cam.id)
                    val catOk = when {
                        selectedCategory != null -> cam.category == selectedCategory
                        favsOnly -> true
                        else -> true
                    }
                    !cam.isVideoCamera && visOk && favOk && catOk
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.id }) { cam ->
                        val isSelected = cam.id == prefs.activeCameraId
                        val isFav = prefs.favoriteCameraIds.contains(cam.id)
                        val isHidden = prefs.hiddenCameraIds.contains(cam.id)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isSelected) Color(cam.accentHex).copy(alpha = 0.22f)
                                    else Color(0xFF1C1B23)
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) Color(cam.accentHex) else Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    if (manageMode) onToggleHidden(cam.id)
                                    else onSelectCamera(cam)
                                    onTick()
                                }
                                .padding(horizontal = 6.dp, vertical = 10.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilmCameraGlyph(
                                    style = cam.bodyStyle,
                                    bodyColor = Color(cam.bodyHex).copy(alpha = if (isHidden) 0.35f else 1f),
                                    accentColor = Color(cam.accentHex).copy(alpha = if (isHidden) 0.35f else 1f),
                                    modifier = Modifier.size(width = 56.dp, height = 38.dp)
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = cam.name,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isHidden) Color.White.copy(alpha = 0.3f) else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (cam.isVideoCamera) "VID ${cam.videoFps}p" else cam.vibeLabel,
                                    fontSize = 8.sp,
                                    color = Color(cam.accentHex).copy(alpha = if (isHidden) 0.22f else 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (manageMode) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "◀",
                                            color = accent,
                                            fontSize = 11.sp,
                                            modifier = Modifier.clickable { onMoveCamera(cam.id, -1); onTick() }
                                        )
                                        Text(
                                            "▶",
                                            color = accent,
                                            fontSize = 11.sp,
                                            modifier = Modifier.clickable { onMoveCamera(cam.id, 1); onTick() }
                                        )
                                    }
                                }
                            }

                            Icon(
                                imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = "Fav",
                                tint = if (isFav) Color(0xFFFFD166) else Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(16.dp)
                                    .clickable { onToggleFavorite(cam.id); onTick() }
                            )
                            if (manageMode) {
                                Text(
                                    text = if (isHidden) "OFF" else "ON",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isHidden) Color(0xFFFF5555) else Color(0xFF34D399),
                                    modifier = Modifier.align(Alignment.TopStart)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                TactileSlider(
                    value = prefs.filmIntensity,
                    label = "Film Stock Intensity",
                    valueText = "${(prefs.filmIntensity * 100).toInt()}%",
                    accentColor = accent,
                    onValueChange = onFilmIntensityChange,
                    onTick = onTick
                )
            }

            1 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "OPTICAL LENS ATTACHMENTS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.5f),
                        letterSpacing = 1.2.sp
                    )
                    LensAttachmentCatalog.ALL.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { lens ->
                                val isSel = prefs.activeLensId == lens.id
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isSel) Color(lens.accentHex).copy(alpha = 0.2f) else Color(0xFF1C1B23))
                                        .border(
                                            width = if (isSel) 2.dp else 1.dp,
                                            color = if (isSel) Color(lens.accentHex) else Color.White.copy(alpha = 0.08f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { onSelectLens(lens); onTick() }
                                        .padding(10.dp)
                                ) {
                                    Text(lens.code, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(lens.accentHex))
                                    Text(lens.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(lens.description, fontSize = 10.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 2)
                                }
                            }
                        }
                    }

                    Text(
                        text = "COLOR FLASH GELS (LIVE + CAPTURE)",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.5f),
                        letterSpacing = 1.2.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FlashGel.entries.forEach { gel ->
                            val sel = prefs.activeFlashGel == gel
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { onSelectFlashGel(gel); onTick() }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(gel.colorHex))
                                        .border(
                                            width = if (sel) 3.dp else 1.dp,
                                            color = if (sel) accent else Color.White.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        )
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    gel.label,
                                    fontSize = 9.sp,
                                    color = if (sel) accent else Color.White.copy(alpha = 0.65f),
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("3D .CUBE LUTS", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("Import 17–65pt LUTs from Lightroom or DaVinci", fontSize = 10.sp, color = Color.White.copy(alpha = 0.5f), maxLines = 1)
                    }
                    TactilePillButton(
                        text = "+ IMPORT",
                        active = true,
                        skin = skin,
                        onClick = onImportLutClick,
                        height = 32.dp
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (prefs.activeLutId == null) accent.copy(alpha = 0.18f) else Color(0xFF1C1B23))
                                .border(1.dp, if (prefs.activeLutId == null) accent else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .clickable { onSelectLut(null); onTick() }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("None (Film Stock Only)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                            if (prefs.activeLutId == null) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (luts.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No custom 3D LUTs imported yet.\nTap '+ IMPORT' to load any .cube file.",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.48f)
                                )
                            }
                        }
                    } else {
                        items(luts, key = { it.id }) { lut ->
                            val sel = prefs.activeLutId == lut.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) accent.copy(alpha = 0.18f) else Color(0xFF1C1B23))
                                    .border(1.dp, if (sel) accent else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                    .clickable { onSelectLut(lut.id); onTick() }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(lut.name, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${lut.size}×${lut.size}×${lut.size} 3D Cube", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.5f))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (sel) Icon(Icons.Rounded.CheckCircle, null, tint = accent, modifier = Modifier.size(18.dp))
                                    IconButton(
                                        onClick = { onDeleteLut(lut.id); onTick() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, "Delete LUT", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TactileSlider(
                    value = prefs.lutIntensity,
                    label = "LUT Blend Intensity",
                    valueText = "${(prefs.lutIntensity * 100).toInt()}%",
                    accentColor = accent,
                    onValueChange = onLutIntensityChange,
                    onTick = onTick
                )
            }

            3 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("FILM & INSTANT BORDERS", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f), letterSpacing = 1.2.sp)
                    BorderStyle.entries.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { style ->
                                val sel = effectiveBorder == style
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (sel) accent.copy(alpha = 0.22f) else Color(0xFF1C1B23))
                                        .border(if (sel) 1.5.dp else 1.dp, if (sel) accent else Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                        .clickable { onSelectBorder(style); onTick() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(style.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) accent else Color.White)
                                }
                            }
                        }
                    }

                    Text("VINTAGE LED DATE STAMP", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f), letterSpacing = 1.2.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DateStampFormat.entries) { fmt ->
                            TactilePillButton(
                                text = fmt.previewLabel(),
                                active = effectiveDateFmt == fmt,
                                skin = skin,
                                onClick = { onSelectDateStamp(fmt); onTick() },
                                height = 34.dp
                            )
                        }
                    }

                    Text("ANALOG IMPERFECTIONS", fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f), letterSpacing = 1.2.sp)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TactilePillButton(
                            text = if (prefs.dustScratchesEnabled) "DUST ON" else "DUST OFF",
                            active = prefs.dustScratchesEnabled,
                            skin = skin,
                            onClick = { onToggleDust(!prefs.dustScratchesEnabled); onTick() },
                            height = 34.dp,
                            modifier = Modifier.weight(1f)
                        )
                        TactilePillButton(
                            text = if (prefs.randomLightLeak) "LEAK RND" else "LEAK FIX",
                            active = prefs.randomLightLeak,
                            skin = skin,
                            onClick = { onToggleRandomLeak(!prefs.randomLightLeak); onTick() },
                            height = 34.dp,
                            modifier = Modifier.weight(1f)
                        )
                        TactilePillButton(
                            text = if (prefs.removeGrain) "NO GRAIN" else "GRAIN ON",
                            active = prefs.removeGrain,
                            skin = skin,
                            onClick = { onToggleRemoveGrain(!prefs.removeGrain); onTick() },
                            height = 34.dp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
