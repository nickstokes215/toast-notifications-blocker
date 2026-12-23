package ru.nickstokes215.toastnotificationsblocker.store

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.UserManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.engine.CompiledConfig
import ru.nickstokes215.toastnotificationsblocker.engine.RuleEngine
import ru.nickstokes215.toastnotificationsblocker.ipc.RootBridge
import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.LogEntry
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class Repository private constructor(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(Ids.PREFS, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<BlockerConfig> = _config.asStateFlow()

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    private val _compiled = MutableStateFlow(RuleEngine.compile(_config.value))
    val compiled: StateFlow<CompiledConfig> = _compiled.asStateFlow()

    // Single-thread executor + version guard to avoid race on root publish.
    private val rootPublishExecutor = Executors.newSingleThreadExecutor()
    private val publishedVersion = AtomicLong(0)

    init {
        scope.launch {
            refreshLog()
            publishConfig(_config.value)
        }
    }

    fun loadConfig(): BlockerConfig {
        val raw = prefs.getString(Ids.KEY_CONFIG, null)
        return if (raw.isNullOrBlank()) {
            ConfigJson.defaultConfig()
        } else {
            try {
                ConfigJson.parse(raw)
            } catch (_: Throwable) {
                ConfigJson.defaultConfig()
            }
        }
    }

    fun saveConfig(config: BlockerConfig) {
        scope.launch {
            mutex.withLock {
                val next = config.copy(version = config.version + 1)
                val json = ConfigJson.stringify(next)
                prefs.edit().putString(Ids.KEY_CONFIG, json).apply()
                _config.value = next
                _compiled.value = RuleEngine.compile(next)
                publishConfig(next)
            }
        }
    }

    private fun publishConfig(config: BlockerConfig) {
        val version = config.version
        rootPublishExecutor.execute {
            if (version <= publishedVersion.get()) return@execute
            val json = ConfigJson.stringify(config)
            val ok = RootBridge.publishConfig(json)
            if (ok) {
                publishedVersion.set(version)
            }
            Log.d(TAG, "publishConfig v=$version ok=$ok")
        }
    }

    fun requestDump() {
        try {
            val intent = Intent(Ids.ACTION_DUMP).apply {
                setPackage("android")
            }
            context.sendBroadcast(intent)
        } catch (t: Throwable) {
            Log.w(TAG, "requestDump failed", t)
        }
    }

    fun refreshLog() {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                RootBridge.readSystemLog()
            }
            val entries = parseLog(text)
            _log.value = entries
        }
    }

    private fun parseLog(text: String): List<LogEntry> {
        if (text.isBlank()) return emptyList()
        val list = mutableListOf<LogEntry>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            try {
                val o = JSONObject(line)
                list.add(
                    LogEntry(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        ts = o.optLong("ts", 0L),
                        packageName = o.optString("pkg", "unknown"),
                        text = o.optString("text", null),
                        status = try {
                            ToastStatus.valueOf(o.optString("status", "OBSERVED"))
                        } catch (_: Throwable) {
                            ToastStatus.OBSERVED
                        },
                        ruleId = o.optString("ruleId", null),
                        ruleName = o.optString("ruleName", null),
                        reason = o.optString("reason", null),
                    )
                )
            } catch (_: Throwable) {
                // skip bad line
            }
        }
        return list.sortedByDescending { it.ts }.take(500)
    }

    fun addRule(rule: Rule) {
        val cur = _config.value
        saveConfig(cur.copy(rules = cur.rules + rule))
    }

    fun updateRule(rule: Rule) {
        val cur = _config.value
        saveConfig(cur.copy(rules = cur.rules.map { if (it.id == rule.id) rule else it }))
    }

    fun removeRule(id: String) {
        val cur = _config.value
        saveConfig(cur.copy(rules = cur.rules.filter { it.id != id }))
    }

    fun setWhitelist(packages: List<String>) {
        val cur = _config.value
        saveConfig(cur.copy(whitelist = packages))
    }

    fun setAppBlocks(packages: List<String>) {
        val cur = _config.value
        saveConfig(cur.copy(appBlocks = packages))
    }

    fun clearLog() {
        scope.launch {
            RootBridge.runSuResult("truncate -s 0 /data/system/toast_blocker_log.jsonl 2>/dev/null || : > /data/system/toast_blocker_log.jsonl")
            _log.value = emptyList()
        }
    }

    companion object {
        private const val TAG = "TNB.Repo"

        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository {
            return instance ?: synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }
        }
    }
}
