package ru.nickstokes215.toastnotificationsblocker.ipc

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Process
import ru.nickstokes215.toastnotificationsblocker.codec.ConfigJson
import ru.nickstokes215.toastnotificationsblocker.store.Repository
import org.json.JSONObject

class ConfigProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        if (!allowed()) return null
        val ctx = context ?: return null
        val json = try {
            Repository.get(ctx).exportJson()
        } catch (_: Throwable) {
            return null
        }
        val cursor = MatrixCursor(arrayOf("json"))
        cursor.addRow(arrayOf(json))
        return cursor
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        if (!allowed()) return null
        val ctx = context ?: return null
        val raw = values?.getAsString("entry") ?: return null
        val token = values.getAsString("token") ?: return null
        return try {
            val repo = Repository.get(ctx)
            if (repo.token() != token) return null
            repo.append(ConfigJson.parseEvent(JSONObject(raw)))
            uri
        } catch (_: Throwable) {
            null
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun allowed(): Boolean {
        val uid = Binder.getCallingUid()
        val self = try {
            Process.myUid()
        } catch (_: Throwable) {
            -1
        }
        return uid == Process.SYSTEM_UID ||
            uid == Process.ROOT_UID ||
            uid == Process.SHELL_UID ||
            uid == self
    }
}
