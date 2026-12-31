package ru.nickstokes215.toastnotificationsblocker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.engine.RuleEngine
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Amber
import ru.nickstokes215.toastnotificationsblocker.ui.theme.AmberInk
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Ink
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Line
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Mist
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Panel
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Paper
import java.util.UUID

@Composable
fun RulesScreen(vm: BlockerViewModel) {
    val config by vm.config.collectAsState()
    val hits by vm.hits.collectAsState()
    val pendingDraft by vm.ruleDraft.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var tagFilter by rememberSaveable { mutableStateOf("") }
    var sortByHits by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editorSample by rememberSaveable { mutableStateOf("") }
    val tags = remember(config.rules) {
        config.rules.map { it.tag.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val shown = config.rules.filter { rule ->
        val hay = "${rule.name} ${rule.pattern} ${rule.packageName ?: ""} ${rule.tag}".lowercase()
        val textOk = query.isBlank() || hay.contains(query.trim().lowercase())
        val tagOk = tagFilter.isBlank() || rule.tag.trim().equals(tagFilter, ignoreCase = true)
        textOk && tagOk
    }
    val ordered = run {
        val base = if (config.countHits && sortByHits) {
            shown.sortedWith(compareByDescending<Rule> { hits[it.id] ?: 0L }.thenBy { it.name })
        } else {
            shown
        }
        base.sortedByDescending { it.pinned }
    }
    val draftRule: Rule? = when {
        pendingDraft != null -> pendingDraft!!.rule
        creating -> Rule(
            id = "new",
            enabled = true,
            name = "",
            packageName = null,
            mode = MatchMode.CONTAINS,
            pattern = "",
            ignoreCase = true,
            action = RuleAction.BLOCK,
            replacement = "",
            role = RuleRole.FILTER,
            priority = 0,
            createdAt = System.currentTimeMillis(),
            tag = "",
        )
        editing != null -> config.rules.firstOrNull { it.id == editing }
        else -> null
    }
    val draftIsNew = pendingDraft?.isNew == true || creating || draftRule?.id == "new"
    val draftSample = pendingDraft?.sample?.takeIf { it.isNotBlank() } ?: editorSample
    Scaffold(
        containerColor = Ink,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editorSample = ""
                creating = true
            }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_rule), tint = AmberInk)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                stringResource(R.string.tab_rules),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp),
            )
            Text(
                stringResource(R.string.rules_hint),
                color = Mist,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                singleLine = true,
                label = { Text(stringResource(R.string.search_rules)) },
            )
            if (tags.isNotEmpty() || config.countHits) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (tags.isNotEmpty()) {
                        FilterChip(
                            selected = tagFilter.isBlank(),
                            onClick = { tagFilter = "" },
                            label = { Text(stringResource(R.string.tag_all)) },
                        )
                        tags.forEach { tag ->
                            FilterChip(
                                selected = tagFilter.equals(tag, ignoreCase = true),
                                onClick = { tagFilter = if (tagFilter.equals(tag, ignoreCase = true)) "" else tag },
                                label = { Text(tag) },
                            )
                        }
                    }
                    if (config.countHits) {
                        FilterChip(
                            selected = sortByHits,
                            onClick = { sortByHits = !sortByHits },
                            label = { Text(stringResource(R.string.sort_hits)) },
                        )
                    }
                }
            }
            if (shown.isEmpty()) {
                Text(stringResource(R.string.rules_empty), color = Mist, modifier = Modifier.padding(20.dp))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp),
                ) {
                    items(ordered, key = { it.id }) { rule ->
                        RuleRow(
                            rule = rule,
                            hits = if (config.countHits) hits[rule.id] ?: 0L else null,
                            onToggle = { vm.setRuleEnabled(rule.id, it) },
                            onEdit = {
                                editorSample = ""
                                editing = rule.id
                            },
                            onDelete = { vm.deleteRule(rule.id) },
                            onPin = { vm.setRulePinned(rule.id, !rule.pinned) },
                            onResetHits = if (config.countHits) ({ vm.resetRuleHits(rule.id) }) else null,
                        )
                    }
                }
            }
        }
    }
    if (draftRule != null) {
        key(draftRule.id, draftIsNew, draftSample, draftRule.action.name) {
            RuleEditor(
                initial = draftRule,
                isNew = draftIsNew,
                initialSample = draftSample,
                apps = vm.apps.collectAsState().value,
                knownTags = tags,
                onDismiss = {
                    creating = false
                    editing = null
                    editorSample = ""
                    vm.clearRuleDraft()
                },
                onSave = { rule ->
                    vm.upsertRule(rule)
                    creating = false
                    editing = null
                    editorSample = ""
                    vm.clearRuleDraft()
                },
            )
        }
    }
}

