package moe.chenxy.huaweipods.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodSessionUpdateTest {
    private val previous = "AA:11:22:33:44:55"
    private val target = "BB:11:22:33:44:55"

    @Test
    fun pendingDeviceTakesPriorityOverOldSession() {
        assertFalse(acceptPodSessionUpdate(previous, target, previous))
        assertTrue(acceptPodSessionUpdate(previous, target, target.lowercase()))
        assertFalse(acceptPodSessionUpdate(target, null, previous))
    }

    @Test
    fun allowsInitialSyncAndLegacyEventsWithoutAddress() {
        assertTrue(acceptPodSessionUpdate("", null, target))
        assertTrue(acceptPodSessionUpdate(target, null, null))
    }
}
