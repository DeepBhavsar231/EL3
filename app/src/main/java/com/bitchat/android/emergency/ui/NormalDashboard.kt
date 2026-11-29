package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.*
import com.bitchat.android.mesh.SosSendController
import com.bitchat.android.ui.ChatViewModel

@Composable
internal fun NormalDashboard(model: EmergencyViewModel, chat: ChatViewModel, onBack: () -> Unit,
    account: () -> Unit, incidents: () -> Unit, resources: () -> Unit, guide: () -> Unit, mesh: () -> Unit) {
    val peers by chat.connectedPeers.collectAsState()
    val result by chat.sosResult.collectAsState()
    val snapshot by model.snapshot.collectAsState()
    val syncAllowed by model.syncAllowed.collectAsState()
    var category by remember { mutableStateOf(EmergencyCategory.OTHER) }
    var description by remember { mutableStateOf("") }
    EmergencyPage(stringResource(R.string.em_dashboard), onBack) {
        item {
            EmergencyNotice(stringResource(if (syncAllowed) R.string.em_sync_enabled else R.string.em_local_only))
            Text(stringResource(R.string.em_peers, peers.size), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.em_mesh_only), style = MaterialTheme.typography.bodySmall)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { chat.sendSos(category.name, description) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text(stringResource(R.string.em_send_sos))
                }
                ChoiceField(stringResource(R.string.em_category), EmergencyCategory.entries, category,
                    onSelect = { category = it }, display = { categoryLabel(it) })
                OutlinedTextField(value = description, onValueChange = { if (it.length <= 280 && it.none(Char::isISOControl)) description = it },
                    label = { Text(stringResource(R.string.em_description)) }, modifier = Modifier.fillMaxWidth(), maxLines = 4)
                Text(stringResource(R.string.em_privacy), style = MaterialTheme.typography.bodySmall)
                result?.let { EmergencyNotice(stringResource(when (it) {
                    SosSendController.Result.REQUESTED -> R.string.sos_requested
                    SosSendController.Result.COOLDOWN -> R.string.sos_cooldown
                    SosSendController.Result.FAILED -> R.string.sos_failed
                })) }
                OutlinedButton(onClick = mesh, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_mesh_chat)) }
            }
        }
        item { ModuleLink(stringResource(R.string.em_status_tracking), stringResource(R.string.em_unconfirmed), incidents) }
        snapshot.incidents.firstOrNull()?.let { latest -> item { IncidentSummary(latest) } }
        item { ModuleLink(stringResource(R.string.em_resources), stringResource(R.string.em_resources_description), resources) }
        item { ModuleLink(stringResource(R.string.em_guide), stringResource(R.string.em_guide_description), guide) }
        item { OutlinedButton(onClick = account, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_account)) } }
    }
}
