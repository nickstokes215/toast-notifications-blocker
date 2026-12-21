package ru.nickstokes215.toastnotificationsblocker.ipc

import android.content.Context
import android.provider.Settings
import ru.nickstokes215.toastnotificationsblocker.Ids

data class ModuleStatus(
    val active: Boolean,
    val heartbeatMs: Long?,
    val ageMs: Long?,
    val diag: String,
)

object ModuleProbe {
    fun read(context: Context): ModuleStatus {
        return try {
            val resolver = context.contentResolver
            val beat = Settings.Global.getString(resolver, Ids.HEARTBEAT)?.toLongOrNull()
            val diag = Settings.Global.getString(resolver, Ids.DIAG).orEmpty()
            val age = beat?.let { System.currentTimeMillis() - it }
            val active = age != null && age in 0..120_000
            ModuleStatus(active, beat, age, diag)
        } catch (_: Throwable) {
            ModuleStatus(false, null, null, "")
        }
    }
}
