package ru.nickstokes215.toastnotificationsblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ru.nickstokes215.toastnotificationsblocker.BuildConfig
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Amber
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Mist
import ru.nickstokes215.toastnotificationsblocker.ui.theme.ThemeMode
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(vm: BlockerViewModel) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val config by vm.config.collectAsState()
    val logs by vm.logs.collectAsState()
    val status by vm.status.collectAsState()
    val packagesAllowed by vm.packagesAllowed.collectAsState()
    val root by vm.rootAvailable.collectAsState()
    val theme by vm.theme.collectAsState()
    val stats = remember(logs) { vm.dayStats() }
    var whitelist by rememberSaveable { mutableStateOf("") }
    var limit by remember { mutableFloatStateOf(config.logLimit.toFloat()) }
    LaunchedEffect(config.logLimit) { limit = config.logLimit.toFloat() }
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshStatus()
            delay(3000)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) writeText(context, uri, vm.exportJson())
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            if (raw != null) vm.importJson(raw)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EdgeButton(stringResource(R.string.theme_system), { vm.setTheme(ThemeMode.SYSTEM) }, modifier = Modifier.weight(1f), tone = if (theme == ThemeMode.SYSTEM) EdgeTone.Ok else EdgeTone.Neutral)
            EdgeButton(stringResource(R.string.theme_light), { vm.setTheme(ThemeMode.LIGHT) }, modifier = Modifier.weight(1f), tone = if (theme == ThemeMode.LIGHT) EdgeTone.Ok else EdgeTone.Neutral)
            EdgeButton(stringResource(R.string.theme_dark), { vm.setTheme(ThemeMode.DARK) }, modifier = Modifier.weight(1f), tone = if (theme == ThemeMode.DARK) EdgeTone.Ok else EdgeTone.Neutral)
        }
        EdgeButton(
            stringResource(R.string.theme_material_you),
            { vm.setTheme(ThemeMode.DYNAMIC) },
            modifier = Modifier.fillMaxWidth(),
            tone = if (theme == ThemeMode.DYNAMIC) EdgeTone.Ok else EdgeTone.Neutral,
        )
        Text(
            if (status.active) stringResource(R.string.hook_alive) else stringResource(R.string.hook_dead),
            color = if (status.active) Amber else Mist,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            status.diag.ifBlank { stringResource(R.string.diag_empty) },
            fontFamily = FontFamily.Monospace,
            color = Mist,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            when (root) {
                true -> stringResource(R.string.root_ok)
                false -> stringResource(R.string.root_no)
                null -> stringResource(R.string.root_unknown)
            },
            color = Mist,
        )
        Text(
            if (packagesAllowed) {
                stringResource(R.string.packages_ok)
            } else {
                stringResource(R.string.packages_no)
            },
            color = if (packagesAllowed) Amber else Mist,
        )
        if (!packagesAllowed) {
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.parse("package:${context.packageName}")),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.open_access)) }
        }
        Text(stringResource(R.string.log_limit, limit.toInt()), style = MaterialTheme.typography.titleSmall)
        Slider(
            value = limit,
            onValueChange = { limit = it },
            onValueChangeFinished = { vm.setLogLimit(limit.toInt()) },
            valueRange = 20f..1000f,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.verbose))
                Text(stringResource(R.string.verbose_hint), color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            EdgeSwitch(checked = config.verbose, onCheckedChange = vm::setVerbose)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.opt_pause))
                Text(stringResource(R.string.opt_pause_hint), color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            EdgeSwitch(checked = config.paused, onCheckedChange = vm::setPaused)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.opt_collapse))
                Text(stringResource(R.string.opt_collapse_hint), color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            EdgeSwitch(checked = config.collapseLog, onCheckedChange = vm::setCollapseLog)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.opt_hits))
                Text(stringResource(R.string.opt_hits_hint), color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            EdgeSwitch(checked = config.countHits, onCheckedChange = vm::setCountHits)
        }
        if (config.countHits) {
            EdgeButton(
                stringResource(R.string.reset_hits),
                vm::resetHits,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EdgeButton(stringResource(R.string.export), { export.launch("toast-blocker-rules.json") })
            EdgeButton(stringResource(R.string.import_rules), { import.launch(arrayOf("application/json", "text/*")) })
        }
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.backup_hint, ru.nickstokes215.toastnotificationsblocker.Ids.BACKUP_FILE),
            color = Mist,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EdgeButton(stringResource(R.string.backup_save), vm::backupConfig, modifier = Modifier.weight(1f))
            EdgeButton(stringResource(R.string.backup_restore), vm::restoreConfig, modifier = Modifier.weight(1f))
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
            style = MaterialTheme.typography.bodySmall,
        )
        EdgeButton(stringResource(R.string.clear_log), vm::clearLogs, modifier = Modifier.fillMaxWidth())
        EdgeButton(stringResource(R.string.restart_server), vm::restartSystemServer, modifier = Modifier.fillMaxWidth(), tone = EdgeTone.Danger)
        Text(
            stringResource(R.string.restart_server_hint),
            color = Mist,
            style = MaterialTheme.typography.bodySmall,
        )
        EdgeButton(stringResource(R.string.restart_systemui), vm::restartSystemUi, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.allowlist), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.whitelist_hint), color = Mist, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = whitelist,
            onValueChange = { whitelist = it },
            label = { Text(stringResource(R.string.package_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        EdgeButton(
            stringResource(R.string.add_exception),
            {
                val pkg = whitelist.trim()
                if (pkg.isNotEmpty()) {
                    vm.setWhitelisted(pkg, true)
                    whitelist = ""
                }
            },
            enabled = whitelist.isNotBlank(),
        )
        config.whitelist.forEach { pkg ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(pkg, modifier = Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                EdgeButton(stringResource(R.string.remove), { vm.setWhitelisted(pkg, false) }, tone = EdgeTone.Danger)
            }
        }
        Text(
            stringResource(R.string.lsposed_hint),
            color = Mist,
            style = MaterialTheme.typography.bodyMedium,
        )
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                color = Mist,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            val linkLabel = stringResource(R.string.about_link_label)
            val githubWord = stringResource(R.string.about_github)
            val linkColor = MaterialTheme.colorScheme.primary
            Text(
                buildAnnotatedString {
                    append(linkLabel)
                    append(" ")
                    withStyle(
                        SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ) {
                        append(githubWord)
                    }
                },
                modifier = Modifier.clickable {
                    uriHandler.openUri("https://github.com/nickstokes215/toast-notifications-blocker")
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.about_author),
                color = Mist,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun writeText(context: android.content.Context, uri: Uri, text: String) {
    context.contentResolver.openOutputStream(uri)?.use { stream ->
        stream.write(text.toByteArray())
    }
}
