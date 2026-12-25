package com.oddshot.camera.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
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
    val dateTakenMs: Long? = null,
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

    fun formatExposureFraction(exposureSeconds: Double): String {
        if (exposureSeconds <= 0.0) return "0/1"
        return if (exposureSeconds >= 0.5) {
            "${(exposureSeconds * 10.0).toInt()}/10"
        } else {
            "1/${(1.0 / exposureSeconds).toInt().coerceAtLeast(1)}"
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
            val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val parsedMs = rawDate?.let { parseExifDateMs(it) }
            ExifMetadata(
                cameraMake = exif.getAttribute(ExifInterface.TAG_SOFTWARE)
                    ?: listOfNotNull(
                        exif.getAttribute(ExifInterface.TAG_MAKE),
                        exif.getAttribute(ExifInterface.TAG_MODEL)
                    ).joinToString(" ").ifBlank { null },
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
                shutterSpeed = ss,
                focalLength = focal,
                fNumber = fNum,
                dateTime = rawDate,
                dateTakenMs = parsedMs,
                width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0),
                height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0),
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            )
        } ?: ExifMetadata()
    }.getOrDefault(ExifMetadata())

    fun parseExifDateMs(raw: String): Long? = runCatching {
        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(raw)?.time
    }.getOrNull()

    fun rotationDegreesFromExif(orientation: Int): Int = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
        ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
        ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
        else -> 0
    }

    fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    fun exifOrientationFromDegrees(degrees: Int): Int = when (((degrees % 360) + 360) % 360) {
        90 -> ExifInterface.ORIENTATION_ROTATE_90
        180 -> ExifInterface.ORIENTATION_ROTATE_180
        270 -> ExifInterface.ORIENTATION_ROTATE_270
        else -> ExifInterface.ORIENTATION_NORMAL
    }
}
