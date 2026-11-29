package com.bitchat.android.mesh

import kotlin.random.Random

enum class RelayMode { FLOODING, RANDOM, OPTIMIZED }

/** Only protocol-independent, permitted inputs; no identity or sensor data. */
data class RelayFeatures(
    val ttl: Int,
    val networkSize: Int,
    val rssi: Int? = null,
    val myBattery: Int? = null,
    val directNeighbours: Int? = null,
    val transport: String = "ble",
    val priority: RelayPriority = RelayPriority.NORMAL,
    val copyCount: Int? = null,
    val candidateBattery: Int? = null,
    val connectionDurationMs: Long? = null,
    val previousSendSuccess: Boolean? = null
)

enum class RelayPriority { NORMAL, HIGH, EMERGENCY }

/** In-memory routing handle; never passed to CSV serialization or a model. */
class RelayTarget(val peerID: String, val features: RelayCandidateFeatures)

/** Fixed feature order shared with the offline exporter. Unknowns use NaN. */
class ModelRelayScorer : RelayScorer {
    override fun score(features: RelayFeatures): Double? {
        if (features.rssi == null || features.rssi !in -127..0 || features.ttl !in 0..7 ||
            features.networkSize < 0 || features.myBattery?.let { it !in 0..100 } == true) return null
        fun number(value: Number?): Double = value?.toDouble() ?: Double.NaN
        val transport = when (features.transport) { "ble" -> 0.0; "wifi_aware" -> 1.0; else -> return null }
        return RelayModel.score(doubleArrayOf(
            number(features.rssi), number(features.myBattery), number(features.directNeighbours),
            features.networkSize.toDouble(), features.ttl.toDouble(), (7 - features.ttl).toDouble(),
            transport, features.priority.ordinal.toDouble(), number(features.copyCount),
            number(features.candidateBattery), number(features.connectionDurationMs),
            features.previousSendSuccess?.let { if (it) 1.0 else 0.0 } ?: Double.NaN
        ))?.times(EmergencyPolicy.candidateBatteryFactor(features.candidateBattery))
    }
}

/** Future local model seam. A missing or failing scorer must preserve flooding. */
fun interface RelayScorer {
    fun score(features: RelayFeatures): Double?
}

/** FLOODING preserves the pre-experiment adaptive policy, including its probability tiers. */
class RelayExperiment(private val random: Random = Random.Default) {
    fun shouldRelay(mode: RelayMode, features: RelayFeatures, scorer: RelayScorer? = null): Boolean {
        if (mode == RelayMode.RANDOM) return random.nextDouble() < 0.5
        // Target selection belongs to PacketRelayManager. This is always the
        // unchanged fallback policy, including in OPTIMIZED mode.
        if (features.ttl >= 4 || features.networkSize <= 10) return true
        val probability = when {
            features.networkSize <= 30 -> 0.85
            features.networkSize <= 50 -> 0.7
            features.networkSize <= 100 -> 0.55
            else -> 0.4
        }
        return random.nextDouble() < probability
    }
}
