package com.bitchat.android.emergency

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bitchat.android.R
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@androidx.annotation.Keep internal data class SafetyEntry(val title: String, val instructions: String, val source: String, val reviewed: String)
@androidx.annotation.Keep internal data class SafetyGuide(val entries: List<SafetyEntry>)

internal class EmergencyViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = EmergencyRuntime.repository(application)
    val snapshot = repository.snapshot
    val session = repository.session
    val syncAllowed = repository.syncAllowed
    val configured = repository.configured
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _notice = MutableStateFlow<Int?>(null)
    val notice = _notice.asStateFlow()
    private val _guide = MutableStateFlow<List<SafetyEntry>>(emptyList())
    val guide = _guide.asStateFlow()
    private val _guideFailed = MutableStateFlow(false)
    val guideFailed = _guideFailed.asStateFlow()
    private val connectivity = application.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch { if (syncAllowed.value) sync() }
        }
    }
    private var registered = false
    private var operation: Job? = null
    private var operationVersion = 0L

    init {
        run { repository.initialize() }
        viewModelScope.launch {
            try {
                _guide.value = withContext(Dispatchers.IO) {
                    application.resources.openRawResource(R.raw.emergency_safety_guide).bufferedReader().use {
                        Gson().fromJson(it, SafetyGuide::class.java).entries
                    }
                }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { _guideFailed.value = true; _notice.value = R.string.em_guide_error }
        }
        try { connectivity.registerDefaultNetworkCallback(networkCallback); registered = true }
        catch (_: Exception) { /* Manual sync remains available without network monitoring. */ }
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                if (syncAllowed.value && session.value != null) sync()
            }
        }
    }
    private fun run(replace: Boolean = false, block: suspend () -> Unit) {
        if (replace) { operation?.cancel(); _busy.value = false }
        if (_busy.value) return
        val version = ++operationVersion
        _busy.value = true
        _notice.value = null
        operation = viewModelScope.launch {
            try { block() }
            catch (error: CancellationException) { throw error }
            catch (error: EmergencyApiException) {
                _notice.value = when (error.failure) {
                    ApiFailure.NOT_CONFIGURED -> R.string.em_backend_missing
                    ApiFailure.UNAUTHORIZED, ApiFailure.FORBIDDEN -> R.string.em_auth_denied
                    ApiFailure.CONFLICT -> R.string.em_conflict
                    ApiFailure.INVALID_RESPONSE -> R.string.em_invalid_response
                    ApiFailure.OFFLINE -> R.string.em_offline_error
                }
                if (error.failure in setOf(ApiFailure.UNAUTHORIZED, ApiFailure.FORBIDDEN)) repository.logout()
            }
            catch (_: IllegalArgumentException) { _notice.value = R.string.em_validation_error }
            catch (_: IllegalStateException) { _notice.value = R.string.em_permission_error }
            catch (_: Exception) { _notice.value = R.string.em_storage_error }
            finally { if (version == operationVersion) _busy.value = false }
        }
    }
    fun authenticate(account: String, password: String, role: AppRole, register: Boolean) =
        run { repository.authenticate(account.trim(), password, role, register) }
    fun logout() = run(replace = true) { repository.logout() }
    fun refreshApproval() = run { repository.refreshApproval() }
    fun allowSync(value: Boolean) = run(replace = !value) {
        repository.setSyncAllowed(value)
        if (value) repository.synchronize()
    }
    fun sync() = run { repository.synchronize() }
    fun canEditResource(resource: EmergencyResource) = repository.canEditResource(resource)
    fun saveResource(category: ResourceCategory, description: String, available: Boolean, quantity: Int?, id: String?, onSaved: () -> Unit) =
        run { repository.saveResource(category, description, available, quantity, id); onSaved() }
    fun action(id: String, action: AssignmentAction, reason: String) = run {
        repository.queueAction(id, action, reason)
        repository.synchronize()
    }
    fun discardAction(operationId: String) = run { repository.discardAction(operationId); repository.synchronize() }
    fun resolveResourceConflict(id: String) = run { repository.resolveResourceConflict(id) }
    fun availability(value: Boolean) = run { repository.setAvailability(value) }
    override fun onCleared() {
        if (registered) connectivity.unregisterNetworkCallback(networkCallback)
        super.onCleared()
    }
}
