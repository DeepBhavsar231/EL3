package com.bitchat.android.mesh

import java.io.File
import java.security.MessageDigest
import com.bitchat.android.protocol.BitchatPacket

enum class RelayEvent { SENT, RX, RELAY, TX, DELIVERED }

/**
 * Local experiment CSV v3, UTF-8, one header per nonempty file, in this exact order:
 * timestamp_ms, event, message_id, rssi, battery, neighbours, network_size, ttl,
 * hops, delivery_time_ms, outcome, transport, relay_mode, sender_timestamp_raw,
 * message_priority.
 *
 * message_id is a SHA-256 packet correlation tag (type, original timestamp and payload),
 * never a peer ID, nickname, address or message text. TTL/signatures/routes are excluded
 * so forwarding does not change it. Private ciphertext is never decrypted by this logger.
 * rssi is dBm; battery is percent; unknown features are blank. hops is the estimate
 * 7 - TTL (not a measured path length). delivery_time_ms is receiver wall time minus
 * sender_timestamp_raw in milliseconds, only for DELIVERED, and blank for future or
 * overflowing sender times. It requires manually synchronized clocks. transport is ble
 * or wifi_aware; message_priority is normal (Phase 1 introduces no priority wire flag).
 * TX means accepted into a per-link BLE send queue, not a radio acknowledgement.
 * SENT means the origin constructed a user data packet; it does not promise delivery.
 *
 * No node identifiers, content, location, movement, device names or paths are serialized.
 * The debug adapter owns asynchronous I/O; this deterministic sink is called only on
 * its worker. Errors are contained, never propagated into mesh delivery. A process crash,
 * full queue or storage failure can lose evidence; no durable exactly-once claim is made.
 */
class RelayEventLogger(
    private val append: (String) -> Unit,
    private val hasContent: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private var headerWritten = false
    private val sent = HashSet<String>()
    private val delivered = HashSet<String>()

    data class Entry(
        val event: RelayEvent,
        val messageId: String,
        val senderTimestamp: ULong,
        val ttl: Int,
        val mode: RelayMode = RelayMode.FLOODING,
        val transport: String = "ble",
        val rssi: Int? = null,
        val battery: Int? = null,
        val neighbours: Int? = null,
        val networkSize: Int? = null,
        val outcome: String = "OBSERVED",
        val priority: String = "normal",
        val originKey: String = messageId,
        val observedAt: Long? = null
    )

    @Synchronized
    fun log(entry: Entry) {
        try {
            if (entry.event == RelayEvent.SENT && entry.originKey in sent) return
            if (entry.event == RelayEvent.DELIVERED && entry.messageId in delivered) return
            if (!headerWritten) {
                if (!hasContent()) append(HEADER + "\n")
                headerWritten = true
            }
            val now = entry.observedAt ?: clock()
            val latency = if (entry.event == RelayEvent.DELIVERED &&
                entry.senderTimestamp <= Long.MAX_VALUE.toULong() &&
                now >= entry.senderTimestamp.toLong()
            ) now - entry.senderTimestamp.toLong() else null
            val fields = listOf(
                now, entry.event.name, entry.messageId, entry.rssi, entry.battery,
                entry.neighbours, entry.networkSize, entry.ttl, (7 - entry.ttl).coerceAtLeast(0),
                latency, entry.outcome, entry.transport, entry.mode.name,
                entry.senderTimestamp, entry.priority
            )
            append(fields.joinToString(",") { sanitize(it?.toString().orEmpty()) } + "\n")
            if (entry.event == RelayEvent.SENT) sent.add(entry.originKey)
            if (entry.event == RelayEvent.DELIVERED) delivered.add(entry.messageId)
        } catch (_: Exception) { /* Evidence must never interfere with delivery. */ }
    }

    companion object {
        const val FILE_NAME = "relay_events_v3.csv"
        const val HEADER = "timestamp_ms,event,message_id,rssi,battery,neighbours,network_size,ttl,hops,delivery_time_ms,outcome,transport,relay_mode,sender_timestamp_raw,message_priority"

        fun sanitize(value: String): String = value.replace(',', ';').replace('\r', ' ').replace('\n', ' ')

        fun packetTag(packet: BitchatPacket): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(packet.type.toByte())
            digest.update(java.nio.ByteBuffer.allocate(8).putLong(packet.timestamp.toLong()).array())
            digest.update(packet.payload)
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun forFile(file: File): RelayEventLogger = RelayEventLogger(
            append = { file.appendText(it, Charsets.UTF_8) },
            hasContent = { file.exists() && file.length() > 0 }
        )
    }
}
