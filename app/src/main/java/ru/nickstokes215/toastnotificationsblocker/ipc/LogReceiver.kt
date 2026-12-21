package ru.nickstokes215.toastnotificationsblocker.ipc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import ru.nickstokes215.toastnotificationsblocker.Ids
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.store.Repository
import org.json.JSONObject

class LogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Ids.ACTION_LOG) return
        val token = intent.getStringExtra("token") ?: return
        val raw = intent.getStringExtra("entry") ?: return
        val pending = goAsync()
        Thread {
            try {
                val repo = Repository.get(context)
                if (repo.token() != token) return@Thread
                repo.append(ConfigJson.parseEvent(JSONObject(raw)))
            } catch (t: Throwable) {
                Log.e(TAG, "append", t)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "ToastBlocker"
    }
}

class LogDumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Ids.ACTION_DUMP) return
        val token = intent.getStringExtra("token") ?: return
        val raw = intent.getStringExtra("log") ?: return
        val pending = goAsync()
        Thread {
            try {
                val repo = Repository.get(context)
                if (repo.token() != token) return@Thread
                repo.mergeEvents(ConfigJson.parseEvents(raw))
            } catch (t: Throwable) {
                Log.e(TAG, "dump", t)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "ToastBlocker"
    }
}
