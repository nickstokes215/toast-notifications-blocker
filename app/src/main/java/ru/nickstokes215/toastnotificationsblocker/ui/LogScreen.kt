package ru.nickstokes215.toastnotificationsblocker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.model.LogEntry
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import ru.nickstokes215.toastnotificationsblocker.store.Repository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen(repo: Repository) {
    val entries by repo.log.collectAsState()
    var filter by remember { mutableStateOf(Filter.ALL) }
    var pendingBlock by remember { mutableStateOf<LogEntry?>(null) }

    val filtered = when (filter) {
        Filter.ALL -> entries
        Filter.HIT -> entries.filter {
            it.status == ToastStatus.BLOCKED ||
                it.status == ToastStatus.REPLACED ||
                it.status == ToastStatus.OBSERVED
        }
        Filter.BLOCKED -> entries.filter { it.status == ToastStatus.BLOCKED }
        Filter.PASSED -> entries.filter { it.status == ToastStatus.PASSED }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = filter == Filter.ALL,
                onClick = { filter = Filter.ALL },
                label = { Text(stringResource(R.string.filter_all)) },
            )
            FilterChip(
                selected = filter == Filter.HIT,
                onClick = { filter = Filter.HIT },
                label = { Text(stringResource(R.string.filter_hit)) },
            )
            FilterChip(
                selected = filter == Filter.BLOCKED,
                onClick = { filter = Filter.BLOCKED },
                label = { Text(stringResource(R.string.filter_blocked)) },
            )
            FilterChip(
                selected = filter == Filter.PASSED,
                onClick = { filter = Filter.PASSED },
                label = { Text(stringResource(R.string.filter_passed)) },
            )
            IconButton(onClick = { repo.refreshLog() }) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
            }
            IconButton(onClick = { repo.clearLog() }) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.clear_log))
            }
        }

        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.id }) { entry ->
                LogRow(
                    entry = entry,
                    onBlock = { pendingBlock = entry },
                )
            }
        }
    }

    pendingBlock?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingBlock = null },
            title = { Text(stringResource(R.string.block_title)) },
            text = {
                Column {
                    Text(entry.packageName)
                    if (!entry.text.isNullOrBlank()) {
                        Text(
                            entry.text!!,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        // quick app block
                        val cur = repo.config.value
                        val next = cur.copy(
                            appBlocks = (cur.appBlocks + entry.packageName).distinct(),
                        )
                        repo.saveConfig(next)
                        pendingBlock = null
                    },
                ) { Text(stringResource(R.string.block_app)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingBlock = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun LogRow(
    entry: LogEntry,
    onBlock: () -> Unit,
) {
    val time = remember(entry.ts) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.ts))
    }
    val statusColor = when (entry.status) {
        ToastStatus.BLOCKED -> MaterialTheme.colorScheme.error
        ToastStatus.REPLACED -> MaterialTheme.colorScheme.tertiary
        ToastStatus.PASSED -> MaterialTheme.colorScheme.primary
        ToastStatus.OBSERVED -> MaterialTheme.colorScheme.outline
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                entry.packageName,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(time, style = MaterialTheme.typography.labelSmall)
            IconButton(onClick = onBlock) {
                Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            }
        }
        if (!entry.text.isNullOrBlank()) {
            Text(
                entry.text!!,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                entry.status.name,
                color = statusColor,
                style = MaterialTheme.typography.labelSmall,
            )
            entry.reason?.let {
                Text(it, style = MaterialTheme.typography.labelSmall)
            }
            entry.ruleName?.let {
                Text(it, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private enum class Filter { ALL, HIT, BLOCKED, PASSED }
