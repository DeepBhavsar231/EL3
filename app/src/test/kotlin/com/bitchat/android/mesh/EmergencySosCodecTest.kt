package com.bitchat.android.mesh

import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.BinaryProtocol
import com.bitchat.android.protocol.MessageType
import com.bitchat.android.protocol.SpecialRecipients
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class EmergencySosCodecTest {
    private val request = EmergencySosCodec.Request("00000000-0000-0000-0000-000000000001", "MEDICAL", 1000, "Synthetic assistance")
    private fun packet(content: String) = BitchatPacket(version = 1u, type = MessageType.MESSAGE.value,
        senderID = ByteArray(8) { 2 }, recipientID = SpecialRecipients.BROADCAST,
        timestamp = 1000uL, payload = content.toByteArray(), ttl = 7u)

    @Test fun `structured SOS has literal readable vector within existing v1 packet`() {
        val encoded = EmergencySosCodec.encode(request)
        assertEquals("SOS: Assistance requested. No location attached.\nRelayAid SOS/1\nRequest: 00000000-0000-0000-0000-000000000001\nCategory: MEDICAL\nCreated: 1000\nDetails: Synthetic assistance", encoded)
        assertEquals(request, EmergencySosCodec.decode(encoded))
        val decoded = BinaryProtocol.decode(checkNotNull(packet(encoded).toBinaryData(padding = false)))!!
        assertEquals(1u.toUByte(), decoded.version)
        assertEquals(7u.toUByte(), decoded.ttl)
        assertEquals(RelayPriority.EMERGENCY, EmergencyPolicy.priority(decoded))
    }
    @Test fun `legacy SOS remains emergency with no new wire flags`() {
        assertEquals(RelayPriority.EMERGENCY, EmergencyPolicy.priority(packet(EmergencyPolicy.SOS_TEXT)))
        assertNull(EmergencySosCodec.decode(EmergencyPolicy.SOS_TEXT))
    }
    @Test fun `invalid envelope unknown category oversized text and control injection fail closed`() {
        val encoded = EmergencySosCodec.encode(request)
        for (value in listOf(encoded.replace("MEDICAL", "UNKNOWN"), encoded.replace("Created: 1000", "Created: -1"),
            encoded.replace(request.id, "invalid"), encoded + "\nInjected", "x".repeat(5000))) {
            assertNull(EmergencySosCodec.decode(value))
            assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet(value)))
        }
        try { EmergencySosCodec.encode(request.copy(description = "Synthetic\ninjection")); fail() } catch (_: IllegalArgumentException) { }
    }
    @Test fun `encrypted private recipients and changed message types never become public SOS`() {
        val packet = packet(EmergencySosCodec.encode(request))
        assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet.copy(type = MessageType.NOISE_ENCRYPTED.value)))
        assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet.copy(recipientID = ByteArray(8) { 3 })))
    }
    @Test fun `rescue inbox deduplicates structured request across transport replay`() {
        val first = BitchatMessage(id = "synthetic-first", sender = "synthetic", senderPeerID = "2222222222222222",
            content = EmergencySosCodec.encode(request), timestamp = Date(1000))
        val replay = first.copy(id = "synthetic-replay")
        assertEquals(1, EmergencyPolicy.inbox(listOf(first, replay), true, "1111111111111111").size)
        assertEquals(2, EmergencyPolicy.inbox(listOf(first, replay.copy(senderPeerID = "3333333333333333")), true, "1111111111111111").size)
        assertTrue(EmergencyPolicy.inbox(listOf(first), false, "1111111111111111").isEmpty())
        assertFalse(EmergencyPolicy.isSos(first.copy(isPrivate = true)))
    }
}
