package com.nuvio.app.features.autosync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmartSyncStatusTest {
    @Test
    fun olderRunCannotClearNewerRunsNote() {
        val first = Any()
        val second = Any()
        SmartSyncStatus.set(first, SmartSyncStage.LOADING)
        SmartSyncStatus.set(second, SmartSyncStage.MATCHING)
        SmartSyncStatus.clear(first)
        assertEquals(SmartSyncStage.MATCHING, SmartSyncStatus.stage.value)
        assertTrue(SmartSyncStatus.hidesLines)
        SmartSyncStatus.clear(second)
        assertNull(SmartSyncStatus.stage.value)
        assertFalse(SmartSyncStatus.hidesLines)
    }

    @Test
    fun failureSaysWhyAndShowsLinesAgain() {
        val run = Any()
        SmartSyncStatus.set(run, SmartSyncStage.MATCHING)
        SmartSyncStatus.clear(run)
        SmartSyncStatus.fail(run, AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS)
        assertFalse(SmartSyncStatus.hidesLines)
        val note = SmartSyncStatus.failure.value
        assertEquals(SmartSyncFailure.NOTHING_TO_COMPARE, note?.reason)
        assertEquals(SmartSyncFailure.OTHER_VERSION, SmartSyncFailure.from(AutoSyncAnalysisOutcome.NO_FIT))
        assertEquals(SmartSyncFailure.NOT_LOADED, SmartSyncFailure.from(AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE))
        assertEquals(SmartSyncFailure.UNSURE, SmartSyncFailure.from(null))
        // A new run takes the failure note away.
        SmartSyncStatus.set(Any(), SmartSyncStage.LOADING)
        assertNull(SmartSyncStatus.failure.value)
        SmartSyncStatus.dismissFailure(note!!)
    }
}
