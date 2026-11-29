package com.bitchat.android.ui.experiment

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bitchat.android.mesh.BluetoothMeshService
import com.bitchat.android.mesh.RelayMode
import com.bitchat.android.ui.debug.DebugSettingsManager

@Composable
fun ExperimentSettingsSection(meshService: BluetoothMeshService) {
    val settings = remember { DebugSettingsManager.getInstance() }
    val enabled by settings.experimentEnabled.collectAsState()
    val mode by settings.experimentRelayMode.collectAsState()
    val rescue by settings.rescueNode.collectAsState()
    val topK by settings.experimentTopK.collectAsState()
    var dropped by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Relay experiments", style = MaterialTheme.typography.titleMedium)
        Text("Use synthetic traffic only. CSV stays local. Logging disables Wi-Fi Aware; keep BLE enabled.")
        Row {
            Text("Record BLE experiment", Modifier.weight(1f))
            Switch(enabled, { settings.setExperimentEnabled(it) })
        }
        RelayMode.values().forEach { choice ->
            Row {
                RadioButton(mode == choice, { settings.setExperimentRelayMode(choice) })
                Text(choice.name, Modifier.padding(top = 12.dp))
            }
        }
        Text("OPTIMIZED uses a synthetic prototype model. Real-device benefits are unverified; tiny networks and failures use flooding.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Relay limit", Modifier.padding(top = 12.dp))
            listOf(1, 2, 3).forEach { value ->
                FilterChip(selected = topK == value, onClick = { settings.setExperimentTopK(value) }, label = { Text("$value") })
            }
        }
        TextButton(onClick = { dropped = com.bitchat.android.mesh.experiment.Phase1Hooks.droppedEvents.get() }) {
            Text("Refresh evidence errors: $dropped")
        }
        Row {
            Text("Rescue destination", Modifier.weight(1f))
            Switch(rescue, {
                settings.setRescueNode(it)
                meshService.sendBroadcastAnnounce()
            })
        }
        Text("To reach rescue: select that peer and send a normal private message. Role is informational, not authorization.")
        Text("Before each run, manually synchronize all phone clocks to the same reference. See docs/PHASE1_PROTOTYPE.md.")
    }
}
