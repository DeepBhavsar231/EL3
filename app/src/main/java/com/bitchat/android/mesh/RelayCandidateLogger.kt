package com.bitchat.android.mesh

/** Permitted anonymous snapshot. Null means unavailable, never a fabricated zero. */
data class RelayCandidateFeatures(
    val rssi: Int? = null,
    val battery: Int? = null,
    val connectionDurationMs: Long? = null,
    val previousSendSuccess: Boolean? = null
)

/**
 * Companion to relay_events_v3.csv; the existing event schema is unchanged.
 * One row per candidate per observed forwarding decision, or one blank-candidate
 * row when none are known. decision_id is an ephemeral experiment token;
 * candidate_index is local to that decision and cannot track a neighbour.
 * Battery is percent, duration milliseconds, RSSI dBm, previous success 0/1.
 * my_battery is sampled locally; unavailable peer battery/history/copies stay blank.
 * No identities, addresses, content, location or movement are accepted here.
 * Invoked on the debug writer only. A failed sink never escapes to routing.
 */
class RelayCandidateLogger(private val append: (String) -> Unit, private val hasContent: () -> Boolean) {
    data class Decision(
        val timestampMs: Long,
        val messageId: String,
        val decisionId: String,
        val relayMode: RelayMode,
        val ttl: Int,
        val networkSize: Int?,
        val candidates: List<RelayCandidateFeatures>,
        val myBattery: Int? = null,
        val copyCount: Int? = null,
        val priority: String = "normal"
    )

    private var headerWritten = false

    @Synchronized fun log(decision: Decision) {
        try {
            if (!headerWritten) {
                if (!hasContent()) append(HEADER + "\n")
                headerWritten = true
            }
            val candidates = decision.candidates.map { it as RelayCandidateFeatures? }
                .ifEmpty { listOf(null) }
            candidates.forEachIndexed { index, candidate ->
                val fields = listOf(
                    decision.timestampMs, decision.messageId, decision.decisionId,
                    if (candidate == null) null else index, decision.relayMode.name,
                    candidate?.rssi, decision.myBattery, decision.candidates.size,
                    decision.networkSize, decision.ttl, (7 - decision.ttl).coerceAtLeast(0),
                    "ble", decision.priority, decision.copyCount, candidate?.battery,
                    candidate?.connectionDurationMs,
                    candidate?.previousSendSuccess?.let { if (it) 1 else 0 }
                )
                append(fields.joinToString(",") { RelayEventLogger.sanitize(it?.toString().orEmpty()) } + "\n")
            }
        } catch (_: Exception) { /* Evidence must not affect forwarding. */ }
    }

    companion object {
        const val FILE_NAME = "relay_candidates_v3.csv"
        const val HEADER = "timestamp_ms,message_id,decision_id,candidate_index,relay_mode,rssi,my_battery,direct_neighbours,network_size,ttl,hops_est,transport,priority,copy_count,candidate_battery,connection_duration_ms,previous_send_success"
    }
}
