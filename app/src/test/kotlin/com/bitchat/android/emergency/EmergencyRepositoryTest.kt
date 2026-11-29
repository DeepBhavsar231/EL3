package com.bitchat.android.emergency

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

internal open class MemoryEmergencyStorage : EmergencyStorage {
    var data = EmergencySnapshot()
    var token: String? = null
    var rejectWrites = false
    override fun read() = data
    override fun write(snapshot: EmergencySnapshot) { check(!rejectWrites); data = snapshot }
    override fun readToken() = token
    override fun writeToken(token: String?) { this.token = token }
    override fun clear() { data = EmergencySnapshot(); token = null }
}
internal class SyntheticEmergencyApi : EmergencyApi {
    override val configured = true
    override val scope = "synthetic-backend"
    var user = AccountSession("synthetic-token", "synthetic-account", AppRole.RESCUE_AGENT, Approval.APPROVED, 100_000)
    var offline = false
    var unauthorized = false
    var conflict = false
    var calls = 0
    var incidentIds = mutableListOf<String>()
    var remoteResources = emptyList<EmergencyResource>()
    var remoteAssignments = listOf(AgentAssignment("synthetic-assignment", "synthetic-incident", "HIGH", "Synthetic assistance", "ASSIGNED", 1,
        setOf(AssignmentAction.ACCEPT, AssignmentAction.REJECT)))
    var gate: CompletableDeferred<Unit>? = null
    var entered: CompletableDeferred<Unit>? = null
    private fun checkNetwork() {
        calls++
        if (unauthorized) throw EmergencyApiException(ApiFailure.UNAUTHORIZED)
        if (offline) throw EmergencyApiException(ApiFailure.OFFLINE)
    }
    override suspend fun authenticate(account: String, password: String, role: AppRole, register: Boolean): AccountSession { checkNetwork(); return user }
    override suspend fun account(token: String): AccountSession { checkNetwork(); return user }
    override suspend fun syncIncident(token: String, incident: EmergencyIncident): IncidentReceipt {
        checkNetwork()
        incidentIds.add(incident.id)
        entered?.complete(Unit)
        gate?.await()
        return IncidentReceipt(incident.id, 1, listOf(IncidentEvent(IncidentStage.SYNCHRONIZED_WITH_BACKEND, 2000, "synthetic-receipt")))
    }
    override suspend fun resources(token: String): List<EmergencyResource> { checkNetwork(); return remoteResources }
    override suspend fun putResource(token: String, resource: EmergencyResource): EmergencyResource {
        checkNetwork()
        if (conflict) throw EmergencyApiException(ApiFailure.CONFLICT)
        return resource.copy(revision = resource.revision + 1, verified = true)
    }
    override suspend fun assignments(token: String): List<AgentAssignment> { checkNetwork(); return remoteAssignments }
    override suspend fun updateAssignment(token: String, update: AgentUpdate): AgentAssignment {
        checkNetwork()
        if (conflict) throw EmergencyApiException(ApiFailure.CONFLICT)
        return remoteAssignments.first { it.id == update.assignmentId }.copy(state = "ACCEPTED", revision = update.expectedRevision + 1,
            allowedActions = setOf(AssignmentAction.START))
    }
    override suspend fun availability(token: String, available: Boolean): AccountSession { checkNetwork(); user = user.copy(available = available); return user }
}

class EmergencyRepositoryTest {
    private val now = 1000L
    private fun repository(storage: EmergencyStorage, api: EmergencyApi = SyntheticEmergencyApi()): EmergencyRepository {
        var counter = 0
        return EmergencyRepository(storage, api, { now }, { "00000000-0000-0000-0000-${(++counter).toString().padStart(12, '0')}" })
    }
    private suspend fun signIn(repo: EmergencyRepository, role: AppRole = AppRole.RESCUE_AGENT) {
        repo.initialize()
        repo.authenticate("synthetic-account", "synthetic-password", role, false)
        repo.setSyncAllowed(true)
    }

