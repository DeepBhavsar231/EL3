package com.bitchat.android.mesh

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persistent device role, independent of debug-only recording/model controls. */
object RescueNodeSettings {
    private var preferences: SharedPreferences? = null
    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()
    @Synchronized fun initialize(context: Context) {
        try {
            preferences = context.applicationContext.getSharedPreferences("mesh_experiment", Context.MODE_PRIVATE)
            _enabled.value = preferences?.getBoolean("rescue_node", false) ?: false
        } catch (_: Exception) {
            _enabled.value = false
        }
    }
    @Synchronized fun setEnabled(value: Boolean) {
        try {
            preferences?.edit { putBoolean("rescue_node", value) }
            _enabled.value = value
        } catch (_: Exception) { /* Preserve the current role if persistence rejects the change. */ }
    }
}
