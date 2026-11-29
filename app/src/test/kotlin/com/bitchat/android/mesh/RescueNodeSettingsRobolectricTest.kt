package com.bitchat.android.mesh

import android.app.Application
import android.content.Context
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
class RescueNodeSettingsRobolectricTest {
    private val context get() = RuntimeEnvironment.getApplication()
    @Before fun initialize() {
        context.getSharedPreferences("mesh_experiment", Context.MODE_PRIVATE).edit().clear().commit()
        RescueNodeSettings.initialize(context)
    }
    @After fun reset() { RescueNodeSettings.setEnabled(false) }
    @Test fun `role defaults off survives initialization and switches off again`() {
        assertFalse(RescueNodeSettings.enabled.value)
        RescueNodeSettings.setEnabled(true)
        RescueNodeSettings.initialize(context)
        assertTrue(RescueNodeSettings.enabled.value)
        RescueNodeSettings.setEnabled(false)
        RescueNodeSettings.initialize(context)
        assertFalse(RescueNodeSettings.enabled.value)
    }
    @Test fun `existing optional rescue capability follows the persistent role`() {
        RescueNodeSettings.setEnabled(true)
        assertTrue(com.bitchat.android.model.PeerCapabilities.localSupported(RescueNodeSettings.enabled.value)
            .contains(com.bitchat.android.model.PeerCapabilities.RESCUE_NODE))
    }
    @Test fun `invalid stored role fails closed without crashing startup`() {
        context.getSharedPreferences("mesh_experiment", Context.MODE_PRIVATE).edit()
            .putString("rescue_node", "synthetic-invalid").commit()
        RescueNodeSettings.initialize(context)
        assertFalse(RescueNodeSettings.enabled.value)
    }
}
