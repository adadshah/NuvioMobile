package com.nuvio.app.features.addons

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

// A server error (HTTP 5xx) from an addon is usually a moment's hiccup on its host (a free
// Cloudflare Worker restarting, for example): the same request a second later works. Asking
// again a couple of times keeps one hiccup from showing "Could not load streams".
private const val ADDON_SERVER_ERROR_RETRIES = 2
private const val ADDON_SERVER_ERROR_RETRY_DELAY_MS = 700L
private val serverErrorStatus = Regex("""\b5\d\d\b""")

internal suspend fun fetchAddonResponseText(
    url: String,
    forceRefresh: Boolean = false,
): String {
    var attempt = 0
    while (true) {
        try {
            return fetchAddonResponseTextOnce(url, forceRefresh)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            val isServerError = serverErrorStatus.containsMatchIn(error.message.orEmpty())
            if (!isServerError || attempt >= ADDON_SERVER_ERROR_RETRIES) throw error
            attempt += 1
            delay(ADDON_SERVER_ERROR_RETRY_DELAY_MS * attempt)
        }
    }
}

private suspend fun fetchAddonResponseTextOnce(
    url: String,
    forceRefresh: Boolean,
): String =
    if (forceRefresh) {
        httpGetTextWithHeaders(
            url = url,
            headers = mapOf("Cache-Control" to "no-cache"),
        )
    } else {
        httpGetText(url)
    }
