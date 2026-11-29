package com.bitchat.android.mesh.experiment

import android.content.Context
import com.bitchat.android.mesh.RelayEvent
import com.bitchat.android.mesh.RelayMode
import com.bitchat.android.protocol.BitchatPacket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Inert release/watch implementation: no experiment storage or radio overrides. */
object Phase1Hooks {
    val enabled = MutableStateFlow(false).asStateFlow()
    val mode = MutableStateFlow(RelayMode.FLOODING).asStateFlow()
    val topK = MutableStateFlow(2).asStateFlow()
    fun setTopK(value: Int) = Unit
    fun localBattery(): Int? = null
    fun relayScorer(): com.bitchat.android.mesh.RelayScorer? = null
    fun recordDecision(packet: BitchatPacket, outcome: String, score: Double? = null, selectedCount: Int? = null) = Unit
    val rescueNode = com.bitchat.android.mesh.RescueNodeSettings.enabled
    fun initialize(context: Context) = com.bitchat.android.mesh.RescueNodeSettings.initialize(context)
    fun setEnabled(value: Boolean) = Unit
    fun setMode(value: RelayMode) = Unit
    fun setRescueNode(value: Boolean) = com.bitchat.android.mesh.RescueNodeSettings.setEnabled(value)
    fun recordCandidates(packet: BitchatPacket, networkSize: Int?,
                         candidates: List<com.bitchat.android.mesh.RelayCandidateFeatures>, priority: String = "normal") = Unit
    fun record(event: RelayEvent, packet: BitchatPacket, outcome: String = "OBSERVED",
               originKey: String? = null, networkSize: Int? = null,
               neighbours: Int? = null, rssi: Int? = null, priority: String = "normal") = Unit
}
