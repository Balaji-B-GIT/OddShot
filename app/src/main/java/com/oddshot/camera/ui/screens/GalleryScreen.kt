package com.oddshot.camera.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.launch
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
    val scope = rememberCoroutineScope()
    val accent = Color(skin.accentColor)
    val favSet by settings.favoriteMediaUris.collectAsState()

    val thumbCache = remember {
        object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }

    var items by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Photos, 2=Videos, 3=RAW, 4=Favs
    var selectedItem by remember { mutableStateOf<PhotoItem?>(null) }
    var pendingDelete by remember { mutableStateOf<PhotoItem?>(null) }

    // System Back closes full viewer first before exiting Gallery
    BackHandler(enabled = selectedItem != null) {
        selectedItem = null
    }

    suspend fun reloadMedia() {
        val loaded = withContext(Dispatchers.IO) { mediaRepository.loadOddShotMedia() }
        items = loaded
    }

    LaunchedEffect(Unit) { reloadMedia() }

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                    }
                    Column {
                        Text("ODDSHOT ROLL", fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 1.4.sp)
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

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // The VIDEO tab only shows for clips recorded by earlier builds
                val tabs = listOfNotNull(
                    0 to "ALL",
                    1 to "PHOTO",
                    (2 to "VIDEO").takeIf { items.any { it.isVideo } },
                    3 to "RAW",
                    4 to "★ FAV"
                )
                itemsIndexed(tabs) { _, (idx, label) ->
                    TactilePillButton(
                        text = label,
                        active = filterTab == idx,
                        skin = skin,
                        onClick = { filterTab = idx; onTick() },
                        height = 28.dp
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
                            thumbCache = thumbCache,
                            accent = accent,
                            onClick = { selectedItem = item; onTick() }
                        )
                    }
                }
            }
        }

        val sel = selectedItem
        if (sel != null) {
            GalleryFullViewer(
                item = sel,
                isFavorite = favSet.contains(sel.uri.toString()),
                originalPairUri = settings.getOriginalPairUri(sel.uri.toString())?.let { Uri.parse(it) },
                skin = skin,
                mediaRepository = mediaRepository,
                onToggleFav = {
                    settings.toggleFavoriteMedia(sel.uri.toString())
                    onTick()
                },
                onEditLab = { uri ->
                    selectedItem = null
                    onEditInLab(uri)
                },
                onShare = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = sel.mimeType
                        putExtra(Intent.EXTRA_STREAM, sel.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share OddShot"))
                },
                onPlayVideo = {
                    val playIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(sel.uri, sel.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(playIntent) }
                        .onFailure { Toast.makeText(context, "No video player found", Toast.LENGTH_SHORT).show() }
                },
                onDelete = { pendingDelete = sel },
                onClose = { selectedItem = null }
            )
        }
    }

    val del = pendingDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Color(0xFF1A1922),
            titleContentColor = Color.White,
            title = { Text("Delete Capture?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove ${del.displayName} from your device permanently?", fontSize = 13.sp, color = Color.White.copy(alpha = 0.78f)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch {
                        val delKey = del.uri.toString()
                        val pairedOrig = settings.getOriginalPairUri(delKey)?.let { Uri.parse(it) }
                        val sameUri = pairedOrig != null &&
                            com.oddshot.camera.util.MediaKey.canonical(pairedOrig.toString()) ==
                            com.oddshot.camera.util.MediaKey.canonical(delKey)
                        val ok = withContext(Dispatchers.IO) {
                            val mainOk = mediaRepository.deleteMedia(del.uri)
                            if (mainOk && pairedOrig != null && !sameUri &&
                                !settings.isOriginalReferencedElsewhere(pairedOrig.toString(), delKey)
                            ) {
                                mediaRepository.deleteMedia(pairedOrig)
                            }
                            mainOk
                        }
                        if (ok) {
                            settings.cleanupMediaMetadata(delKey)
                            thumbCache.remove(delKey)
                            selectedItem = null
                            reloadMedia()
                            Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not delete file", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Text("DELETE", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("CANCEL", color = Color.White.copy(alpha = 0.65f))
                }
            }
        )
    }
}

