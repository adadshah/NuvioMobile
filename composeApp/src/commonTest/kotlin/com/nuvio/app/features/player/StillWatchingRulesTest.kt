package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StillWatchingRulesTest {
    @Test
    fun autoPlayedEpisodesCountUpAndAPickedOneResets() {
        var count = 0
        count = nextConsecutiveAutoPlayCount(count, isAutoPlay = true)
        count = nextConsecutiveAutoPlayCount(count, isAutoPlay = true)
        assertEquals(2, count)
        count = nextConsecutiveAutoPlayCount(count, isAutoPlay = false)
        assertEquals(0, count)
    }

    @Test
    fun promptsOnlyWhenEnabledWithAutoPlayAndThresholdReached() {
        fun prompt(enabled: Boolean = true, autoPlay: Boolean = true, aired: Boolean = true, count: Int = 3) =
            shouldEnterStillWatchingPrompt(enabled, autoPlay, aired, count, threshold = 3)

        assertTrue(prompt())
        assertTrue(prompt(count = 4))
        assertFalse(prompt(count = 2))
        assertFalse(prompt(enabled = false))
        assertFalse(prompt(autoPlay = false))
        assertFalse(prompt(aired = false))
    }

    @Test
    fun thresholdStaysInTheTvRange() {
        assertEquals(2, normalizeStillWatchingThreshold(0))
        assertEquals(6, normalizeStillWatchingThreshold(10))
        assertEquals(4, normalizeStillWatchingThreshold(4))
    }
}
