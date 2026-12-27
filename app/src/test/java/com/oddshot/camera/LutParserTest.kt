package com.oddshot.camera

import com.oddshot.camera.engine.LutParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class LutParserTest {

    @Test
    fun parsesIdentity2x2x2CubeLutAndInterpolates() {
        val cube = """
            TITLE "Identity Mini"
            LUT_3D_SIZE 2
            DOMAIN_MIN 0.0 0.0 0.0
            DOMAIN_MAX 1.0 1.0 1.0
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()

        val result = LutParser.parse(
            input = ByteArrayInputStream(cube.toByteArray(Charsets.UTF_8)),
            id = "test_lut",
            fallbackName = "Fallback"
        )
        assertTrue(result.isSuccess)
        val lut = result.getOrThrow()
        assertEquals("Identity Mini", lut.name)
        assertEquals(2, lut.size)

        val out = FloatArray(3)
        lut.sample(0.25f, 0.5f, 0.75f, out)
        assertEquals(0.25f, out[0], 0.001f)
        assertEquals(0.5f, out[1], 0.001f)
        assertEquals(0.75f, out[2], 0.001f)
    }

    @Test
    fun rejectsMismatchedEntryCount() {
        val badCube = """
            LUT_3D_SIZE 2
            0.0 0.0 0.0
            1.0 0.0 0.0
        """.trimIndent()
        val result = LutParser.parse(
            input = ByteArrayInputStream(badCube.toByteArray(Charsets.UTF_8)),
            id = "bad",
            fallbackName = "Bad"
        )
        assertTrue(result.isFailure)
    }

    @Test
    fun stopsReadingOnceTheLargestSupportedLutIsExceeded() {
        val huge = "LUT_3D_SIZE 65\n" + "0 0 0\n".repeat(65 * 65 * 65 + 1)
        val result = LutParser.parse(ByteArrayInputStream(huge.toByteArray()), "huge", "Huge")
        assertEquals("LUT has too many entries.", result.exceptionOrNull()?.message)
    }

    @Test
    fun rejectsNonFiniteEntriesAndInvalidDomain() {
        val nanCube = """
            LUT_3D_SIZE 2
            NaN 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        assertTrue(LutParser.parse(ByteArrayInputStream(nanCube.toByteArray()), "nan", "NaN").isFailure)

        val badDomain = """
            LUT_3D_SIZE 2
            DOMAIN_MIN 1.0 0.0 0.0
            DOMAIN_MAX 0.5 1.0 1.0
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()
        assertTrue(LutParser.parse(ByteArrayInputStream(badDomain.toByteArray()), "dom", "Dom").isFailure)
    }
}
