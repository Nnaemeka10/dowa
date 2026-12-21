package com.dowa.app.share

import java.net.URI

/**
 * Pulls the first http(s) URL out of arbitrary share-sheet text
 * ("Check this out https://… #reels"). Pure Kotlin → JVM-testable.
 */
object UrlExtractor {

    private val URL_REGEX = Regex("""https?://[^\s<>"'`)\]}]+""", RegexOption.IGNORE_CASE)
    private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')

    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text) ?: return null
        val candidate = match.value.trimEnd(*TRAILING_PUNCTUATION)
        return runCatching {
            val uri = URI(candidate)
            if (uri.host.isNullOrBlank()) null else candidate
        }.getOrNull()
    }
}