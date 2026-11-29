package com.bitchat.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bitchat.android.BuildConfig
import com.bitchat.android.R
import com.bitchat.android.mesh.SosSendController
import com.bitchat.android.ui.debug.DebugSettingsManager

@Composable
fun EmergencyControls(viewModel: ChatViewModel) {
    val rescue by viewModel.rescueNode.collectAsState()
    val inbox by viewModel.rescueInbox.collectAsState()
    val result by viewModel.sosResult.collectAsState()
    val settings = remember { DebugSettingsManager.getInstance() }
    val logging by settings.experimentEnabled.collectAsState()
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.sendSos() }, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(stringResource(R.string.sos_send))
            }
            OutlinedButton(onClick = { open = true }, modifier = Modifier.weight(1f)) {
                Text(if (rescue) stringResource(R.string.rescue_inbox_count, inbox.size) else stringResource(R.string.rescue_settings))
            }
        }
        Text(stringResource(R.string.sos_public_notice), style = MaterialTheme.typography.labelSmall)
        result?.let {
            Text(stringResource(when (it) {
                SosSendController.Result.REQUESTED -> R.string.sos_requested
                SosSendController.Result.COOLDOWN -> R.string.sos_cooldown
                SosSendController.Result.FAILED -> R.string.sos_failed
            }), style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
    if (open) {
        val rescueLabel = stringResource(R.string.rescue_receive)
        val loggingLabel = stringResource(R.string.research_record)
        AlertDialog(onDismissRequest = { open = false }, title = { Text(stringResource(R.string.rescue_settings)) },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.emergency_close)) } },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(rescueLabel, Modifier.weight(1f))
                        Switch(checked = rescue, onCheckedChange = viewModel::setRescueNode,
                            modifier = Modifier.semantics { contentDescription = rescueLabel })
                    }
                    Text(stringResource(R.string.rescue_role_notice), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth()) {
                        Text(loggingLabel, Modifier.weight(1f))
                        Switch(checked = logging, onCheckedChange = settings::setExperimentEnabled, enabled = BuildConfig.DEBUG,
                            modifier = Modifier.semantics { contentDescription = loggingLabel })
                    }
                    Text(stringResource(if (BuildConfig.DEBUG) R.string.research_debug_notice else R.string.research_release_notice),
                        style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text(stringResource(R.string.rescue_inbox_title), style = MaterialTheme.typography.titleSmall)
                    if (!rescue) Text(stringResource(R.string.rescue_inbox_off))
                    else if (inbox.isEmpty()) Text(stringResource(R.string.rescue_inbox_empty))
                    else inbox.forEach { message ->
                        Column {
                            Text(stringResource(R.string.sos_received), color = MaterialTheme.colorScheme.error)
                            Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(message.timestamp),
                                style = MaterialTheme.typography.labelSmall)
                            Text(message.content, style = MaterialTheme.typography.bodySmall)
                            HorizontalDivider(Modifier.padding(top = 8.dp))
                        }
                    }
                }
            })
    }
}
