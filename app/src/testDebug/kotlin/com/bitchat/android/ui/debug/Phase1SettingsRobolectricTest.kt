package com.bitchat.android.ui.debug

import android.app.Application
import android.content.Context
import com.bitchat.android.mesh.RelayMode
import com.bitchat.android.mesh.experiment.Phase1Hooks
import com.bitchat.android.wifiaware.WifiAwareController
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class Phase1SettingsRobolectricTest {
    private val settings get() = DebugSettingsManager.getInstance()

    @Before fun initialize() {
        Phase1Hooks.initialize(RuntimeEnvironment.getApplication())
        reset()
    }

    @After fun reset() {
        WifiAwareController.setEnabled(false)
        settings.setExperimentEnabled(false)
        settings.setExperimentRelayMode(RelayMode.FLOODING)
        settings.setRescueNode(false)
        settings.setExperimentTopK(2)
    }

    @Test fun `rescue preference persists independently of relay mode`() {
        settings.setRescueNode(true)
        settings.setExperimentRelayMode(RelayMode.RANDOM)
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("mesh_experiment", Context.MODE_PRIVATE)
        assertTrue(settings.rescueNode.value)
        assertTrue(prefs.getBoolean("rescue_node", false))
        settings.setRescueNode(false)
        assertFalse(prefs.getBoolean("rescue_node", true))
        assertEquals(RelayMode.RANDOM, settings.experimentRelayMode.value)
    }

    @Test fun `experiment blocks aware startup even if transport is enabled`() {
        assertFalse(settings.experimentEnabled.value)
        assertEquals(RelayMode.FLOODING, settings.experimentRelayMode.value)
        settings.setExperimentEnabled(true)
        WifiAwareController.setEnabled(true)
        WifiAwareController.startIfPossible()
        assertTrue(settings.experimentEnabled.value)
        assertTrue(WifiAwareController.enabled.value)
        assertFalse(WifiAwareController.running.value)
    }

    @Test fun `relay limit is bounded without changing experiment mode`() {
        settings.setExperimentTopK(0)
        assertEquals(1, settings.experimentTopK.value)
        settings.setExperimentTopK(99)
        assertEquals(8, settings.experimentTopK.value)
        assertEquals(RelayMode.FLOODING, settings.experimentRelayMode.value)
    }
}
