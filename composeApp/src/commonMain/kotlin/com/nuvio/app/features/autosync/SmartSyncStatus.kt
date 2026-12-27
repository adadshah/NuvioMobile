package com.nuvio.app.features.autosync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.TimeSource

/** What Smart subtitles is doing right now, shown over the player as on Hisense. */
enum class SmartSyncStage { LOADING, MATCHING }

/** Why Smart subtitles could not sync, each with what the viewer can do about it. */
enum class SmartSyncFailure {
    /** The video has no subtitles of its own to compare with, and no vote was possible. */
    NOTHING_TO_COMPARE,
    /** The subtitle clearly belongs to another version (cut) of the video. */
    OTHER_VERSION,
    /** The subtitle could not be downloaded. */
    NOT_LOADED,
    /** No confident answer either way. */
    UNSURE;

    internal companion object {
        fun from(outcome: AutoSyncAnalysisOutcome?): SmartSyncFailure = when (outcome) {
            AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS,
            AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE -> NOTHING_TO_COMPARE
            AutoSyncAnalysisOutcome.NO_FIT -> OTHER_VERSION
            AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE -> NOT_LOADED
            else -> UNSURE
        }
    }
}

/** A failure note, shown for a few seconds after [shownAt]. */
class SmartSyncFailureNote internal constructor(
    val reason: SmartSyncFailure,
    val shownAt: TimeSource.Monotonic.ValueTimeMark,
)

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

    private val _failure = MutableStateFlow<SmartSyncFailureNote?>(null)
    /** Why the last Smart subtitles run could not sync, shown briefly with what to do. */
    val failure: StateFlow<SmartSyncFailureNote?> = _failure

    private var owner: Any? = null

    /** Sets the stage for [runOwner]'s run; a newer run replaces an older one. */
    fun set(runOwner: Any, stage: SmartSyncStage) {
        owner = runOwner
        _failure.value = null
        _stage.value = stage
    }

    /** Tells why [runOwner]'s run could not sync; its lines show again as they were. */
    internal fun fail(runOwner: Any, outcome: AutoSyncAnalysisOutcome?) {
        if (owner != null && owner != runOwner) return
        owner = null
        _stage.value = null
        _failure.value = SmartSyncFailureNote(SmartSyncFailure.from(outcome), TimeSource.Monotonic.markNow())
    }

    fun dismissFailure(note: SmartSyncFailureNote) {
        if (_failure.value === note) _failure.value = null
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
