package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.*

@Composable
internal fun ResourceBoard(model: EmergencyViewModel, onBack: () -> Unit) {
    val snapshot by model.snapshot.collectAsState()
    val busy by model.busy.collectAsState()
    val session by model.session.collectAsState()
    val syncAllowed by model.syncAllowed.collectAsState()
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EmergencyResource?>(null) }
    val now = rememberEmergencyClock()
    EmergencyPage(stringResource(R.string.em_resources), onBack) {
        item {
            EmergencyNotice(stringResource(if (syncAllowed) R.string.em_sync_enabled else R.string.em_local_only))
            Text(stringResource(R.string.em_resources_description))
            OutlinedButton(onClick = { editing = null; showForm = true }, enabled = !busy) { Text(stringResource(R.string.em_add_resource)) }
        }
        if (showForm) item {
            ResourceEditor(editing, busy, cancel = { showForm = false }, save = { category, description, available, quantity ->
                model.saveResource(category, description, available, quantity, editing?.id) { showForm = false }
            })
        }
        if (snapshot.resources.isEmpty()) item { Text(stringResource(R.string.em_no_resources)) }
        items(snapshot.resources, key = { it.id }) { resource ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(resourceLabel(resource.category), style = MaterialTheme.typography.titleMedium)
                    Text(resource.description)
                    Text(stringResource(if (resource.available) R.string.em_available else R.string.em_unavailable))
                    resource.quantity?.let { Text(stringResource(R.string.em_quantity_value, it)) }
                    Text(stringResource(R.string.em_updated, dateLabel(resource.updatedAt)), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(if (resource.verified) R.string.em_verified else R.string.em_unverified), style = MaterialTheme.typography.labelLarge)
                    if (resource.stale(now)) EmergencyNotice(stringResource(R.string.em_stale))
                    Text(syncLabel(resource.sync), style = MaterialTheme.typography.bodySmall)
                    if (resource.sync == SyncCondition.CONFLICT) TextButton(onClick = { model.resolveResourceConflict(resource.id) }, enabled = !busy && session != null) {
                        Text(stringResource(R.string.em_discard_resource))
                    } else if (model.canEditResource(resource)) TextButton(onClick = { editing = resource; showForm = true }, enabled = !busy) { Text(stringResource(R.string.em_edit)) }
                }
            }
        }
    }
}

@Composable
private fun ResourceEditor(item: EmergencyResource?, busy: Boolean, cancel: () -> Unit,
    save: (ResourceCategory, String, Boolean, Int?) -> Unit) {
    var category by remember(item?.id) { mutableStateOf(item?.category ?: ResourceCategory.DRINKING_WATER) }
    var description by remember(item?.id) { mutableStateOf(item?.description.orEmpty()) }
    var quantity by remember(item?.id) { mutableStateOf(item?.quantity?.toString().orEmpty()) }
    var available by remember(item?.id) { mutableStateOf(item?.available ?: true) }
    val validQuantity = quantity.isBlank() || quantity.toIntOrNull()?.let { it in 0..1_000_000 } == true
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceField(stringResource(R.string.em_resource_category), ResourceCategory.entries, category,
            onSelect = { category = it }, display = { resourceLabel(it) })
        OutlinedTextField(description, { if (it.length <= 280 && it.none(Char::isISOControl)) description = it },
            label = { Text(stringResource(R.string.em_resource_description)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(quantity, { if (it.length <= 7) quantity = it }, label = { Text(stringResource(R.string.em_quantity)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !validQuantity,
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(available, { available = it })
            Text(stringResource(R.string.em_available), Modifier.padding(start = 12.dp))
        }
        Text(stringResource(R.string.em_resource_privacy), style = MaterialTheme.typography.bodySmall)
        Button(onClick = { save(category, description, available, quantity.toIntOrNull()) },
            enabled = !busy && validQuantity && description.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_save)) }
        TextButton(onClick = cancel, enabled = !busy) { Text(stringResource(R.string.em_cancel)) }
    }
}
