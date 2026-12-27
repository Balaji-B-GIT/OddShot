package com.oddshot.camera.util

/**
 * One MediaStore item has two URI spellings: inserts use `external_primary`,
 * gallery queries use `external`. Metadata is stored under the latter.
 */
object MediaKey {
    private const val LEGACY = "content://media/external_primary/"
    private const val CANONICAL = "content://media/external/"

    fun canonical(uri: String): String =
        if (uri.startsWith(LEGACY)) CANONICAL + uri.removePrefix(LEGACY) else uri

    /** Keys to read, newest first. Builds up to v1.3.0 wrote the legacy spelling. */
    fun variants(uri: String): List<String> {
        val key = canonical(uri)
        return if (key.startsWith(CANONICAL)) listOf(key, LEGACY + key.removePrefix(CANONICAL)) else listOf(key)
    }
}
