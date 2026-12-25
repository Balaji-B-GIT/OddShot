package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.oddshot.camera.model.CameraBodySkin
import com.oddshot.camera.model.PhotoItem
import com.oddshot.camera.ui.components.TactilePillButton
import com.oddshot.camera.util.ExifHelper
import com.oddshot.camera.util.ExifMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GalleryScreen(
    skin: CameraBodySkin,
    mediaRepository: MediaRepository,
    settings: SettingsRepository,
    onEditInLab: (Uri) -> Unit,
    onImportToLab: () -> Unit,
    onClose: () -> Unit,
    onTick: () -> Unit
) {
    val context = LocalContext.current
    val accent = Color(skin.accentColor)
    val favSet by settings.favoriteMediaUris.collectAsState()

    var items by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Photos, 2=Videos, 3=RAW, 4=Favs
    var selectedItem by remember { mutableStateOf<PhotoItem?>(null) }

    fun refresh() {
        items = mediaRepository.loadOddShotMedia()
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val loaded = mediaRepository.loadOddShotMedia()
            withContext(Dispatchers.Main) { items = loaded }
        }
    }

    val filtered = items.filter { item ->
        when (filterTab) {
            1 -> !item.isVideo && !item.hasRaw
            2 -> item.isVideo
            3 -> item.hasRaw
            4 -> favSet.contains(item.uri.toString())
            else -> true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                    }
                    Column {
                        Text("ODDSHOT ROLL", fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 1.6.sp)
                        Text("${filtered.size} captures • Local only", fontSize = 10.sp, color = Color.White.copy(alpha = 0.5f))
                    }
                }
                TactilePillButton(
                    text = "+ IMPORT",
                    active = true,
                    skin = skin,
                    onClick = { onImportToLab(); onTick() },
                    height = 30.dp
                )
            }

            // Filter pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL", "PHOTO", "VIDEO", "RAW", "★ FAV").forEachIndexed { idx, label ->
                    TactilePillButton(
                        text = label,
                        active = filterTab == idx,
                        skin = skin,
                        onClick = { filterTab = idx; onTick() },
                        height = 28.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.PhotoLibrary, null, tint = Color.White.copy(alpha = 0.28f), modifier = Modifier.size(48.dp))
                        Text("No shots in this filter yet", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.uri.toString() }) { item ->
                        GalleryGridTile(
                            item = item,
                            isFavorite = favSet.contains(item.uri.toString()),
                            mediaRepository = mediaRepository,
                            accent = accent,
                            onClick = { selectedItem = item; onTick() }
                        )
                    }
                }
            }
        }

        // Full-screen viewer modal
        val sel = selectedItem
        if (sel != null) {
            GalleryFullViewer(
                item = sel,
                isFavorite = favSet.contains(sel.uri.toString()),
                skin = skin,
                mediaRepository = mediaRepository,
                onToggleFav = {
                    settings.toggleFavoriteMedia(sel.uri.toString())
                    onTick()
                },
                onEditLab = {
                    selectedItem = null
                    onEditInLab(sel.uri)
                },
                onShare = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = sel.mimeType
                        putExtra(Intent.EXTRA_STREAM, sel.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share OddShot"))
                },
                onDelete = {
                    if (mediaRepository.deleteMedia(sel.uri)) {
                        Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
                        selectedItem = null
                        refresh()
                    }
                },
                onClose = { selectedItem = null }
            )
        }
    }
}

@Composable
private fun GalleryGridTile(
    item: PhotoItem,
    isFavorite: Boolean,
    mediaRepository: MediaRepository,
    accent: Color,
    onClick: () -> Unit
) {
    var thumb by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uri) {
        if (!item.isVideo && !item.hasRaw) {
            thumb = withContext(Dispatchers.IO) { mediaRepository.decodeBitmap(item.uri, maxEdge = 360) }
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF191821))
            .clickable(onClick = onClick)
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (item.isVideo) Icons.Rounded.Videocam else Icons.Rounded.RawOn,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.7f),
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        // Corner badges
        if (item.hasRaw) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text("DNG", fontFamily = FontFamily.Monospace, fontSize = 8.sp, fontWeight = FontWeight.Black, color = accent)
            }
        } else if (item.isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCCFF3B30))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text("VID", fontFamily = FontFamily.Monospace, fontSize = 8.sp, fontWeight = FontWeight.Black, color = Color.White)
            }
        }
        if (isFavorite) {
            Icon(
                Icons.Rounded.Star,
                null,
                tint = Color(0xFFFFD166),
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(14.dp)
            )
        }
        item.filmCameraCode?.let { code ->
            Text(
                text = code,
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun GalleryFullViewer(
    item: PhotoItem,
    isFavorite: Boolean,
    skin: CameraBodySkin,
    mediaRepository: MediaRepository,
    onToggleFav: () -> Unit,
    onEditLab: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val accent = Color(skin.accentColor)
    var bitmap by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    var exif by remember(item.uri) { mutableStateOf(ExifMetadata()) }

    LaunchedEffect(item.uri) {
        withContext(Dispatchers.IO) {
            val bmp = if (!item.isVideo && !item.hasRaw) mediaRepository.decodeBitmap(item.uri, maxEdge = 1600) else null
            val meta = ExifHelper.readExif(context, item.uri)
            withContext(Dispatchers.Main) {
                bitmap = bmp
                exif = meta
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFA08080B))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))) {
                Icon(Icons.Rounded.Close, "Close", tint = Color.White)
            }
            Text(
                item.filmCameraCode ?: if (item.hasRaw) "RAW DNG" else if (item.isVideo) "VIDEO" else "ODDSHOT",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = accent,
                letterSpacing = 1.4.sp
            )
            IconButton(onClick = onToggleFav, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))) {
                Icon(
                    if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    "Favorite",
                    tint = if (isFavorite) Color(0xFFFFD166) else Color.White
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    if (item.hasRaw) "Adobe DNG Digital Negative\nOpen in Lightroom or Darkroom to develop"
                    else "Video clip saved in DCIM/OddShot",
                    color = Color.White.copy(alpha = 0.72f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            }
        }

        // EXIF readout strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.8.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(exif.iso ?: "ISO --", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f))
            Text(exif.shutterSpeed ?: "-- s", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f))
            Text(exif.focalLength ?: "${item.width}×${item.height}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.8f))
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            if (!item.isVideo && !item.hasRaw) {
                TactilePillButton(
                    text = "OPEN IN LAB",
                    active = true,
                    skin = skin,
                    onClick = onEditLab,
                    height = 38.dp
                )
            }
            TactilePillButton(
                text = "SHARE",
                active = false,
                skin = skin,
                onClick = onShare,
                height = 38.dp
            )
            TactilePillButton(
                text = "DELETE",
                active = false,
                skin = skin,
                onClick = onDelete,
                height = 38.dp
            )
        }
    }
}
