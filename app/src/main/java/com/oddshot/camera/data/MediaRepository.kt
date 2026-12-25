package com.oddshot.camera.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.oddshot.camera.model.PhotoItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MediaRepository(
    private val context: Context,
    private val settings: SettingsRepository
) {
    private val nameFormatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    fun saveJpeg(
        bitmap: Bitmap,
        tag: String = "ODDSHOT",
        quality: Int = 94,
        iso: Int? = null,
        shutterNs: Long? = null,
        cameraLabel: String? = null
    ): Uri? {
        val displayName = "${tag}_${nameFormatter.format(Date())}.jpg"
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/OddShot")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(collection, values) ?: return null
        return runCatching {
            val tempFile = File(context.cacheDir, displayName)
            tempFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 100), out)
            }
            // Write camera EXIF metadata cleanly
            runCatching {
                val exif = ExifInterface(tempFile.absolutePath)
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "OddShot Camera • ${cameraLabel ?: "Film"}")
                exif.setAttribute(
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                )
                iso?.let { exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, it.toString()) }
                shutterNs?.let {
                    exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, (it / 1_000_000_000.0).toString())
                }
                exif.saveAttributes()
            }
            resolver.openOutputStream(uri)?.use { out ->
                tempFile.inputStream().use { inp -> inp.copyTo(out) }
            }
            tempFile.delete()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            cameraLabel?.let { settings.saveMediaCameraTag(uri.toString(), it) }
            uri
        }.onFailure {
            resolver.delete(uri, null, null)
        }.getOrNull()
    }

    fun createDngOutputUri(tag: String = "ODDSHOT_RAW"): Uri? {
        val displayName = "${tag}_${nameFormatter.format(Date())}.dng"
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/OddShot/RAW")
            }
        }
        return runCatching { resolver.insert(collection, values) }.getOrNull()
    }

    fun createVideoFile(): File {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "OddShot").apply {
            mkdirs()
        }
        return File(dir, "ODDSHOT_VID_${nameFormatter.format(Date())}.mp4")
    }

    fun publishVideoToGallery(file: File, cameraLabel: String): Uri? {
        if (!file.exists() || file.length() == 0L) return null
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/OddShot")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            settings.saveMediaCameraTag(uri.toString(), cameraLabel)
            file.delete()
            uri
        }.onFailure {
            resolver.delete(uri, null, null)
        }.getOrNull()
    }

    fun loadOddShotMedia(): List<PhotoItem> {
        val items = mutableListOf<PhotoItem>()
        val favs = settings.favoriteMediaUris.value

        // Query OddShot images (including DNG)
        runCatching {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT,
                MediaStore.Images.Media.MIME_TYPE
            )
            val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            } else {
                "${MediaStore.Images.Media.DATA} LIKE ?"
            }
            val args = arrayOf("%OddShot%")
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val takenIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val wIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val mime = cursor.getString(mimeIdx) ?: "image/jpeg"
                    val name = cursor.getString(nameIdx) ?: "ODDSHOT"
                    val taken = cursor.getLong(takenIdx).takeIf { it > 0 }
                        ?: (cursor.getLong(addedIdx) * 1000L)
                    val isDng = mime.contains("dng", ignoreCase = true) || name.endsWith(".dng", true)
                    items.add(
                        PhotoItem(
                            uri = uri,
                            displayName = name,
                            dateTakenMs = taken,
                            isVideo = false,
                            width = cursor.getInt(wIdx),
                            height = cursor.getInt(hIdx),
                            mimeType = mime,
                            isFavorite = favs.contains(uri.toString()),
                            hasRaw = isDng,
                            rawUri = if (isDng) uri else null,
                            filmCameraCode = settings.getMediaCameraTag(uri.toString())
                        )
                    )
                }
            }
        }

        // Query OddShot videos
        runCatching {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DATE_TAKEN,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.MIME_TYPE
            )
            val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
            } else {
                "${MediaStore.Video.Media.DATA} LIKE ?"
            }
            val args = arrayOf("%OddShot%")
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val takenIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_TAKEN)
                val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val wIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val hIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val name = cursor.getString(nameIdx) ?: "ODDSHOT_VID"
                    val taken = cursor.getLong(takenIdx).takeIf { it > 0 }
                        ?: (cursor.getLong(addedIdx) * 1000L)
                    items.add(
                        PhotoItem(
                            uri = uri,
                            displayName = name,
                            dateTakenMs = taken,
                            isVideo = true,
                            width = cursor.getInt(wIdx),
                            height = cursor.getInt(hIdx),
                            mimeType = cursor.getString(mimeIdx) ?: "video/mp4",
                            isFavorite = favs.contains(uri.toString()),
                            filmCameraCode = settings.getMediaCameraTag(uri.toString())
                        )
                    )
                }
            }
        }

        return items.sortedByDescending { it.dateTakenMs }
    }

    fun deleteMedia(uri: Uri): Boolean = runCatching {
        context.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)

    fun decodeBitmap(uri: Uri, maxEdge: Int = 2048): Bitmap? = runCatching {
        val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, optsBounds)
        }
        val maxDim = maxOf(optsBounds.outWidth, optsBounds.outHeight)
        var sample = 1
        while (maxDim / sample > maxEdge) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }.getOrNull()
}
