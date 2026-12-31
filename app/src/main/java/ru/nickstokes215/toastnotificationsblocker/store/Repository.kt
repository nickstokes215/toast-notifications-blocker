package ru.nickstokes215.toastnotificationsblocker.store

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.UserManager
import android.util.Log
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.ipc.RootBridge
import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.Rule
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors

class Repository private constructor(private val app: Context) {
    private val storage = app.createDeviceProtectedStorageContext()
    private val logFile = File(storage.filesDir, Ids.LOG_NAME)
    private val hitsFile = File(storage.filesDir, "hits.json")
    private val lock = Any()
    private val rootPublish = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "toast-blocker-root").apply { isDaemon = true }
    }
    @Volatile private var publishedVersion = Long.MIN_VALUE

    private val _config = MutableStateFlow(readConfig())
    private val _logs = MutableStateFlow(readLogs())
    private val _hits = MutableStateFlow(readHits())
    private val _root = MutableStateFlow<Boolean?>(null)

    val config: StateFlow<BlockerConfig> = _config.asStateFlow()
    val logs: StateFlow<List<ToastEvent>> = _logs.asStateFlow()
    val hits: StateFlow<Map<String, Long>> = _hits.asStateFlow()
    val rootAvailable: StateFlow<Boolean?> = _root.asStateFlow()

    fun token(): String = _config.value.token

    fun update(block: (BlockerConfig) -> BlockerConfig) {
        synchronized(lock) {
            val current = _config.value
            val edited = block(current)
            val next = edited.copy(
                schema = 1,
                version = current.version + 1,
                updatedAt = System.currentTimeMillis(),
                logLimit = edited.logLimit.coerceIn(20, 1000),
            )
            _config.value = next
            if (_logs.value.size > next.logLimit) {
                val trimmed = _logs.value.take(next.logLimit)
                _logs.value = trimmed
                writeLogs(trimmed)
            }
            persist(next)
        }
    }

    fun upsertRule(rule: Rule) {
        update { current ->
            val without = current.rules.filterNot { it.id == rule.id }
            current.copy(rules = listOf(rule) + without)
        }
    }

    fun deleteRule(id: String) {
        update { current -> current.copy(rules = current.rules.filterNot { it.id == id }) }
    }

    fun setRuleEnabled(id: String, enabled: Boolean) {
        update { current ->
            current.copy(rules = current.rules.map { if (it.id == id) it.copy(enabled = enabled) else it })
        }
    }

    fun setAppBlocked(packageName: String, blocked: Boolean) {
        update { current ->
            val blocks = current.appBlocks.toMutableSet()
            val white = current.whitelist.toMutableSet()
            if (blocked) {
                blocks.add(packageName)
                white.remove(packageName)
            } else {
                blocks.remove(packageName)
            }
            current.copy(appBlocks = blocks.toList(), whitelist = white.toList())
        }
    }

    fun setWhitelisted(packageName: String, allow: Boolean) {
        update { current ->
            val blocks = current.appBlocks.toMutableSet()
            val white = current.whitelist.toMutableSet()
            if (allow) {
                white.add(packageName)
                blocks.remove(packageName)
            } else {
                white.remove(packageName)
            }
            current.copy(appBlocks = blocks.toList(), whitelist = white.toList())
        }
    }

    fun setLogLimit(limit: Int) {
        update { it.copy(logLimit = limit.coerceIn(20, 1000)) }
    }

    fun setVerbose(verbose: Boolean) {
        update { it.copy(verbose = verbose) }
    }

    fun setPaused(paused: Boolean) {
        update { it.copy(paused = paused) }
    }

    fun setCollapseLog(collapse: Boolean) {
        update { it.copy(collapseLog = collapse) }
    }

    fun setCountHits(count: Boolean) {
        update { it.copy(countHits = count) }
    }

    fun resetHits() {
        synchronized(lock) {
            _hits.value = emptyMap()
            writeHits(emptyMap())
        }
        update { it.copy(hitsEpoch = it.hitsEpoch + 1L) }
    }

    fun resetRuleHits(id: String) {
        synchronized(lock) {
            val next = HashMap(_hits.value)
            next.remove(id)
            _hits.value = next
            writeHits(next)
        }
        update { cfg ->
            val zeros = HashMap(cfg.hitZeros)
            zeros[id] = System.currentTimeMillis()
            cfg.copy(hitZeros = zeros)
        }
    }

    fun setRulePinned(id: String, pinned: Boolean) {
        update { cfg ->
            cfg.copy(rules = cfg.rules.map { if (it.id == id) it.copy(pinned = pinned) else it })
        }
    }

    fun importJson(raw: String) {
        val parsed = ConfigJson.parse(raw, keepToken = _config.value.token)
        update { parsed.copy(token = parsed.token.ifBlank { it.token }) }
    }

    fun exportJson(): String = ConfigJson.toJson(_config.value)

    /**
     * Сохраняет текущий конфиг в [Ids.BACKUP_FILE].
     * Сначала обычная запись, при отказе — через root.
     */
    fun backupToSdcard(): Boolean {
        val json = exportJson()
        val file = File(Ids.BACKUP_FILE)
        return try {
            file.parentFile?.mkdirs()
            file.writeText(json)
            true
        } catch (_: Throwable) {
            RootBridge.writeTextFile(Ids.BACKUP_FILE, json)
        }
    }

    /** Читает [Ids.BACKUP_FILE] и применяет как importJson. */
    fun restoreFromSdcard(): Boolean {
        val raw = try {
            val file = File(Ids.BACKUP_FILE)
            if (file.isFile) file.readText() else null
        } catch (_: Throwable) {
            null
        } ?: RootBridge.readTextFile(Ids.BACKUP_FILE) ?: return false
        importJson(raw)
        return true
    }

    fun clearLogs() {
        synchronized(lock) {
            _logs.value = emptyList()
            writeLogs(emptyList())
        }
    }

    fun append(event: ToastEvent) {
        synchronized(lock) {
            absorb(_logs.value, listOf(event))
            val merged = merge(_logs.value, listOf(event), _config.value.logLimit)
            _logs.value = merged
            writeLogs(merged)
        }
    }

    fun mergeEvents(events: List<ToastEvent>) {
        if (events.isEmpty()) return
        synchronized(lock) {
            absorb(_logs.value, events)
            val merged = merge(_logs.value, events, _config.value.logLimit)
            _logs.value = merged
            writeLogs(merged)
        }
    }

    fun requestDump() {
        try {
            app.sendBroadcast(
                Intent(Ids.ACTION_REQUEST_DUMP)
                    .setPackage("android")
                    .putExtra("token", _config.value.token),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "dump request failed", t)
        }
    }

    fun pullFromRoot(): Boolean {
        val raw = RootBridge.readSystemLog()
        if (raw == null) {
            if (_root.value == null) _root.value = false
            return false
        }
        _root.value = true
        return try {
            mergeEvents(ConfigJson.parseEvents(raw))
            val hitsRaw = RootBridge.readSystemHits()
            if (hitsRaw != null) {
                val remoteEpoch = ConfigJson.hitsEpochOf(hitsRaw)
                if (remoteEpoch >= _config.value.hitsEpoch) {
                    mergeRemoteHits(hitsRaw)
                }
            }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "root log parse", t)
            false
        }
    }

    fun publishRootConfig(): Boolean {
        val json = ConfigJson.toJson(_config.value)
        val tmp = File(app.cacheDir, "tb-config.json")
        tmp.writeText(json)
        val ok = RootBridge.publishConfig(tmp)
        _root.value = ok || _root.value == true
        return ok
    }

    private fun readConfig(): BlockerConfig {
        val raw = readPrefs()
        if (raw.isNullOrBlank()) {
            val created = ConfigJson.empty()
            persist(created)
            return created
        }
        return try {
            ConfigJson.parse(raw)
        } catch (t: Throwable) {
            Log.e(TAG, "config parse", t)
            val created = ConfigJson.empty()
            persist(created)
            created
        }
    }

    private fun readPrefs(): String? {
        for (ctx in contexts()) {
            for (mode in intArrayOf(Context.MODE_PRIVATE, Context.MODE_WORLD_READABLE)) {
                try {
                    val value = ctx.getSharedPreferences(Ids.PREFS, mode).getString(Ids.KEY_JSON, null)
                    if (!value.isNullOrBlank()) return value
                } catch (_: Throwable) {
                }
            }
        }
        return null
    }

    private fun persist(config: BlockerConfig) {
        val json = ConfigJson.toJson(config)
        for (ctx in contexts()) {
            writePrefs(ctx, json, config.version)
            relax(ctx)
        }
        try {
            val copy = File(storage.filesDir, "config.json")
            copy.writeText(json)
        } catch (t: Throwable) {
            Log.w(TAG, "config file", t)
        }
        val snapshotVersion = config.version
        rootPublish.execute {
            if (snapshotVersion < publishedVersion) return@execute
            try {
                val tmp = File(app.cacheDir, "tb-config.json")
                tmp.writeText(json)
                val ok = RootBridge.publishConfig(tmp)
                if (ok) {
                    if (snapshotVersion > publishedVersion) publishedVersion = snapshotVersion
                    _root.value = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "root publish", t)
            }
        }
    }

    private fun writePrefs(ctx: Context, json: String, version: Long) {
        for (mode in intArrayOf(Context.MODE_PRIVATE, Context.MODE_WORLD_READABLE)) {
            try {
                prefs(ctx, mode).edit()
                    .putString(Ids.KEY_JSON, json)
                    .putLong(Ids.KEY_VERSION, version)
                    .commit()
            } catch (_: Throwable) {
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun prefs(ctx: Context, mode: Int): SharedPreferences {
        return ctx.getSharedPreferences(Ids.PREFS, mode)
    }

    private fun relax(ctx: Context) {
        try {
            val data = File(ctx.applicationInfo.dataDir)
            data.setExecutable(true, false)
            val dir = File(data, "shared_prefs")
            dir.setExecutable(true, false)
            dir.setReadable(true, false)
            File(dir, "${Ids.PREFS}.xml").setReadable(true, false)
        } catch (_: Throwable) {
        }
    }

    private fun contexts(): List<Context> {
        val out = ArrayList<Context>(2)
        out.add(storage)
        val unlocked = try {
            app.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
        } catch (_: Throwable) {
            true
        }
        if (unlocked) out.add(app)
        return out
    }

    private fun absorb(current: List<ToastEvent>, incoming: List<ToastEvent>) {
        if (!_config.value.countHits) return
        val known = HashSet<Long>(current.size)
        for (event in current) known.add(event.id)
        val fresh = incoming.filter { it.id !in known && !it.ruleId.isNullOrBlank() }
        if (fresh.isEmpty()) return
        val next = HashMap(_hits.value)
        for (event in fresh) {
            val id = event.ruleId ?: continue
            next[id] = (next[id] ?: 0L) + 1L
        }
        _hits.value = next
        writeHits(next)
    }

    private fun mergeRemoteHits(raw: String) {
        val remote = ConfigJson.parseHits(raw)
        val remoteZeros = ConfigJson.parseHitZeros(raw)
        synchronized(lock) {
            val next = HashMap(_hits.value)
            val zeros = _config.value.hitZeros
            for ((id, count) in remote) {
                val need = zeros[id] ?: 0L
                val have = remoteZeros[id] ?: 0L
                if (need > 0L && have < need) continue
                next[id] = maxOf(next[id] ?: 0L, count)
            }
            for ((id, stamp) in zeros) {
                val have = remoteZeros[id] ?: 0L
                if (have >= stamp && id !in remote) next.remove(id)
            }
            _hits.value = next
            writeHits(next)
        }
    }

    private fun readHits(): Map<String, Long> {
        return try {
            if (!hitsFile.exists()) emptyMap() else ConfigJson.parseHits(hitsFile.readText())
        } catch (t: Throwable) {
            Log.e(TAG, "hits read", t)
            emptyMap()
        }
    }

    private fun writeHits(hits: Map<String, Long>) {
        try {
            val tmp = File(storage.filesDir, "hits.json.tmp")
            tmp.writeText(ConfigJson.hitsToJson(hits))
            if (hitsFile.exists()) hitsFile.delete()
            if (!tmp.renameTo(hitsFile)) {
                hitsFile.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "hits write", t)
        }
    }

    private fun readLogs(): List<ToastEvent> {
        return try {
            if (!logFile.exists()) emptyList() else ConfigJson.parseEvents(logFile.readText())
        } catch (t: Throwable) {
            Log.e(TAG, "log read", t)
            emptyList()
        }
    }

    private fun writeLogs(events: List<ToastEvent>) {
        try {
            val tmp = File(storage.filesDir, "${Ids.LOG_NAME}.tmp")
            tmp.writeText(ConfigJson.eventsToJson(events))
            if (logFile.exists()) logFile.delete()
            if (!tmp.renameTo(logFile)) {
                logFile.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "log write", t)
        }
    }

    private fun merge(current: List<ToastEvent>, incoming: List<ToastEvent>, limit: Int): List<ToastEvent> {
        val map = LinkedHashMap<Long, ToastEvent>()
        for (event in current) map[event.id] = event
        for (event in incoming) map[event.id] = event
        return map.values.sortedByDescending { it.timestamp }.take(limit)
    }

    companion object {
        private const val TAG = "ToastBlocker"
        @Volatile private var instance: Repository? = null

        fun get(context: Context): Repository {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }
        }
    }
}
