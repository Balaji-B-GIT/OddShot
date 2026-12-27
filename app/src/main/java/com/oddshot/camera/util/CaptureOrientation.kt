package com.oddshot.camera.util

object CaptureOrientation {
    /**
     * Clockwise degrees that turn an unrotated sensor frame upright.
     * [deviceRotation] is OrientationEventListener's clockwise tilt, snapped to 0/90/180/270.
     */
    fun rotationDegrees(sensorOrientation: Int, deviceRotation: Int, isFrontLens: Boolean): Int {
        val device = if (isFrontLens) -deviceRotation else deviceRotation
        return (sensorOrientation + device + 360) % 360
    }
}
