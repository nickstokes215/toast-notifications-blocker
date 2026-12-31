package ru.nickstokes215.toastnotificationsblocker.ui

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.Manifest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ru.nickstokes215.toastnotificationsblocker.ipc.ModuleProbe
import ru.nickstokes215.toastnotificationsblocker.ipc.ModuleStatus
import ru.nickstokes215.toastnotificationsblocker.ipc.RootBridge
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.model.MatchMode
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.RuleAction
import ru.nickstokes215.toastnotificationsblocker.model.RuleDraft
import ru.nickstokes215.toastnotificationsblocker.model.RuleRole
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import ru.nickstokes215.toastnotificationsblocker.store.Repository
import ru.nickstokes215.toastnotificationsblocker.ui.theme.ThemeMode
import ru.nickstokes215.toastnotificationsblocker.R
import ru.nickstokes215.toastnotificationsblocker.ui.theme.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class AppInfo(
    val packageName: String,
    val label: String,
    val system: Boolean,
)

/** Счётчики записей журнала за последние 24 часа. */
data class DayStats(
    val blocked: Int,
    val replaced: Int,
    val observed: Int,
    val passed: Int,
)

/** Фильтр журнала по сработавшему правилу. */
data class LogRuleFilter(
    val ruleId: String,
    val ruleName: String,
)

class BlockerViewModel(app: Application) : AndroidViewModel(app) {
    private val strings = app.resources
    private val repo = Repository.get(app)
    val config = repo.config
    val logs = repo.logs
    val hits = repo.hits
    val rootAvailable = repo.rootAvailable

    private val _status = MutableStateFlow(ModuleProbe.read(app))
    val status = _status.asStateFlow()

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps = _apps.asStateFlow()

    private val _packagesAllowed = MutableStateFlow(false)
    val packagesAllowed = _packagesAllowed.asStateFlow()

    private val _theme = MutableStateFlow(UiPrefs.read(app))
    val theme = _theme.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private val _ruleDraft = MutableStateFlow<RuleDraft?>(null)
    val ruleDraft = _ruleDraft.asStateFlow()

    private val _logRuleFilter = MutableStateFlow<LogRuleFilter?>(null)
    val logRuleFilter = _logRuleFilter.asStateFlow()

