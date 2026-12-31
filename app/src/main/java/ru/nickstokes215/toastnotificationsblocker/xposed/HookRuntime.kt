package ru.nickstokes215.toastnotificationsblocker.xposed

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.Settings
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.engine.CompiledConfig
import ru.nickstokes215.toastnotificationsblocker.engine.RuleEngine
import ru.nickstokes215.toastnotificationsblocker.model.ToastEvent
import ru.nickstokes215.toastnotificationsblocker.model.ToastKind
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.lang.reflect.Method
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

/**
 * Состояние хука живёт в процессе system_server / приложения.
 * Конфиг читается из памяти; диск трогаем не чаще раза в 800 мс.
 * Любая ошибка глушится: system_server не должен падать из-за модуля.
 */
object HookRuntime {
    private const val REFRESH_MS = 800L
    private const val PROVIDER_GAP_MS = 5_000L
    private const val HEARTBEAT_MS = 30_000L

    @Volatile
    var systemContext: Context? = null

    @Volatile
    var diag: String = "boot"

    @Volatile
    private var compiled: CompiledConfig = RuleEngine.compile(ConfigJson.empty(token = ""))

    @Volatile
    private var loadedVersion: Long = Long.MIN_VALUE

    @Volatile
    private var channel: String = "none"

    private var lastRefresh = 0L
    private var lastProvider = 0L
    private var lastHeartbeat = 0L
    private var dumpRegistered = false

