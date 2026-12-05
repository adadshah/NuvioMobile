package com.nuvio.app.core.poster

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Friendlier settings UI on top of the generic [CustomPosterUrlRepository] pattern field, for
 * people running the self-hosted poster-badges worker (github.com/adadshah/poster-badges):
 * a base URL + three badge toggles instead of hand-writing the `{id_type}/{type}/{imdb_id|
 * tmdb_id}` placeholder pattern themselves.
 *
 * This WRITES INTO the same underlying custom-poster-URL field everything else already reads
 * from - enabling this overwrites whatever pattern was there, and disabling it clears the
 * field. It is not a second, independent toggle layered on top; the settings page warns about
 * this so a manually-entered pattern doesn't get silently stomped.
 */
object PosterBadgesSettingsRepository {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _baseUrl = MutableStateFlow("")
    val baseUrl: StateFlow<String> = _baseUrl.asStateFlow()

    private val _lang = MutableStateFlow("ar")
    val lang: StateFlow<String> = _lang.asStateFlow()

    private val _showStatus = MutableStateFlow(true)
    val showStatus: StateFlow<Boolean> = _showStatus.asStateFlow()

    private val _showGenre = MutableStateFlow(true)
    val showGenre: StateFlow<Boolean> = _showGenre.asStateFlow()

    private val _showRating = MutableStateFlow(true)
    val showRating: StateFlow<Boolean> = _showRating.asStateFlow()

    private var hasLoaded = false

    fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true
        _enabled.value = PosterBadgesSettingsStorage.loadEnabled()
        _baseUrl.value = PosterBadgesSettingsStorage.loadBaseUrl().orEmpty()
        _lang.value = PosterBadgesSettingsStorage.loadLang() ?: "ar"
        _showStatus.value = PosterBadgesSettingsStorage.loadShowStatus()
        _showGenre.value = PosterBadgesSettingsStorage.loadShowGenre()
        _showRating.value = PosterBadgesSettingsStorage.loadShowRating()
    }

    fun setEnabled(enabled: Boolean) {
        ensureLoaded()
        if (_enabled.value == enabled) return
        _enabled.value = enabled
        PosterBadgesSettingsStorage.saveEnabled(enabled)
        applyPattern()
    }

    fun setBaseUrl(url: String) {
        ensureLoaded()
        val trimmed = url.trim().trimEnd('/')
        if (_baseUrl.value == trimmed) return
        _baseUrl.value = trimmed
        PosterBadgesSettingsStorage.saveBaseUrl(trimmed.ifBlank { null })
        applyPattern()
    }

    fun setLang(lang: String) {
        ensureLoaded()
        if (_lang.value == lang) return
        _lang.value = lang
        PosterBadgesSettingsStorage.saveLang(lang)
        applyPattern()
    }

    fun setShowStatus(value: Boolean) {
        ensureLoaded()
        if (_showStatus.value == value) return
        _showStatus.value = value
        PosterBadgesSettingsStorage.saveShowStatus(value)
        applyPattern()
    }

    fun setShowGenre(value: Boolean) {
        ensureLoaded()
        if (_showGenre.value == value) return
        _showGenre.value = value
        PosterBadgesSettingsStorage.saveShowGenre(value)
        applyPattern()
    }

    fun setShowRating(value: Boolean) {
        ensureLoaded()
        if (_showRating.value == value) return
        _showRating.value = value
        PosterBadgesSettingsStorage.saveShowRating(value)
        applyPattern()
    }

    /** Builds the resolvable `{id_type}/{type}/{imdb_id|tmdb_id}` pattern for the given state. */
    fun buildPattern(
        baseUrl: String,
        lang: String,
        showStatus: Boolean,
        showGenre: Boolean,
        showRating: Boolean,
    ): String? {
        if (baseUrl.isBlank()) return null
        val badges = listOfNotNull(
            "status".takeIf { showStatus },
            "genre".takeIf { showGenre },
            "rating".takeIf { showRating },
        )
        if (badges.isEmpty()) return null
        val badgesParam = badges.joinToString(",")
        return "$baseUrl/poster/{id_type}/{type}/{imdb_id|tmdb_id}.png?lang=$lang&badges=$badgesParam"
    }

    /** Same as [buildPattern] but resolved for one concrete title, for the settings page's "Test" preview. */
    fun buildTestUrl(
        baseUrl: String,
        lang: String,
        showStatus: Boolean,
        showGenre: Boolean,
        showRating: Boolean,
    ): String? {
        val pattern = buildPattern(baseUrl, lang, showStatus, showGenre, showRating) ?: return null
        // Interstellar - stable imdb id, always has a poster/rating/genre, fine as a universal preview sample.
        val ids = CustomPosterUrlResolver.ContentIds(id = "tt0816692", imdbId = "tt0816692")
        return CustomPosterUrlResolver.resolve(pattern, ids, type = "movie")
    }

    /**
     * Overlay mode: the app draws the badges over the normal poster (PosterBadgesOverlay) from
     * the worker's small /badges JSON, instead of loading a server-rendered PNG per title - the
     * slow part. So this no longer writes an image pattern; a pattern this page wrote earlier
     * (pointing at the worker's /poster/ PNGs) is cleared, anything else is left alone.
     */
    private fun applyPattern() {
        val current = CustomPosterUrlRepository.pattern.value
        if (current.contains("/poster/{id_type}/")) {
            CustomPosterUrlRepository.clearPattern()
        }
    }

    /** The badges JSON URL for an imdb title when this page's badges are on, else null. */
    fun badgesUrlFor(id: String, type: String): String? {
        ensureLoaded()
        if (!_enabled.value) return null
        val base = _baseUrl.value.trim().trimEnd('/')
        if (base.isBlank() || !IMDB_ID.matches(id)) return null
        val badges = listOfNotNull(
            "status".takeIf { _showStatus.value },
            "genre".takeIf { _showGenre.value },
            "rating".takeIf { _showRating.value },
        )
        if (badges.isEmpty()) return null
        val kind = if (type.equals("movie", ignoreCase = true)) "movie" else "series"
        return "$base/badges/imdb/$kind/$id.json?lang=${_lang.value}&badges=${badges.joinToString(",")}"
    }

    private val IMDB_ID = Regex("^tt\\d+$")
}
