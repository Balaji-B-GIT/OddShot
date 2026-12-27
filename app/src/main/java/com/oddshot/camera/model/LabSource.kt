package com.oddshot.camera.model

/** A file Photo Lab can start from, with the edits to apply on top of it. */
data class LabSource(val uri: String, val recipe: EditRecipe) {
    companion object {
        val UNTOUCHED = EditRecipe(filmCameraId = FilmCameraCatalog.ORIGINAL_ID)

        /**
         * In order of preference. A saved recipe means [uri] already has it baked in,
         * so the recipe is only ever re-applied to the clean [originalUri].
         */
        fun candidates(
            uri: String,
            savedRecipe: EditRecipe?,
            originalUri: String?,
            importRecipe: EditRecipe
        ): List<LabSource> {
            if (savedRecipe == null) return listOf(LabSource(uri, importRecipe))
            return listOfNotNull(
                originalUri?.let { LabSource(it, savedRecipe) },
                LabSource(uri, UNTOUCHED)
            )
        }
    }
}
