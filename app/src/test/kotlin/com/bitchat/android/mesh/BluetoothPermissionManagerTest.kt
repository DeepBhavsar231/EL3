package com.bitchat.android.mesh

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.bitchat.android.onboarding.PermissionManager
import com.bitchat.android.onboarding.PermissionType
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
class BluetoothPermissionManagerTest {
    private lateinit var application: Application
    private val nearby = listOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN
    )

    @Before fun initialize() {
        application = ApplicationProvider.getApplicationContext()
        shadowOf(application).denyPermissions(
            *nearby.toTypedArray(), Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        )
    }

    @Test fun `modern BLE and onboarding accept Nearby Devices without any location access`() {
        shadowOf(application).grantPermissions(*nearby.toTypedArray())
        assertTrue(BluetoothPermissionManager(application).hasBluetoothPermissions())
        val onboarding = PermissionManager(application)
        assertEquals(nearby.toSet(), onboarding.getRequiredPermissions().toSet())
        assertTrue(onboarding.areRequiredPermissionsGranted())
        assertFalse(onboarding.needsLocationServicesForBluetooth())
        assertFalse(onboarding.needsBackgroundLocationPermission())
        assertTrue(onboarding.getCategorizedPermissions().none { it.type == PermissionType.PRECISE_LOCATION })
    }

    @Test fun `each missing Nearby Devices permission still blocks BLE startup`() {
        nearby.forEach { missing ->
            shadowOf(application).grantPermissions(*nearby.toTypedArray())
            shadowOf(application).denyPermissions(missing)
            assertFalse(missing, BluetoothPermissionManager(application).hasBluetoothPermissions())
            assertFalse(PermissionManager(application).areRequiredPermissionsGranted())
        }
    }

    @Test fun `location permission cannot substitute for Nearby Devices`() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        assertFalse(BluetoothPermissionManager(application).hasBluetoothPermissions())
    }

    @Test fun `Android 12 through 16 and newer use only modern Bluetooth permissions`() {
        listOf(31, 32, 33, 34, 35, 36, 37).forEach { sdk ->
            assertEquals(nearby.toSet(), BluetoothPermissionManager.requiredPermissions(sdk).toSet())
            assertFalse(BluetoothPermissionManager.requiresLocationServices(sdk))
        }
        listOf(26, 28, 29, 30).forEach { sdk ->
            assertTrue(BluetoothPermissionManager.requiresLocationServices(sdk))
            assertTrue(BluetoothPermissionManager.requiredPermissions(sdk).contains(Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    @Test @Config(sdk = [28])
    fun `legacy BLE still requires its platform location permissions`() {
        shadowOf(application).grantPermissions(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
        assertFalse(BluetoothPermissionManager(application).hasBluetoothPermissions())
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        assertTrue(BluetoothPermissionManager(application).hasBluetoothPermissions())
        assertTrue(PermissionManager(application).needsLocationServicesForBluetooth())
    }
}
