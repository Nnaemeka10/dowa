@file:OptIn(ExperimentalMaterial3Api::class)

package com.dowa.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dowa.app.R
import com.dowa.app.data.model.Quality

@Composable
fun MainScreen(
    state: MainUiState,
    onPickFolder: () -> Unit,
    onSaveServer: (String, String, Quality) -> Unit,
    onTestConnection: (String, String) -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onOpen: (com.dowa.app.data.db.DownloadEntity) -> Unit,
    onClearCompleted: () -> Unit,
    onBatteryFix: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        onMessageShown()
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "folder") {
                FolderCard(folderName = state.folderName, onPickFolder = onPickFolder)
            }

            if (!state.batteryExempt) {
                item(key = "battery") { BatteryCard(onFix = onBatteryFix) }
            }

            item(key = "server") {
                ServerSettingsCard(
                    settings = state.settings,
                    testing = state.testingConnection,
                    connectionResult = state.connectionResult,
                    onSave = onSaveServer,
                    onTest = onTestConnection,
                )
            }

            if (state.pendingShareUrl != null) {
                item(key = "pending") { PendingShareCard(url = state.pendingShareUrl) }
            }

            item(key = "history_header") {
                HistoryHeader(
                    canClear = state.history.any { it.status == com.dowa.app.data.db.DownloadStatus.COMPLETED },
                    onClearCompleted = onClearCompleted,
                )
            }

            if (state.history.isEmpty()) {
                item(key = "empty") { EmptyHistory() }
            }

            items(state.history, key = { it.id }) { entry ->
                HistoryRow(
                    entry = entry,
                    onOpen = { onOpen(entry) },
                    onRetry = { onRetry(entry.id) },
                    onDelete = { onDelete(entry.id) },
                )
            }
        }
    }
}

@Composable
private fun FolderCard(folderName: String?, onPickFolder: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_folder),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.folder_card_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = folderName ?: stringResource(R.string.folder_not_selected),
                style = MaterialTheme.typography.bodyMedium,
                color = if (folderName != null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            FilledTonalButton(onClick = onPickFolder) {
                Text(
                    stringResource(
                        if (folderName != null) R.string.folder_change else R.string.folder_select,
                    ),
                )
            }
        }
    }
}

@Composable
private fun BatteryCard(onFix: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.battery_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.battery_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onFix) { Text(stringResource(R.string.battery_fix)) }
        }
    }
}

@Composable
private fun PendingShareCard(url: String) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.pending_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.pending_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    url,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}