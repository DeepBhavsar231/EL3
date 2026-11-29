package com.bitchat.android.mesh

import com.bitchat.android.model.RoutedPacket
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.MessageType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Entirely synthetic peers and traffic; no radio, context, sleeps or network. */
class OptimizedRelayTest {
    private val local = "1111111111111111"
    private val origin = "2222222222222222"
    private fun bytes(id: String) = id.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun packet(ttl: UByte = 6u, type: MessageType = MessageType.MESSAGE) = RoutedPacket(
        BitchatPacket(type = type.value, senderID = bytes(origin), recipientID = null,
            timestamp = 1000uL, payload = byteArrayOf(1, 2), ttl = ttl), origin
    )
    private class Fake : PacketRelayManagerDelegate {
        var size = 12
        var priority = RelayPriority.NORMAL
        var accept = true
        var targets = (3..7).map { RelayTarget(it.toString().repeat(16), RelayCandidateFeatures(rssi = -90 + it * 5)) }
        val targeted = mutableListOf<Pair<String, RoutedPacket>>()
        val broadcasts = mutableListOf<RoutedPacket>()
        override fun getRelayTargets(routed: RoutedPacket) = targets
        override fun getLocalBattery() = 80
        override fun getDirectNeighbourCount() = 5
        override fun getRelayPriority(packet: BitchatPacket) = priority
        override fun getNetworkSize() = size
        override fun getBroadcastRecipient() = ByteArray(8)
        override fun broadcastPacket(routed: RoutedPacket) { broadcasts.add(routed) }
        override fun sendToPeer(peerID: String, routed: RoutedPacket): Boolean {
            targeted.add(peerID to routed)
            return accept
        }
    }
    private val ranking = RelayScorer { (checkNotNull(it.rssi) + 127) / 127.0 }
    private fun manager(fake: Fake, model: RelayScorer? = ranking, k: Int = 2) =
        PacketRelayManager(local, Random(42), { RelayMode.OPTIMIZED }, model, { k }).also { it.delegate = fake }

    @Test fun `successful optimization sends only top K once with decremented TTL and unchanged bytes`() = runTest {
        for (k in 1..3) {
            val fake = Fake()
            val manager = manager(fake, k = k)
            val input = packet()
            manager.handlePacketRelay(input)
            assertEquals(k, fake.targeted.size)
            assertEquals(fake.targets.reversed().take(k).map { it.peerID }, fake.targeted.map { it.first })
            assertTrue(fake.broadcasts.isEmpty())
            fake.targeted.forEach { (_, routed) ->
                assertEquals(5u.toUByte(), routed.packet.ttl)
                assertArrayEquals(input.packet.payload, routed.packet.payload)
                assertArrayEquals(input.packet.senderID, routed.packet.senderID)
                assertEquals(input.packet.timestamp, routed.packet.timestamp)
            }
            manager.shutdown()
        }
    }

    @Test fun `null throwing NaN infinity and out of range scorers fall back to flooding`() = runTest {
        listOf(null, RelayScorer { null }, RelayScorer { error("synthetic failure") },
            RelayScorer { Double.NaN }, RelayScorer { Double.POSITIVE_INFINITY }, RelayScorer { -1.0 }).forEach { scorer ->
            val fake = Fake()
            val manager = manager(fake, scorer)
            manager.handlePacketRelay(packet())
            assertEquals(1, fake.broadcasts.size)
            assertTrue(fake.targeted.isEmpty())
            manager.shutdown()
        }
    }

    @Test fun `tiny networks and absent candidates use flooding`() = runTest {
        listOf(Fake().also { it.size = 3 }, Fake().also { it.targets = emptyList() }).forEach { fake ->
            val manager = manager(fake)
            manager.handlePacketRelay(packet())
            assertEquals(1, fake.broadcasts.size)
            assertTrue(fake.targeted.isEmpty())
            manager.shutdown()
        }
    }