    /** Сигнал переключить вкладку на Правила после открытия черновика из журнала. */
    private val _openRulesTab = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openRulesTab = _openRulesTab.asSharedFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            refreshAccess()
            _apps.value = loadApps()
            repo.requestDump()
            repo.pullFromRoot()
        }
    }

    fun refreshStatus() {
        val wasAllowed = _packagesAllowed.value
        _status.value = ModuleProbe.read(getApplication())
        refreshAccess()
        if (_packagesAllowed.value && (!wasAllowed || _apps.value.isEmpty())) {
            viewModelScope.launch(Dispatchers.IO) { _apps.value = loadApps() }
        }
    }

    fun reloadApps() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshAccess()
            _apps.value = loadApps()
        }
    }

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.requestDump()
            val root = repo.pullFromRoot()
            _messages.emit(if (root) strings.getString(R.string.msg_log_root) else strings.getString(R.string.msg_log_dump))
            refreshStatus()
        }
    }

    fun upsertRule(rule: Rule) = repo.upsertRule(rule)

    fun deleteRule(id: String) = repo.deleteRule(id)

    fun setRuleEnabled(id: String, enabled: Boolean) = repo.setRuleEnabled(id, enabled)

    fun setAppBlocked(packageName: String, blocked: Boolean) = repo.setAppBlocked(packageName, blocked)

    fun setWhitelisted(packageName: String, allow: Boolean) = repo.setWhitelisted(packageName, allow)

    fun setLogLimit(limit: Int) = repo.setLogLimit(limit)

    fun setVerbose(verbose: Boolean) = repo.setVerbose(verbose)

    fun setPaused(paused: Boolean) = repo.setPaused(paused)

    fun setCollapseLog(collapse: Boolean) = repo.setCollapseLog(collapse)

    fun setCountHits(count: Boolean) = repo.setCountHits(count)

    fun resetHits() {
        repo.resetHits()
        tell(strings.getString(R.string.msg_hits_reset))
    }

    fun resetRuleHits(id: String) {
        repo.resetRuleHits(id)
        tell(strings.getString(R.string.msg_hits_reset_one))
    }

    fun setRulePinned(id: String, pinned: Boolean) = repo.setRulePinned(id, pinned)

    fun clearLogs() {
        repo.clearLogs()
        tell(strings.getString(R.string.msg_log_cleared))
    }

    fun exportJson(): String = repo.exportJson()

    fun importJson(raw: String) {
        try {
            repo.importJson(raw)
            tell(strings.getString(R.string.msg_imported))
        } catch (t: Throwable) {
            tell(t.message ?: strings.getString(R.string.msg_bad_json))
        }
    }

    fun dayStats(): DayStats {
        val since = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        var blocked = 0
        var replaced = 0
        var observed = 0
        var passed = 0
        for (event in logs.value) {
            if (event.timestamp < since) continue
            when (event.status) {
                ToastStatus.BLOCKED -> blocked++
                ToastStatus.REPLACED -> replaced++
                ToastStatus.OBSERVED -> observed++
                ToastStatus.PASSED -> passed++
            }
        }
        return DayStats(blocked, replaced, observed, passed)
    }

    fun backupConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repo.backupToSdcard()
            tell(
                if (ok) {
                    strings.getString(R.string.msg_backup_ok, Ids.BACKUP_FILE)
                } else {
                    strings.getString(R.string.msg_backup_fail, Ids.BACKUP_FILE)
                },
            )
        }
    }

    fun restoreConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ok = repo.restoreFromSdcard()
                tell(
                    if (ok) {
                        strings.getString(R.string.msg_restore_ok)
                    } else {
                        strings.getString(R.string.msg_restore_fail, Ids.BACKUP_FILE)
                    },
                )
            } catch (t: Throwable) {
                tell(t.message ?: strings.getString(R.string.msg_bad_json))
            }
        }
    }

    fun quickBlockText(packageName: String, text: String) {
        if (text.isBlank()) return
        repo.upsertRule(
            Rule(
                id = UUID.randomUUID().toString(),
                enabled = true,
                name = text.take(48),
                packageName = packageName,
                mode = MatchMode.EQUALS,
                pattern = text,
                ignoreCase = false,
                action = RuleAction.BLOCK,
                replacement = "",
                role = RuleRole.FILTER,
                priority = 50,
                createdAt = System.currentTimeMillis(),
                tag = "",
            ),
        )
        tell(strings.getString(R.string.msg_text_blocked, packageName))
    }

    fun quickAllowText(packageName: String, text: String, mode: MatchMode) {
        if (text.isBlank()) return
        val existing = config.value.rules.firstOrNull { rule ->
            rule.role == RuleRole.EXCEPTION &&
                rule.packageName == packageName &&
                rule.pattern == text &&
                rule.mode == mode
        }
        if (existing != null) {
            if (!existing.enabled) setRuleEnabled(existing.id, true)
            tell(strings.getString(R.string.msg_already_allowed, packageName))
            return
        }
        repo.upsertRule(
            Rule(
                id = UUID.randomUUID().toString(),
                enabled = true,
                name = strings.getString(R.string.allow_named, text.take(40)),
                packageName = packageName,
                mode = mode,
                pattern = text,
                ignoreCase = true,
                action = RuleAction.BLOCK,
                replacement = "",
                role = RuleRole.EXCEPTION,
                priority = 80,
                createdAt = System.currentTimeMillis(),
                tag = "",
            ),
        )
        tell(strings.getString(R.string.msg_text_allowed))
    }

    /** Открыть редактор замены с текстом из журнала. */
    fun openReplaceFromLog(event: ToastEvent) {
        if (event.text.isBlank()) return
        _ruleDraft.value = RuleDraft(
            rule = Rule(
                id = "new",
                enabled = true,
                name = event.text.take(48),
                packageName = event.packageName,
                mode = MatchMode.EQUALS,
                pattern = event.text,
                ignoreCase = false,
                action = RuleAction.REPLACE,
                replacement = "",
                role = RuleRole.FILTER,
                priority = 50,
                createdAt = System.currentTimeMillis(),
                tag = "",
            ),
            sample = event.text,
            isNew = true,
        )
        viewModelScope.launch { _openRulesTab.emit(Unit) }
    }

    fun clearRuleDraft() {
        _ruleDraft.value = null
    }

    fun filterLogByRule(ruleId: String?, ruleName: String?) {
        if (ruleId.isNullOrBlank() && ruleName.isNullOrBlank()) {
            _logRuleFilter.value = null
            return
        }
        _logRuleFilter.value = LogRuleFilter(ruleId.orEmpty(), ruleName.orEmpty())
    }

    fun clearLogRuleFilter() {
        _logRuleFilter.value = null
    }

    fun liftPackageBlock(packageName: String) {
        repo.setAppBlocked(packageName, false)
        if (isSystemSurface(packageName)) {
            repo.setAppBlocked("android", false)
            repo.setAppBlocked("com.android.systemui", false)
            repo.setAppBlocked("com.oplus.systemui", false)
        }
        tell(strings.getString(R.string.msg_package_lifted, packageName))
    }

    fun setTheme(mode: ThemeMode) {
        _theme.value = mode
        UiPrefs.write(getApplication(), mode)
    }

    fun restartPackage(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartPackage(packageName)
            tell(if (ok) strings.getString(R.string.msg_restart_pkg, packageName) else strings.getString(R.string.msg_restart_pkg_fail, packageName))
        }
    }

    fun restartSystemUi() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartSystemUi()
            tell(if (ok) strings.getString(R.string.msg_systemui) else strings.getString(R.string.msg_systemui_fail))
        }
    }

    fun restartSystemServer() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartSystemServer()
            tell(if (ok) strings.getString(R.string.msg_server) else strings.getString(R.string.msg_server_fail))
        }
    }

    fun quickBlockApp(packageName: String) {
        repo.setAppBlocked(packageName, true)
        tell(strings.getString(R.string.msg_app_blocked, packageName))
    }

    fun labelOf(packageName: String): String {
        return _apps.value.firstOrNull { it.packageName == packageName }?.label ?: packageName
    }

    private fun isSystemSurface(packageName: String): Boolean {
        val value = packageName.lowercase()
        return value == "android" || value == "com.android.systemui" || value == "com.oplus.systemui"
    }

    private fun tell(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }

    private fun refreshAccess() {
        val granted = getApplication<Application>().checkSelfPermission(Manifest.permission.QUERY_ALL_PACKAGES) ==
            PackageManager.PERMISSION_GRANTED
        _packagesAllowed.value = granted
    }

    private fun loadApps(): List<AppInfo> {
        if (!_packagesAllowed.value) return emptyList()
        val pm = getApplication<Application>().packageManager
        return try {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
                .map { info ->
                    AppInfo(
                        packageName = info.packageName,
                        label = info.loadLabel(pm)?.toString()?.ifBlank { info.packageName } ?: info.packageName,
                        system = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    )
                }
                .sortedBy { it.label.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