    private val ids = AtomicLong(System.currentTimeMillis() * 1000)
    private val recentLog = HashMap<String, Long>()
    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "toast-blocker-io").apply { isDaemon = true }
    }
    private val logLock = Any()
    private val memoryLog = ArrayDeque<ToastEvent>()

    private val prefs by lazy {
        XSharedPreferences(Ids.PACKAGE, Ids.PREFS)
    }

    fun current(): CompiledConfig {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRefresh < REFRESH_MS && loadedVersion != Long.MIN_VALUE) return compiled
        lastRefresh = now
        return try {
            refresh(now)
        } catch (t: Throwable) {
            XposedBridge.log(t)
            compiled
        }
    }

    fun noteHooks(nmsCount: Int, toastShow: Boolean) {
        diag = "nms=$nmsCount toastShow=${if (toastShow) 1 else 0} cfg=$channel v=$loadedVersion"
        io.execute {
            try {
                touchHeartbeat(force = true)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    fun ensureContext(candidate: Context?) {
        if (candidate == null) return
        if (systemContext == null) systemContext = candidate.applicationContext ?: candidate
        if (!dumpRegistered) registerDumpReceiver()
    }

    fun captureSystemContext() {
        try {
            val threadClass = Class.forName("android.app.ActivityThread")
            val thread = threadClass.getMethod("currentActivityThread").invoke(null) ?: return
            val context = try {
                threadClass.getMethod("getSystemContext").invoke(thread) as? Context
            } catch (_: Throwable) {
                threadClass.getMethod("currentApplication").invoke(null) as? Context
            }
            ensureContext(context)
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    fun publish(
        packageName: String,
        text: String,
        kind: ToastKind,
        status: ToastStatus,
        ruleId: String?,
        ruleName: String?,
        resultText: String? = null,
    ) {
        val event = ToastEvent(
            id = ids.incrementAndGet(),
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            text = text.take(4000),
            resultText = resultText?.take(4000),
            kind = kind,
            status = status,
            ruleId = ruleId,
            ruleName = ruleName,
        )
        val key = "${event.packageName}|${event.text}|${event.status}|${event.timestamp / 400}"
        val now = SystemClock.elapsedRealtime()
        synchronized(recentLog) {
            val previous = recentLog[key]
            if (previous != null && now - previous < 400) return
            recentLog[key] = now
            if (recentLog.size > 80) {
                val iterator = recentLog.entries.iterator()
                while (iterator.hasNext()) {
                    if (now - iterator.next().value > 3_000) iterator.remove()
                }
            }
        }
        val config = compiled.source
        if (config.paused) return
        val ruleId = event.ruleId
        if (config.countHits && !ruleId.isNullOrBlank()) bumpHit(ruleId)
        synchronized(logLock) {
            memoryLog.addFirst(event)
            while (memoryLog.size > config.logLimit) memoryLog.removeLast()
        }
        val token = config.token
        val verbose = config.verbose
        val snapshot = synchronized(logLock) { memoryLog.toList() }
        io.execute {
            try {
                writeLogFile(snapshot)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
            try {
                deliver(event, token)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
            try {
                touchHeartbeat(force = false)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
            if (verbose) {
                XposedBridge.log(
                    "ToastBlocker ${status.name} ${event.packageName}: ${event.text.take(180)}",
                )
            }
        }
    }

    fun cancel(param: XC_MethodHook.MethodHookParam) {
        val type = (param.method as? Method)?.returnType
        // boolean нельзя закрывать null: вызывающий код сделает unbox и уронит system_server.
        param.result = when (type) {
            java.lang.Boolean.TYPE -> false
            Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            else -> null
        }
    }

    private fun refresh(now: Long): CompiledConfig {
        var bestJson: String? = null
        var bestVersion = Long.MIN_VALUE
        var bestFrom = channel
        try {
            prefs.reload()
            val version = prefs.getLong(Ids.KEY_VERSION, -1L)
            val json = prefs.getString(Ids.KEY_JSON, null)
            if (!json.isNullOrBlank() && version >= bestVersion) {
                bestJson = json
                bestVersion = version
                bestFrom = "xsp"
            }
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
        try {
            val file = File(Ids.CONFIG_FILE)
            if (file.canRead()) {
                val json = file.readText()
                if (json.isNotBlank()) {
                    val parsedVersion = try {
                        ConfigJson.parse(json).version
                    } catch (_: Throwable) {
                        -1L
                    }
                    if (parsedVersion >= bestVersion) {
                        bestJson = json
                        bestVersion = parsedVersion
                        bestFrom = "system-file"
                    }
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
        if (bestJson != null && bestVersion != loadedVersion) {
            applyJson(bestJson, bestFrom)
            return compiled
        }
        if (bestJson != null) return compiled
        val ctx = systemContext
        if (ctx != null && now - lastProvider > PROVIDER_GAP_MS) {
            lastProvider = now
            try {
                val uri = Uri.parse("content://${Ids.AUTHORITY}/config")
                ctx.contentResolver.query(uri, arrayOf("json"), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val json = cursor.getString(0)
                        if (!json.isNullOrBlank()) {
                            val parsedVersion = try {
                                ConfigJson.parse(json).version
                            } catch (_: Throwable) {
                                -1L
                            }
                            if (parsedVersion != loadedVersion) applyJson(json, "provider")
                        }
                    }
                }
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
        return compiled
    }

    private fun applyJson(json: String, from: String) {
        val parsed = ConfigJson.parse(json)
        compiled = RuleEngine.compile(parsed)
        loadedVersion = parsed.version
        channel = from
        diag = diag.substringBefore(" cfg=") + " cfg=$channel v=$loadedVersion"
        noteEpoch(parsed.hitsEpoch)
        applyZeros(parsed.hitZeros)
        if (from == "xsp") mirrorConfig(json)
    }

    private fun mirrorConfig(json: String) {
        io.execute {
            try {
                val dir = File(Ids.SYSTEM_DIR)
                if (!dir.exists() && !dir.mkdirs()) return@execute
                val tmp = File(dir, "config.json.tmp")
                tmp.writeText(json)
                val dest = File(Ids.CONFIG_FILE)
                if (dest.exists() && !dest.delete()) {
                    dest.writeText(json)
                    tmp.delete()
                    return@execute
                }
                if (!tmp.renameTo(dest)) {
                    dest.writeText(json)
                    tmp.delete()
                }
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private val hitsLock = Any()
    private val hits = HashMap<String, Long>()
    private val appliedZeros = HashMap<String, Long>()
    private var hitsReady = false
    private var seenEpoch = Long.MIN_VALUE

    private fun applyZeros(zeros: Map<String, Long>) {
        if (zeros.isEmpty()) return
        val epoch = compiled.source.hitsEpoch
        val snapshot = synchronized(hitsLock) {
            ensureHitsLoaded()
            var changed = false
            for ((id, stamp) in zeros) {
                if (stamp <= 0L) continue
                if ((appliedZeros[id] ?: 0L) >= stamp) continue
                hits.remove(id)
                appliedZeros[id] = stamp
                changed = true
            }
            if (!changed) return
            HashMap(hits)
        }
        io.execute {
            try {
                writeHitsFile(snapshot, epoch)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private fun noteEpoch(epoch: Long) {
        val snapshot = synchronized(hitsLock) {
            ensureHitsLoaded()
            if (seenEpoch == epoch) return
            hits.clear()
            seenEpoch = epoch
            HashMap(hits)
        }
        io.execute {
            try {
                writeHitsFile(snapshot, epoch)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private fun bumpHit(ruleId: String) {
        val epoch = compiled.source.hitsEpoch
        val snapshot = synchronized(hitsLock) {
            ensureHitsLoaded()
            if (seenEpoch != epoch) {
                hits.clear()
                seenEpoch = epoch
            }
            hits[ruleId] = (hits[ruleId] ?: 0L) + 1L
            HashMap(hits)
        }
        io.execute {
            try {
                writeHitsFile(snapshot, epoch)
            } catch (t: Throwable) {
                XposedBridge.log(t)
            }
        }
    }

    private fun ensureHitsLoaded() {
        if (hitsReady) return
        val file = File(Ids.HITS_FILE)
        if (file.canRead()) {
            val raw = try {
                file.readText()
            } catch (_: Throwable) {
                ""
            }
            if (raw.isNotBlank()) {
                hits.putAll(ConfigJson.parseHits(raw))
                appliedZeros.putAll(ConfigJson.parseHitZeros(raw))
                seenEpoch = ConfigJson.hitsEpochOf(raw)
            }
        }
        if (seenEpoch == Long.MIN_VALUE) seenEpoch = 0L
        hitsReady = true
    }

    private fun writeHitsFile(snapshot: Map<String, Long>, epoch: Long) {
        val dir = File(Ids.SYSTEM_DIR)
        if (!dir.exists() && !dir.mkdirs()) return
        val body = JSONObject(ConfigJson.hitsToJson(snapshot))
        body.put("_epoch", epoch)
        val zeroMarks = synchronized(hitsLock) { HashMap(appliedZeros) }
        if (zeroMarks.isNotEmpty()) {
            val zeros = JSONObject()
            for ((id, stamp) in zeroMarks) {
                if (id.isNotBlank() && stamp > 0L) zeros.put(id, stamp)
            }
            body.put("_zeros", zeros)
        }
        val tmp = File(dir, "hits.json.tmp")
        tmp.writeText(body.toString())
        val dest = File(Ids.HITS_FILE)
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            dest.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun writeLogFile(events: List<ToastEvent>) {
        val dir = File(Ids.SYSTEM_DIR)
        if (!dir.exists() && !dir.mkdirs()) return
        val tmp = File(dir, "log.json.tmp")
        tmp.writeText(ConfigJson.eventsToJson(events))
        val dest = File(Ids.LOG_FILE)
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            dest.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun deliver(event: ToastEvent, token: String) {
        val ctx = systemContext ?: return
        if (token.isBlank()) return
        val payload = ConfigJson.eventToJson(event).toString()
        val intent = Intent().apply {
            component = ComponentName(Ids.PACKAGE, "ru.nickstokes215.toastnotificationsblocker.ipc.LogReceiver")
            action = Ids.ACTION_LOG
            putExtra("entry", payload)
            putExtra("token", token)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        ctx.sendBroadcast(intent)
        try {
            val values = android.content.ContentValues()
            values.put("entry", payload)
            values.put("token", token)
            ctx.contentResolver.insert(Uri.parse("content://${Ids.AUTHORITY}/log"), values)
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    private fun touchHeartbeat(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastHeartbeat < HEARTBEAT_MS) return
        val ctx = systemContext ?: return
        lastHeartbeat = now
        Settings.Global.putString(ctx.contentResolver, Ids.HEARTBEAT, System.currentTimeMillis().toString())
        Settings.Global.putString(ctx.contentResolver, Ids.DIAG, diag.take(900))
    }

    private fun registerDumpReceiver() {
        val ctx = systemContext ?: return
        if (dumpRegistered) return
        try {
            val thread = HandlerThread("toast-blocker-dump")
            thread.isDaemon = true
            thread.start()
            val handler = Handler(thread.looper)
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    try {
                        val token = intent.getStringExtra("token") ?: return
                        if (token != compiled.source.token || token.isBlank()) return
                        val body = synchronized(logLock) { ConfigJson.eventsToJson(memoryLog.toList()) }
                        val reply = Intent().apply {
                            component = ComponentName(Ids.PACKAGE, "ru.nickstokes215.toastnotificationsblocker.ipc.LogDumpReceiver")
                            action = Ids.ACTION_DUMP
                            putExtra("log", body)
                            putExtra("token", token)
                            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                        }
                        context.sendBroadcast(reply)
                    } catch (t: Throwable) {
                        XposedBridge.log(t)
                    }
                }
            }
            val filter = android.content.IntentFilter(Ids.ACTION_REQUEST_DUMP)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(receiver, filter, null, handler)
            }
            dumpRegistered = true
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }
}
