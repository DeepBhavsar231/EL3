package com.bitchat.android.emergency

import android.content.Context
import com.bitchat.android.BuildConfig

internal object EmergencyRuntime {
    @Volatile private var instance: EmergencyRepository? = null
    fun repository(context: Context): EmergencyRepository = instance ?: synchronized(this) {
        instance ?: EmergencyRepository(
            EncryptedEmergencyStorage(context.applicationContext),
            BuildConfig.EMERGENCY_API_BASE_URL.takeIf { it.isNotBlank() }
                ?.let(::HttpEmergencyApi) ?: UnconfiguredEmergencyApi()
        ).also { instance = it }
    }
}
