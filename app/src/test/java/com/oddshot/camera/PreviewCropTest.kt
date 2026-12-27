package com.oddshot.camera

import com.oddshot.camera.util.PreviewCrop
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewCropTest {
    @Test
    fun matchingAspectLeavesCoordinatesUnchanged() {
        val (x, y) = PreviewCrop.mapTap(0.25f, 0.75f, 300, 400, 0.75f)
        assertEquals(0.25f, x, 1e-4f)
        assertEquals(0.75f, y, 1e-4f)
    }

    @Test
    fun tallPreviewCropsHorizontally() {
        // 9:20 view (0.45) showing 3:4 feed (0.75) => scaleX = 0.60, visible range [0.20, 0.80]
        val (leftX, midY) = PreviewCrop.mapTap(0f, 0.5f, 450, 1000, 0.75f)
        val (rightX, _) = PreviewCrop.mapTap(1f, 0.5f, 450, 1000, 0.75f)
        assertEquals(0.20f, leftX, 1e-3f)
        assertEquals(0.50f, midY, 1e-3f)
        assertEquals(0.80f, rightX, 1e-3f)
    }

    @Test
    fun widePreviewCropsVertically() {
        // 2:1 view showing 1:1 feed => scaleY = 0.5, visible range [0.25, 0.75]
        val (midX, topY) = PreviewCrop.mapTap(0.5f, 0f, 800, 400, 1.0f)
        val (_, botY) = PreviewCrop.mapTap(0.5f, 1f, 800, 400, 1.0f)
        assertEquals(0.50f, midX, 1e-3f)
        assertEquals(0.25f, topY, 1e-3f)
        assertEquals(0.75f, botY, 1e-3f)
    }
}
