package com.bitchat.android.emergency

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

internal enum class ApiFailure { NOT_CONFIGURED, OFFLINE, UNAUTHORIZED, FORBIDDEN, CONFLICT, INVALID_RESPONSE }
internal class EmergencyApiException(val failure: ApiFailure) : Exception(failure.name)

internal interface EmergencyApi {
    val configured: Boolean
    val scope: String
    suspend fun authenticate(account: String, password: String, role: AppRole, register: Boolean): AccountSession
    suspend fun account(token: String): AccountSession
    suspend fun syncIncident(token: String, incident: EmergencyIncident): IncidentReceipt
    suspend fun resources(token: String): List<EmergencyResource>
    suspend fun putResource(token: String, resource: EmergencyResource): EmergencyResource
    suspend fun assignments(token: String): List<AgentAssignment>
    suspend fun updateAssignment(token: String, update: AgentUpdate): AgentAssignment
    suspend fun availability(token: String, available: Boolean): AccountSession
}

/** Default build makes no emergency-backend requests and never manufactures approval. */
internal class UnconfiguredEmergencyApi : EmergencyApi {
    override val configured = false
    override val scope = "unconfigured"
    private fun unavailable(): Nothing = throw EmergencyApiException(ApiFailure.NOT_CONFIGURED)
    override suspend fun authenticate(account: String, password: String, role: AppRole, register: Boolean): AccountSession = unavailable()
    override suspend fun account(token: String): AccountSession = unavailable()
    override suspend fun syncIncident(token: String, incident: EmergencyIncident): IncidentReceipt = unavailable()
    override suspend fun resources(token: String): List<EmergencyResource> = unavailable()
    override suspend fun putResource(token: String, resource: EmergencyResource): EmergencyResource = unavailable()
    override suspend fun assignments(token: String): List<AgentAssignment> = unavailable()
    override suspend fun updateAssignment(token: String, update: AgentUpdate): AgentAssignment = unavailable()
    override suspend fun availability(token: String, available: Boolean): AccountSession = unavailable()
}

/** Dedicated integration client. Construct only for an explicitly approved HTTPS backend. */
internal class HttpEmergencyApi(
    baseUrl: String,
    client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
) : EmergencyApi {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val base = baseUrl.toHttpUrl().also {
        require(it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null)
        require(it.encodedPath.endsWith('/'))
    }
    override val configured = true
    override val scope = base.toString()
    private val gson = Gson()
    private val json = "application/json; charset=utf-8".toMediaType()

    private suspend fun <T> exchange(path: String, token: String?, method: String, body: Any?, type: Class<T>, key: String? = null): T = withContext(Dispatchers.IO) {
        val url = checkNotNull(base.resolve(path))
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (key != null) builder.header("Idempotency-Key", key)
        builder.method(method, body?.let { gson.toJson(it).toRequestBody(json) })
        try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) throw EmergencyApiException(when (response.code) {
                    401 -> ApiFailure.UNAUTHORIZED
                    403 -> ApiFailure.FORBIDDEN
                    409, 412 -> ApiFailure.CONFLICT
                    else -> ApiFailure.OFFLINE
                })
                val payload = response.body
                val source = payload.source()
                if (source.request(1024 * 1024L + 1)) throw EmergencyApiException(ApiFailure.INVALID_RESPONSE)
                gson.fromJson(source.readUtf8(), type) ?: throw EmergencyApiException(ApiFailure.INVALID_RESPONSE)
            }
        } catch (error: EmergencyApiException) { throw error }
        catch (_: java.io.IOException) { throw EmergencyApiException(ApiFailure.OFFLINE) }
        catch (_: com.google.gson.JsonParseException) { throw EmergencyApiException(ApiFailure.INVALID_RESPONSE) }
    }
    override suspend fun authenticate(account: String, password: String, role: AppRole, register: Boolean): AccountSession =
        exchange("v1/auth/${if (register) "register" else "login"}", null, "POST",
            mapOf("account" to account, "password" to password, "requestedRole" to role.name), AccountSession::class.java)
    override suspend fun account(token: String): AccountSession = exchange("v1/account", token, "GET", null, AccountSession::class.java)
    override suspend fun syncIncident(token: String, incident: EmergencyIncident): IncidentReceipt = exchange(
        "v1/incidents/sync", token, "POST", mapOf("id" to incident.id, "category" to incident.category,
            "description" to incident.description, "createdAt" to incident.createdAt,
            "meshSubmittedAt" to incident.meshSubmittedAt, "knownRevision" to incident.revision), IncidentReceipt::class.java, incident.id)
    override suspend fun resources(token: String): List<EmergencyResource> =
        exchange("v1/resources", token, "GET", null, ResourcePage::class.java).items
    override suspend fun putResource(token: String, resource: EmergencyResource): EmergencyResource =
        exchange("v1/resources/sync", token, "POST", mapOf("id" to resource.id,
            "category" to resource.category, "description" to resource.description, "available" to resource.available,
            "quantity" to resource.quantity, "updatedAt" to resource.updatedAt, "expectedRevision" to resource.revision),
            EmergencyResource::class.java, "${resource.id}:${resource.updatedAt}")
    @androidx.annotation.Keep private data class AssignmentPage(val items: List<AgentAssignment>)
    override suspend fun assignments(token: String): List<AgentAssignment> =
        exchange("v1/agent/assignments", token, "GET", null, AssignmentPage::class.java).items
    override suspend fun updateAssignment(token: String, update: AgentUpdate): AgentAssignment =
        exchange("v1/agent/assignments/actions", token, "POST", mapOf("operationId" to update.operationId,
            "assignmentId" to update.assignmentId, "action" to update.action, "reason" to update.reason,
            "expectedRevision" to update.expectedRevision), AgentAssignment::class.java, update.operationId)
    override suspend fun availability(token: String, available: Boolean): AccountSession =
        exchange("v1/agent/availability", token, "PUT", mapOf("available" to available), AccountSession::class.java)
}
