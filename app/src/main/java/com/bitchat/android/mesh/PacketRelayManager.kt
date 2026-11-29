package com.bitchat.android.mesh
import com.bitchat.android.protocol.MessageType

import android.util.Log
import com.bitchat.android.model.RoutedPacket
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.util.toHexString
import kotlinx.coroutines.*
import kotlin.random.Random

/**
 * Centralized packet relay management
 * 
 * This class handles all relay decisions and logic for bitchat packets.
 * All packets that aren't specifically addressed to us get processed here.
 */
class PacketRelayManager(
    private val myPeerID: String,
    random: Random = Random.Default,
    private val relayMode: () -> RelayMode = {
        if (com.bitchat.android.mesh.experiment.Phase1Hooks.enabled.value)
            com.bitchat.android.mesh.experiment.Phase1Hooks.mode.value else RelayMode.FLOODING
    },
    private val scorer: RelayScorer? = com.bitchat.android.mesh.experiment.Phase1Hooks.relayScorer(),
    private val topK: () -> Int = { com.bitchat.android.mesh.experiment.Phase1Hooks.topK.value }
) {
    private val relayRandom = random
    private val experiment = RelayExperiment(random)
    private val debugManager by lazy { try { com.bitchat.android.ui.debug.DebugSettingsManager.getInstance() } catch (e: Exception) { null } }
    
    companion object {
        private const val TAG = "PacketRelayManager"
    }
    
    private fun isRelayEnabled(): Boolean = try {
        com.bitchat.android.ui.debug.DebugSettingsManager.getInstance().packetRelayEnabled.value
    } catch (_: Exception) { true }

    // Logging moved to BluetoothPacketBroadcaster per actual transmission target
    
    // Delegate for callbacks
    var delegate: PacketRelayManagerDelegate? = null
    
    // Coroutines
    private val relayScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    /**
     * Main entry point for relay decisions
     * Only packets that aren't specifically addressed to us should be passed here
     */
    suspend fun handlePacketRelay(routed: RoutedPacket) {
        val packet = routed.packet
        val peerID = routed.peerID ?: "unknown"
        
        Log.d(TAG, "Evaluating relay for packet type ${packet.type} from ${peerID} (TTL: ${packet.ttl})")
        
        // Double-check this packet isn't addressed to us
        if (isPacketAddressedToMe(packet)) {
            Log.d(TAG, "Packet addressed to us, skipping relay")
            return
        }
        
        // Skip our own packets
        if (peerID == myPeerID) {
            Log.d(TAG, "Packet from ourselves, skipping relay")
            return
        }
        
        // Check TTL and decrement
        if (packet.ttl == 0u.toUByte()) {
            Log.d(TAG, "TTL expired, not relaying packet")
            return
        }
        
        // Decrement TTL by 1
        val networkSize = delegate?.getNetworkSize() ?: 1
        val decrementedTtl = (packet.ttl - 1u).toUByte()
        val voiceTtl = if (
            MessageType.fromValue(packet.type) == MessageType.VOICE_FRAME && networkSize > 6
        ) minOf(decrementedTtl, 5u.toUByte()) else decrementedTtl
        val relayPacket = packet.copy(ttl = voiceTtl)
        Log.d(TAG, "Decremented TTL from ${packet.ttl} to ${relayPacket.ttl}")
        if (MessageType.fromValue(packet.type) == MessageType.VOICE_FRAME) {
            delay(Random.nextLong(8L, 26L))
        }

        if (!isRelayEnabled()) return
        val mode = relayMode()
        if (relayPacket.route?.let { it.map { hop -> hop.toHexString() }.toSet().size < it.size } == true) return
        val priority = if (EmergencyPolicy.priority(packet) == RelayPriority.EMERGENCY) RelayPriority.EMERGENCY
            else try { delegate?.getRelayPriority(packet) ?: RelayPriority.NORMAL }
            catch (_: Exception) { RelayPriority.EMERGENCY }
        // Priority is local metadata only; no encrypted payload inspection or new wire flag.
        if (priority != RelayPriority.NORMAL) {
            relayPacket(RoutedPacket(relayPacket, peerID, routed.relayAddress), "PRIORITY_FLOOD", priority)
            return
        }
        // Private encrypted/control traffic cannot be classified safely here; never battery-throttle it.
        if (packet.type == MessageType.MESSAGE.value &&
            (packet.recipientID == null || packet.recipientID.contentEquals(com.bitchat.android.protocol.SpecialRecipients.BROADCAST))) {
            val probability = try { delegate?.getRegularRelayProbability() ?: 1.0 } catch (_: Exception) { 1.0 }
            if (probability.isFinite() && probability in 0.0..1.0 && probability < 1.0 && relayRandom.nextDouble() >= probability) {
                com.bitchat.android.mesh.experiment.Phase1Hooks.recordDecision(relayPacket, "LOW_BATTERY_SKIP")
                return
            }
        }
        if (mode == RelayMode.RANDOM && !shouldRelayPacket(relayPacket, mode)) {
            com.bitchat.android.mesh.experiment.Phase1Hooks.recordDecision(relayPacket, "RANDOM_SKIP")
            return
        }
        
        // Source-based routing: if route is set and includes us, try targeted next-hop forwarding
        val route = relayPacket.route
        if (!route.isNullOrEmpty()) {
            // Check for duplicate hops to prevent routing loops
            if (route.map { it.toHexString() }.toSet().size < route.size) {
                Log.w(TAG, "Packet with duplicate hops dropped")
                return
            }
            val myIdBytes = hexStringToPeerBytes(myPeerID)
            val index = route.indexOfFirst { it.contentEquals(myIdBytes) }
            if (index >= 0) {
                val nextHopIdHex: String? = run {
                    val nextIndex = index + 1
                    if (nextIndex < route.size) {
                        route[nextIndex].toHexString()
                    } else {
                        // We are the last intermediate; try final recipient as next hop
                        relayPacket.recipientID?.toHexString()
                    }
                }
                if (nextHopIdHex != null) {
                    val success = try { delegate?.sendToPeer(nextHopIdHex, RoutedPacket(relayPacket, peerID, routed.relayAddress)) } catch (_: Exception) { false } ?: false
                    if (success) {
                        recordCandidates(relayPacket)
                        com.bitchat.android.mesh.experiment.Phase1Hooks.record(
                            RelayEvent.RELAY, relayPacket, "SOURCE_ROUTE", networkSize = networkSize
                        )
                        Log.i(TAG, "📦 Source-route relay: ${peerID.take(8)} -> ${nextHopIdHex.take(8)} (type ${'$'}{packet.type}, TTL ${'$'}{relayPacket.ttl})")
                        return
                    } else {
                        Log.w(TAG, "Source-route next hop ${nextHopIdHex.take(8)} not directly connected; falling back to broadcast")
                    }
                }
            }
        }

        // Apply relay logic based on packet type and debug switch
        val routedRelay = RoutedPacket(relayPacket, peerID, routed.relayAddress)
        // Never rewrite a signed source route, even when its next hop failed.
        val outcome = if (mode == RelayMode.OPTIMIZED && route.isNullOrEmpty()) {
            val fallback = tryOptimized(routedRelay, networkSize, priority)
            if (fallback == null) return
            fallback
        } else if (mode == RelayMode.OPTIMIZED) "FALLBACK_SOURCE_ROUTE" else "FLOOD"
        val shouldRelay = mode == RelayMode.RANDOM || shouldRelayPacket(relayPacket, mode)
        if (shouldRelay) {
            relayPacket(routedRelay, outcome, priority)
        } else {
            com.bitchat.android.mesh.experiment.Phase1Hooks.recordDecision(relayPacket, "FALLBACK_POLICY_SKIP")
            Log.d(TAG, "Relay decision: NOT relaying packet type ${packet.type}")
        }
    }

    /** Null means targeted forwarding succeeded; otherwise return the fallback reason. */
    private fun tryOptimized(routed: RoutedPacket, networkSize: Int, priority: RelayPriority): String? {
        if (MessageType.fromValue(routed.packet.type) !in setOf(MessageType.MESSAGE, MessageType.NOISE_ENCRYPTED))
            return "FALLBACK_CONTROL_OR_FRAGMENT"
        if (networkSize <= 3) return "FALLBACK_TINY_NETWORK"
        val model = scorer ?: return "FALLBACK_MODEL_MISSING"
        try {
            val candidates = delegate?.getRelayTargets(routed).orEmpty()
                .filter { it.peerID != myPeerID && it.peerID != routed.peerID }
                .distinctBy { it.peerID }
            if (candidates.isEmpty()) return "FALLBACK_NO_CANDIDATES"
            val k = topK().coerceIn(1, 8)
            val battery = delegate?.getLocalBattery()
            val neighbours = delegate?.getDirectNeighbourCount()
            val ranked = candidates.map { target ->
                val features = target.features
                val score = model.score(RelayFeatures(
                    routed.packet.ttl.toInt(), networkSize, features.rssi, battery, neighbours,
                    priority = priority, candidateBattery = features.battery,
                    connectionDurationMs = features.connectionDurationMs,
                    previousSendSuccess = features.previousSendSuccess
                ))
                if (score == null || !score.isFinite() || score !in 0.0..1.0)
                    return "FALLBACK_INVALID_SCORE"
                target to score
            }.sortedByDescending { it.second }
            val recipient = routed.packet.recipientID?.toHexString()
            // If the final recipient is directly connected, do not detour via a ranked relay.
            val direct = ranked.firstOrNull { it.first.peerID == recipient }
            val selected = if (direct != null) listOf(direct) else ranked.take(k)
            var failed = false
            selected.forEach { (target, _) ->
                val accepted = try { delegate?.sendToPeer(target.peerID, routed) == true }
                    catch (_: Exception) { false }
                if (!accepted) failed = true
            }
            if (failed) return "FALLBACK_TARGET_SEND"
            recordCandidates(routed.packet, priority)
            val score = selected.maxOf { it.second }
            com.bitchat.android.mesh.experiment.Phase1Hooks.record(
                RelayEvent.RELAY, routed.packet, "SCORED_TOP_K", networkSize = networkSize,
                priority = priority.name.lowercase()
            )
            com.bitchat.android.mesh.experiment.Phase1Hooks.recordDecision(
                routed.packet, "SCORED_TOP_K", score, selected.size
            )
            return null
        } catch (_: Exception) { return "FALLBACK_MODEL_ERROR" }
    }
    
    /**
     * Check if a packet is specifically addressed to us
     */
    internal fun isPacketAddressedToMe(packet: BitchatPacket): Boolean {
        val recipientID = packet.recipientID
        
        // No recipient means broadcast (not addressed to us specifically)
        if (recipientID == null) {
            return false
        }
        
        // Check if it's a broadcast recipient
        val broadcastRecipient = delegate?.getBroadcastRecipient()
        if (broadcastRecipient != null && recipientID.contentEquals(broadcastRecipient)) {
            return false
        }
        
        // Check if recipient matches our peer ID
        val recipientIDString = recipientID.toHexString()
        return recipientIDString == myPeerID
    }
    
    /**
     * Determine if we should relay this packet based on type and network conditions
     */
    private fun shouldRelayPacket(packet: BitchatPacket, mode: RelayMode): Boolean =
        experiment.shouldRelay(
            mode, RelayFeatures(packet.ttl.toInt(), delegate?.getNetworkSize() ?: 1), scorer
        )

    /**
     * Actually broadcast the packet for relay
     */
    private fun relayPacket(routed: RoutedPacket, outcome: String = "FLOOD", priority: RelayPriority = RelayPriority.NORMAL) {
        recordCandidates(routed.packet, priority)
        com.bitchat.android.mesh.experiment.Phase1Hooks.record(
            RelayEvent.RELAY, routed.packet, outcome, networkSize = delegate?.getNetworkSize(),
            priority = priority.name.lowercase()
        )
        com.bitchat.android.mesh.experiment.Phase1Hooks.recordDecision(routed.packet, outcome)
        Log.d(TAG, "🔄 Relaying packet type ${routed.packet.type} with TTL ${routed.packet.ttl}")
        delegate?.broadcastPacket(routed)
    }

    private fun recordCandidates(packet: BitchatPacket, priority: RelayPriority = RelayPriority.NORMAL) {
        if (!com.bitchat.android.mesh.experiment.Phase1Hooks.enabled.value) return
        try {
            com.bitchat.android.mesh.experiment.Phase1Hooks.recordCandidates(
                packet, delegate?.getNetworkSize(), delegate?.getRelayCandidates().orEmpty(), priority.name.lowercase()
            )
        } catch (_: Exception) { /* Optional evidence cannot interrupt routing. */ }
    }
    
    /**
     * Get debug information
     */
    fun getDebugInfo(): String {
        return buildString {
            appendLine("=== Packet Relay Manager Debug Info ===")
            appendLine("Relay Scope Active: ${relayScope.isActive}")
            appendLine("My Peer ID: ${myPeerID}")
            appendLine("Network Size: ${delegate?.getNetworkSize() ?: "unknown"}")
        }
    }
    
    /**
     * Shutdown the relay manager
     */
    fun shutdown() {
        Log.d(TAG, "Shutting down PacketRelayManager")
        relayScope.cancel()
    }
}

/**
 * Delegate interface for packet relay manager callbacks
 */
interface PacketRelayManagerDelegate {
    fun getRegularRelayProbability(): Double? = 1.0
    fun getRelayTargets(routed: RoutedPacket): List<RelayTarget> = emptyList()
    fun getLocalBattery(): Int? = null
    fun getDirectNeighbourCount(): Int? = null
    fun getRelayPriority(packet: BitchatPacket): RelayPriority = EmergencyPolicy.priority(packet)
    fun getRelayCandidates(): List<RelayCandidateFeatures> = emptyList()
    // Network information
    fun getNetworkSize(): Int
    fun getBroadcastRecipient(): ByteArray
    
    // Packet operations
    fun broadcastPacket(routed: RoutedPacket)
    fun sendToPeer(peerID: String, routed: RoutedPacket): Boolean
}

private fun hexStringToPeerBytes(hex: String): ByteArray {
    val result = ByteArray(8)
    var idx = 0
    var out = 0
    while (idx + 1 < hex.length && out < 8) {
        val b = hex.substring(idx, idx + 2).toIntOrNull(16)?.toByte() ?: 0
        result[out++] = b
        idx += 2
    }
    return result
}
