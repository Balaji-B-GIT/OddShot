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
    private const val MAX_LUT_FILE_BYTES = 25L * 1024L * 1024L // 25 MB safety cap
    private const val MAX_GL_STRIP_WIDTH = 4096
    private const val MAX_LUT_VALUES = 65 * 65 * 65 * 3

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
                                require(r.isFinite() && g.isFinite() && b.isFinite()) {
                                    "LUT contains non-finite values."
                                }
                                // Stop early: an oversized file would otherwise exhaust memory
                                require(values.size < MAX_LUT_VALUES) { "LUT has too many entries." }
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
        for (i in 0..2) {
            require(domainMin[i].isFinite() && domainMax[i].isFinite() && domainMax[i] > domainMin[i]) {
                "Invalid LUT domain range on channel $i"
            }
        }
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
     * Copies an imported `.cube` file into app-private storage, validates it,
     * and cleans up the temp file automatically if parsing fails.
     */
    fun importToStorage(context: Context, uri: Uri, displayName: String): Result<LutMetadata> =
        runCatching {
            val lutsDir = File(context.filesDir, "luts").apply { mkdirs() }
            val id = "lut_${System.currentTimeMillis()}"
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(lutsDir, "${id}_$safeName")

            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        val buf = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            require(total <= MAX_LUT_FILE_BYTES) { "LUT file exceeds 25 MB limit." }
                            output.write(buf, 0, read)
                        }
                    }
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
            } catch (t: Throwable) {
                dest.delete()
                throw t
            }
        }

    fun loadFromMetadata(meta: LutMetadata): CubeLut3D? = runCatching {
        val file = File(meta.filePath)
        if (!file.exists()) return null
        file.inputStream().use { parse(it, meta.id, meta.name, meta.filePath).getOrNull() }
    }.getOrNull()

    /**
     * Packs a 3D LUT into a GPU-safe 2D horizontal strip Bitmap (width <= 4096px).
     * Large 64/65-point LUTs are smoothly resampled to 33-point for guaranteed GL compatibility.
     * Non-unit DOMAIN_MIN/DOMAIN_MAX LUTs are also resampled through [CubeLut3D.sample] so GPU
     * preview matches CPU saved output.
     */
    fun packToStripBitmap(lut: CubeLut3D): Bitmap {
        val n = if (lut.size * lut.size > MAX_GL_STRIP_WIDTH) 33 else lut.size
        val width = n * n
        val pixels = IntArray(width * n)
        val tmp = FloatArray(3)
        val denom = (n - 1).coerceAtLeast(1).toFloat()
        val hasCustomDomain = (0..2).any { lut.domainMin[it] != 0f || lut.domainMax[it] != 1f }

        for (b in 0 until n) {
            val bf = b / denom
            for (g in 0 until n) {
                val gf = g / denom
                for (r in 0 until n) {
                    val rf = r / denom
                    val (rrF, ggF, bbF) = if (n == lut.size && !hasCustomDomain) {
                        val idx = ((b * n + g) * n + r) * 3
                        Triple(lut.data[idx], lut.data[idx + 1], lut.data[idx + 2])
                    } else {
                        lut.sample(rf, gf, bf, tmp)
                        Triple(tmp[0], tmp[1], tmp[2])
                    }
                    val rr = (rrF.coerceIn(0f, 1f) * 255f).roundToInt()
                    val gg = (ggF.coerceIn(0f, 1f) * 255f).roundToInt()
                    val bb = (bbF.coerceIn(0f, 1f) * 255f).roundToInt()
                    val x = b * n + r
                    val y = g
                    pixels[y * width + x] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                }
            }
        }
        return Bitmap.createBitmap(pixels, width, n, Bitmap.Config.ARGB_8888)
    }

    /** Effective GPU strip dimension (used by GLSL uniform `uLutSize`). */
    fun gpuLutSize(lut: CubeLut3D): Int = if (lut.size * lut.size > MAX_GL_STRIP_WIDTH) 33 else lut.size
}
