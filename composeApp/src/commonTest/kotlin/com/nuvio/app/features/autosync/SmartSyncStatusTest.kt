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
}
