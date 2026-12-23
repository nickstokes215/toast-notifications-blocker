package ru.nickstokes215.toastnotificationsblocker.ipc

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Root-мост: публикация конфига в /data/system и чтение системного журнала.
 * Перебирает распространённые пути к su (Magisk, KernelSU, APatch и т.д.).
 */
object RootBridge {
    private val suBinaries = listOf(
        "su",
        "/system/xbin/su",
        "/system/bin/su",
        "/sbin/su",
        "/data/local/tmp/su",
        "/system/xbin/magisk",
        "/debug_ramdisk/su",
        "/debug_ramdisk/magisk",
    )

    data class SuResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    )

    fun runSuResult(script: String): SuResult {
        var lastError = ""
        for (bin in suBinaries) {
            try {
                val pb = ProcessBuilder(bin, "-c", script)
                pb.redirectErrorStream(false)
                val process = pb.start()
                val stdout = process.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                val stderr = process.errorStream.bufferedReader(StandardCharsets.UTF_8).readText()
                val code = process.waitFor()
                if (code == 0 || stdout.isNotBlank()) {
                    return SuResult(code, stdout, stderr)
                }
                lastError = stderr.ifBlank { "exit $code" }
            } catch (t: Throwable) {
                lastError = t.message ?: t.toString()
            }
        }
        return SuResult(-1, "", lastError)
    }

    fun publishConfig(json: String, targetPath: String = "/data/system/toast_blocker_config.json"): Boolean {
        val escaped = json.replace("'", "'\"'\"'")
        val script = """
            mkdir -p /data/system
            printf '%s' '$escaped' > '$targetPath'
            chmod 644 '$targetPath'
            chown system:system '$targetPath' 2>/dev/null || true
        """.trimIndent()
        val result = runSuResult(script)
        return result.exitCode == 0
    }

    fun readSystemLog(logPath: String = "/data/system/toast_blocker_log.jsonl", maxLines: Int = 500): String {
        val script = """
            if [ -f '$logPath' ]; then
              tail -n $maxLines '$logPath' 2>/dev/null || cat '$logPath' 2>/dev/null
            fi
        """.trimIndent()
        return runSuResult(script).stdout
    }

    fun restartPackage(packageName: String): Boolean {
        val script = "am force-stop $packageName; sleep 0.3; am start -n $packageName/.MainActivity 2>/dev/null || true"
        return runSuResult(script).exitCode == 0
    }

    fun restartSystemServer(): Boolean {
        val script = "setprop ctl.restart zygote"
        return runSuResult(script).exitCode == 0
    }

    fun restartSystemUi(): Boolean {
        val script = "killall com.android.systemui 2>/dev/null || pkill -f com.android.systemui || true"
        return runSuResult(script).exitCode == 0
    }
}
