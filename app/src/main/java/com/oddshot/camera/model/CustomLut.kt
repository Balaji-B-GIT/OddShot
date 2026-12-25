package com.oddshot.camera.model

/**
 * 3D Look-Up Table parsed from an Adobe `.cube` file.
 * Stored as flattened RGB floats (size * size * size * 3) in R-fastest order
 * (matching the standard `.cube` specification).
 */
class CubeLut3D(
    val id: String,
    val name: String,
    val size: Int,
    val data: FloatArray,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val filePath: String? = null
) {
    fun sample(r: Float, g: Float, b: Float, out: FloatArray) {
        val maxIdx = (size - 1).toFloat()
        val rn = ((r - domainMin[0]) / (domainMax[0] - domainMin[0]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val gn = ((g - domainMin[1]) / (domainMax[1] - domainMin[1]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val bn = ((b - domainMin[2]) / (domainMax[2] - domainMin[2]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx

        val r0 = rn.toInt().coerceIn(0, size - 1)
        val g0 = gn.toInt().coerceIn(0, size - 1)
        val b0 = bn.toInt().coerceIn(0, size - 1)
        val r1 = (r0 + 1).coerceAtMost(size - 1)
        val g1 = (g0 + 1).coerceAtMost(size - 1)
        val b1 = (b0 + 1).coerceAtMost(size - 1)

        val fr = rn - r0
        val fg = gn - g0
        val fb = bn - b0

        fun fetch(ri: Int, gi: Int, bi: Int, c: Int): Float {
            return data[((bi * size + gi) * size + ri) * 3 + c]
        }

        for (c in 0..2) {
            val c000 = fetch(r0, g0, b0, c)
            val c100 = fetch(r1, g0, b0, c)
            val c010 = fetch(r0, g1, b0, c)
            val c110 = fetch(r1, g1, b0, c)
            val c001 = fetch(r0, g0, b1, c)
            val c101 = fetch(r1, g0, b1, c)
            val c011 = fetch(r0, g1, b1, c)
            val c111 = fetch(r1, g1, b1, c)

            val c00 = c000 + (c100 - c000) * fr
            val c10 = c010 + (c110 - c010) * fr
            val c01 = c001 + (c101 - c001) * fr
            val c11 = c011 + (c111 - c011) * fr

            val c0 = c00 + (c10 - c00) * fg
            val c1 = c01 + (c11 - c01) * fg

            out[c] = (c0 + (c1 - c0) * fb).coerceIn(0f, 1f)
        }
    }
}

data class LutMetadata(
    val id: String,
    val name: String,
    val size: Int,
    val filePath: String
)
