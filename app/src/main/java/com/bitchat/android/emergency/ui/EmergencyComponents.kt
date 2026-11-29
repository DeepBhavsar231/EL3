package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun EmergencyPage(title: String, onBack: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 840.dp).fillMaxWidth().imePadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.em_back)) }
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            }
            content()
        }
    }
}

@Composable
internal fun EmergencyNotice(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
        Text(text, Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ModuleLink(title: String, description: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun <T> ChoiceField(label: String, options: List<T>, selected: T, onSelect: (T) -> Unit, display: @Composable (T) -> String) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(display(selected)) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(display(option)) }, onClick = { onSelect(option); expanded = false })
                }
            }
        }
    }
}

internal fun dateLabel(timestamp: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp))

@Composable
internal fun categoryLabel(value: EmergencyCategory): String = stringResource(when (value) {
    EmergencyCategory.MEDICAL -> R.string.em_cat_medical
    EmergencyCategory.TRAPPED -> R.string.em_cat_trapped
    EmergencyCategory.FLOOD -> R.string.em_cat_flood
    EmergencyCategory.FIRE -> R.string.em_cat_fire
    EmergencyCategory.EVACUATION -> R.string.em_cat_evacuation
    EmergencyCategory.OTHER -> R.string.em_other
})
@Composable
internal fun resourceLabel(value: ResourceCategory): String = stringResource(when (value) {
    ResourceCategory.DRINKING_WATER -> R.string.em_water
    ResourceCategory.FOOD -> R.string.em_food
    ResourceCategory.MEDICAL_SUPPLIES -> R.string.em_medical_supplies
    ResourceCategory.SHELTER -> R.string.em_shelter
    ResourceCategory.CHARGING -> R.string.em_charging
    ResourceCategory.OTHER -> R.string.em_other
})
@Composable
internal fun stageLabel(value: IncidentStage): String = stringResource(when (value) {
    IncidentStage.QUEUED_LOCALLY -> R.string.em_stage_queued
    IncidentStage.FORWARDED_THROUGH_MESH -> R.string.em_stage_forwarded
    IncidentStage.RECEIVED_BY_RESCUE_NODE -> R.string.em_stage_received
    IncidentStage.SYNCHRONIZED_WITH_BACKEND -> R.string.em_stage_synced
    IncidentStage.ACKNOWLEDGED -> R.string.em_stage_acknowledged
    IncidentStage.ASSIGNED -> R.string.em_stage_assigned
    IncidentStage.IN_PROGRESS -> R.string.em_stage_in_progress
    IncidentStage.RESOLVED -> R.string.em_stage_resolved
})
@Composable
internal fun approvalLabel(value: Approval): String = stringResource(when (value) {
    Approval.PENDING -> R.string.em_pending
    Approval.APPROVED -> R.string.em_approved
    Approval.REJECTED -> R.string.em_rejected
    Approval.SUSPENDED -> R.string.em_suspended
})
@Composable
internal fun actionLabel(value: AssignmentAction): String = stringResource(when (value) {
    AssignmentAction.ACCEPT -> R.string.em_action_accept
    AssignmentAction.REJECT -> R.string.em_action_reject
    AssignmentAction.START -> R.string.em_action_start
    AssignmentAction.RESOLVE -> R.string.em_action_resolve
})
@Composable
internal fun syncLabel(value: SyncCondition): String = stringResource(when (value) {
    SyncCondition.QUEUED -> R.string.em_sync_queued
    SyncCondition.SYNCED -> R.string.em_sync_synced
    SyncCondition.CONFLICT -> R.string.em_sync_conflict
    SyncCondition.REJECTED -> R.string.em_sync_rejected
})

@Composable
internal fun IncidentSummary(incident: EmergencyIncident) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(categoryLabel(incident.category), style = MaterialTheme.typography.titleMedium)
            SelectionContainer { Text(stringResource(R.string.em_request_id, incident.id), style = MaterialTheme.typography.bodySmall) }
            Text(stringResource(R.string.em_created, dateLabel(incident.createdAt)))
            if (incident.description.isNotEmpty()) Text(incident.description)
            Text(stringResource(if (incident.meshSubmittedAt != null) R.string.em_mesh_submitted else R.string.em_mesh_pending))
            incident.events.forEach { Text("${stageLabel(it.stage)} · ${dateLabel(it.occurredAt)}", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
