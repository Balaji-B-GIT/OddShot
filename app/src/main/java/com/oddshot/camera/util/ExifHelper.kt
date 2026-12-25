package com.oddshot.camera.util

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.oddshot.camera.model.DateStampFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExifMetadata(
    val cameraMake: String? = null,
    val iso: String? = null,
    val shutterSpeed: String? = null,
    val focalLength: String? = null,
    val fNumber: String? = null,
    val dateTime: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val orientation: Int = ExifInterface.ORIENTATION_NORMAL
)

object ExifHelper {
    fun formatDateStamp(format: DateStampFormat, timestampMs: Long = System.currentTimeMillis()): String {
        val date = Date(timestampMs)
        return when (format) {
            DateStampFormat.OFF -> ""
            DateStampFormat.CLASSIC_YYMMDD -> SimpleDateFormat("''yy MM dd", Locale.US).format(date)
            DateStampFormat.DOT_DATE -> SimpleDateFormat("yy.MM.dd", Locale.US).format(date)
            DateStampFormat.US_SHORT -> SimpleDateFormat("MM dd ''yy", Locale.US).format(date)
            DateStampFormat.YEAR_FULL -> SimpleDateFormat("yyyy MM dd", Locale.US).format(date)
        }
    }

    fun readExif(context: Context, uri: Uri): ExifMetadata = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            val expTime = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
            val ss = when {
                expTime <= 0.0 -> null
                expTime >= 0.95 -> String.format(Locale.US, "%.1fs", expTime)
                else -> "1/${(1.0 / expTime).toInt().coerceAtLeast(1)}s"
            }
            val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                .takeIf { it > 0 }?.let { String.format(Locale.US, "%.0fmm", it) }
            val fNum = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
                .takeIf { it > 0 }?.let { String.format(Locale.US, "ƒ/%.1f", it) }
            ExifMetadata(
                cameraMake = exif.getAttribute(ExifInterface.TAG_SOFTWARE)
                    ?: exif.getAttribute(ExifInterface.TAG_MODEL),
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
                shutterSpeed = ss,
                focalLength = focal,
                fNumber = fNum,
                dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0),
                height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0),
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            )
        } ?: ExifMetadata()
    }.getOrDefault(ExifMetadata())

    fun rotationDegreesFromExif(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
