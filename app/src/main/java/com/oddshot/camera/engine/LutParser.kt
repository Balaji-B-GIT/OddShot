package com.oddshot.camera.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.oddshot.camera.model.CubeLut3D
import com.oddshot.camera.model.LutMetadata
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.roundToInt

object LutParser {

    fun parse(
        input: InputStream,
        id: String,
        fallbackName: String,
        filePath: String? = null
    ): Result<CubeLut3D> = runCatching {
        var size = 0
        var title = fallbackName
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>(33 * 33 * 33 * 3)

        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val trimmed = line!!.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                when {
                    trimmed.startsWith("TITLE", ignoreCase = true) -> {
                        val raw = trimmed.substringAfter(' ', "").trim().removeSurrounding("\"")
                        if (raw.isNotEmpty()) title = raw
                    }
                    trimmed.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                        size = trimmed.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull()
                            ?: error("Invalid LUT_3D_SIZE")
                    }
                    trimmed.startsWith("DOMAIN_MIN", ignoreCase = true) -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMin[0] = parts[1].toFloat()
                            domainMin[1] = parts[2].toFloat()
                            domainMin[2] = parts[3].toFloat()
                        }
                    }
                    trimmed.startsWith("DOMAIN_MAX", ignoreCase = true) -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            domainMax[0] = parts[1].toFloat()
                            domainMax[1] = parts[2].toFloat()
                            domainMax[2] = parts[3].toFloat()
                        }
                    }
                    trimmed.startsWith("LUT_1D_SIZE", ignoreCase = true) -> {
                        error("1D LUTs are not supported; please import a 3D .cube LUT.")
                    }
                    else -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull()
                            val g = parts[1].toFloatOrNull()
                            val b = parts[2].toFloatOrNull()
                            if (r != null && g != null && b != null) {
                                values.add(r)
                                values.add(g)
                                values.add(b)
                            }
                        }
                    }
                }
            }
        }

        require(size in 2..65) { "Unsupported 3D LUT size: $size" }
        val expected = size * size * size * 3
        require(values.size == expected) {
            "Expected $expected float entries for ${size}x${size}x${size} LUT, got ${values.size}"
        }

        CubeLut3D(
            id = id,
            name = title,
            size = size,
            data = values.toFloatArray(),
            domainMin = domainMin,
            domainMax = domainMax,
            filePath = filePath
        )
    }

    /**
     * Copies an imported `.cube` file into app-private storage so it persists across restarts.
     */
    fun importToStorage(context: Context, uri: Uri, displayName: String): Result<LutMetadata> =
        runCatching {
            val lutsDir = File(context.filesDir, "luts").apply { mkdirs() }
            val id = "lut_${System.currentTimeMillis()}"
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(lutsDir, "${id}_$safeName")

            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot open selected .cube file")

            val parsed = dest.inputStream().use {
                parse(it, id, displayName.removeSuffix(".cube"), dest.absolutePath).getOrThrow()
            }
            LutMetadata(
                id = parsed.id,
                name = parsed.name,
                size = parsed.size,
                filePath = dest.absolutePath
            )
        }

    fun loadFromMetadata(meta: LutMetadata): CubeLut3D? = runCatching {
        val file = File(meta.filePath)
        if (!file.exists()) return null
        file.inputStream().use { parse(it, meta.id, meta.name, meta.filePath).getOrNull() }
    }.getOrNull()

    /**
     * Packs a 3D LUT into a 2D horizontal strip Bitmap of width (size * size) and height (size),
     * ready for OpenGL ES 2.0 bilinear slice interpolation.
     */
    fun packToStripBitmap(lut: CubeLut3D): Bitmap {
        val n = lut.size
        val width = n * n
        val pixels = IntArray(width * n)
        for (b in 0 until n) {
            for (g in 0 until n) {
                for (r in 0 until n) {
                    val idx = ((b * n + g) * n + r) * 3
                    val rr = (lut.data[idx].coerceIn(0f, 1f) * 255f).roundToInt()
                    val gg = (lut.data[idx + 1].coerceIn(0f, 1f) * 255f).roundToInt()
                    val bb = (lut.data[idx + 2].coerceIn(0f, 1f) * 255f).roundToInt()
                    val x = b * n + r
                    val y = g
                    pixels[y * width + x] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
        }
        return Bitmap.createBitmap(pixels, width, n, Bitmap.Config.ARGB_8888)
    }
}
