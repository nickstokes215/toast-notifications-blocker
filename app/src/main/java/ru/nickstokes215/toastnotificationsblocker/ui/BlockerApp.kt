package ru.nickstokes215.toastnotificationsblocker.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import ru.nickstokes215.toastnotificationsblocker.R

import ru.nickstokes215.toastnotificationsblocker.ui.theme.ToastBlockerTheme

private enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Log(R.string.tab_log, Icons.Filled.Article),
    Rules(R.string.tab_rules, Icons.Filled.Rule),
    Apps(R.string.tab_apps, Icons.Filled.Apps),
    Settings(R.string.tab_settings, Icons.Filled.Settings),
}

@Composable
fun BlockerApp(vm: BlockerViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(Tab.Log) }
    val theme by vm.theme.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    LaunchedEffect(vm) {
        vm.openRulesTab.collect { tab = Tab.Rules }
    }
    ToastBlockerTheme(theme) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(item.icon, contentDescription = stringResource(item.label)) },
                        label = { Text(stringResource(item.label)) },
                    )
                }
            }
        },
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.Log -> LogScreen(vm)
                Tab.Rules -> RulesScreen(vm)
                Tab.Apps -> AppsScreen(vm)
                Tab.Settings -> SettingsScreen(vm)
            }
        }
    }
    }
}
