package com.bitchat.android.model

import org.junit.Assert.*
import org.junit.Test

class RescueNodeAnnouncementTest {
    private fun announcement(rescue: Boolean) = IdentityAnnouncement.forLocalPeer(
        "synthetic", ByteArray(32) { 1 }, ByteArray(32) { 2 }, rescue)

    @Test fun `rescue role is opt in and base capabilities are preserved`() {
        assertFalse(announcement(false).capabilities!!.contains(PeerCapabilities.RESCUE_NODE))
        assertTrue(announcement(true).capabilities!!.contains(PeerCapabilities.PRIVATE_MEDIA))
        assertTrue(announcement(true).capabilities!!.contains(PeerCapabilities.RESCUE_NODE))
        assertEquals(announcement(false), IdentityAnnouncement.forLocalPeer(
            "synthetic", ByteArray(32) { 1 }, ByteArray(32) { 2 }))
    }

    @Test fun `rescue capability has a literal little endian golden vector`() {
        val encoded = announcement(true).encode()!!
        assertArrayEquals(byteArrayOf(0x05, 0x02, 0x00, 0x09), encoded.takeLast(4).toByteArray())
        assertTrue(IdentityAnnouncement.decode(encoded)!!.capabilities!!.contains(PeerCapabilities.RESCUE_NODE))
    }

    @Test fun `legacy announcement is not a rescue node`() {
        val legacy = IdentityAnnouncement("synthetic", ByteArray(32), ByteArray(32)).encode()!!
        assertNull(IdentityAnnouncement.decode(legacy)!!.capabilities)
    }

    @Test fun `old clients can skip capability tlv without changing mandatory fields`() {
        val encoded = announcement(true).encode()!!
        val legacyView = IdentityAnnouncement.decode(encoded.dropLast(4).toByteArray())!!
        assertEquals("synthetic", legacyView.nickname)
        assertArrayEquals(ByteArray(32) { 1 }, legacyView.noisePublicKey)
        assertArrayEquals(ByteArray(32) { 2 }, legacyView.signingPublicKey)
        assertNull(legacyView.capabilities)
    }
}
