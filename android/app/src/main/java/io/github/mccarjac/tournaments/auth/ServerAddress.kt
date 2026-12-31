package io.github.mccarjac.tournaments.auth

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Turns what the user typed or pasted into a Nextcloud base URL without a trailing slash,
 * or null if it isn't one. https is assumed unless http:// is given explicitly.
 */
fun normaliseServerAddress(input: String): String? {
    val typed = input.trim()
    if (typed.isEmpty() || typed.any { it.isWhitespace() }) return null
    val url = (if ("://" in typed) typed else "https://$typed").toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.baseUrl()
}

/** Drops everything from the first path segment that belongs to Nextcloud itself. */
internal fun HttpUrl.baseUrl(): String {
    val own = setOf("index.php", "apps", "login", "status.php", "remote.php", "ocs")
    val kept = encodedPathSegments.takeWhile { it !in own }.filter { it.isNotEmpty() }
    return newBuilder()
        .encodedPath("/" + kept.joinToString("/"))
        .query(null)
        .fragment(null)
        .build()
        .toString()
        .trimEnd('/')
}