@Composable
private fun RuleRow(
    rule: Rule,
    hits: Long?,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPin: () -> Unit,
    onResetHits: (() -> Unit)?,
) {
    val title = rule.name.ifBlank { rule.pattern }
    val showPattern = rule.pattern.isNotBlank() && rule.pattern != title
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .background(Panel, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, top = 4.dp, end = 12.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(
                Modifier
                    .weight(1f)
                    .padding(top = 8.dp, end = 8.dp)
                    .alpha(if (rule.enabled) 1f else 0.55f),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (rule.enabled) Paper else Mist,
                )
                Text(
                    listOfNotNull(
                        rule.tag.trim().takeIf { it.isNotEmpty() },
                        if (rule.pinned) stringResource(R.string.pinned) else null,
                        roleLabel(rule.role),
                        rule.packageName ?: stringResource(R.string.all_apps),
                        modeLabel(rule.mode),
                        if (rule.role == RuleRole.FILTER) actionLabel(rule.action) else null,
                        hits?.let { "×$it" },
                    ).joinToString(" · "),
                    color = Mist,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (showPattern) {
                    Text(
                        rule.pattern,
                        fontFamily = FontFamily.Monospace,
                        color = if (rule.enabled) Paper else Mist,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            EdgeSwitch(checked = rule.enabled, onCheckedChange = onToggle)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            EdgeButton(stringResource(R.string.edit_rule), onEdit)
            if (onResetHits != null) {
                Spacer(Modifier.width(8.dp))
                EdgeButton(stringResource(R.string.reset_one), onResetHits)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onPin) {
                Icon(
                    if (rule.pinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = stringResource(if (rule.pinned) R.string.unpin else R.string.pin),
                    tint = if (rule.pinned) Amber else Mist,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleEditor(
    initial: Rule,
    isNew: Boolean,
    initialSample: String = "",
    apps: List<AppInfo>,
    knownTags: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Rule) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var global by rememberSaveable { mutableStateOf(initial.packageName == null) }
    var pkg by rememberSaveable { mutableStateOf(initial.packageName.orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    var pattern by rememberSaveable { mutableStateOf(initial.pattern) }
    var ignoreCase by rememberSaveable { mutableStateOf(initial.ignoreCase) }
    var role by rememberSaveable { mutableStateOf(initial.role) }
    var action by rememberSaveable { mutableStateOf(initial.action) }
    var replacement by rememberSaveable { mutableStateOf(initial.replacement) }
    var priority by rememberSaveable { mutableStateOf(initial.priority.toString()) }
    var tag by rememberSaveable { mutableStateOf(initial.tag) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf(initialSample) }
    val regexCode = if (mode == MatchMode.REGEX) RuleEngine.validateRegex(pattern) else null
    val regexError = when (regexCode) {
        null -> null
        "too_long" -> stringResource(R.string.regex_too_long, RuleEngine.MAX_PATTERN)
        "bad_regex" -> stringResource(R.string.regex_invalid)
        else -> regexCode
    }
    val packageError = !global && pkg.isBlank()
    val canSave = pattern.isNotBlank() && pattern.length <= RuleEngine.MAX_PATTERN && regexError == null && !packageError
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Ink)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(if (isNew) stringResource(R.string.new_rule) else stringResource(R.string.rule), style = MaterialTheme.typography.headlineSmall)
            if (isNew) {
                Text(stringResource(R.string.templates), color = Mist, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val killedRepl = stringResource(R.string.template_killed_repl)
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Killed"
                            mode = MatchMode.CONTAINS
                            pattern = "Killed:"
                            ignoreCase = true
                            role = RuleRole.FILTER
                            action = RuleAction.REPLACE
                            replacement = killedRepl
                            priority = "40"
                        },
                        label = { Text(stringResource(R.string.template_killed)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "ANR"
                            mode = MatchMode.CONTAINS
                            pattern = "ANR in"
                            ignoreCase = true
                            role = RuleRole.FILTER
                            action = RuleAction.BLOCK
                            replacement = ""
                            priority = "40"
                        },
                        label = { Text(stringResource(R.string.template_anr)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Floating windows"
                            mode = MatchMode.CONTAINS
                            pattern = "floating window"
                            ignoreCase = true
                            role = RuleRole.FILTER
                            action = RuleAction.BLOCK
                            replacement = ""
                            priority = "50"
                        },
                        label = { Text(stringResource(R.string.template_floating)) },
                    )
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.name)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                singleLine = true,
            )
            OutlinedTextField(
                value = tag,
                onValueChange = { tag = it.take(32) },
                label = { Text(stringResource(R.string.tag)) },
                supportingText = { Text(stringResource(R.string.tag_hint)) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                singleLine = true,
            )
            if (knownTags.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    knownTags.forEach { known ->
                        FilterChip(
                            selected = tag.equals(known, ignoreCase = true),
                            onClick = { tag = known },
                            label = { Text(known) },
                        )
                    }
                }
            }
            Text(stringResource(R.string.scope), color = Mist, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = global, onClick = { global = true }, label = { Text(stringResource(R.string.all_apps)) })
                FilterChip(selected = !global, onClick = { global = false }, label = { Text(stringResource(R.string.one_package)) })
            }
            if (!global) {
                OutlinedTextField(
                    value = pkg,
                    onValueChange = { pkg = it.trim() },
                    label = { Text(stringResource(R.string.package_name)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    singleLine = true,
                )
                EdgeButton(stringResource(R.string.pick_installed), { picking = true }, modifier = Modifier.padding(top = 8.dp))
            }
            Text(stringResource(R.string.match), color = Mist, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MatchMode.entries.forEach { item ->
                    FilterChip(selected = mode == item, onClick = { mode = item }, label = { Text(modeLabel(item)) })
                }
            }
            OutlinedTextField(
                value = pattern,
                onValueChange = { pattern = it },
                label = { Text(if (mode == MatchMode.REGEX) stringResource(R.string.pattern_regex) else stringResource(R.string.pattern_text)) },
                supportingText = {
                    Text(
                        if (mode == MatchMode.REGEX) {
                            stringResource(R.string.pattern_hint_regex)
                        } else {
                            stringResource(R.string.pattern_hint_plain)
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                minLines = 2,
            )
            if (regexError != null && pattern.isNotBlank()) {
                Text(regexError, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.case_sensitive), modifier = Modifier.weight(1f))
                EdgeSwitch(checked = !ignoreCase, onCheckedChange = { ignoreCase = !it })
            }
            Text(stringResource(R.string.role), color = Mist, modifier = Modifier.padding(bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleRole.entries.forEach { item ->
                    FilterChip(selected = role == item, onClick = { role = item }, label = { Text(roleLabel(item)) })
                }
            }
            Text(stringResource(R.string.role_hint), color = Mist, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            if (role == RuleRole.FILTER) {
                Text(stringResource(R.string.action), color = Mist, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RuleAction.entries.forEach { item ->
                        FilterChip(
                            selected = action == item,
                            onClick = { action = item },
                            label = { Text(actionLabel(item)) },
                        )
                    }
                }
                if (action == RuleAction.REPLACE) {
                    OutlinedTextField(
                        value = replacement,
                        onValueChange = { replacement = it },
                        label = { Text(stringResource(R.string.replacement)) },
                        supportingText = { Text(stringResource(R.string.replacement_hint)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
            OutlinedTextField(
                value = priority,
                onValueChange = { priority = it.filter { ch -> ch == '-' || ch.isDigit() }.take(6) },
                label = { Text(stringResource(R.string.priority)) },
                supportingText = { Text(stringResource(R.string.priority_hint)) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                singleLine = true,
            )
            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                label = { Text(stringResource(R.string.preview_sample)) },
                supportingText = { Text(stringResource(R.string.preview_hint)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                minLines = 2,
            )
            if (sample.isNotBlank() && pattern.isNotBlank()) {
                val draftRule = initial.copy(
                    name = name.ifBlank { pattern.take(48) },
                    packageName = if (global) null else pkg,
                    mode = mode,
                    pattern = pattern,
                    ignoreCase = ignoreCase,
                    action = if (role == RuleRole.EXCEPTION) RuleAction.LOG_ONLY else action,
                    replacement = replacement,
                    role = role,
                    priority = priority.toIntOrNull() ?: 0,
                    tag = tag.trim(),
                )
                val preview = RuleEngine.preview(draftRule, sample)
                val previewLine = when {
                    !preview.matched -> stringResource(R.string.preview_no_match)
                    preview.status == ToastStatus.BLOCKED -> stringResource(R.string.preview_block)
                    preview.status == ToastStatus.PASSED -> stringResource(R.string.preview_pass)
                    preview.status == ToastStatus.OBSERVED -> stringResource(R.string.preview_observe)
                    preview.status == ToastStatus.REPLACED -> stringResource(
                        R.string.preview_replace,
                        preview.resultText.orEmpty(),
                    )
                    else -> stringResource(R.string.preview_no_match)
                }
                Text(
                    previewLine,
                    color = if (preview.matched) Amber else Mist,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                TextButton(
                    enabled = canSave,
                    onClick = {
                        onSave(
                            initial.copy(
                                id = if (isNew || initial.id == "new") UUID.randomUUID().toString() else initial.id,
                                name = name.ifBlank { pattern.take(48) },
                                packageName = if (global) null else pkg,
                                mode = mode,
                                pattern = pattern,
                                ignoreCase = ignoreCase,
                                action = if (role == RuleRole.EXCEPTION) RuleAction.LOG_ONLY else action,
                                replacement = replacement,
                                role = role,
                                priority = priority.toIntOrNull() ?: 0,
                                tag = tag.trim(),
                            ),
                        )
                    },
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
    if (picking) {
        PackagePicker(
            apps = apps,
            onDismiss = { picking = false },
            onPick = {
                pkg = it
                global = false
                picking = false
            },
        )
    }
}

@Composable
private fun PackagePicker(
    apps: List<AppInfo>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = apps.filter {
        val hay = "${it.label} ${it.packageName}".lowercase()
        query.isBlank() || hay.contains(query.trim().lowercase())
    }.take(80)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.app)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.padding(top = 8.dp).fillMaxWidth().height(320.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        TextButton(onClick = { onPick(app.packageName) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, color = Mist, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
    )
}
