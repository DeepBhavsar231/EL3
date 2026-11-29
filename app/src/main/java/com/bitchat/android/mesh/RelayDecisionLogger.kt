package com.bitchat.android.mesh

/** Local policy evidence. No peer handle, content or candidate identity is serialized. */
class RelayDecisionLogger(private val append: (String) -> Unit, private val hasContent: () -> Boolean) {
    data class Entry(val timestampMs: Long, val messageId: String, val mode: RelayMode,
                     val outcome: String, val score: Double?, val selectedCount: Int?, val modelVersion: String)
    private var headerWritten = false
    @Synchronized fun log(entry: Entry) {
        try {
            if (!headerWritten) {
                if (!hasContent()) append(HEADER + "\n")
                headerWritten = true
            }
            val score = entry.score?.takeIf { it.isFinite() && it in 0.0..1.0 }
            val fields = listOf(entry.timestampMs, entry.messageId, entry.mode.name, entry.outcome,
                score, entry.selectedCount, entry.modelVersion)
            append(fields.joinToString(",") { RelayEventLogger.sanitize(it?.toString().orEmpty()) } + "\n")
        } catch (_: Exception) { /* Optional evidence cannot affect relay delivery. */ }
    }
    companion object {
        const val FILE_NAME = "relay_decisions_v3.csv"
        const val HEADER = "timestamp_ms,message_id,relay_mode,outcome,score,selected_count,model_version"
    }
}
