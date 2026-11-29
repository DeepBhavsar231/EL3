package com.bitchat.android.emergency

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest

internal class EmergencyRepository(
    private val storage: EmergencyStorage,
    private val api: EmergencyApi,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = EmergencyRules::newId
) {
    private val lock = Mutex()
    private val syncLock = Mutex()
    private var loaded = false
    private var quarantined = false
    private var generation = 0L
    private val _snapshot = MutableStateFlow(EmergencySnapshot())
    val snapshot = _snapshot.asStateFlow()
    private val _session = MutableStateFlow<AccountSession?>(null)
    val session = _session.asStateFlow()
    private val _syncAllowed = MutableStateFlow(false)
    val syncAllowed = _syncAllowed.asStateFlow()
    val configured get() = api.configured

    private fun load() {
        check(!quarantined) { "Emergency storage requires recovery after an incomplete wipe." }
        if (!loaded) {
            _snapshot.value = storage.read()
            loaded = true
        }
    }
    private fun save(value: EmergencySnapshot) {
        storage.write(value)
        _snapshot.value = value
    }
    private suspend fun <T> local(block: () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock { load(); block() }
    }
    private fun scope(session: AccountSession): String = MessageDigest.getInstance("SHA-256")
        .digest((api.scope + "\u0000" + session.subject).toByteArray()).joinToString("") { "%02x".format(it) }
    private fun backendScope(): String = MessageDigest.getInstance("SHA-256")
        .digest(api.scope.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun storeToken(token: String) = storage.writeToken(backendScope() + "\n" + token)
    private fun validate(session: AccountSession) {
        require(session.accessToken.isNotBlank() && session.accessToken.length <= 8192 && session.accessToken.none(Char::isISOControl))
        require(session.subject.isNotBlank() && session.expiresAt > clock())
        require(session.role in AppRole.entries && session.approval in Approval.entries)
    }
    private fun current(epoch: Long, token: String) {
        check(generation == epoch && _session.value?.accessToken == token) { "Account changed; retry explicitly." }
    }
    suspend fun loadLocal() = local { Unit }
    suspend fun initialize() {
        val stored = local { storage.readToken() }
        if (api.configured && stored != null) {
            if (stored.substringBefore('\n') != backendScope() || '\n' !in stored) {
                local {
                    storage.writeToken(null)
                    save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
                }
                return
            }
            val token = stored.substringAfter('\n')
            val epoch = local { generation }
            val restored = api.account(token)
            validate(restored)
            local {
                if (generation == epoch) {
                    storeToken(restored.accessToken)
                    _session.value = restored
                    if (!restored.canRespond(clock()) || _snapshot.value.assignmentScope != scope(restored)) {
                        save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
                    }
                }
            }
        }
    }
    suspend fun authenticate(account: String, password: String, role: AppRole, register: Boolean) {
        require(account.isNotBlank() && account.length <= 200 && password.length in 8..256)
        val epoch = local {
            _session.value = null
            _syncAllowed.value = false
            save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
            ++generation
        }
        val result = api.authenticate(account, password, role, register)
        validate(result)
        require(result.role == role)
        local {
            check(generation == epoch)
            storeToken(result.accessToken)
            _session.value = result
            _syncAllowed.value = false
            save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
        }
    }
    suspend fun logout() = local {
        ++generation
        _session.value = null
        _syncAllowed.value = false
        storage.writeToken(null)
        save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
    }
    suspend fun refreshApproval() {
        val original = checkNotNull(_session.value)
        val epoch = generation
        val remote = api.account(original.accessToken)
        validate(remote)
        require(remote.subject == original.subject && remote.accessToken == original.accessToken && remote.role == original.role)
        local {
            current(epoch, original.accessToken)
            _session.value = remote
            if (!remote.canRespond(clock())) save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
        }
    }
    suspend fun setSyncAllowed(value: Boolean) = local {
        require(!value || (_session.value != null && api.configured))
        _syncAllowed.value = value
    }
    suspend fun createIncident(category: EmergencyCategory, description: String): EmergencyIncident = local {
        EmergencyRules.validateDescription(description)
        require(_snapshot.value.incidents.size < 1000) { "Local SOS storage is full." }
        val item = EmergencyIncident(newId(), category, description.trim(), clock(), events = listOf(
            IncidentEvent(IncidentStage.QUEUED_LOCALLY, clock(), newId())
        ))
        save(_snapshot.value.copy(incidents = listOf(item) + _snapshot.value.incidents))
        item
    }
    /** Records only submission to the existing mesh API, never radio or rescue delivery. */
    suspend fun recordMeshSubmission(id: String) = local {
        save(_snapshot.value.copy(incidents = _snapshot.value.incidents.map {
            if (it.id == id) it.copy(meshSubmittedAt = clock()) else it
        }))
    }
    fun canEditResource(resource: EmergencyResource): Boolean = resource.editable &&
        (resource.ownerScope == null || resource.ownerScope == _session.value?.let(::scope))
    suspend fun saveResource(category: ResourceCategory, description: String, available: Boolean, quantity: Int?, id: String? = null) = local {
        val old = _snapshot.value.resources.firstOrNull { it.id == id }
        val accountScope = _session.value?.let(::scope)
        require(old == null || (old.editable && (old.ownerScope == null || old.ownerScope == accountScope)))
        require(old != null || _snapshot.value.resources.size < 1000)
        require(old?.sync != SyncCondition.CONFLICT) { "Resolve the resource conflict before editing." }
        val resource = EmergencyResource(id ?: newId(), category, description.trim(), available, quantity,
            maxOf(clock(), (old?.updatedAt ?: 0) + 1), old?.revision ?: 0,
            verified = false, ownerScope = old?.ownerScope, sync = SyncCondition.QUEUED)
        EmergencyRules.validateResource(resource)
        save(_snapshot.value.copy(resources = listOf(resource) + _snapshot.value.resources.filterNot { it.id == resource.id }))
    }
    suspend fun queueAction(id: String, action: AssignmentAction, reason: String) = local {
        val session = _session.value
        val assignment = _snapshot.value.assignments.first { it.id == id }
        EmergencyRules.requireAction(session, assignment, action, clock())
        val accountScope = scope(checkNotNull(session))
        require(_snapshot.value.assignmentScope == accountScope)
        require(_snapshot.value.agentUpdates.none { it.assignmentId == id && it.ownerScope == accountScope }) {
            "An update is already pending; resolve it before another action."
        }
        EmergencyRules.validateDescription(reason, action == AssignmentAction.REJECT)
        val update = AgentUpdate(newId(), id, action, reason.trim(), assignment.revision, accountScope)
        save(_snapshot.value.copy(agentUpdates = _snapshot.value.agentUpdates + update))
    }
    suspend fun discardAction(operationId: String) = local {
        val accountScope = _session.value?.let(::scope)
        save(_snapshot.value.copy(agentUpdates = _snapshot.value.agentUpdates.filterNot {
            it.operationId == operationId && it.ownerScope == accountScope
        }))
    }
    suspend fun setAvailability(available: Boolean) {
        val session = checkNotNull(_session.value)
        require(session.canRespond(clock()))
        val epoch = generation
        val result = api.availability(session.accessToken, available)
        validate(result)
        require(result.subject == session.subject && result.role == session.role && result.accessToken == session.accessToken)
        local { current(epoch, session.accessToken); _session.value = result }
    }
    private fun validateAssignment(item: AgentAssignment) {
        require(item.id.isNotBlank() && item.incidentId.isNotBlank() && item.revision >= 1)
        require(item.description.length <= 280 && item.priority.length <= 40 && item.state.length <= 40)
        require(item.allowedActions.all { it in AssignmentAction.entries })
    }
    suspend fun synchronize() = syncLock.withLock {
        if (!configured || !_syncAllowed.value) return@withLock
        val original = _session.value ?: return@withLock
        val epoch = generation
        try {
            val refreshed = api.account(original.accessToken)
            validate(refreshed)
            require(refreshed.subject == original.subject && refreshed.role == original.role)
            val accountScope = scope(refreshed)
            local {
                current(epoch, original.accessToken)
                // /account retains the same bearer token; rotation uses an explicit login.
                require(refreshed.accessToken == original.accessToken)
                _session.value = refreshed
                if (!refreshed.canRespond(clock())) save(_snapshot.value.copy(assignments = emptyList(), assignmentScope = null))
                save(_snapshot.value.copy(
                    incidents = _snapshot.value.incidents.map { if (it.ownerScope == null) it.copy(ownerScope = accountScope) else it },
                    resources = _snapshot.value.resources.map { if (it.ownerScope == null && it.editable) it.copy(ownerScope = accountScope) else it }
                ))
            }
            val token = refreshed.accessToken
            suspend fun checkCurrent() = local { current(epoch, token); check(_syncAllowed.value) }
            for (incident in snapshot.value.incidents.filter { it.ownerScope == accountScope }) {
                checkCurrent()
                val receipt = api.syncIncident(token, incident)
                local {
                    current(epoch, token)
                    save(_snapshot.value.copy(incidents = _snapshot.value.incidents.map {
                        if (it.id == incident.id) EmergencyRules.applyReceipt(it, receipt) else it
                    }))
                }
            }
            for (resource in snapshot.value.resources.filter { it.ownerScope == accountScope && it.sync == SyncCondition.QUEUED }) {
                checkCurrent()
                try {
                    val remote = api.putResource(token, resource)
                    EmergencyRules.validateResource(remote)
                    require(remote.id == resource.id && remote.revision > resource.revision)
                    local {
                        current(epoch, token)
                        save(_snapshot.value.copy(resources = _snapshot.value.resources.map {
                            if (it.id == resource.id && it.updatedAt == resource.updatedAt) remote.copy(ownerScope = accountScope, sync = SyncCondition.SYNCED) else it
                        }))
                    }
                } catch (error: EmergencyApiException) {
                    if (error.failure != ApiFailure.CONFLICT) throw error
                    local {
                        current(epoch, token)
                        save(_snapshot.value.copy(resources = _snapshot.value.resources.map {
                            if (it.id == resource.id) it.copy(sync = SyncCondition.CONFLICT) else it
                        }))
                    }
                }
            }
            checkCurrent()
            val remoteResources = api.resources(token)
            require(remoteResources.size <= 1000)
            require(remoteResources.map { it.id }.distinct().size == remoteResources.size)
            remoteResources.forEach(EmergencyRules::validateResource)
            local {
                current(epoch, token)
                val remoteById = remoteResources.associateBy { it.id }
                val retained = _snapshot.value.resources.filter {
                    it.sync != SyncCondition.SYNCED || it.id !in remoteById ||
                        (remoteById[it.id]?.revision ?: -1) < it.revision
                }
                save(_snapshot.value.copy(resources = (retained + remoteResources.filter { remote -> retained.none { it.id == remote.id } }
                    .map { it.copy(ownerScope = if (it.editable) accountScope else null, sync = SyncCondition.SYNCED) }).take(1000)))
            }
            if (refreshed.canRespond(clock())) {
                checkCurrent()
                val assignments = api.assignments(token)
                require(assignments.size <= 1000 && assignments.map { it.id }.distinct().size == assignments.size)
                assignments.forEach(::validateAssignment)
                local {
                    current(epoch, token)
                    val previous = if (_snapshot.value.assignmentScope == accountScope) _snapshot.value.assignments.associateBy { it.id } else emptyMap()
                    val canonical = assignments.map { remote -> previous[remote.id]?.takeIf { it.revision > remote.revision } ?: remote }
                    save(_snapshot.value.copy(assignments = canonical, assignmentScope = accountScope))
                }
                for (update in snapshot.value.agentUpdates.filter { it.ownerScope == accountScope && it.sync == SyncCondition.QUEUED }) {
                    checkCurrent()
                    val assignment = assignments.firstOrNull { it.id == update.assignmentId }
                    if (assignment == null || assignment.revision != update.expectedRevision || update.action !in assignment.allowedActions) {
                        markConflict(update, epoch, token)
                        continue
                    }
                    try {
                        val remote = api.updateAssignment(token, update)
                        validateAssignment(remote)
                        require(remote.id == update.assignmentId && remote.revision > update.expectedRevision)
                        local {
                            current(epoch, token)
                            save(_snapshot.value.copy(assignments = _snapshot.value.assignments.map { if (it.id == remote.id) remote else it },
                                agentUpdates = _snapshot.value.agentUpdates.filterNot { it.operationId == update.operationId }))
                        }
                    } catch (error: EmergencyApiException) {
                        if (error.failure != ApiFailure.CONFLICT) throw error
                        markConflict(update, epoch, token)
                    }
                }
            }
        } catch (error: EmergencyApiException) {
            if (error.failure in setOf(ApiFailure.UNAUTHORIZED, ApiFailure.FORBIDDEN)) logout()
            throw error
        }
    }
    private suspend fun markConflict(update: AgentUpdate, epoch: Long, token: String) = local {
        current(epoch, token)
        save(_snapshot.value.copy(agentUpdates = _snapshot.value.agentUpdates.map {
            if (it.operationId == update.operationId) it.copy(sync = SyncCondition.CONFLICT) else it
        }))
    }
    suspend fun resolveResourceConflict(id: String) {
        val account = checkNotNull(_session.value)
        require(_syncAllowed.value)
        val epoch = generation
        val remote = api.resources(account.accessToken).first { it.id == id }
        EmergencyRules.validateResource(remote)
        local {
            current(epoch, account.accessToken)
            val old = _snapshot.value.resources.first { it.id == id }
            require(old.sync == SyncCondition.CONFLICT && old.ownerScope == scope(account))
            require(remote.revision >= old.revision)
            save(_snapshot.value.copy(resources = _snapshot.value.resources.map {
                if (it.id == id) remote.copy(ownerScope = if (remote.editable) scope(account) else null, sync = SyncCondition.SYNCED) else it
            }))
        }
    }
    suspend fun panicClear() = withContext(Dispatchers.IO) {
        lock.withLock {
            ++generation
            _session.value = null
            _syncAllowed.value = false
            _snapshot.value = EmergencySnapshot()
            quarantined = true
            storage.clear()
            loaded = true
            quarantined = false
        }
    }
}
