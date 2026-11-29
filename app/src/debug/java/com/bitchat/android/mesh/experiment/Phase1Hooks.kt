package com.bitchat.android.mesh.experiment

import android.content.Context
import android.os.BatteryManager
import com.bitchat.android.mesh.RelayEvent
import com.bitchat.android.mesh.RelayEventLogger
import com.bitchat.android.mesh.RelayMode
import com.bitchat.android.mesh.RelayCandidateFeatures
import com.bitchat.android.mesh.RelayCandidateLogger
import com.bitchat.android.mesh.RelayDecisionLogger
import com.bitchat.android.mesh.RelayModel
import com.bitchat.android.mesh.RelayScorer
import com.bitchat.android.mesh.ModelRelayScorer
import com.bitchat.android.protocol.BitchatPacket
import com.bitchat.android.protocol.MessageType
import com.bitchat.android.wifiaware.WifiAwareController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** Phone debug build adapter. Release/watch compile the inert variant instead. */
object Phase1Hooks {
    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()
    private val _mode = MutableStateFlow(RelayMode.FLOODING)
    val mode = _mode.asStateFlow()
    private val _topK = MutableStateFlow(2)
    val topK = _topK.asStateFlow()
    @Volatile private var sampledBattery: Int? = null
    fun localBattery(): Int? = sampledBattery
    fun relayScorer(): RelayScorer? = ModelRelayScorer()
    fun setTopK(value: Int) { _topK.value = value.coerceIn(1, 8) }
    val rescueNode = com.bitchat.android.mesh.RescueNodeSettings.enabled
    private var context: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val queue = Channel<Any>(4096)
    val droppedEvents = AtomicLong()
    @Volatile private var sink: RelayEventLogger? = null

    @Synchronized
    fun initialize(context: Context) {
        val shouldStartWriter = this.context == null
        this.context = context.applicationContext
        com.bitchat.android.mesh.RescueNodeSettings.initialize(context)
        // Robolectric creates a fresh application context for each test. Refresh the
        // preference context above, while keeping the single long-lived writer in app use.
        if (!shouldStartWriter) return
        scope.launch {
            try {
                // I/O occurs only here. Storage failure is reflected by a dropped-evidence counter.
                val file = File(context.filesDir, RelayEventLogger.FILE_NAME)
                sink = RelayEventLogger(
                    append = { line ->
                        try { file.appendText(line, Charsets.UTF_8) }
                        catch (e: Exception) { droppedEvents.incrementAndGet(); throw e }
                    },
                    hasContent = { file.exists() && file.length() > 0 }
                )
                val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                val candidateFile = File(context.filesDir, RelayCandidateLogger.FILE_NAME)
                val candidateSink = RelayCandidateLogger(
                    append = { line ->
                        try { candidateFile.appendText(line, Charsets.UTF_8) }
                        catch (e: Exception) { droppedEvents.incrementAndGet(); throw e }
                    },
                    hasContent = { candidateFile.exists() && candidateFile.length() > 0 }
                )
                val decisionFile = File(context.filesDir, RelayDecisionLogger.FILE_NAME)
                val decisionSink = RelayDecisionLogger(
                    append = { line ->
                        try { decisionFile.appendText(line, Charsets.UTF_8) }
                        catch (e: Exception) { droppedEvents.incrementAndGet(); throw e }
                    },
                    hasContent = { decisionFile.exists() && decisionFile.length() > 0 }
                )
                for (entry in queue) {
                    val battery = try {
                        batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                            ?.takeIf { it in 0..100 }
                    } catch (_: Exception) { null }
                    sampledBattery = battery
                    when (entry) {
                        is RelayEventLogger.Entry -> sink?.log(entry.copy(battery = battery))
                        is RelayCandidateLogger.Decision -> candidateSink.log(entry.copy(myBattery = battery))
                        is RelayDecisionLogger.Entry -> decisionSink.log(entry)
                    }
                }
            } catch (_: Exception) { droppedEvents.incrementAndGet() }
        }
    }

    fun setEnabled(value: Boolean) {
        // Set the gate before stopping Aware so restart callbacks cannot bypass it.
        _enabled.value = value
        scope.launch {
            try {
                if (enabled.value) WifiAwareController.stop() else WifiAwareController.startIfPossible()
            } catch (_: Exception) { }
        }
    }

    fun setMode(value: RelayMode) { _mode.value = value }

    fun recordDecision(packet: BitchatPacket, outcome: String, score: Double? = null, selectedCount: Int? = null) {
        if (!enabled.value || !isExperimentData(packet)) return
        try {
            val entry = RelayDecisionLogger.Entry(System.currentTimeMillis(), RelayEventLogger.packetTag(packet),
                mode.value, outcome, score, selectedCount, RelayModel.VERSION)
            if (queue.trySend(entry).isFailure) droppedEvents.incrementAndGet()
        } catch (_: Exception) { droppedEvents.incrementAndGet() }
    }

    fun recordCandidates(packet: BitchatPacket, networkSize: Int?, candidates: List<RelayCandidateFeatures>, priority: String = "normal") {
        if (!enabled.value || !isExperimentData(packet)) return
        try {
            val decision = RelayCandidateLogger.Decision(
                System.currentTimeMillis(), RelayEventLogger.packetTag(packet),
                java.util.UUID.randomUUID().toString(), mode.value, packet.ttl.toInt(),
                networkSize, candidates.toList(), priority = priority
            )
            if (queue.trySend(decision).isFailure) droppedEvents.incrementAndGet()
        } catch (_: Exception) { droppedEvents.incrementAndGet() }
    }

    private fun isExperimentData(packet: BitchatPacket): Boolean =
        MessageType.fromValue(packet.type) in setOf(
            MessageType.MESSAGE, MessageType.NOISE_ENCRYPTED, MessageType.FILE_TRANSFER,
            MessageType.FRAGMENT, MessageType.VOICE_FRAME
        )

    fun setRescueNode(value: Boolean) {
        com.bitchat.android.mesh.RescueNodeSettings.setEnabled(value)
    }

    fun record(
        event: RelayEvent,
        packet: BitchatPacket,
        outcome: String = "OBSERVED",
        originKey: String? = null,
        networkSize: Int? = null,
        neighbours: Int? = null,
        rssi: Int? = null,
        priority: String = "normal"
    ) {
        if (!enabled.value) return
        if (!isExperimentData(packet)) return
        try {
            val tag = RelayEventLogger.packetTag(packet)
            val entry = RelayEventLogger.Entry(
                event, tag, packet.timestamp, packet.ttl.toInt(), mode.value,
                outcome = outcome, originKey = originKey ?: tag,
                networkSize = networkSize, neighbours = neighbours, rssi = rssi,
                priority = if (com.bitchat.android.mesh.EmergencyPolicy.priority(packet) == com.bitchat.android.mesh.RelayPriority.EMERGENCY)
                    "emergency" else priority,
                observedAt = System.currentTimeMillis()
            )
            if (queue.trySend(entry).isFailure) droppedEvents.incrementAndGet()
        } catch (_: Exception) { droppedEvents.incrementAndGet() }
    }
}