    @Test fun `high and emergency priority always flood even at low TTL`() = runTest {
        listOf(RelayPriority.HIGH, RelayPriority.EMERGENCY).forEach { priority ->
            val fake = Fake().also { it.size = 1000; it.priority = priority }
            val manager = manager(fake, RelayScorer { error("must not score") })
            manager.handlePacketRelay(packet(ttl = 2u))
            assertEquals(1, fake.broadcasts.size)
            assertTrue(fake.targeted.isEmpty())
            manager.shutdown()
        }
    }

    @Test fun `failed sends fall back rather than silently losing a packet`() = runTest {
        val fake = Fake().also { it.accept = false }
        val manager = manager(fake)
        manager.handlePacketRelay(packet())
        assertEquals(2, fake.targeted.size)
        assertEquals(1, fake.broadcasts.size)
        manager.shutdown()
    }

    @Test fun `source route is preserved ahead of optimizer and failure falls back`() = runTest {
        for (accept in listOf(true, false)) {
            val fake = Fake().also { it.accept = accept }
            val manager = manager(fake)
            val input = packet().let { it.copy(packet = it.packet.copy(route = listOf(bytes(local), bytes("3333333333333333")))) }
            manager.handlePacketRelay(input)
            assertEquals(listOf("3333333333333333"), fake.targeted.map { it.first })
            assertEquals(if (accept) 0 else 1, fake.broadcasts.size)
            assertEquals(2, fake.targeted.single().second.packet.route!!.size)
            manager.shutdown()
        }
    }

    @Test fun `deduplicate peers exclude self origin and prefer connected final recipient`() = runTest {
        val fake = Fake()
        fake.targets = fake.targets + fake.targets + RelayTarget(local, RelayCandidateFeatures(-10)) + RelayTarget(origin, RelayCandidateFeatures(-10))
        val manager = manager(fake, k = 8)
        manager.handlePacketRelay(packet())
        assertEquals(5, fake.targeted.size)
        assertEquals(5, fake.targeted.map { it.first }.distinct().size)
        fake.targeted.clear()
        val recipient = "3333333333333333"
        manager.handlePacketRelay(packet().let { it.copy(packet = it.packet.copy(recipientID = bytes(recipient))) })
        assertEquals(listOf(recipient), fake.targeted.map { it.first })
        manager.shutdown()
    }

    @Test fun `expired local and control packets never use scored targets`() = runTest {
        val fake = Fake()
        val manager = manager(fake)
        manager.handlePacketRelay(packet(ttl = 0u))
        manager.handlePacketRelay(packet().let { it.copy(packet = it.packet.copy(recipientID = bytes(local))) })
        assertTrue(fake.targeted.isEmpty())
        assertTrue(fake.broadcasts.isEmpty())
        manager.handlePacketRelay(packet(type = MessageType.ANNOUNCE))
        assertTrue(fake.targeted.isEmpty())
        assertEquals(1, fake.broadcasts.size)
        manager.shutdown()
    }

    @Test fun `one unavailable candidate feature fails over before any targeted send`() = runTest {
        val fake = Fake()
        fake.targets = fake.targets + RelayTarget("8888888888888888", RelayCandidateFeatures())
        val manager = manager(fake, ModelRelayScorer())
        manager.handlePacketRelay(packet())
        assertEquals(1, fake.broadcasts.size)
        assertTrue(fake.targeted.isEmpty())
        manager.shutdown()
    }

    @Test fun `high priority cannot bypass malformed source route rejection`() = runTest {
        val fake = Fake().also { it.priority = RelayPriority.EMERGENCY }
        val manager = manager(fake)
        manager.handlePacketRelay(packet().let {
            it.copy(packet = it.packet.copy(route = listOf(bytes(local), bytes(local))))
        })
        assertTrue(fake.targeted.isEmpty())
        assertTrue(fake.broadcasts.isEmpty())
        manager.shutdown()
    }
}
