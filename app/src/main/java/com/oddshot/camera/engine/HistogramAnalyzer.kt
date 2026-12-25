package com.oddshot.camera.engine

import android.graphics.Bitmap
import com.oddshot.camera.model.HistogramData
import kotlin.math.max

object HistogramAnalyzer {
    private const val BINS = 64

    fun analyze(bitmap: Bitmap): HistogramData {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return HistogramData()

        val lum = FloatArray(BINS)
        val red = FloatArray(BINS)
        val green = FloatArray(BINS)
        val blue = FloatArray(BINS)

        val stepX = max(1, w / 64)
        val stepY = max(1, h / 64)
        var total = 0
        var highlights = 0
        var shadows = 0

        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val p = row[x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val l = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)

                red[r / 4] += 1f
                green[g / 4] += 1f
                blue[b / 4] += 1f
                lum[l / 4] += 1f

                if (l >= 248) highlights++
                if (l <= 7) shadows++
                total++
                x += stepX
            }
            y += stepY
        }

        if (total == 0) return HistogramData()
        val maxVal = max(
            lum.maxOrNull() ?: 1f,
            max(red.maxOrNull() ?: 1f, max(green.maxOrNull() ?: 1f, blue.maxOrNull() ?: 1f))
        ).coerceAtLeast(1f)

        for (i in 0 until BINS) {
            lum[i] /= maxVal
            red[i] /= maxVal
            green[i] /= maxVal
            blue[i] /= maxVal
        }

        return HistogramData(
            luminance = lum,
            red = red,
            green = green,
            blue = blue,
            clippedHighlightsPct = (highlights * 100f) / total,
            crushedShadowsPct = (shadows * 100f) / total
        )
    }
}
