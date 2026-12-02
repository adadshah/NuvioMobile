package com.nuvio.app.core.poster

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.app.core.storage.ProfileScopedKey

actual object PosterBadgesSettingsStorage {
    private const val preferencesName = "nuvio_poster_badges"
    private const val enabledKey = "poster_badges_enabled"
    private const val baseUrlKey = "poster_badges_base_url"
    private const val langKey = "poster_badges_lang"
    private const val showStatusKey = "poster_badges_show_status"
    private const val showGenreKey = "poster_badges_show_genre"
    private const val showRatingKey = "poster_badges_show_rating"

    private var preferences: SharedPreferences? = null

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    }

    actual fun loadEnabled(): Boolean =
        preferences?.getBoolean(ProfileScopedKey.of(enabledKey), false) ?: false

    actual fun saveEnabled(enabled: Boolean) {
        preferences?.edit()?.putBoolean(ProfileScopedKey.of(enabledKey), enabled)?.apply()
    }

    actual fun loadBaseUrl(): String? =
        preferences?.getString(ProfileScopedKey.of(baseUrlKey), null)

    actual fun saveBaseUrl(url: String?) {
        preferences?.edit()?.apply {
            if (url.isNullOrBlank()) remove(ProfileScopedKey.of(baseUrlKey))
            else putString(ProfileScopedKey.of(baseUrlKey), url.trim())
        }?.apply()
    }

    actual fun loadLang(): String? =
        preferences?.getString(ProfileScopedKey.of(langKey), null)

    actual fun saveLang(lang: String?) {
        preferences?.edit()?.apply {
            if (lang.isNullOrBlank()) remove(ProfileScopedKey.of(langKey))
            else putString(ProfileScopedKey.of(langKey), lang)
        }?.apply()
    }

    actual fun loadShowStatus(): Boolean =
        preferences?.getBoolean(ProfileScopedKey.of(showStatusKey), true) ?: true

    actual fun saveShowStatus(value: Boolean) {
        preferences?.edit()?.putBoolean(ProfileScopedKey.of(showStatusKey), value)?.apply()
    }

    actual fun loadShowGenre(): Boolean =
        preferences?.getBoolean(ProfileScopedKey.of(showGenreKey), true) ?: true

    actual fun saveShowGenre(value: Boolean) {
        preferences?.edit()?.putBoolean(ProfileScopedKey.of(showGenreKey), value)?.apply()
    }

    actual fun loadShowRating(): Boolean =
        preferences?.getBoolean(ProfileScopedKey.of(showRatingKey), true) ?: true

    actual fun saveShowRating(value: Boolean) {
        preferences?.edit()?.putBoolean(ProfileScopedKey.of(showRatingKey), value)?.apply()
    }
}
