package com.bitchat.android.emergency.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.core.ui.icon.BitChatIcon
import com.bitchat.android.emergency.*
import com.bitchat.android.ui.ChatViewModel

private enum class Page { LANDING, NORMAL, ACCOUNT, AGENT, INCIDENTS, RESOURCES, GUIDE, CHAT }

@Composable
internal fun RelayAidApp(model: EmergencyViewModel, chat: ChatViewModel, openChatRequest: Int = 0,
    chatContent: @Composable (() -> Unit) -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.LANDING) }
    var role by rememberSaveable { mutableStateOf(AppRole.NORMAL_USER) }
    LaunchedEffect(openChatRequest) {
        if (openChatRequest > 0) { role = AppRole.NORMAL_USER; page = Page.CHAT }
    }
    val busy by model.busy.collectAsState()
    val notice by model.notice.collectAsState()
    val data by model.snapshot.collectAsState()
    val back = { page = if (page == Page.NORMAL || page == Page.AGENT) Page.LANDING
        else if (role == AppRole.NORMAL_USER) Page.NORMAL else Page.AGENT }
    BackHandler(enabled = page != Page.LANDING && page != Page.CHAT, onBack = back)
    Column(Modifier.fillMaxSize()) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        notice?.let { EmergencyNotice(stringResource(it)) }
        Box(Modifier.weight(1f)) {
            when (page) {
                Page.LANDING -> LandingScreen { selected -> role = selected; page = if (selected == AppRole.NORMAL_USER) Page.NORMAL else Page.AGENT }
                Page.NORMAL -> NormalDashboard(model, chat, onBack = back,
                    account = { page = Page.ACCOUNT }, incidents = { page = Page.INCIDENTS },
                    resources = { page = Page.RESOURCES }, guide = { page = Page.GUIDE }, mesh = { page = Page.CHAT })
                Page.ACCOUNT -> AccountScreen(model, role, back) { role = AppRole.NORMAL_USER; page = Page.NORMAL }
                Page.AGENT -> AgentDashboard(model, back, account = { page = Page.ACCOUNT }, resources = { page = Page.RESOURCES })
                Page.INCIDENTS -> EmergencyPage(stringResource(R.string.em_status_tracking), back) {
                    item { EmergencyNotice(stringResource(R.string.em_unconfirmed)) }
                    if (data.incidents.isEmpty()) item { Text(stringResource(R.string.em_no_requests)) }
                    items(data.incidents, key = { it.id }) { IncidentSummary(it) }
                }
                Page.RESOURCES -> ResourceBoard(model, back)
                Page.GUIDE -> SafetyGuideScreen(model, back)
                Page.CHAT -> Column(Modifier.fillMaxSize()) {
                    TextButton(onClick = back) { Text(stringResource(R.string.em_dashboard)) }
                    Box(Modifier.weight(1f)) { chatContent(back) }
                }
            }
        }
    }
}

@Composable
private fun LandingScreen(onSelect: (AppRole) -> Unit) {
    EmergencyPage(stringResource(R.string.app_name), onBack = null) {
        item {
            Icon(BitChatIcon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.em_landing_title), style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.em_landing_description), style = MaterialTheme.typography.bodyLarge)
        }
        item { RoleChoice(Icons.Outlined.Person, stringResource(R.string.em_normal), stringResource(R.string.em_normal_description)) { onSelect(AppRole.NORMAL_USER) } }
        item { RoleChoice(Icons.Outlined.HealthAndSafety, stringResource(R.string.em_agent), stringResource(R.string.em_agent_description)) { onSelect(AppRole.RESCUE_AGENT) } }
        item { Text(stringResource(R.string.em_no_official_service), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun RoleChoice(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
