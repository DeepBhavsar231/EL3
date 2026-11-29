package com.bitchat.android.emergency.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.emergency.EmergencyViewModel

@Composable
internal fun SafetyGuideScreen(model: EmergencyViewModel, onBack: () -> Unit) {
    val guide by model.guide.collectAsState()
    val failed by model.guideFailed.collectAsState()
    var query by remember { mutableStateOf("") }
    val matches = guide.filter { it.title.contains(query, ignoreCase = true) || it.instructions.contains(query, ignoreCase = true) }
    EmergencyPage(stringResource(R.string.em_guide), onBack) {
        item {
            EmergencyNotice(stringResource(R.string.em_guide_notice))
            OutlinedTextField(query, { query = it.take(100) }, label = { Text(stringResource(R.string.em_search)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true)
        }
        if (failed) item { Text(stringResource(R.string.em_guide_error)) }
        else if (guide.isEmpty()) item { Text(stringResource(R.string.em_loading)) }
        else if (matches.isEmpty()) item { Text(stringResource(R.string.em_no_matches)) }
        items(matches, key = { it.title }) { entry ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                SelectionContainer { Text(entry.instructions) }
                Text(stringResource(R.string.em_reviewed, entry.reviewed), style = MaterialTheme.typography.labelSmall)
                SelectionContainer { Text(stringResource(R.string.em_source, entry.source), style = MaterialTheme.typography.bodySmall) }
                HorizontalDivider()
            }
        }
    }
}
