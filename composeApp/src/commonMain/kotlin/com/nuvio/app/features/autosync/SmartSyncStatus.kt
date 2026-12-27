package com.nuvio.app.features.autosync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What Smart subtitles is doing right now, shown over the player as on Hisense. */
enum class SmartSyncStage { LOADING, MATCHING }

/**
 * Smart subtitles' on-screen note, as on Hisense: a quiet line while the subtitle loads and while
 * it is matched to the video. While it shows, the subtitle's own lines are kept hidden so a
 * mistimed line never flashes on screen. Classic sync never sets it.
 */
object SmartSyncStatus {
    private val _stage = MutableStateFlow<SmartSyncStage?>(null)
    val stage: StateFlow<SmartSyncStage?> = _stage

    /** True while the subtitle's lines must stay off screen. */
    val hidesLines: Boolean get() = _stage.value != null

    private var owner: Any? = null

    /** Sets the stage for [runOwner]'s run; a newer run replaces an older one. */
    fun set(runOwner: Any, stage: SmartSyncStage) {
        owner = runOwner
        _stage.value = stage
    }

    /** Clears the note, but only if [runOwner] still owns it. */
    fun clear(runOwner: Any) {
        if (owner == runOwner) {
            owner = null
            _stage.value = null
        }
    }

    fun isEnabled(): Boolean {
        AutoSyncPreferencesRepository.ensureLoaded()
        return AutoSyncPreferencesRepository.smartSubtitles.value
    }
}
