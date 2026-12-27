package com.oddshot.camera

import com.oddshot.camera.util.MediaKey
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaKeyTest {
    private val inserted = "content://media/external_primary/images/media/42"
    private val queried = "content://media/external/images/media/42"

    @Test
    fun bothSpellingsShareOneKey() {
        assertEquals(queried, MediaKey.canonical(inserted))
        assertEquals(queried, MediaKey.canonical(queried))
    }

    @Test
    fun readsFallBackToKeysWrittenByOlderBuilds() {
        assertEquals(listOf(queried, inserted), MediaKey.variants(queried))
    }

    @Test
    fun otherUrisAreLeftAlone() {
        val other = "content://com.example.provider/doc/1"
        assertEquals(listOf(other), MediaKey.variants(other))
    }
}
