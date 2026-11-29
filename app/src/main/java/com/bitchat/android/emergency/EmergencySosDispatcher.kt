package com.bitchat.android.emergency

import com.bitchat.android.mesh.EmergencySosCodec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Durable handoff outbox. Replays retain the request payload and origin timestamp. */
internal class EmergencySosDispatcher(
    private val repository: EmergencyRepository,
    private val send: (String, Long) -> Boolean
) {
    private val lock = Mutex()
    suspend fun submit(category: EmergencyCategory, description: String): EmergencyIncident = lock.withLock {
        val incident = repository.createIncident(category, description)
        dispatch(incident)
        incident
    }
    suspend fun recoverPending() = lock.withLock {
        repository.loadLocal()
        for (incident in repository.snapshot.value.incidents.filter { it.meshSubmittedAt == null }) {
            if (!dispatch(incident)) break
        }
    }
    private suspend fun dispatch(incident: EmergencyIncident): Boolean {
        val content = EmergencySosCodec.encode(EmergencySosCodec.Request(
            incident.id, incident.category.name, incident.createdAt, incident.description))
        if (!send(content, incident.createdAt)) return false
        repository.recordMeshSubmission(incident.id)
        return true
    }
}
