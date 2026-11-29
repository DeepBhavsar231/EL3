package com.bitchat.android.mesh

import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.MessageType
import com.bitchat.android.protocol.SpecialRecipients

/** Visible text inside an existing signed MESSAGE; no new wire flag or payload schema. */
object EmergencyPolicy {
    const val SOS_TEXT = "SOS: Assistance requested. No location attached."
    private val sosBytes = SOS_TEXT.toByteArray(Charsets.UTF_8)
    fun priority(packet: BitchatPacket): RelayPriority = if (
        packet.type == MessageType.MESSAGE.value &&
        (packet.recipientID == null || packet.recipientID.contentEquals(SpecialRecipients.BROADCAST)) &&
        (packet.payload.contentEquals(sosBytes) || (packet.payload.size <= 2048 &&
            EmergencySosCodec.decode(packet.payload.toString(Charsets.UTF_8)) != null))
    ) RelayPriority.EMERGENCY else RelayPriority.NORMAL
    fun isSos(message: BitchatMessage): Boolean = message.type == BitchatMessageType.Message &&
        !message.isPrivate && !message.isEncrypted && message.channel == null &&
        (message.content == SOS_TEXT || EmergencySosCodec.decode(message.content) != null)
    /** A filtered view of already admitted messages, never a second persistence store. */
    fun inbox(messages: List<BitchatMessage>, rescue: Boolean, myPeerID: String): List<BitchatMessage> =
        if (!rescue) emptyList() else messages.asSequence()
            .filter { isSos(it) && it.senderPeerID != myPeerID }
            .distinctBy { it.senderPeerID to (EmergencySosCodec.decode(it.content)?.id ?: it.id) }
            .sortedByDescending { it.timestamp.time }.take(100).toList()
    fun regularRelayProbability(band: PowerManager.BatteryBand, charging: Boolean): Double = when {
        charging -> 1.0
        band == PowerManager.BatteryBand.CRITICAL -> .25
        band == PowerManager.BatteryBand.LOW -> .5
        else -> 1.0
    }
    fun candidateBatteryFactor(percent: Int?): Double = when {
        percent == null || percent !in 0..100 -> 1.0
        percent <= 10 -> .25
        percent <= 20 -> .5
        else -> 1.0
    }
}

/** One-tap request state; injectable clock, no user content retained. */
class SosSendController(private val clock: () -> Long) {
    enum class Result { REQUESTED, COOLDOWN, FAILED }
    private var lastRequest: Long? = null
    @Synchronized fun submit(send: () -> Unit): Result {
        val now = clock()
        if (lastRequest?.let { now - it < 10_000 } == true) return Result.COOLDOWN
        return try { send(); lastRequest = now; Result.REQUESTED }
        catch (_: Exception) { Result.FAILED }
    }
    @Synchronized fun reset() { lastRequest = null }
}
