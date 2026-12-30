package ru.nickstokes215.toastnotificationsblocker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Amber
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Mist

@Composable
fun LogScreen(vm: BlockerViewModel) {
    val logs by vm.logs.collectAsState()
    val config by vm.config.collectAsState()
    val ruleFilter by vm.logRuleFilter.collectAsState()
    val activeRule = ruleFilter
    var query by rememberSaveable { mutableStateOf("") }
    var onlyBlocked by rememberSaveable { mutableStateOf(false) }
    var allowTarget by remember { mutableStateOf<ToastEvent?>(null) }
    val stats = remember(logs) { vm.dayStats() }
    val filtered = logs.filter { event ->
        val hay = "${event.packageName} ${event.text} ${event.resultText.orEmpty()} ${vm.labelOf(event.packageName)}".lowercase()
        val textOk = query.isBlank() || hay.contains(query.trim().lowercase())
        val statusOk = !onlyBlocked || event.status != ToastStatus.PASSED
        val ruleOk = when {
            activeRule == null -> true
            activeRule.ruleId.isNotBlank() -> event.ruleId == activeRule.ruleId
            else -> event.ruleName == activeRule.ruleName
        }
        textOk && statusOk && ruleOk
    }
    val rows = if (config.collapseLog) collapseLog(filtered) else filtered.map { LogGroup(it, 1) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tab_log), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.log_subtitle), color = Mist, style = MaterialTheme.typography.bodyMedium)
            if (config.paused) {
                Text(
                    stringResource(R.string.pause_banner),
                    color = Amber,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            }
            IconButton(onClick = vm::sync) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
            }
        }
        Text(
            stringResource(
                R.string.stats_day,
                stats.blocked,
                stats.replaced,
                stats.observed,
                stats.passed,
            ),
            color = Mist,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            singleLine = true,
            label = { Text(stringResource(R.string.search_log)) },
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !onlyBlocked && activeRule == null,
                onClick = {
                    onlyBlocked = false
                    vm.clearLogRuleFilter()
                },
                label = { Text(stringResource(R.string.filter_all)) },
            )
            FilterChip(
                selected = onlyBlocked && activeRule == null,
                onClick = {
                    onlyBlocked = true
                    vm.clearLogRuleFilter()
                },
                label = { Text(stringResource(R.string.filter_hit)) },
            )
            if (activeRule != null) {
                FilterChip(
                    selected = true,
                    onClick = { vm.clearLogRuleFilter() },
                    label = {
                        Text(
                            stringResource(
                                R.string.filter_rule,
                                displayRuleName(activeRule.ruleName.ifBlank { activeRule.ruleId }),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.filter_clear))
                    },
                )
            }
        }
        if (filtered.isEmpty()) {
            Text(
                if (logs.isEmpty()) stringResource(R.string.log_empty)
                else stringResource(R.string.search_empty),
                modifier = Modifier.padding(20.dp),
                color = Mist,
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rows, key = { it.event.id }) { row ->
                    val event = row.event
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PackageGlyph(event.packageName, vm.labelOf(event.packageName))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(vm.labelOf(event.packageName), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    event.packageName,
                                    color = Mist,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            StatusChip(event.status)
                        }
                        if (event.status == ToastStatus.REPLACED && !event.resultText.isNullOrBlank()) {
                            Text(
                                stringResource(R.string.log_was, event.text.ifBlank { stringResource(R.string.no_text) }),
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Mist,
                            )
                            Text(
                                stringResource(R.string.log_became, event.resultText),
                                modifier = Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        } else {
                            Text(
                                event.text.ifBlank { stringResource(R.string.no_text) },
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Row(
                            Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${formatClock(event.timestamp)} · ${kindLabel(event.kind)}" +
                                    if (row.count > 1) " · ×${row.count}" else "",
                                color = Mist,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            if (!event.ruleName.isNullOrBlank() || !event.ruleId.isNullOrBlank()) {
                                Text(" · ", color = Mist, style = MaterialTheme.typography.labelMedium)
                                Text(
                                    displayRuleName(event.ruleName ?: event.ruleId.orEmpty()),
                                    color = Amber,
                                    style = MaterialTheme.typography.labelMedium,
                                    textDecoration = TextDecoration.Underline,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable {
                                        vm.filterLogByRule(event.ruleId, event.ruleName)
                                    },
                                )
                            }
                        }
                        Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EdgeButton(
                                    stringResource(R.string.block),
                                    { vm.quickBlockText(event.packageName, event.text) },
                                    modifier = Modifier.weight(1f),
                                    enabled = event.text.isNotBlank(),
                                    tone = EdgeTone.Danger,
                                )
                                EdgeButton(
                                    stringResource(R.string.unblock),
                                    { allowTarget = event },
                                    modifier = Modifier.weight(1f),
                                    enabled = event.text.isNotBlank(),
                                    tone = EdgeTone.Ok,
                                )
                            }
                            EdgeButton(
                                stringResource(R.string.replace_action),
                                { vm.openReplaceFromLog(event) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = event.text.isNotBlank(),
                            )
                        }
                    }
                }
            }
        }
        val pending = allowTarget
        if (pending != null) {
            AlertDialog(
                onDismissRequest = { allowTarget = null },
                title = { Text(stringResource(R.string.unblock_title)) },
                text = {
                    Column {
                        Text(pending.text)
                        Text(
                            stringResource(R.string.unblock_hint),
                            color = Mist,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        TextButton(onClick = {
                            vm.quickAllowText(pending.packageName, pending.text, MatchMode.EQUALS)
                            allowTarget = null
                        }) { Text(stringResource(R.string.allow_exact)) }
                        TextButton(onClick = {
                            vm.quickAllowText(pending.packageName, pending.text, MatchMode.CONTAINS)
                            allowTarget = null
                        }) { Text(stringResource(R.string.allow_contains)) }
                        TextButton(onClick = {
                            vm.liftPackageBlock(pending.packageName)
                            allowTarget = null
                        }) { Text(stringResource(R.string.lift_package)) }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { allowTarget = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
}

private data class LogGroup(val event: ToastEvent, val count: Int)

private fun collapseLog(events: List<ToastEvent>): List<LogGroup> {
    val grouped = LinkedHashMap<String, LogGroup>()
    for (event in events) {
        val key = listOf(
            event.packageName,
            event.text,
            event.resultText.orEmpty(),
            event.status.name,
            event.ruleId.orEmpty(),
        ).joinToString("\u0000")
        val previous = grouped[key]
        if (previous == null) {
            grouped[key] = LogGroup(event, 1)
        } else {
            grouped[key] = previous.copy(count = previous.count + 1)
        }
    }
    return grouped.values.toList()
}
