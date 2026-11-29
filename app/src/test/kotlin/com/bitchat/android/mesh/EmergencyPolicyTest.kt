package com.bitchat.android.mesh

import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.RoutedPacket
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.BinaryProtocol
import com.bitchat.android.protocol.MessageType
import com.bitchat.android.protocol.SpecialRecipients
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.Date
import kotlin.random.Random

class EmergencyPolicyTest {
    private fun packet(sos: Boolean = true, ttl: UByte = 7u) = BitchatPacket(
        type = MessageType.MESSAGE.value, senderID = ByteArray(8) { 2 },
        recipientID = SpecialRecipients.BROADCAST, timestamp = 1000uL,
        payload = (if (sos) EmergencyPolicy.SOS_TEXT else "synthetic text").toByteArray(), ttl = ttl
    )
    private fun message(id: String = "synthetic", peer: String = "2222222222222222") = BitchatMessage(
        id = id, sender = "synthetic", senderPeerID = peer,
        content = EmergencyPolicy.SOS_TEXT, timestamp = Date(1000)
    )

    @Test fun `SOS has literal UTF8 vector and round trips through existing MESSAGE wire format`() {
        val expected = "534f533a20417373697374616e6365207265717565737465642e204e6f206c6f636174696f6e2061747461636865642e"
        assertEquals(expected, EmergencyPolicy.SOS_TEXT.toByteArray().joinToString("") { "%02x".format(it) })
        val original = packet()
        val encoded = checkNotNull(original.toBinaryData(padding = false))
        val decoded = checkNotNull(BinaryProtocol.decode(encoded))
        assertEquals(1u.toUByte(), decoded.version)
        assertEquals(MessageType.MESSAGE.value, decoded.type)
        assertArrayEquals(original.payload, decoded.payload)
        assertArrayEquals(SpecialRecipients.BROADCAST, decoded.recipientID)
        assertEquals(RelayPriority.EMERGENCY, EmergencyPolicy.priority(decoded))
    }

    @Test fun `private encrypted changed text and wrong message types are not classified as public SOS`() {
        assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet().copy(type = MessageType.NOISE_ENCRYPTED.value)))
        assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet().copy(recipientID = ByteArray(8) { 3 })))
        assertEquals(RelayPriority.NORMAL, EmergencyPolicy.priority(packet().copy(payload = "SOS".toByteArray())))
        assertFalse(EmergencyPolicy.isSos(message().copy(isPrivate = true)))
        assertFalse(EmergencyPolicy.isSos(message().copy(isEncrypted = true)))
    }

    private class Fake : PacketRelayManagerDelegate {
        var broadcasts = 0
        var probability = 0.0
        override fun getRegularRelayProbability() = probability
        override fun getNetworkSize() = 1000
        override fun getBroadcastRecipient() = SpecialRecipients.BROADCAST
        override fun broadcastPacket(routed: RoutedPacket) { broadcasts++ }
        override fun sendToPeer(peerID: String, routed: RoutedPacket): Boolean = error("unexpected scored send")
    }

    @Test fun `SOS bypasses all modes low battery and low TTL but never expired TTL`() = runTest {
        RelayMode.values().forEach { mode ->
            val fake = Fake()
            val manager = PacketRelayManager("1111111111111111", Random(42), { mode }, RelayScorer { error("must bypass") })
            manager.delegate = fake
            manager.handlePacketRelay(RoutedPacket(packet(ttl = 2u), "2222222222222222"))
            assertEquals(1, fake.broadcasts)
            manager.handlePacketRelay(RoutedPacket(packet(ttl = 0u), "2222222222222222"))
            assertEquals(1, fake.broadcasts)
            manager.shutdown()
        }
    }

    @Test fun `normal public relays respect injected battery budget and encrypted controls are exempt`() = runTest {
        val fake = Fake()
        val manager = PacketRelayManager("1111111111111111", Random(42), { RelayMode.FLOODING })
        manager.delegate = fake
        manager.handlePacketRelay(RoutedPacket(packet(false), "2222222222222222"))
        assertEquals(0, fake.broadcasts)
        manager.handlePacketRelay(RoutedPacket(packet(false).copy(type = MessageType.NOISE_ENCRYPTED.value), "2222222222222222"))
        assertEquals(1, fake.broadcasts)
        manager.handlePacketRelay(RoutedPacket(packet(false).copy(recipientID = ByteArray(8) { 3 }), "2222222222222222"))
        assertEquals(2, fake.broadcasts)
        fake.probability = 1.0
        manager.handlePacketRelay(RoutedPacket(packet(false), "2222222222222222"))
        assertEquals(3, fake.broadcasts)
        manager.shutdown()
    }

    @Test fun `existing battery bands and charging determine budget without changing radio profiles`() {
        assertEquals(1.0, EmergencyPolicy.regularRelayProbability(PowerManager.BatteryBand.NORMAL, false), 0.0)
        assertEquals(.5, EmergencyPolicy.regularRelayProbability(PowerManager.BatteryBand.LOW, false), 0.0)
        assertEquals(.25, EmergencyPolicy.regularRelayProbability(PowerManager.BatteryBand.CRITICAL, false), 0.0)
        assertEquals(1.0, EmergencyPolicy.regularRelayProbability(PowerManager.BatteryBand.CRITICAL, true), 0.0)
    }

    @Test fun `known low candidate battery penalizes model score and unknown battery stays neutral`() {
        val scorer = ModelRelayScorer()
        val normal = RelayFeatures(5, 12, rssi = -50, myBattery = 80, directNeighbours = 4)
        val score = checkNotNull(scorer.score(normal))
        assertEquals(score * .25, checkNotNull(scorer.score(normal.copy(candidateBattery = 10))), 1e-12)
        assertEquals(score * .5, checkNotNull(scorer.score(normal.copy(candidateBattery = 20))), 1e-12)
        assertEquals(score, checkNotNull(scorer.score(normal.copy(candidateBattery = 80))), 1e-12)
    }

    @Test fun `rescue inbox hides own and duplicate messages and obeys the role toggle`() {
        val own = message("synthetic-own", "1111111111111111")
        val received = message()
        val items = listOf(received, received, own, received.copy(id = "synthetic-private", isPrivate = true))
        assertTrue(EmergencyPolicy.inbox(items, false, "1111111111111111").isEmpty())
        assertEquals(listOf(received), EmergencyPolicy.inbox(items, true, "1111111111111111"))
        assertTrue(EmergencyPolicy.inbox(emptyList(), true, "1111111111111111").isEmpty())
    }

    @Test fun `SOS submission state debounces recovers from failure and resets without retaining messages`() {
        var now = 1000L
        var calls = 0
        val controller = SosSendController { now }
        assertEquals(SosSendController.Result.FAILED, controller.submit { error("synthetic failure") })
        assertEquals(SosSendController.Result.REQUESTED, controller.submit { calls++ })
        assertEquals(SosSendController.Result.COOLDOWN, controller.submit { calls++ })
        assertEquals(1, calls)
        now += 10_000
        assertEquals(SosSendController.Result.REQUESTED, controller.submit { calls++ })
        controller.reset()
        assertEquals(SosSendController.Result.REQUESTED, controller.submit { calls++ })
        assertEquals(3, calls)
    }
}
