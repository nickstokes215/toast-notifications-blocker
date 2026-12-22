package ru.nickstokes215.toastnotificationsblocker.ui

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.ipc.ModuleProbe
import ru.nickstokes215.toastnotificationsblocker.ipc.RootBridge
import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import ru.nickstokes215.toastnotificationsblocker.store.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppRow(
    val packageName: String,
    val label: String,
    val system: Boolean,
)

class BlockerViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository.get(app)

    val config: StateFlow<BlockerConfig> = repo.config
    val logs: StateFlow<List<ToastEvent>> = repo.logs
    val rootAvailable: StateFlow<Boolean?> = repo.rootAvailable

    private val _packagesAllowed = MutableStateFlow(canQueryPackages())
    val packagesAllowed: StateFlow<Boolean> = _packagesAllowed.asStateFlow()

    private val _apps = MutableStateFlow<List<AppRow>>(emptyList())
    val apps: StateFlow<List<AppRow>> = _apps.asStateFlow()

    private val _moduleActive = MutableStateFlow(false)
    val moduleActive: StateFlow<Boolean> = _moduleActive.asStateFlow()

    private val _moduleDiag = MutableStateFlow("")
    val moduleDiag: StateFlow<String> = _moduleDiag.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        reloadApps()
        refreshModuleStatus()
        viewModelScope.launch(Dispatchers.IO) {
            repo.pullFromRoot()
        }
    }

    fun reloadApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val allowed = canQueryPackages()
            _packagesAllowed.value = allowed
            if (!allowed) {
                _apps.value = emptyList()
                return@launch
            }
            val pm = getApplication<Application>().packageManager
            val rows = try {
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .map { info ->
                        val label = try {
                            pm.getApplicationLabel(info).toString()
                        } catch (_: Throwable) {
                            info.packageName
                        }
                        val system = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        AppRow(info.packageName, label, system)
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            } catch (_: Throwable) {
                emptyList()
            }
            _apps.value = rows
        }
    }

    fun refreshModuleStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val status = ModuleProbe.read(getApplication())
            _moduleActive.value = status.active
            _moduleDiag.value = status.diag
        }
    }

    fun upsertRule(rule: Rule) {
        repo.upsertRule(rule)
    }

    fun deleteRule(id: String) {
        repo.deleteRule(id)
    }

    fun setRuleEnabled(id: String, enabled: Boolean) {
        repo.setRuleEnabled(id, enabled)
    }

    fun setAppBlocked(packageName: String, blocked: Boolean) {
        repo.setAppBlocked(packageName, blocked)
    }

    fun setWhitelisted(packageName: String, allow: Boolean) {
        repo.setWhitelisted(packageName, allow)
    }

    fun setLogLimit(limit: Int) {
        repo.setLogLimit(limit)
    }

    fun setVerbose(verbose: Boolean) {
        repo.setVerbose(verbose)
    }

    fun clearLogs() {
        repo.clearLogs()
        _message.value = "cleared"
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun exportJson(): String = repo.exportJson()

    fun importJson(raw: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.importJson(raw)
                _message.value = "imported"
            } catch (t: Throwable) {
                _message.value = "import_failed"
            }
        }
    }

    fun requestDump() {
        repo.requestDump()
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(400)
            repo.pullFromRoot()
            refreshModuleStatus()
        }
    }

    fun publishConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repo.publishRootConfig()
            _message.value = if (ok) "published" else "publish_failed"
        }
    }

    fun restartPackage(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartPackage(packageName)
            _message.value = if (ok) "restarted" else "restart_failed"
        }
    }

    fun restartSystemServer() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartSystemServer()
            _message.value = if (ok) "restarted" else "restart_failed"
        }
    }

    fun restartSystemUi() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = RootBridge.restartSystemUi()
            _message.value = if (ok) "restarted" else "restart_failed"
        }
    }

    private fun canQueryPackages(): Boolean {
        val pm = getApplication<Application>().packageManager
        return try {
            pm.getInstalledApplications(0).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }
}
