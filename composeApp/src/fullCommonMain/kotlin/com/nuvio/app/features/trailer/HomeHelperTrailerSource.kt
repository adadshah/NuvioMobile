package com.nuvio.app.features.trailer

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.AddonRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Moseyo: plays trailers (and other YouTube-id streams) through Sattar's own home YouTube
 * helper (yt-dlp), the same one the YouTube tab already uses, instead of asking YouTube from
 * the phone. YouTube keeps changing what it answers to app-style requests, so the built-in
 * extractor stopped finding streams; the helper is kept up to date at home.
 *
 * The helper's address and key come from the KidSafe / Watch Filter account link
 * (<link>/helper.json). The playlist is asked with px=1 so the video goes through the helper
 * (YouTube's own addresses are tied to the home connection and refuse a phone on mobile data).
 */
internal object HomeHelperTrailerSource {
    private val log = Logger.withTag("HomeHelperTrailer")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var helper: Pair<String, String>? = null

    private val accountLink = Regex("""^https://[^/]+\.kidsafe\.workers\.dev/p/.+""", RegexOption.IGNORE_CASE)
    private val videoIdPatterns = listOf(
        Regex("""^([\w-]{11})$"""),
        Regex("""[?&]v=([\w-]{11})"""),
        Regex("""youtu\.be/([\w-]{11})"""),
        Regex("""/(?:embed|shorts|live|v)/([\w-]{11})"""),
    )

    fun videoIdOf(input: String): String? {
        val text = input.trim()
        return videoIdPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1) }
    }

    /** HLS playlist URL for [youtubeUrl] through the home helper, or null if it can't play it. */
    suspend fun playlistUrl(youtubeUrl: String): String? {
        val videoId = videoIdOf(youtubeUrl) ?: return null
        val (base, key) = findHelper() ?: return null
        val url = "$base/play/${encode(key)}/$videoId.m3u8?px=1"
        // Ask once here: the helper keeps the answer for 90 s, so the player's own request is
        // instant, and a video it can't play falls back to the built-in extractor.
        val response = runCatching {
            TrailerExtractionPlatform.performRequest(
                url = url,
                method = "GET",
                headers = mapOf("user-agent" to "Moseyo"),
                body = null,
                timeoutMillis = 30_000L,
            )
        }.getOrNull()
        val ok = response != null && response.ok && response.body.trimStart().startsWith("#EXTM3U")
        if (!ok) {
            log.w { "Helper couldn't play $videoId (${response?.status ?: "no answer"})" }
            return null
        }
        return url
    }

    private suspend fun findHelper(): Pair<String, String>? = mutex.withLock {
        helper?.let { return@withLock it }
        val links = AddonRepository.uiState.value.addons
            .map { it.manifestUrl.substringBefore("/manifest.json").trimEnd('/') }
            .filter { accountLink.matches(it) }
            .distinct()
        for (link in links) {
            val found = runCatching {
                val response = TrailerExtractionPlatform.performRequest(
                    url = "$link/helper.json",
                    method = "GET",
                    headers = mapOf("accept" to "application/json"),
                    body = null,
                    timeoutMillis = 8_000L,
                )
                if (!response.ok) return@runCatching null
                val data = json.parseToJsonElement(response.body) as? JsonObject ?: return@runCatching null
                val base = data["base"]?.jsonPrimitive?.content?.trimEnd('/').orEmpty()
                val key = data["key"]?.jsonPrimitive?.content.orEmpty()
                if (base.startsWith("http") && key.isNotBlank()) base to key else null
            }.getOrNull()
            if (found != null) {
                helper = found
                return@withLock found
            }
        }
        null
    }

    private fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { byte ->
            val c = byte.toInt().toChar()
            if (c.isLetterOrDigit() && c.code < 128 || c == '-' || c == '_' || c == '.' || c == '~') {
                append(c)
            } else {
                append('%')
                append(((byte.toInt() shr 4) and 0xF).toString(16).uppercase())
                append((byte.toInt() and 0xF).toString(16).uppercase())
            }
        }
    }
}
