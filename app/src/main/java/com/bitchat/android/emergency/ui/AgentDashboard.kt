package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.*
import kotlinx.coroutines.delay

@Composable
internal fun rememberEmergencyClock(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(1000); value = System.currentTimeMillis() }
    }
    return now
}

@Composable
internal fun AgentDashboard(model: EmergencyViewModel, onBack: () -> Unit, account: () -> Unit, resources: () -> Unit) {
    val session by model.session.collectAsState()
    val snapshot by model.snapshot.collectAsState()
    val busy by model.busy.collectAsState()
    val syncAllowed by model.syncAllowed.collectAsState()
    val now = rememberEmergencyClock()
    val approved = session?.canRespond(now) == true
    EmergencyPage(stringResource(R.string.em_agent), onBack) {
        item {
            if (session?.role == AppRole.RESCUE_AGENT) Text(stringResource(R.string.em_approval, approvalLabel(session!!.approval)))
            if (!model.configured) EmergencyNotice(stringResource(R.string.em_backend_missing))
            if (!approved) EmergencyNotice(stringResource(R.string.em_agent_locked))
            Button(onClick = account, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_account)) }
        }
        if (approved) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(session!!.available, { model.availability(it) }, enabled = !busy)
                    Text(stringResource(R.string.em_agent_availability), Modifier.weight(1f).padding(start = 12.dp))
                }
                OutlinedButton(onClick = model::sync, enabled = !busy && syncAllowed) { Text(stringResource(R.string.em_sync_now)) }
                Text(stringResource(R.string.em_assignments), style = MaterialTheme.typography.titleLarge)
            }
            if (snapshot.assignments.isEmpty()) item { Text(stringResource(R.string.em_no_assignments)) }
            items(snapshot.assignments, key = { it.id }) { assignment ->
                val pending = snapshot.agentUpdates.firstOrNull { it.assignmentId == assignment.id && it.ownerScope == snapshot.assignmentScope }
                AssignmentCard(assignment, pending, busy,
                    onAction = { action, reason -> model.action(assignment.id, action, reason) },
                    discard = { pending?.let { model.discardAction(it.operationId) } })
            }
            item { OutlinedButton(onClick = resources, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_resources)) } }
        }
    }
}

@Composable
private fun AssignmentCard(item: AgentAssignment, pending: AgentUpdate?, busy: Boolean,
    onAction: (AssignmentAction, String) -> Unit, discard: () -> Unit) {
    var reason by remember(item.id) { mutableStateOf("") }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.em_priority, item.priority), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.em_request_id, item.incidentId))
            Text(item.description)
            Text(stringResource(R.string.em_assignment_state, item.state))
            if (pending != null) {
                EmergencyNotice(stringResource(R.string.em_pending_action, actionLabel(pending.action)))
                Text(syncLabel(pending.sync))
                if (pending.sync != SyncCondition.QUEUED) TextButton(onClick = discard, enabled = !busy) { Text(stringResource(R.string.em_discard_action)) }
            } else {
                if (AssignmentAction.REJECT in item.allowedActions) OutlinedTextField(reason,
                    { if (it.length <= 280 && it.none(Char::isISOControl)) reason = it },
                    label = { Text(stringResource(R.string.em_reject_reason)) }, modifier = Modifier.fillMaxWidth())
                item.allowedActions.sortedBy { it.ordinal }.forEach { action ->
                    OutlinedButton(onClick = { onAction(action, reason) },
                        enabled = !busy && (action != AssignmentAction.REJECT || reason.isNotBlank()), modifier = Modifier.fillMaxWidth()) {
                        Text(actionLabel(action))
                    }
                }
            }
        }
    }
}
