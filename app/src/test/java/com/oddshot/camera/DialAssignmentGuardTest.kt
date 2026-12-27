package com.oddshot.camera

import com.oddshot.camera.model.DialAssignment
import org.junit.Assert.assertEquals
import org.junit.Test

class DialAssignmentGuardTest {
    @Test
    fun proOffFallsBackToEvForManualAssignments() {
        assertEquals(DialAssignment.EV, DialAssignment.SHUTTER.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.EV, DialAssignment.ISO.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.EV, DialAssignment.WHITE_BALANCE.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.EV, DialAssignment.EV.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.GRAIN, DialAssignment.GRAIN.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.ZOOM, DialAssignment.ZOOM.effectiveFor(proEnabled = false))
        assertEquals(DialAssignment.STYLE, DialAssignment.STYLE.effectiveFor(proEnabled = false))
    }

    @Test
    fun proOnPreservesAllAssignments() {
        DialAssignment.entries.forEach { d ->
            assertEquals(d, d.effectiveFor(proEnabled = true))
        }
    }
}
