package ru.nickstokes215.toastnotificationsblocker.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.ui.theme.Mist

@Composable
fun AppsScreen(vm: BlockerViewModel) {
    val apps by vm.apps.collectAsState()
    val packagesAllowed by vm.packagesAllowed.collectAsState()
    val config by vm.config.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val blocked = config.appBlocks.map { it.lowercase() }.toSet()
    val white = config.whitelist.map { it.lowercase() }.toSet()
    val shown = apps.filter { app ->
        (showSystem || !app.system) &&
            (query.isBlank() || "${app.label} ${app.packageName}".lowercase().contains(query.trim().lowercase()))
    }
    LaunchedEffect(packagesAllowed) {
        if (packagesAllowed && apps.isEmpty()) vm.reloadApps()
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_apps),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp),
        )
        Text(
            stringResource(R.string.apps_hint),
            color = Mist,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            singleLine = true,
            label = { Text(stringResource(R.string.search_apps)) },
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.show_system), modifier = Modifier.weight(1f))
            EdgeSwitch(checked = showSystem, onCheckedChange = { showSystem = it })
        }
        Text(
            stringResource(R.string.apps_count, shown.size, apps.size),
            color = Mist,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
        if (!packagesAllowed) {
            val context = LocalContext.current
            Text(
                stringResource(R.string.no_package_access),
                color = Mist,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            EdgeButton(
                stringResource(R.string.check_access),
                { openAppSettings(context) },
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            itemsIndexed(shown, key = { _, app -> app.packageName }) { index, app ->
                val isWhite = app.packageName.lowercase() in white
                val isBlocked = app.packageName.lowercase() in blocked
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            if (app.system) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                Color.Transparent
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PackageGlyph(app.packageName, app.label)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            app.packageName,
                            color = Mist,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        EdgeButton(
                            if (isWhite) stringResource(R.string.remove_allow) else stringResource(R.string.allowlist),
                            { vm.setWhitelisted(app.packageName, !isWhite) },
                        )
                        EdgeButton(
                            stringResource(R.string.restart),
                            { vm.restartPackage(app.packageName) },
                        )
                    }
                    EdgeSwitch(
                        checked = isBlocked && !isWhite,
                        onCheckedChange = { vm.setAppBlocked(app.packageName, it) },
                        enabled = !isWhite,
                    )
                }
            }
        }
    }
}

private fun openAppSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
