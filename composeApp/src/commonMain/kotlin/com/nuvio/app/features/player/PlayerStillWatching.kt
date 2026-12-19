package com.nuvio.app.features.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Are you still watching?": after a number of episodes auto-played in a row, the next one
 * does not start by itself. Playback pauses and the viewer is asked; with no answer the player
 * closes. Same behaviour, settings and synced keys as the TV apps (MoseyoAndroidTV, Hisense).
 */
internal const val STILL_WATCHING_COUNTDOWN_SECONDS = 60

internal fun nextConsecutiveAutoPlayCount(currentCount: Int, isAutoPlay: Boolean): Int =
    if (isAutoPlay) currentCount + 1 else 0

internal fun shouldEnterStillWatchingPrompt(
    stillWatchingEnabled: Boolean,
    autoPlayNextEpisodeEnabled: Boolean,
    nextEpisodeHasAired: Boolean,
    consecutiveAutoPlayCount: Int,
    threshold: Int,
): Boolean = stillWatchingEnabled &&
    autoPlayNextEpisodeEnabled &&
    nextEpisodeHasAired &&
    consecutiveAutoPlayCount >= threshold

/** Pauses and asks instead of auto-playing the next episode. */
internal fun PlayerScreenRuntime.enterStillWatchingPrompt() {
    if (stillWatchingCountdown != null) return
    cancelNextEpisodeAutoPlay()
    shouldPlay = false
    playerController?.pause()
    controlsVisible = false
    showNextEpisodeCard = false
    stillWatchingCountdown = STILL_WATCHING_COUNTDOWN_SECONDS
    stillWatchingJob?.cancel()
    stillWatchingJob = scope.launch {
        for (remaining in (STILL_WATCHING_COUNTDOWN_SECONDS - 1) downTo 0) {
            delay(1_000L)
            if (stillWatchingCountdown == null) return@launch
            stillWatchingCountdown = remaining
        }
        if (stillWatchingCountdown != null) exitFromStillWatching()
    }
}

/** "Play": the viewer is there, so the next episode starts and the count begins again. */
internal fun PlayerScreenRuntime.onStillWatchingContinue() {
    dismissStillWatchingPrompt()
    consecutiveAutoPlayCount = 0
    shouldPlay = true
    playNextEpisode(automatic = false)
}

/** "Exit", back, or no answer before the countdown ends: close the player. */
internal fun PlayerScreenRuntime.exitFromStillWatching() {
    dismissStillWatchingPrompt()
    consecutiveAutoPlayCount = 0
    flushWatchProgress()
    args.onBack()
}

internal fun PlayerScreenRuntime.dismissStillWatchingPrompt() {
    stillWatchingJob?.cancel()
    stillWatchingJob = null
    stillWatchingCountdown = null
}
