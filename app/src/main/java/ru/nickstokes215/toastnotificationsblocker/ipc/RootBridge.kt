package ru.nickstokes215.toastnotificationsblocker.ipc

import ru.nickstokes215.toastnotificationsblocker.Ids
import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

object RootBridge {
    private val binaries = arrayOf(
        "su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
    )

    fun publishConfig(source: File): Boolean {
        val path = source.absolutePath
        if (path.contains('\'') || path.contains('\n') || path.contains('"')) return false
        val script = buildString {
            append("mkdir -p ")
            append(Ids.SYSTEM_DIR)
            append(" && cp '")
            append(path)
            append("' ")
            append(Ids.CONFIG_FILE)
            append(" && chown system:system ")
            append(Ids.SYSTEM_DIR)
            append(' ')
            append(Ids.CONFIG_FILE)
            append(" && chmod 755 ")
            append(Ids.SYSTEM_DIR)
            append(" && chmod 644 ")
            append(Ids.CONFIG_FILE)
            append(" && (chcon u:object_r:system_data_file:s0 ")
            append(Ids.SYSTEM_DIR)
            append(' ')
            append(Ids.CONFIG_FILE)
            append(" || true)")
        }
        return runSu(script)
    }

    private fun runSu(script: String): Boolean {
        val result = runSuResult(script, 4) ?: return false
        return result.exitCode == 0
    }

    fun restartSystemUi(): Boolean = runSu(
        "killall com.android.systemui >/dev/null 2>&1 || kill -9 \$(pidof com.android.systemui) >/dev/null 2>&1",
    )

    fun restartSystemServer(): Boolean = runSu(
        "killall system_server >/dev/null 2>&1 || kill -9 \$(pidof system_server) >/dev/null 2>&1",
    )

    fun restartPackage(packageName: String): Boolean {
        if (packageName == "android" || packageName == "com.android.systemui" || packageName == "com.oplus.systemui") {
            return false
        }
        if (!packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) return false
        return runSu("am force-stop $packageName")
    }

    fun readSystemLog(): String? {
        val result = runSuResult("cat ${Ids.LOG_FILE}", 4) ?: return null
        if (result.exitCode != 0) return null
        val body = result.output.trim()
        if (!body.startsWith("[")) return null
        return body
    }

    fun readSystemHits(): String? {
        val result = runSuResult("cat ${Ids.HITS_FILE}", 4) ?: return null
        if (result.exitCode != 0) return null
        val body = result.output.trim()
        if (!body.startsWith("{")) return null
        return body
    }

    /** Пишет текст в фиксированный путь через su (mkdir + heredoc-safe через base64 не нужен — короткий JSON). */
    fun writeTextFile(path: String, body: String): Boolean {
        if (!safePath(path)) return false
        val tmp = File.createTempFile("tnb_bak_", ".json")
        return try {
            tmp.writeText(body)
            val tmpPath = tmp.absolutePath
            if (tmpPath.contains('\'') || tmpPath.contains('\n')) return false
            val parent = path.substringBeforeLast('/', missingDelimiterValue = "")
            val script = buildString {
                if (parent.isNotEmpty()) {
                    append("mkdir -p '")
                    append(parent)
                    append("' && ")
                }
                append("cp '")
                append(tmpPath)
                append("' '")
                append(path)
                append("' && chmod 644 '")
                append(path)
                append("'")
            }
            runSu(script)
        } catch (_: Throwable) {
            false
        } finally {
            tmp.delete()
        }
    }

    fun readTextFile(path: String): String? {
        if (!safePath(path)) return null
        val result = runSuResult("cat '$path'", 4) ?: return null
        if (result.exitCode != 0) return null
        val body = result.output
        return body.ifBlank { null }
    }

    private fun safePath(path: String): Boolean {
        if (path.isBlank() || path.contains('\'') || path.contains('\n') || path.contains('"')) return false
        return path.startsWith("/sdcard/") || path.startsWith("/storage/emulated/0/")
    }

    private fun runSuResult(script: String, timeoutSec: Long): SuResult? {
        for (binary in binaries) {
            val result = exec(binary, script, timeoutSec) ?: continue
            if (result.exitCode == 0) return result
        }
        return null
    }

    private fun exec(binary: String, command: String, timeoutSec: Long): SuResult? {
        return try {
            val process = ProcessBuilder(binary, "-c", command)
                .redirectErrorStream(true)
                .start()
            val task = FutureTask {
                process.inputStream.bufferedReader().use { it.readText() }
            }
            val reader = Thread(task, "toast-blocker-su")
            reader.isDaemon = true
            reader.start()
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                reader.join(200)
                return null
            }
            reader.join(1000)
            val output = if (task.isDone) task.get() else ""
            SuResult(process.exitValue(), output)
        } catch (_: Throwable) {
            null
        }
    }

    private data class SuResult(val exitCode: Int, val output: String)
}
