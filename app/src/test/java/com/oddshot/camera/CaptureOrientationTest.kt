package com.oddshot.camera

import com.oddshot.camera.util.CaptureOrientation
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureOrientationTest {
    private val device = listOf(0, 90, 180, 270)

    @Test
    fun rearLensAddsDeviceRotation() {
        assertEquals(listOf(90, 180, 270, 0), device.map { CaptureOrientation.rotationDegrees(90, it, false) })
    }

    @Test
    fun frontLensSubtractsDeviceRotation() {
        assertEquals(listOf(270, 180, 90, 0), device.map { CaptureOrientation.rotationDegrees(270, it, true) })
    }
}
