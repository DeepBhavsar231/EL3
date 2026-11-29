package com.bitchat.android.emergency

import android.content.Context
import android.util.AtomicFile
import com.bitchat.android.services.AndroidConversationStorageCipher
import com.bitchat.android.services.ConversationStorageCipher
import com.google.gson.Gson
import java.io.File

internal interface EmergencyStorage {
    fun read(): EmergencySnapshot
    fun write(snapshot: EmergencySnapshot)
    fun readToken(): String?
    fun writeToken(token: String?)
    fun clear()
}

/** Reuses the existing Keystore AES-GCM envelope; no credentials or plaintext JSON on disk. */
internal class EncryptedEmergencyStorage(
    directory: File,
    private val cipher: ConversationStorageCipher = AndroidConversationStorageCipher("relayaid_emergency_storage_v1")
) : EmergencyStorage {
    constructor(context: Context) : this(context.noBackupFilesDir)
    private val data = AtomicFile(File(directory, "emergency-state.bin"))
    private val token = AtomicFile(File(directory, "emergency-token.bin"))
    private val gson = Gson()

    private fun read(file: AtomicFile, identity: String): ByteArray? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        return cipher.decrypt(file.openRead().use { it.readBytes() }, identity.toByteArray())
    }
    private fun write(file: AtomicFile, identity: String, bytes: ByteArray) {
        val encrypted = cipher.encrypt(bytes, identity.toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }
    override fun read(): EmergencySnapshot = read(data, "emergency-state-v1")?.let {
        gson.fromJson(it.toString(Charsets.UTF_8), EmergencySnapshot::class.java).also { snapshot ->
            require(snapshot.schema == 1)
            require(snapshot.incidents.size <= 1000 && snapshot.resources.size <= 1000)
            snapshot.resources.forEach(EmergencyRules::validateResource)
        }
    } ?: EmergencySnapshot()
    override fun write(snapshot: EmergencySnapshot) =
        write(data, "emergency-state-v1", gson.toJson(snapshot).toByteArray())
    override fun readToken(): String? = read(token, "emergency-token-v1")?.toString(Charsets.UTF_8)
    override fun writeToken(token: String?) {
        if (token == null) this.token.delete()
        else write(this.token, "emergency-token-v1", token.toByteArray())
    }
    override fun clear() {
        cipher.destroyKey()
        data.delete()
        token.delete()
    }
}
