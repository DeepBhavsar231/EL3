package com.bitchat.android.emergency

import com.bitchat.android.services.ConversationStorageCipher
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class EmergencyStorageTest {
    @get:Rule val folder = TemporaryFolder()
    private class SyntheticCipher : ConversationStorageCipher {
        var erased = false
        private fun cipher(mode: Int, aad: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
            check(!erased)
            init(mode, SecretKeySpec(ByteArray(32) { 7 }, "AES"), GCMParameterSpec(128, ByteArray(12) { 3 }))
            updateAAD(aad)
        }
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = cipher(Cipher.ENCRYPT_MODE, associatedData).doFinal(plaintext)
        override fun decrypt(envelope: ByteArray, associatedData: ByteArray) = cipher(Cipher.DECRYPT_MODE, associatedData).doFinal(envelope)
        override fun destroyKey() { erased = true }
    }
    @Test fun `encrypted state and bearer token survive storage recreation without plaintext files`() {
        val dir = folder.newFolder("e")
        val cipher = SyntheticCipher()
        val storage = EncryptedEmergencyStorage(dir, cipher)
        storage.write(EmergencySnapshot(incidents = listOf(EmergencyIncident("synthetic-request", EmergencyCategory.OTHER, "Synthetic private details", 1000))))
        storage.writeToken("synthetic-token")
        val raw = dir.listFiles()!!.joinToString { it.readBytes().toString(Charsets.ISO_8859_1) }
        assertFalse(raw.contains("Synthetic private details"))
        assertFalse(raw.contains("synthetic-token"))
        val reopened = EncryptedEmergencyStorage(dir, cipher)
        assertEquals("synthetic-token", reopened.readToken())
        assertEquals("synthetic-request", reopened.read().incidents.single().id)
    }
    @Test fun `corrupt ciphertext fails closed without silent reset`() {
        val dir = folder.newFolder("c")
        val storage = EncryptedEmergencyStorage(dir, SyntheticCipher())
        storage.write(EmergencySnapshot())
        val file = dir.listFiles()!!.single()
        val bytes = file.readBytes()
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        file.writeBytes(bytes)
        try { storage.read(); fail() } catch (_: javax.crypto.AEADBadTagException) { }
        assertTrue(file.exists())
    }
    @Test fun `panic destroys dedicated key and removes local state and token`() {
        val dir = folder.newFolder("p")
        val cipher = SyntheticCipher()
        val storage = EncryptedEmergencyStorage(dir, cipher)
        storage.write(EmergencySnapshot())
        storage.writeToken("synthetic-token")
        storage.clear()
        assertTrue(cipher.erased)
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
