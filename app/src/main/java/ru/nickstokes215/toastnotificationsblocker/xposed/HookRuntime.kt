package ru.nickstokes215.toastnotificationsblocker.xposed

import android.content.Context
import android.os.Binder
import android.util.Log
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import org.json.JSONObject
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.engine.CompiledConfig
import ru.nickstokes215.toastnotificationsblocker.engine.RuleEngine
import ru.nickstokes215.toastnotificationsblocker.model.BlockerConfig
import ru.nickstokes215.toastnotificationsblocker.model.Decision
import ru.nickstokes215.toastnotificationsblocker.model.ToastStatus
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Runtime state shared by hooks inside system_server / SystemUI.
 * Config is loaded from XSharedPreferences or /data/system file; higher version wins.
 */
object HookRuntime {
    private const val TAG = "TNB.Hook"

    private val compiledRef = AtomicReference<CompiledConfig?>(null)
    private val configVersion = AtomicLong(-1)
    private val systemContextRef = AtomicReference<Context?>(null)

    @Volatile
    var lastRefreshMs: Long = 0L
        private set

    fun setSystemContext(ctx: Context?) {
        if (ctx != null) systemContextRef.set(ctx.applicationContext ?: ctx)
    }

    fun getSystemContext(): Context? = systemContextRef.get()

    fun refreshIfNeeded(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshMs < 2_000L) return
        lastRefreshMs = now
        try {
            val fromFile = readFileConfig()
            val fromPrefs = readPrefsConfig()
            val chosen = when {
                fromFile != null && fromPrefs != null ->
                    if (fromFile.version >= fromPrefs.version) fromFile else fromPrefs
                fromFile != null -> fromFile
                fromPrefs != null -> fromPrefs
                else -> null
            }
            if (chosen != null) {
                val v = chosen.version.toLong()
                // Only upgrade; never downgrade in-process.
                if (v > configVersion.get()) {
                    compiledRef.set(RuleEngine.compile(chosen))
                    configVersion.set(v)
                    XposedBridge.log("$TAG config v=$v applied")
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    fun decide(packageName: String, text: String?): Decision {
        refreshIfNeeded()
        val compiled = compiledRef.get()
        return if (compiled == null) {
            Decision(ToastStatus.OBSERVED, null, null, "no_config")
        } else {
            compiled.decide(packageName, text)
        }
    }

    fun logEvent(
        packageName: String,
        text: String?,
        decision: Decision,
    ) {
        try {
            val o = JSONObject()
            o.put("id", UUID.randomUUID().toString())
            o.put("ts", System.currentTimeMillis())
            o.put("pkg", packageName)
            if (text != null) o.put("text", text.take(500))
            o.put("status", decision.status.name)
            if (decision.replacement != null) o.put("replacement", decision.replacement)
            if (decision.ruleId != null) o.put("ruleId", decision.ruleId)
            if (decision.ruleName != null) o.put("ruleName", decision.ruleName)
            if (decision.reason != null) o.put("reason", decision.reason)
            appendLogLine(o.toString())
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }

    private fun appendLogLine(line: String) {
        try {
            val f = File("/data/system/toast_blocker_log.jsonl")
            f.parentFile?.mkdirs()
            f.appendText(line + "\n")
            // keep file from growing forever
            if (f.length() > 2_000_000) {
                val lines = f.readLines().takeLast(400)
                f.writeText(lines.joinToString("\n") + "\n")
            }
        } catch (t: Throwable) {
            // ignore write failures in restricted contexts
        }
    }

    private fun readFileConfig(): BlockerConfig? {
        return try {
            val f = File("/data/system/toast_blocker_config.json")
            if (!f.exists()) return null
            val raw = f.readText()
            if (raw.isBlank()) return null
            ConfigJson.parse(raw)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readPrefsConfig(): BlockerConfig? {
        return try {
            val prefs = XSharedPreferences(Ids.PACKAGE, Ids.PREFS)
            prefs.makeWorldReadable()
            prefs.reload()
            val raw = prefs.getString(Ids.KEY_CONFIG, null) ?: return null
            ConfigJson.parse(raw)
        } catch (_: Throwable) {
            null
        }
    }

    fun publishFromModule(json: String) {
        try {
            val f = File("/data/system/toast_blocker_config.json")
            f.parentFile?.mkdirs()
            f.writeText(json)
            refreshIfNeeded(force = true)
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }
}
