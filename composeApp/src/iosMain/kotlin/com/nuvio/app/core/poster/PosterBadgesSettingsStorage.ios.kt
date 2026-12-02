package com.nuvio.app.core.poster

import com.nuvio.app.core.storage.ProfileScopedKey
import platform.Foundation.NSUserDefaults

actual object PosterBadgesSettingsStorage {
    private const val enabledKey = "poster_badges_enabled"
    private const val baseUrlKey = "poster_badges_base_url"
    private const val langKey = "poster_badges_lang"
    private const val showStatusKey = "poster_badges_show_status"
    private const val showGenreKey = "poster_badges_show_genre"
    private const val showRatingKey = "poster_badges_show_rating"

    private val defaults get() = NSUserDefaults.standardUserDefaults

    actual fun loadEnabled(): Boolean {
        val key = ProfileScopedKey.of(enabledKey)
        return if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else false
    }

    actual fun saveEnabled(enabled: Boolean) {
        defaults.setBool(enabled, forKey = ProfileScopedKey.of(enabledKey))
    }

    actual fun loadBaseUrl(): String? = defaults.stringForKey(ProfileScopedKey.of(baseUrlKey))

    actual fun saveBaseUrl(url: String?) {
        val key = ProfileScopedKey.of(baseUrlKey)
        if (url.isNullOrBlank()) defaults.removeObjectForKey(key) else defaults.setObject(url.trim(), forKey = key)
    }

    actual fun loadLang(): String? = defaults.stringForKey(ProfileScopedKey.of(langKey))

    actual fun saveLang(lang: String?) {
        val key = ProfileScopedKey.of(langKey)
        if (lang.isNullOrBlank()) defaults.removeObjectForKey(key) else defaults.setObject(lang, forKey = key)
    }

    actual fun loadShowStatus(): Boolean {
        val key = ProfileScopedKey.of(showStatusKey)
        return if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else true
    }

    actual fun saveShowStatus(value: Boolean) {
        defaults.setBool(value, forKey = ProfileScopedKey.of(showStatusKey))
    }

    actual fun loadShowGenre(): Boolean {
        val key = ProfileScopedKey.of(showGenreKey)
        return if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else true
    }

    actual fun saveShowGenre(value: Boolean) {
        defaults.setBool(value, forKey = ProfileScopedKey.of(showGenreKey))
    }

    actual fun loadShowRating(): Boolean {
        val key = ProfileScopedKey.of(showRatingKey)
        return if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else true
    }

    actual fun saveShowRating(value: Boolean) {
        defaults.setBool(value, forKey = ProfileScopedKey.of(showRatingKey))
    }
}