@Composable
private fun GalleryGridTile(
    item: PhotoItem,
    isFavorite: Boolean,
    mediaRepository: MediaRepository,
    thumbCache: LruCache<String, Bitmap>,
    accent: Color,
    onClick: () -> Unit
) {
    val key = item.uri.toString()
    var thumb by remember(key) { mutableStateOf(thumbCache.get(key)) }

    LaunchedEffect(key) {
        if (thumb == null && !item.hasRaw) {
            val loaded = withContext(Dispatchers.IO) {
                if (item.isVideo) mediaRepository.loadVideoThumbnail(item.uri)
                else mediaRepository.decodeBitmap(item.uri, maxEdge = 360)
            }
            if (loaded != null) {
                thumbCache.put(key, loaded)
                thumb = loaded
            }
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
    originalPairUri: Uri?,
    skin: CameraBodySkin,
    mediaRepository: MediaRepository,
    onToggleFav: () -> Unit,
    onEditLab: (Uri) -> Unit,
    onShare: () -> Unit,
    onPlayVideo: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val accent = Color(skin.accentColor)
    var showingOriginal by remember { mutableStateOf(false) }
    var origReadable by remember(originalPairUri) { mutableStateOf(false) }
    LaunchedEffect(originalPairUri) {
        origReadable = if (originalPairUri == null) false else withContext(Dispatchers.IO) {
            mediaRepository.canReadUri(originalPairUri)
        }
        if (!origReadable) showingOriginal = false
    }
    val validOrigUri = originalPairUri.takeIf { origReadable }
    val activeUri = if (showingOriginal && validOrigUri != null) validOrigUri else item.uri

    var bitmap by remember(activeUri) { mutableStateOf<Bitmap?>(null) }
    var exif by remember(activeUri) { mutableStateOf(ExifMetadata()) }

    LaunchedEffect(activeUri) {
        withContext(Dispatchers.IO) {
            val bmp = when {
                item.isVideo -> mediaRepository.loadVideoThumbnail(activeUri)
                item.hasRaw -> null
                else -> mediaRepository.decodeBitmap(activeUri, maxEdge = 1600)
            }
            val meta = ExifHelper.readExif(context, activeUri)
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (showingOriginal) "ORIGINAL" else (item.filmCameraCode ?: if (item.hasRaw) "RAW DNG" else if (item.isVideo) "VIDEO" else "ODDSHOT"),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = accent,
                    letterSpacing = 1.4.sp
                )
                if (validOrigUri != null) {
                    TactilePillButton(
                        text = if (showingOriginal) "STYLED" else "ORIG",
                        active = showingOriginal,
                        skin = skin,
                        onClick = { showingOriginal = !showingOriginal },
                        height = 24.dp
                    )
                }
            }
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
                if (item.isVideo) {
                    IconButton(
                        onClick = onPlayVideo,
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                    ) {
                        Icon(Icons.Rounded.PlayArrow, "Play Video", tint = Color.White, modifier = Modifier.size(38.dp))
                    }
                }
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

        // Rich EXIF readout strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.8.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(exif.iso ?: "ISO --", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.85f))
                Text(exif.shutterSpeed ?: "-- s", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.85f))
                Text(exif.fNumber ?: exif.focalLength ?: "${item.width}×${item.height}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.85f))
            }
            if (!exif.cameraMake.isNullOrBlank() || !exif.dateTime.isNullOrBlank()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(exif.cameraMake ?: "", fontSize = 9.sp, color = Color.White.copy(alpha = 0.5f))
                    Text(exif.dateTime ?: "", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Color.White.copy(alpha = 0.5f))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (item.isVideo) {
                TactilePillButton(text = "PLAY", active = true, skin = skin, onClick = onPlayVideo, height = 38.dp)
            } else if (!item.hasRaw) {
                TactilePillButton(text = "OPEN IN LAB", active = true, skin = skin, onClick = { onEditLab(activeUri) }, height = 38.dp)
            }
            TactilePillButton(text = "SHARE", active = false, skin = skin, onClick = onShare, height = 38.dp)
            TactilePillButton(text = "DELETE", active = false, skin = skin, onClick = onDelete, height = 38.dp)
        }
    }
}
