package com.bitchat.android.emergency

import java.util.UUID
import androidx.annotation.Keep

@Keep internal enum class AppRole { NORMAL_USER, RESCUE_AGENT }
@Keep internal enum class Approval { PENDING, APPROVED, REJECTED, SUSPENDED }
@Keep internal enum class EmergencyCategory { MEDICAL, TRAPPED, FLOOD, FIRE, EVACUATION, OTHER }
@Keep internal enum class IncidentStage {
    QUEUED_LOCALLY, FORWARDED_THROUGH_MESH, RECEIVED_BY_RESCUE_NODE,
    SYNCHRONIZED_WITH_BACKEND, ACKNOWLEDGED, ASSIGNED, IN_PROGRESS, RESOLVED
}
@Keep internal enum class ResourceCategory { DRINKING_WATER, FOOD, MEDICAL_SUPPLIES, SHELTER, CHARGING, OTHER }
@Keep internal enum class AssignmentAction { ACCEPT, REJECT, START, RESOLVE }
@Keep internal enum class SyncCondition { QUEUED, SYNCED, CONFLICT, REJECTED }

@Keep internal data class IncidentEvent(val stage: IncidentStage, val occurredAt: Long, val evidenceId: String)
@Keep internal data class EmergencyIncident(
    val id: String,
    val category: EmergencyCategory,
    val description: String,
    val createdAt: Long,
    val meshSubmittedAt: Long? = null,
    val revision: Long = 0,
    val ownerScope: String? = null,
    val events: List<IncidentEvent> = emptyList()
)
@Keep internal data class EmergencyResource(
    val id: String,
    val category: ResourceCategory,
    val description: String,
    val available: Boolean,
    val quantity: Int?,
    val updatedAt: Long,
    val revision: Long = 0,
    val verified: Boolean = false,
    val editable: Boolean = true,
    val ownerScope: String? = null,
    val sync: SyncCondition = SyncCondition.QUEUED
) {
    fun stale(now: Long): Boolean = updatedAt > now || now - updatedAt >= 6 * 60 * 60 * 1000L
}
@Keep internal data class AgentAssignment(
    val id: String,
    val incidentId: String,
    val priority: String,
    val description: String,
    val state: String,
    val revision: Long,
    val allowedActions: Set<AssignmentAction>
)
@Keep internal data class AgentUpdate(
    val operationId: String,
    val assignmentId: String,
    val action: AssignmentAction,
    val reason: String,
    val expectedRevision: Long,
    val ownerScope: String,
    val sync: SyncCondition = SyncCondition.QUEUED
)
@Keep internal data class EmergencySnapshot(
    val schema: Int = 1,
    val incidents: List<EmergencyIncident> = emptyList(),
    val resources: List<EmergencyResource> = emptyList(),
    val assignments: List<AgentAssignment> = emptyList(),
    val assignmentScope: String? = null,
    val agentUpdates: List<AgentUpdate> = emptyList()
)
@Keep internal data class AccountSession(
    val accessToken: String,
    val subject: String,
    val role: AppRole,
    val approval: Approval,
    val expiresAt: Long,
    val available: Boolean = false
) {
    fun canRespond(now: Long): Boolean = role == AppRole.RESCUE_AGENT &&
        approval == Approval.APPROVED && expiresAt > now
    override fun toString(): String = "AccountSession(redacted)"
}
@Keep internal data class IncidentReceipt(val id: String, val revision: Long, val events: List<IncidentEvent>)
@Keep internal data class ResourcePage(val items: List<EmergencyResource>)

internal object EmergencyRules {
    fun validateDescription(value: String, required: Boolean = false) {
        require(value.length <= 280 && value.none(Char::isISOControl) && (!required || value.isNotBlank())) { "Use up to 280 characters of plain text." }
    }
    fun validateResource(resource: EmergencyResource) {
        require(resource.id.isNotBlank() && resource.updatedAt > 0 && resource.revision >= 0)
        validateDescription(resource.description, required = true)
        require(resource.quantity == null || resource.quantity in 0..1_000_000)
    }
    fun applyReceipt(incident: EmergencyIncident, receipt: IncidentReceipt): EmergencyIncident {
        require(receipt.id == incident.id && receipt.revision >= 1)
        require(receipt.events.size <= 1000 && receipt.events.all {
            it.stage in IncidentStage.entries && it.occurredAt > 0 && it.evidenceId.isNotBlank() && it.evidenceId.length <= 128
        })
        if (receipt.revision < incident.revision) return incident
        // Remote facts are authoritative; no local guess can create a delivery event.
        return incident.copy(revision = receipt.revision, events =
            (incident.events + receipt.events).distinctBy { it.evidenceId }.sortedBy { it.occurredAt }.takeLast(1000))
    }
    fun requireAction(session: AccountSession?, assignment: AgentAssignment, action: AssignmentAction, now: Long) {
        require(session?.canRespond(now) == true) { "Approved rescue authorization is required." }
        require(action in assignment.allowedActions) { "This action is not permitted by the coordinator." }
    }
    fun newId(): String = UUID.randomUUID().toString()
}
