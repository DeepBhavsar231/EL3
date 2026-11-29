package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.*

@Composable
internal fun AccountScreen(model: EmergencyViewModel, role: AppRole, onBack: () -> Unit, offline: () -> Unit) {
    val session by model.session.collectAsState()
    val syncAllowed by model.syncAllowed.collectAsState()
    val busy by model.busy.collectAsState()
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    EmergencyPage(stringResource(R.string.em_account), onBack) {
        item { Text(stringResource(if (role == AppRole.NORMAL_USER) R.string.em_normal else R.string.em_agent), style = MaterialTheme.typography.titleLarge) }
        if (!model.configured) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.em_account_unavailable), style = MaterialTheme.typography.titleMedium)
                    EmergencyNotice(stringResource(R.string.em_backend_missing))
                    Text(stringResource(R.string.em_account_setup_required), style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else if (session == null) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(account, { if (it.length <= 200) account = it }, label = { Text(stringResource(R.string.em_account_field)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
                OutlinedTextField(password, { if (it.length <= 256) password = it }, label = { Text(stringResource(R.string.em_password)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                    supportingText = { Text(stringResource(R.string.em_password_hint)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(register, { register = it }, enabled = !busy)
                    Text(stringResource(R.string.em_register))
                }
                Button(onClick = {
                    model.authenticate(account, password, role, register)
                    password = ""
                }, enabled = !busy && account.isNotBlank() && password.length >= 8,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (register) R.string.em_register else R.string.em_login))
                }
            }
        } else {
            item {
                Text(stringResource(R.string.em_logged_in), style = MaterialTheme.typography.titleMedium)
                if (session!!.role == AppRole.RESCUE_AGENT) Text(stringResource(R.string.em_approval, approvalLabel(session!!.approval)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(syncAllowed, { model.allowSync(it) }, enabled = !busy || syncAllowed)
                    Text(stringResource(R.string.em_sync_consent), Modifier.weight(1f))
                }
                Text(stringResource(R.string.em_sync_description), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = model::refreshApproval, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_refresh_approval)) }
                Button(onClick = model::sync, enabled = syncAllowed && !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_sync_now)) }
                TextButton(onClick = model::logout) { Text(stringResource(R.string.em_logout)) }
            }
        }
        item {
            if (!model.configured) {
                Button(onClick = offline, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_continue_offline)) }
            } else {
                OutlinedButton(onClick = offline, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.em_continue_offline)) }
            }
        }
    }
}
