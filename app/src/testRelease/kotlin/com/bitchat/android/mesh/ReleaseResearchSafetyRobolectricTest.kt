package com.bitchat.android.mesh

import android.app.Application
import com.bitchat.android.mesh.experiment.Phase1Hooks
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class ReleaseResearchSafetyRobolectricTest {
    @After fun reset() { RescueNodeSettings.setEnabled(false) }
    @Test fun `release recording and optimization cannot be activated`() {
        Phase1Hooks.initialize(RuntimeEnvironment.getApplication())
        Phase1Hooks.setEnabled(true)
        Phase1Hooks.setMode(RelayMode.OPTIMIZED)
        assertFalse(Phase1Hooks.enabled.value)
        assertEquals(RelayMode.FLOODING, Phase1Hooks.mode.value)
        assertNull(Phase1Hooks.relayScorer())
    }
    @Test fun `release rescue role works independently of inert recording`() {
        Phase1Hooks.initialize(RuntimeEnvironment.getApplication())
        Phase1Hooks.setRescueNode(true)
        assertTrue(RescueNodeSettings.enabled.value)
        assertTrue(Phase1Hooks.rescueNode.value)
        assertFalse(Phase1Hooks.enabled.value)
    }
}