    @Test fun `offline SOS is durable and cannot invent delivery facts`() = runTest {
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage, UnconfiguredEmergencyApi())
        val incident = repo.createIncident(EmergencyCategory.MEDICAL, "Synthetic assistance")
        repo.recordMeshSubmission(incident.id)
        val restarted = repository(storage, UnconfiguredEmergencyApi())
        restarted.initialize()
        assertNotNull(restarted.snapshot.value.incidents.single().meshSubmittedAt)
        assertEquals(listOf(IncidentStage.QUEUED_LOCALLY), restarted.snapshot.value.incidents.single().events.map { it.stage })
        assertNull(restarted.session.value)
    }
    @Test fun `missing backend never authenticates`() = runTest {
        val repo = repository(MemoryEmergencyStorage(), UnconfiguredEmergencyApi())
        try { repo.authenticate("synthetic", "synthetic-password", AppRole.RESCUE_AGENT, true); fail() }
        catch (error: EmergencyApiException) { assertEquals(ApiFailure.NOT_CONFIGURED, error.failure) }
        assertNull(repo.session.value)
    }
    @Test fun `no sync consent means no backend calls`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        repo.createIncident(EmergencyCategory.OTHER, "")
        repo.synchronize()
        assertEquals(0, api.calls)
    }
    @Test fun `unreachable backend preserves outbox then idempotently retries same request`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo)
        val item = repo.createIncident(EmergencyCategory.OTHER, "")
        api.offline = true
        try { repo.synchronize(); fail() } catch (_: EmergencyApiException) { }
        assertEquals(0, repo.snapshot.value.incidents.single().revision)
        api.offline = false
        repo.synchronize()
        repo.synchronize()
        assertEquals(listOf(item.id, item.id), api.incidentIds)
        assertEquals(2, repo.snapshot.value.incidents.single().events.size)
        assertFalse(repo.snapshot.value.incidents.single().events.any { it.stage == IncidentStage.RECEIVED_BY_RESCUE_NODE })
    }
    @Test fun `pending responder gets no assignments and cannot queue actions`() = runTest {
        val api = SyntheticEmergencyApi().apply { user = user.copy(approval = Approval.PENDING) }
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo)
        repo.synchronize()
        assertTrue(repo.snapshot.value.assignments.isEmpty())
        assertFalse(repo.session.value!!.canRespond(now))
    }
    @Test fun `normal role and expired sessions never grant rescue access`() {
        val normal = AccountSession("synthetic-token", "synthetic", AppRole.NORMAL_USER, Approval.APPROVED, 2000)
        assertFalse(normal.canRespond(now))
        assertFalse(normal.copy(role = AppRole.RESCUE_AGENT, expiresAt = now).canRespond(now))
    }
    @Test fun `queued agent action does not optimistically change coordinator state`() = runTest {
        val repo = repository(MemoryEmergencyStorage())
        signIn(repo)
        repo.synchronize()
        repo.queueAction("synthetic-assignment", AssignmentAction.ACCEPT, "")
        assertEquals("ASSIGNED", repo.snapshot.value.assignments.single().state)
        assertEquals(1, repo.snapshot.value.agentUpdates.size)
        repo.synchronize()
        assertEquals("ACCEPTED", repo.snapshot.value.assignments.single().state)
        assertTrue(repo.snapshot.value.agentUpdates.isEmpty())
    }
    @Test fun `rejection requires reason and server action permission`() = runTest {
        val repo = repository(MemoryEmergencyStorage())
        signIn(repo); repo.synchronize()
        try { repo.queueAction("synthetic-assignment", AssignmentAction.REJECT, ""); fail() } catch (_: IllegalArgumentException) { }
        try { repo.queueAction("synthetic-assignment", AssignmentAction.RESOLVE, ""); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(repo.snapshot.value.agentUpdates.isEmpty())
    }
    @Test fun `new assignment version retains conflict without overwriting remote state`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo); repo.synchronize()
        repo.queueAction("synthetic-assignment", AssignmentAction.ACCEPT, "")
        api.remoteAssignments = api.remoteAssignments.map { it.copy(revision = 2, state = "CANCELLED", allowedActions = emptySet()) }
        repo.synchronize()
        assertEquals(SyncCondition.CONFLICT, repo.snapshot.value.agentUpdates.single().sync)
        assertEquals("CANCELLED", repo.snapshot.value.assignments.single().state)
    }
    @Test fun `backend revocation removes session and assignment visibility`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo); repo.synchronize()
        api.unauthorized = true
        try { repo.synchronize(); fail() } catch (_: EmergencyApiException) { }
        assertNull(repo.session.value)
        assertFalse(repo.syncAllowed.value)
        assertTrue(repo.snapshot.value.assignments.isEmpty())
    }
    @Test fun `resource conflict preserves edit until explicit server-copy resolution`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo)
        repo.saveResource(ResourceCategory.DRINKING_WATER, "Synthetic bottles", true, 5)
        api.conflict = true
        repo.synchronize()
        val local = repo.snapshot.value.resources.single()
        assertEquals(SyncCondition.CONFLICT, local.sync)
        api.remoteResources = listOf(local.copy(description = "Synthetic server version", revision = 3, editable = true))
        repo.resolveResourceConflict(local.id)
        assertEquals("Synthetic server version", repo.snapshot.value.resources.single().description)
        assertEquals(SyncCondition.SYNCED, repo.snapshot.value.resources.single().sync)
    }
    @Test fun `storage failure prevents SOS handoff`() = runTest {
        val storage = MemoryEmergencyStorage().apply { rejectWrites = true }
        val repo = repository(storage)
        var sent = false
        val dispatcher = EmergencySosDispatcher(repo) { _, _ -> sent = true; true }
        try { dispatcher.submit(EmergencyCategory.OTHER, ""); fail() } catch (_: IllegalStateException) { }
        assertFalse(sent)
        assertTrue(repo.snapshot.value.incidents.isEmpty())
    }
    @Test fun `failed mesh handoff recovers after restart with original id and timestamp`() = runTest {
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage)
        val first = EmergencySosDispatcher(repo) { _, _ -> error("synthetic handoff failure") }
        try { first.submit(EmergencyCategory.MEDICAL, "Synthetic assistance"); fail() } catch (_: IllegalStateException) { }
        val original = storage.data.incidents.single()
        var sentText = ""
        var sentAt = 0L
        val restarted = repository(storage)
        val second = EmergencySosDispatcher(restarted) { text, time -> sentText = text; sentAt = time; true }
        second.recoverPending()
        assertTrue(sentText.contains(original.id))
        assertEquals(original.createdAt, sentAt)
        assertNotNull(restarted.snapshot.value.incidents.single().meshSubmittedAt)
        sentText = ""
        second.recoverPending()
        assertEquals("", sentText)
    }
    @Test fun `logout during in-flight sync cannot resurrect account data`() = runTest {
        val api = SyntheticEmergencyApi().apply { gate = CompletableDeferred(); entered = CompletableDeferred() }
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo)
        repo.createIncident(EmergencyCategory.OTHER, "")
        val sync = async { runCatching { repo.synchronize() } }
        api.entered!!.await()
        repo.logout()
        api.gate!!.complete(Unit)
        assertTrue(sync.await().isFailure)
        assertNull(repo.session.value)
        assertEquals(0, repo.snapshot.value.incidents.single().revision)
    }
    @Test fun `bound incidents never upload into a different account`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo)
        repo.createIncident(EmergencyCategory.OTHER, "")
        repo.synchronize()
        repo.logout()
        api.user = api.user.copy(subject = "synthetic-other-account")
        repo.authenticate("synthetic-other", "synthetic-password", AppRole.RESCUE_AGENT, false)
        repo.setSyncAllowed(true)
        val calls = api.incidentIds.size
        repo.synchronize()
        assertEquals(calls, api.incidentIds.size)
    }
    @Test fun `panic clears durable outbox and credentials`() = runTest {
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage)
        signIn(repo)
        repo.createIncident(EmergencyCategory.OTHER, "")
        repo.panicClear()
        assertNull(storage.token)
        assertTrue(storage.data.incidents.isEmpty())
        assertNull(repo.session.value)
    }
    @Test fun `stale and unverified resources remain explicit`() {
        val resource = EmergencyResource("synthetic", ResourceCategory.FOOD, "Synthetic supplies", true, null, 1000)
        assertFalse(resource.verified)
        assertFalse(resource.stale(1001))
        assertTrue(resource.stale(1000 + 6 * 60 * 60 * 1000))
        assertTrue(resource.stale(500))
    }
    @Test fun `old revisions cannot regress lifecycle and mismatched evidence fails closed`() {
        val item = EmergencyIncident("synthetic", EmergencyCategory.OTHER, "", 1000, revision = 3)
        assertEquals(item, EmergencyRules.applyReceipt(item, IncidentReceipt("synthetic", 2, emptyList())))
        try { EmergencyRules.applyReceipt(item, IncidentReceipt("different-synthetic", 4, emptyList())); fail() } catch (_: IllegalArgumentException) { }
        try { EmergencyRules.applyReceipt(item, IncidentReceipt("synthetic", 4, listOf(IncidentEvent(IncidentStage.RESOLVED, 2000, "")))); fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun `approval downgrade immediately clears cached assignment details`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo); repo.synchronize()
        assertFalse(repo.snapshot.value.assignments.isEmpty())
        api.user = api.user.copy(approval = Approval.SUSPENDED)
        repo.refreshApproval()
        assertFalse(repo.session.value!!.canRespond(now))
        assertTrue(repo.snapshot.value.assignments.isEmpty())
    }
    @Test fun `stale assignment snapshot cannot regress confirmed revision`() = runTest {
        val api = SyntheticEmergencyApi()
        val repo = repository(MemoryEmergencyStorage(), api)
        signIn(repo); repo.synchronize()
        repo.queueAction("synthetic-assignment", AssignmentAction.ACCEPT, "")
        repo.synchronize()
        assertEquals(2, repo.snapshot.value.assignments.single().revision)
        repo.synchronize()
        assertEquals(2, repo.snapshot.value.assignments.single().revision)
        assertEquals("ACCEPTED", repo.snapshot.value.assignments.single().state)
    }
    @Test fun `restarted account is revalidated but data synchronization requires fresh consent`() = runTest {
        val api = SyntheticEmergencyApi()
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage, api)
        signIn(repo); repo.synchronize()
        val restarted = repository(storage, api)
        restarted.initialize()
        assertTrue(restarted.session.value!!.canRespond(now))
        assertFalse(restarted.syncAllowed.value)
        val calls = api.calls
        restarted.synchronize()
        assertEquals(calls, api.calls)
    }
    @Test fun `different restored subject cannot see cached assignments from previous subject`() = runTest {
        val api = SyntheticEmergencyApi()
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage, api)
        signIn(repo); repo.synchronize()
        api.user = api.user.copy(subject = "synthetic-other-account")
        val restarted = repository(storage, api)
        restarted.initialize()
        assertTrue(restarted.snapshot.value.assignments.isEmpty())
    }
    @Test fun `incomplete panic wipe clears visible memory and quarantines new writes`() = runTest {
        val storage = object : MemoryEmergencyStorage() {
            override fun clear() { error("synthetic storage failure") }
        }
        val repo = repository(storage)
        repo.createIncident(EmergencyCategory.OTHER, "")
        try { repo.panicClear(); fail() } catch (_: IllegalStateException) { }
        assertTrue(repo.snapshot.value.incidents.isEmpty())
        assertNull(repo.session.value)
        try { repo.createIncident(EmergencyCategory.OTHER, ""); fail() } catch (_: IllegalStateException) { }
    }
    @Test fun `saved credentials never go to a different backend destination`() = runTest {
        val api = SyntheticEmergencyApi()
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage, api)
        signIn(repo); repo.synchronize()
        val differentBackend = object : EmergencyApi by api { override val scope = "synthetic-other-backend" }
        val restarted = repository(storage, differentBackend)
        val calls = api.calls
        restarted.initialize()
        assertEquals(calls, api.calls)
        assertNull(restarted.session.value)
        assertNull(storage.token)
        assertTrue(restarted.snapshot.value.assignments.isEmpty())
    }
    @Test fun `no-peer SOS stays durable until a peer becomes available after restart`() = runTest {
        val storage = MemoryEmergencyStorage()
        val repo = repository(storage)
        val offline = EmergencySosDispatcher(repo) { _, _ -> false }
        val item = offline.submit(EmergencyCategory.OTHER, "Synthetic assistance")
        assertNull(repo.snapshot.value.incidents.single().meshSubmittedAt)
        val restarted = repository(storage)
        var sends = 0
        val online = EmergencySosDispatcher(restarted) { text, time ->
            assertTrue(text.contains(item.id))
            assertEquals(item.createdAt, time)
            sends++
            true
        }
        online.recoverPending()
        online.recoverPending()
        assertEquals(1, sends)
        assertNotNull(restarted.snapshot.value.incidents.single().meshSubmittedAt)
    }
}
