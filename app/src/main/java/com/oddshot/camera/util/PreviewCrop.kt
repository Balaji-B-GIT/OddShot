package com.oddshot.camera.util

/**
 * Maps a tap in normalized preview-view coordinates (0..1) through the GL
 * shader's center-crop UV scale (`vCenteredUv = (uv - 0.5) * uScale + 0.5`)
 * so Camera2 tap-to-focus targets the exact visible scene point.
 */
object PreviewCrop {
    fun mapTap(
        nx: Float,
        ny: Float,
        viewWidth: Int,
        viewHeight: Int,
        feedAspectRatio: Float
    ): Pair<Float, Float> {
        val w = viewWidth.coerceAtLeast(1).toFloat()
        val h = viewHeight.coerceAtLeast(1).toFloat()
        val viewAspect = w / h
        val feedAspect = feedAspectRatio.coerceIn(0.3f, 3.0f)
        val scaleX = if (viewAspect < feedAspect) viewAspect / feedAspect else 1f
        val scaleY = if (viewAspect > feedAspect) feedAspect / viewAspect else 1f
        val mx = ((nx.coerceIn(0f, 1f) - 0.5f) * scaleX + 0.5f).coerceIn(0f, 1f)
        val my = ((ny.coerceIn(0f, 1f) - 0.5f) * scaleY + 0.5f).coerceIn(0f, 1f)
        return mx to my
    }
}
