package com.oddshot.camera

import com.oddshot.camera.model.EditRecipe
import com.oddshot.camera.model.FilmCameraCatalog
import com.oddshot.camera.model.LabSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LabSourceTest {
    private val saved = EditRecipe(filmCameraId = "cpm35")
    private val import = EditRecipe(filmCameraId = "fxn_r")

    @Test
    fun importedPhotoGetsTheActiveFilm() {
        assertEquals(listOf(LabSource("a", import)), LabSource.candidates("a", null, null, import))
    }

    @Test
    fun filteredPhotoRebuildsFromItsOriginalThenFallsBackToNoFilter() {
        assertEquals(
            listOf(LabSource("orig", saved), LabSource("a", LabSource.UNTOUCHED)),
            LabSource.candidates("a", saved, "orig", import)
        )
    }

    @Test
    fun filteredPhotoWithoutOriginalIsNeverFilteredAgain() {
        assertEquals(listOf(LabSource("a", LabSource.UNTOUCHED)), LabSource.candidates("a", saved, null, import))
    }

    @Test
    fun originalFilmIsNeutralAndHiddenFromTheCatalog() {
        val cam = FilmCameraCatalog.byId(FilmCameraCatalog.ORIGINAL_ID)
        assertEquals(0f, cam.grain + cam.halation + cam.bloom + cam.vignette + cam.sharpen, 0f)
        assertFalse(FilmCameraCatalog.ALL.any { it.id == FilmCameraCatalog.ORIGINAL_ID })
    }
}
