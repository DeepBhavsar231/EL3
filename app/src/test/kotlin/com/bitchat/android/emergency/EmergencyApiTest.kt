package com.bitchat.android.emergency

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class EmergencyApiTest {
    @Test fun `production client rejects HTTP and embedded credentials`() {
        for (url in listOf("http://synthetic.invalid/", "https://synthetic:secret@synthetic.invalid/")) {
            try { HttpEmergencyApi(url); fail() } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun `incident request uses bearer token and idempotency without local scope or peer data`() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/v1/incidents/sync", request.url.encodedPath)
            assertEquals("Bearer synthetic-token", request.header("Authorization"))
            assertEquals("synthetic-request", request.header("Idempotency-Key"))
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val body = buffer.readUtf8()
            assertTrue(body.contains("MEDICAL"))
            assertFalse(body.contains("ownerScope"))
            assertFalse(body.contains("peer"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic response")
                .body("""{"id":"synthetic-request","revision":1,"events":[{"stage":"SYNCHRONIZED_WITH_BACKEND","occurredAt":2000,"evidenceId":"synthetic-receipt"}]}""".toResponseBody()).build()
        }.build()
        val api = HttpEmergencyApi("https://synthetic.invalid/", client)
        val receipt = api.syncIncident("synthetic-token", EmergencyIncident("synthetic-request", EmergencyCategory.MEDICAL, "", 1000, ownerScope = "synthetic-scope"))
        assertEquals(IncidentStage.SYNCHRONIZED_WITH_BACKEND, receipt.events.single().stage)
    }
    @Test fun `authorization and version errors are distinct and never fake success`() = runTest {
        for ((code, failure) in listOf(401 to ApiFailure.UNAUTHORIZED, 403 to ApiFailure.FORBIDDEN, 409 to ApiFailure.CONFLICT, 503 to ApiFailure.OFFLINE)) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Synthetic failure").body("{}".toResponseBody()).build()
            }.build()
            try { HttpEmergencyApi("https://synthetic.invalid/", client).account("synthetic-token"); fail() }
            catch (error: EmergencyApiException) { assertEquals(failure, error.failure) }
        }
    }
    @Test fun `malformed response cannot establish session`() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic response").body("not-json".toResponseBody()).build()
        }.build()
        try { HttpEmergencyApi("https://synthetic.invalid/", client).account("synthetic-token"); fail() }
        catch (error: EmergencyApiException) { assertEquals(ApiFailure.INVALID_RESPONSE, error.failure) }
    }
    @Test fun `oversized response fails closed before parsing`() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Synthetic response")
                .body("x".repeat(1024 * 1024 + 1).toResponseBody()).build()
        }.build()
        try { HttpEmergencyApi("https://synthetic.invalid/", client).account("synthetic-token"); fail() }
        catch (error: EmergencyApiException) { assertEquals(ApiFailure.INVALID_RESPONSE, error.failure) }
    }
}
