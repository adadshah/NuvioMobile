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

    private fun applyPattern() {
        val state = this
        if (state._enabled.value) {
            val pattern = buildPattern(
                baseUrl = state._baseUrl.value,
                lang = state._lang.value,
                showStatus = state._showStatus.value,
                showGenre = state._showGenre.value,
                showRating = state._showRating.value,
            )
            CustomPosterUrlRepository.setPattern(pattern.orEmpty())
        } else {
            CustomPosterUrlRepository.clearPattern()
        }
    }
}
