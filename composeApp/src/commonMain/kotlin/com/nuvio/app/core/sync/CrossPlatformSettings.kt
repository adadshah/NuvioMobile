package com.nuvio.app.core.sync

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Settings that mean the same thing on the phones and on the TVs, shared between the two
 * settings-sync copies of a profile (Nuvio keeps one copy for "mobile" and one for "tv").
 *
 * Only settings that exist on both sides under the same name and type are listed. Left out on
 * purpose: anything tied to one device (decoder, audio output, downmix, Dolby Vision mapping,
 * libass, tunneling, resize mode, external player, per-device audio delay, volume boost) and
 * every credential or sign-in (debrid / MDBList / TMDB keys, AnimeSkip client id, Trakt, Simkl
 * and MDBList logins): each device signs in and keeps those for itself.
 *
 * mobileFeature/tvFeature are the feature names inside each copy's settings_json.features.
 */
internal data class SharedSetting(val mobileFeature: String, val key: String, val tvFeature: String)

internal val CROSS_PLATFORM_SHARED_SETTINGS: List<SharedSetting> = listOf(
    SharedSetting("theme_settings", "custom_theme_colors", "theme_settings"),
    SharedSetting("theme_settings", "selected_theme", "theme_settings"),
    SharedSetting("player_settings", "animeskip_enabled", "animeskip_settings"),
    SharedSetting("player_settings", "auto_skip_segment_types", "player_settings"),
    SharedSetting("player_settings", "next_episode_threshold_minutes_before_end_v2", "player_settings"),
    SharedSetting("player_settings", "next_episode_threshold_mode", "player_settings"),
    SharedSetting("player_settings", "next_episode_threshold_percent_v2", "player_settings"),
    SharedSetting("player_settings", "pause_overlay_enabled", "player_settings"),
    SharedSetting("player_settings", "preferred_audio_language", "player_settings"),
    SharedSetting("player_settings", "preload_next_episode_sources", "player_settings"),
    SharedSetting("player_settings", "secondary_preferred_audio_language", "player_settings"),
    SharedSetting("player_settings", "show_player_loading_status", "player_settings"),
    SharedSetting("player_settings", "skip_intro_enabled", "player_settings"),
    SharedSetting("player_settings", "still_watching_enabled", "player_settings"),
    SharedSetting("player_settings", "still_watching_episode_threshold", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_fallback_max_sources", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_fallback_on_failure", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_fallback_startup_timeout_seconds", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_mode", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_next_episode_enabled", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_next_episode_fallback_enabled", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_regex", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_reuse_binge_group", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_selected_addons", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_selected_plugins", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_source", "player_settings"),
    SharedSetting("player_settings", "stream_auto_play_timeout_seconds", "player_settings"),
    SharedSetting("player_settings", "stream_reuse_last_link_cache_hours", "player_settings"),
    SharedSetting("player_settings", "stream_reuse_last_link_enabled", "player_settings"),
    SharedSetting("player_settings", "subtitle_background_color", "player_settings"),
    SharedSetting("player_settings", "subtitle_bold", "player_settings"),
    SharedSetting("player_settings", "subtitle_outline_color", "player_settings"),
    SharedSetting("player_settings", "subtitle_outline_enabled", "player_settings"),
    SharedSetting("player_settings", "subtitle_outline_width", "player_settings"),
    SharedSetting("player_settings", "subtitle_show_only_preferred_languages", "player_settings"),
    SharedSetting("player_settings", "subtitle_strip_sdh", "player_settings"),
    SharedSetting("player_settings", "subtitle_text_color", "player_settings"),
    SharedSetting("player_settings", "subtitle_use_forced_subtitles", "player_settings"),
    SharedSetting("player_settings", "youtube_auto_play_best", "player_settings"),
    SharedSetting("stream_badge_settings", "player_badge_source", "stream_badge_settings"),
    SharedSetting("stream_badge_settings", "show_badges_in_player", "stream_badge_settings"),
    SharedSetting("stream_badge_settings", "show_file_size_badges", "stream_badge_settings"),
    SharedSetting("stream_badge_settings", "stream_badge_placement", "stream_badge_settings"),
    SharedSetting("stream_badge_settings", "stream_badge_rules", "stream_badge_settings"),
    SharedSetting("debrid_settings", "debrid_enabled", "debrid_settings"),
    SharedSetting("debrid_settings", "debrid_stream_description_template", "debrid_settings"),
    SharedSetting("debrid_settings", "debrid_stream_name_template", "debrid_settings"),
    SharedSetting("tmdb_settings", "tmdb_enabled", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_language", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_artwork", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_basic_info", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_collections", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_credits", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_details", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_episodes", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_more_like_this", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_networks", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_productions", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_season_posters", "tmdb_settings"),
    SharedSetting("tmdb_settings", "tmdb_use_trailers", "tmdb_settings"),
    SharedSetting("mdblist_settings", "mdblist_enabled", "mdblist_settings"),
    SharedSetting("mdblist_settings", "mdblist_show_on_hero", "mdblist_settings"),
)

private fun JsonElement?.syncType(): String? =
    (this as? JsonObject)?.get("type")?.jsonPrimitive?.contentOrNull

/**
 * Copies the shared settings from [from] (one copy's "features") into [to] (the other copy's),
 * reading each through [fromFeature] and writing through [toFeature]. A value is only copied
 * when the other side has no value yet or holds the same type, so nothing is ever turned into
 * something the other app can't read. Returns the updated features, or null if nothing changed.
 */
internal fun copySharedSettings(
    from: JsonObject,
    to: JsonObject,
    fromFeature: (SharedSetting) -> String,
    toFeature: (SharedSetting) -> String,
): JsonObject? {
    val result = to.toMutableMap()
    var changed = false
    for (setting in CROSS_PLATFORM_SHARED_SETTINGS) {
        val value = (from[fromFeature(setting)] as? JsonObject)?.get(setting.key) ?: continue
        val type = value.syncType() ?: continue
        val target = (result[toFeature(setting)] as? JsonObject) ?: JsonObject(emptyMap())
        val current = target[setting.key]
        if (current == value) continue
        if (current != null && current.syncType() != type) continue
        result[toFeature(setting)] = JsonObject(target + (setting.key to value))
        changed = true
    }
    return if (changed) JsonObject(result) else null
}

internal fun JsonObject.featuresObject(): JsonObject? = this["features"] as? JsonObject
