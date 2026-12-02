package com.nuvio.app.core.poster

internal expect object PosterBadgesSettingsStorage {
    fun loadEnabled(): Boolean
    fun saveEnabled(enabled: Boolean)
    fun loadBaseUrl(): String?
    fun saveBaseUrl(url: String?)
    fun loadLang(): String?
    fun saveLang(lang: String?)
    fun loadShowStatus(): Boolean
    fun saveShowStatus(value: Boolean)
    fun loadShowGenre(): Boolean
    fun saveShowGenre(value: Boolean)
    fun loadShowRating(): Boolean
    fun saveShowRating(value: Boolean)
}
