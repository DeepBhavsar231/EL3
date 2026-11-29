package com.bitchat.android.mesh

import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.MessageType
import org.junit.Assert.*
import org.junit.Test

class RelayEventLoggerTest {
    private fun entry(event: RelayEvent, tag: String = "synthetic-message") =
        RelayEventLogger.Entry(event, tag, 1000uL, 5, rssi = -60, battery = 80,
            neighbours = 2, networkSize = 3, outcome = "SYNTHETIC", observedAt = 1250)

    @Test fun `all events have the documented header column count and fields`() {
        val lines = mutableListOf<String>()
        val logger = RelayEventLogger({ lines.add(it) }, { false })
        RelayEvent.values().forEach { logger.log(entry(it)) }
        assertEquals(RelayEventLogger.HEADER + "\n", lines.first())
        assertEquals(6, lines.size)
        lines.drop(1).forEachIndexed { i, line ->
            val fields = line.trimEnd('\n').split(',')
            assertEquals(15, fields.size)
            assertEquals(RelayEvent.values()[i].name, fields[1])
            assertEquals(listOf("-60", "80", "2", "3", "5", "2"), fields.subList(3, 9))
            assertEquals(if (i == 4) "250" else "", fields[9])
            assertEquals(listOf("ble", "FLOODING", "1000", "normal"), fields.subList(11, 15))
        }
    }

    @Test fun `commas and line breaks cannot create extra cells or rows`() {
        val lines = mutableListOf<String>()
        RelayEventLogger({ lines.add(it) }, { true }).log(entry(RelayEvent.RX).copy(outcome = "a,b\r\nc"))
        assertEquals(1, lines.size)
        assertEquals(15, lines.single().trimEnd('\n').split(',').size)
        assertTrue(lines.single().contains("a;b  c"))
        assertEquals(1, lines.single().count { it == '\n' })
    }

    @Test fun `reopening a nonempty file never writes another header`() {
        var content = ""
        repeat(2) {
            RelayEventLogger({ content += it }, { content.isNotEmpty() }).log(entry(RelayEvent.RX))
        }
        assertEquals(1, content.lines().count { it == RelayEventLogger.HEADER })
    }

    @Test fun `public and private origination are once per logical message`() {
        val lines = mutableListOf<String>()
        val logger = RelayEventLogger({ lines.add(it) }, { true })
        repeat(3) {
            logger.log(entry(RelayEvent.SENT, "synthetic-public"))
            logger.log(entry(RelayEvent.SENT, "synthetic-encrypted-$it").copy(originKey = "synthetic-private"))
        }
        assertEquals(2, lines.size)
    }

    @Test fun `duplicate delivery is suppressed but duplicate ingress remains visible`() {
        val lines = mutableListOf<String>()
        val logger = RelayEventLogger({ lines.add(it) }, { true })
        repeat(2) { logger.log(entry(RelayEvent.RX)); logger.log(entry(RelayEvent.DELIVERED)) }
        assertEquals(3, lines.size)
    }

    @Test fun `future and overflowing sender times have no fabricated delivery time`() {
        val lines = mutableListOf<String>()
        val logger = RelayEventLogger({ lines.add(it) }, { true })
        logger.log(entry(RelayEvent.DELIVERED).copy(senderTimestamp = 2000uL))
        logger.log(entry(RelayEvent.DELIVERED, "synthetic-overflow").copy(senderTimestamp = ULong.MAX_VALUE))
        lines.forEach { assertEquals("", it.split(',')[9]) }
    }

    @Test fun `disk failure never escapes and does not mark sent as recorded`() {
        var fail = true
        val lines = mutableListOf<String>()
        val logger = RelayEventLogger({ if (fail) error("synthetic failure") else lines.add(it) }, { true })
        logger.log(entry(RelayEvent.SENT))
        fail = false
        logger.log(entry(RelayEvent.SENT))
        assertEquals(1, lines.size)
    }

    @Test fun `packet correlation ignores routing metadata but changes with payload`() {
        val packet = BitchatPacket(type = MessageType.MESSAGE.value, senderID = ByteArray(8),
            timestamp = 1000uL, payload = byteArrayOf(1, 2), ttl = 7u)
        val tag = RelayEventLogger.packetTag(packet)
        assertEquals(tag, RelayEventLogger.packetTag(packet.copy(ttl = 6u, senderID = ByteArray(8) { 1 })))
        assertNotEquals(tag, RelayEventLogger.packetTag(packet.copy(payload = byteArrayOf(3))))
        assertTrue(tag.matches(Regex("[0-9a-f]{64}")))
    }

    @Test fun `unknown feature cells remain empty`() {
        val lines = mutableListOf<String>()
        RelayEventLogger({ lines.add(it) }, { true }).log(
            RelayEventLogger.Entry(RelayEvent.TX, "synthetic", 1000uL, 7))
        assertEquals(listOf("", "", "", ""), lines.single().split(',').subList(3, 7))
    }
}
